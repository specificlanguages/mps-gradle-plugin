package com.specificlanguages.mps.internal.worker;

import com.specificlanguages.mps.internal.worker.protocol.GeneratorOptions;
import com.specificlanguages.mps.internal.worker.protocol.MakeRequest;
import com.specificlanguages.mps.internal.worker.protocol.MakeResult;
import jetbrains.mps.compiler.JavaCompilerOptions;
import jetbrains.mps.compiler.JavaCompilerOptionsComponent;
import jetbrains.mps.components.CoreComponent;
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
import jetbrains.mps.messages.MessageKind;
import jetbrains.mps.progress.EmptyProgressMonitor;
import jetbrains.mps.project.AbstractModule;
import jetbrains.mps.project.Project;
import jetbrains.mps.smodel.Generator;
import jetbrains.mps.smodel.Language;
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
import org.jetbrains.mps.openapi.module.SRepository;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Runs a make request: creates a temporary MPS project with the modules to make and their dependencies, makes the
 * models of the modules to make and of their generators, and closes the project again, which removes its modules from
 * the repository. Runs on the MPS thread.
 */
final class MakeRequestRunner {
    private static final Logger LOG = Logger.getLogger(MakeRequestRunner.class.getName());

    private final Environment env;
    private final MakeRequest request;
    private final List<String> descriptorFiles;
    private final Set<File> modulesToMake = new HashSet<>();
    private final List<String> errors = new ArrayList<>();

    MakeRequestRunner(Environment env, MakeRequest request) {
        this.env = env;
        this.request = request;
        this.descriptorFiles = new ArrayList<>(request.modules());
        descriptorFiles.addAll(request.dependencies());
        for (String file : request.modules()) modulesToMake.add(canonicalFile(file));
    }

    MakeResult run() {
        String duplicate = findAlreadyLoadedModule();
        if (duplicate != null) {
            errors.add(duplicate);
            return new MakeResult(errors);
        }
        Project project = env.createProject(new ModuleFilesStrategy(descriptorFiles));
        try {
            make(project);
        } finally {
            env.closeProject(project);
            env.flushAllEvents();
        }
        return new MakeResult(errors);
    }

    private void make(Project project) {
        ModelAccessHelper modelAccess = new ModelAccessHelper(project.getModelAccess());
        List<SModule> modules = modelAccess.runReadAction(() -> modulesToMake(project));
        String missingRuntime = modelAccess.runReadAction(() -> findLanguageWithoutRuntime(modules));
        if (missingRuntime != null) {
            errors.add(missingRuntime);
            return;
        }

        applyGeneratorOptions();
        MakeSession session = new MakeSession(project, this::handle, true);
        MakeSequence sequence = modelAccess.runReadAction(() -> {
            List<SModel> models = new ArrayList<>();
            for (SModule module : modules) module.getModels().forEach(models::add);
            List<IResource> resources = new ArrayList<>();
            new ModelsToResources(models).resources().forEach(resources::add);
            return resources.isEmpty() ? null : new MakeSequence(resources, null, session);
        });
        if (sequence == null) return;

        JavaCompileFacetInitializer javaCompile = new JavaCompileFacetInitializer()
                .skipCompilation(false)
                .setJavaCompileOptions(javaCompilerOptions());
        CoreMakeTask task = new CoreMakeTask(sequence, new IScriptController.Stub2(session, javaCompile), this::handle);
        env.flushAllEvents();
        task.run(new EmptyProgressMonitor());
        env.flushAllEvents();
        IResult result = task.getResult();
        if ((result == null || !result.isSucessful()) && errors.isEmpty()) {
            errors.add("MPS did not make the modules, but reported no error.");
        }
    }

    /**
     * The modules and generators of the project to make: those with the IDs of the request, or without IDs in the
     * request, the modules to make with the generators of the languages among them. Must run in a read action.
     */
    private List<SModule> modulesToMake(Project project) {
        List<SModule> result = new ArrayList<>();
        List<String> ids = request.moduleIds();
        for (SModule module : project.getProjectModulesWithGenerators()) {
            if (ids != null) {
                if (ids.contains(module.getModuleReference().getModuleId().toString())) result.add(module);
                continue;
            }
            SModule owner = module;
            if (module instanceof Generator generator) {
                var language = generator.sourceLanguage().getSourceModuleReference();
                SRepository repository = module.getRepository();
                owner = language == null || repository == null ? null : language.resolve(repository);
            }
            if (owner instanceof AbstractModule abstractModule && abstractModule.getDescriptorFile() != null
                    && modulesToMake.contains(canonicalFile(abstractModule.getDescriptorFile().getPath()))) {
                result.add(module);
            }
        }
        return result;
    }

