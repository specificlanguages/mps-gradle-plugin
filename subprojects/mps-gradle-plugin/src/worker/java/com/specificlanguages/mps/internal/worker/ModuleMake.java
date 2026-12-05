package com.specificlanguages.mps.internal.worker;

import com.specificlanguages.mps.internal.worker.protocol.GeneratorOptions;
import com.specificlanguages.mps.internal.worker.protocol.MakeRequest;
import com.specificlanguages.mps.internal.worker.protocol.MakeResult;
import com.specificlanguages.mps.internal.worker.protocol.MakeResult.Message;
import com.specificlanguages.mps.internal.worker.protocol.MakeResult.Outcome;
import jetbrains.mps.compiler.JavaCompilerOptions;
import jetbrains.mps.compiler.JavaCompilerOptionsComponent;
import jetbrains.mps.generator.GenerationSettingsProvider;
import jetbrains.mps.generator.IModifiableGenerationSettings;
import jetbrains.mps.internal.make.cfg.JavaCompileFacetInitializer;
import jetbrains.mps.library.ModulesMiner;
import jetbrains.mps.make.MakeSession;
import jetbrains.mps.make.dependencies.MakeSequence;
import jetbrains.mps.make.resources.IResource;
import jetbrains.mps.make.script.IResult;
import jetbrains.mps.make.script.IScriptController;
import jetbrains.mps.make.service.CoreMakeTask;
import jetbrains.mps.messages.IMessage;
import jetbrains.mps.messages.IMessageHandler;
import jetbrains.mps.messages.MessageKind;
import jetbrains.mps.progress.EmptyProgressMonitor;
import jetbrains.mps.project.AbstractModule;
import jetbrains.mps.project.Project;
import jetbrains.mps.smodel.Generator;
import jetbrains.mps.smodel.MPSModuleRepository;
import jetbrains.mps.smodel.ModelAccessHelper;
import jetbrains.mps.smodel.language.LanguageRegistry;
import jetbrains.mps.smodel.resources.ModelsToResources;
import jetbrains.mps.tool.environment.Environment;
import jetbrains.mps.tool.environment.ProjectModulesFiller;
import jetbrains.mps.tool.environment.ProjectStrategy;
import jetbrains.mps.vfs.IFile;
import jetbrains.mps.vfs.IFileSystem;
import jetbrains.mps.vfs.VFSManager;
import org.jetbrains.mps.openapi.language.SLanguage;
import org.jetbrains.mps.openapi.model.SModel;
import org.jetbrains.mps.openapi.module.SModule;
import org.jetbrains.mps.openapi.module.SModuleId;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.*;

/**
 * One module make: creates a temporary project with the target modules and the modules they need, makes the targets'
 * models, and closes the project again, which unregisters its modules. Runs on the MPS thread.
 */
final class ModuleMake {
    private final Environment env;
    private final MakeRequest request;
    private final List<File> targets;
    private final List<File> allModules;
    private final List<Message> messages = new ArrayList<>();
    private boolean errorSeen;

    ModuleMake(Environment env, MakeRequest request) {
        this.env = env;
        this.request = request;
        this.targets = request.targets().stream().map(File::new).toList();
        List<File> all = new ArrayList<>(targets);
        request.closure().stream().map(File::new).forEach(all::add);
        this.allModules = all;
    }

    MakeResult run() {
        Outcome outcome;
        String duplicate = findDuplicateModule();
        if (duplicate != null) {
            error(duplicate);
            outcome = Outcome.FAILED;
        } else {
            Project project = env.createProject(new ModuleFilesStrategy(allModules));
            try {
                outcome = make(project);
            } finally {
                env.closeProject(project);
                env.flushAllEvents();
            }
        }
        return new MakeResult(outcome, messages);
    }

    private Outcome make(Project project) {
        IMessageHandler handler = new IMessageHandler() {
            @Override
            public void handle(IMessage msg) {
                Message.Kind kind = msg.getKind() == MessageKind.ERROR ? Message.Kind.ERROR
                        : msg.getKind() == MessageKind.WARNING ? Message.Kind.WARNING
                        : Message.Kind.INFO;
                if (kind == Message.Kind.ERROR) errorSeen = true;
                String text = msg.getText();
                if (msg.getException() != null) text = text + ": " + msg.getException();
                messages.add(new Message(kind, text));
            }
        };

        ModelAccessHelper projectRead = new ModelAccessHelper(project.getModelAccess());
        List<SModule> targetModules = projectRead.runReadAction(() -> targetModules(project));
        List<SModel> targetModels = projectRead.runReadAction(() -> {
            List<SModel> models = new ArrayList<>();
            for (SModule module : targetModules) module.getModels().forEach(models::add);
            return models;
        });

        String missingRuntime = checkLanguageRuntimes(project, targetModules);
        if (missingRuntime != null) {
            error(missingRuntime);
            return Outcome.FAILED;
        }

        applyGeneratorOptions();
        MakeSession session = new MakeSession(project, handler, true);
        MakeSequence sequence = projectRead.runReadAction(() -> {
            List<IResource> resources = new ArrayList<>();
            new ModelsToResources(targetModels).resources().forEach(resources::add);
            return resources.isEmpty() ? null : new MakeSequence(resources, null, session);
        });
        if (sequence == null) return Outcome.NOTHING_TO_GENERATE;

        JavaCompileFacetInitializer javaCompile = new JavaCompileFacetInitializer()
                .skipCompilation(false)
                .setJavaCompileOptions(javaCompilerOptions());
        CoreMakeTask task = new CoreMakeTask(sequence, new IScriptController.Stub2(session, javaCompile), handler);
        env.flushAllEvents();
        task.run(new EmptyProgressMonitor());
        IResult result = task.getResult();
        env.flushAllEvents();

        boolean succeeded = result != null && result.isSucessful() && !errorSeen;
        if (!succeeded && !errorSeen) {
            error("Make was not successful" + (result == null ? " (no result)" : ""));
        }
        return succeeded ? Outcome.SUCCESS : Outcome.FAILED;
    }

    /** The modules of the project to make: the targets and their generators. Must run in a read action. */
    private List<SModule> targetModules(Project project) {
        List<SModule> result = new ArrayList<>();
        for (SModule module : project.getProjectModulesWithGenerators()) {
            SModule owner = owner(module);
            if (owner != null && isTarget(owner)) result.add(module);
        }
        return result;
    }

    /** The module itself, or for a generator its language. Must run in a read action. */
    private static SModule owner(SModule module) {
        if (!(module instanceof Generator generator)) return module;
        var languageReference = generator.sourceLanguage().getSourceModuleReference();
        return languageReference == null ? null : languageReference.resolve(module.getRepository());
    }

    private boolean isTarget(SModule module) {
        if (!(module instanceof AbstractModule abstractModule) || abstractModule.getDescriptorFile() == null) {
            return false;
        }
        File descriptor = new File(abstractModule.getDescriptorFile().getPath());
        return targets.stream().anyMatch(target -> sameFile(target, descriptor));
    }

    /**
     * Fails when a module to load from a descriptor has the id of a module that is already registered, e.g. from a
     * plugin: MPS would silently keep the registered one.
     */
    private String findDuplicateModule() {
        Collection<ModulesMiner.ModuleHandle> modules = collectModules(env, allModules);
        MPSModuleRepository repository = env.getPlatform().findComponent(MPSModuleRepository.class);
        return new ModelAccessHelper(repository.getModelAccess()).runReadAction(() -> {
            for (ModulesMiner.ModuleHandle handle : modules) {
                SModuleId id = handle.getDescriptor().getId();
                SModule existing = repository.getModule(id);
                if (existing != null) {
                    IFile existingFile = existing instanceof AbstractModule m ? m.getDescriptorFile() : null;
                    return "Module " + handle.getDescriptor().getNamespace() + " (" + id + ") from "
                            + handle.getFile().getPath() + " is also loaded from "
                            + (existingFile != null ? existingFile.getPath() : "a plugin")
                            + ". A module made by the build must not also be in a plugin.";
                }
            }
            return null;
        });
    }