    /**
     * Finds a module to load whose ID is already registered, from an IDEA plugin of MPS or of an artifact root. MPS
     * would keep the registered module and ignore the one to load.
     */
    private @Nullable String findAlreadyLoadedModule() {
        IFileSystem fs = component(env, VFSManager.class).getFileSystem(VFSManager.JAVA_IO_FILE_FS);
        ModulesMiner miner = new ModulesMiner(env.getPlatform());
        for (String file : descriptorFiles) miner.collectModules(fs.getFile(file));
        MPSModuleRepository repository = component(env, MPSModuleRepository.class);
        return new ModelAccessHelper(repository.getModelAccess()).runReadAction(() -> {
            for (ModulesMiner.ModuleHandle handle : miner.getCollectedModules()) {
                var descriptor = handle.getDescriptor();
                if (descriptor == null) continue;
                SModule existing = repository.getModule(descriptor.getId());
                if (existing == null) continue;
                IFile existingFile = existing instanceof AbstractModule module ? module.getDescriptorFile() : null;
                return "Module " + descriptor.getNamespace() + " from " + handle.getFile().getPath()
                        + " is also loaded from "
                        + (existingFile != null ? existingFile.getPath() : "a packaged library or plugin") + ".";
            }
            return null;
        });
    }

    /**
     * Finds a language that a module to make uses but that has no runtime because it isn't compiled. MPS would only
     * report that there are no facets to make. Must run in a read action.
     */
    private @Nullable String findLanguageWithoutRuntime(List<SModule> modules) {
        Set<String> languagesToMake = new HashSet<>();
        for (SModule module : modules) {
            if (module instanceof Language) languagesToMake.add(module.getModuleName());
        }
        LanguageRegistry registry = LanguageRegistry.getInstance(component(env, MPSModuleRepository.class));
        for (SModule module : modules) {
            for (SLanguage language : module.getUsedLanguages()) {
                if (languagesToMake.contains(language.getQualifiedName()) || registry.getLanguage(language) != null) {
                    continue;
                }
                return "Module " + module.getModuleName() + " uses language " + language.getQualifiedName()
                        + ", which has no runtime: it is not compiled or not loaded for this task.";
            }
        }
        return null;
    }

    /**
     * Applies the generator options the way MPS's Ant {@code generate} task does. The settings are global to MPS, so
     * every option is set for each make request.
     */
    private void applyGeneratorOptions() {
        GeneratorOptions options = request.generatorOptions();
        IModifiableGenerationSettings settings =
                component(env, GenerationSettingsProvider.class).getGenerationSettings();
        boolean parallel = options.strict() && options.parallelThreads() > 1;
        settings.setStrictMode(options.strict());
        settings.setParallelGenerator(parallel);
        if (parallel) settings.setNumberOfParallelThreads(options.parallelThreads());
        settings.enableInplaceTransformations(options.inplace());
        settings.setShowBadChildWarning(!options.hideWarnings());
        settings.setCreateStaticReferences(options.createStaticRefs());
        settings.setCheckModelsBeforeGeneration(false);
    }

    private JavaCompilerOptions javaCompilerOptions() {
        String javaLevel = request.javaLevel();
        JavaCompilerOptionsComponent.JavaVersion version =
                javaLevel == null ? null : JavaCompilerOptionsComponent.JavaVersion.parse(javaLevel);
        return version == null
                ? JavaCompilerOptionsComponent.DEFAULT_JAVA_COMPILER_OPTIONS : new JavaCompilerOptions(version);
    }

    /** Logs {@code message} to the MPS log and keeps it if it is an error. */
    private void handle(IMessage message) {
        Level level = switch (message.getKind()) {
            case ERROR -> Level.SEVERE;
            case WARNING -> Level.WARNING;
            default -> Level.INFO;
        };
        LOG.log(level, message.getText(), message.getException());
        if (message.getKind() != MessageKind.ERROR) return;
        String text = message.getText();
        if (message.getException() != null) text += ": " + message.getException();
        errors.add(text);
    }

    private static File canonicalFile(String path) {
        try {
            return new File(path).getCanonicalFile();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static <T extends CoreComponent> T component(Environment env, Class<T> type) {
        T component = env.getPlatform().findComponent(type);
        if (component == null) throw new IllegalStateException("MPS has no " + type.getName() + " component");
        return component;
    }

    /** A project made of the modules with the given descriptor files. */
    private record ModuleFilesStrategy(List<String> descriptorFiles) implements ProjectStrategy {
        @Override
        public Project create(Environment env) {
            IFileSystem fs = component(env, VFSManager.class).getFileSystem(VFSManager.JAVA_IO_FILE_FS);
            ModulesMiner miner = new ModulesMiner(env.getPlatform());
            for (String file : descriptorFiles) miner.collectModules(fs.getFile(file));
            return new ProjectModulesFiller(env.createEmptyProject(), miner.getCollectedModules()).load();
        }

        @Override
        public boolean isApplicable() {
            return true;
        }
    }
}