    /**
     * Without a runtime for a used language, MPS only reports that there are no facets to make. Checking first names
     * the language instead.
     */
    private String checkLanguageRuntimes(Project project, List<SModule> targetModules) {
        MPSModuleRepository repository = env.getPlatform().findComponent(MPSModuleRepository.class);
        return new ModelAccessHelper(project.getModelAccess()).runReadAction(() -> {
            Set<String> targetLanguageNames = new HashSet<>();
            for (SModule module : targetModules) {
                if (module instanceof jetbrains.mps.smodel.Language) targetLanguageNames.add(module.getModuleName());
            }
            LanguageRegistry registry = LanguageRegistry.getInstance(repository);
            for (SModule module : targetModules) {
                for (SLanguage language : module.getUsedLanguages()) {
                    if (targetLanguageNames.contains(language.getQualifiedName())) continue;
                    if (registry.getLanguage(language) == null) {
                        return "Module " + module.getModuleName() + " uses language " + language.getQualifiedName()
                                + ", which has no runtime: its module "
                                + (language.getSourceModuleReference() != null
                                ? language.getSourceModuleReference().getModuleName() : language.getQualifiedName())
                                + " is not compiled or not available to the make.";
                    }
                }
            }
            return null;
        });
    }

    /**
     * Applies the build's generator options the way MPS's Ant {@code generate} task does. The settings are global to
     * the MPS process, so every option is set for each make rather than left from an earlier one.
     */
    private void applyGeneratorOptions() {
        GeneratorOptions options = request.generatorOptions();
        IModifiableGenerationSettings settings = env.getPlatform()
                .findComponent(GenerationSettingsProvider.class).getGenerationSettings();
        boolean strict = options.strict();
        int threads = options.parallelThreads();
        settings.setStrictMode(strict);
        // Like the Ant task, generate in parallel only in strict mode.
        settings.setParallelGenerator(strict && threads > 1);
        if (strict && threads > 1) settings.setNumberOfParallelThreads(threads);
        settings.enableInplaceTransformations(options.inplace());
        settings.setShowBadChildWarning(!options.hideWarnings());
        settings.setCreateStaticReferences(options.createStaticRefs());
        settings.setCheckModelsBeforeGeneration(false);
    }

    private JavaCompilerOptions javaCompilerOptions() {
        JavaCompilerOptionsComponent.JavaVersion version = request.javaLevel() == null
                ? null : JavaCompilerOptionsComponent.JavaVersion.parse(request.javaLevel());
        return version == null
                ? JavaCompilerOptionsComponent.DEFAULT_JAVA_COMPILER_OPTIONS
                : new JavaCompilerOptions(version);
    }

    private void error(String text) {
        errorSeen = true;
        messages.add(new Message(Message.Kind.ERROR, text));
    }

    /** The modules whose descriptors are {@code files}. */
    private static Collection<ModulesMiner.ModuleHandle> collectModules(Environment env, List<File> files) {
        IFileSystem fs = env.getPlatform().findComponent(VFSManager.class).getFileSystem(VFSManager.JAVA_IO_FILE_FS);
        ModulesMiner miner = new ModulesMiner(env.getPlatform());
        for (File file : files) miner.collectModules(fs.getFile(file));
        return miner.getCollectedModules();
    }

    private static boolean sameFile(File a, File b) {
        try {
            return a.getCanonicalFile().equals(b.getCanonicalFile());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A project made of the given module descriptor files, like MPS's package-private {@code ModuleSetForProject}. */
    private record ModuleFilesStrategy(List<File> moduleFiles) implements ProjectStrategy {
        @Override
        public Project create(Environment env) {
            Project project = env.createEmptyProject();
            return new ProjectModulesFiller(project, collectModules(env, moduleFiles)).load();
        }

        @Override
        public boolean isApplicable() {
            return true;
        }
    }
}
