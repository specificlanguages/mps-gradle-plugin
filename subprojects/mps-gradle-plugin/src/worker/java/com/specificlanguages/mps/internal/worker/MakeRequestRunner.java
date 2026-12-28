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
import jetbrains.mps.project.DevKit;
import jetbrains.mps.project.Project;
import jetbrains.mps.project.structure.modules.DevkitDescriptor;
import jetbrains.mps.project.structure.modules.GeneratorDescriptor;
import jetbrains.mps.project.structure.modules.LanguageDescriptor;
import jetbrains.mps.project.structure.modules.ModuleDescriptor;
import jetbrains.mps.smodel.Language;
import jetbrains.mps.smodel.MPSModuleRepository;
import jetbrains.mps.smodel.ModelAccessHelper;
import jetbrains.mps.smodel.SModelInternal;
import jetbrains.mps.smodel.SModelStereotype;
import jetbrains.mps.smodel.adapter.ids.SLanguageId;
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
import org.jetbrains.mps.openapi.model.SModelReference;
import org.jetbrains.mps.openapi.module.SDependency;
import org.jetbrains.mps.openapi.module.SModule;
import org.jetbrains.mps.openapi.module.SModuleId;
import org.jetbrains.mps.openapi.module.SModuleReference;
import org.jetbrains.mps.openapi.persistence.PersistenceFacade;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Runs a make request: creates a temporary MPS project with the modules of the request, makes the models of the
 * modules with the IDs of the request, and closes the project again, which removes its modules from the repository.
 * Runs on the MPS thread.
 */
final class MakeRequestRunner {
    private static final Logger LOG = Logger.getLogger(MakeRequestRunner.class.getName());

    private final Environment env;
    private final MakeRequest request;
    private final List<String> descriptorFiles;
    private final List<String> errors = new ArrayList<>();

    MakeRequestRunner(Environment env, MakeRequest request) {
        this.env = env;
        this.request = request;
        this.descriptorFiles = request.descriptors();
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
        if (!errors.isEmpty()) return;
        modelAccess.runReadAction(() -> checkExternalModules(project));
        if (!errors.isEmpty()) return;
        String missingRuntime = modelAccess.runReadAction(() -> findLanguageWithoutRuntime(modules));
        if (missingRuntime != null) {
            errors.add(missingRuntime);
            return;
        }
        String missingDevKitOrPlan = modelAccess.runReadAction(() -> findMissingDevKitOrGenPlan(modules));
        if (missingDevKitOrPlan != null) {
            errors.add(missingDevKitOrPlan);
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
     * The modules of the MPS project with the IDs of the request. Adds an error for each ID that no module of the MPS
     * project has. Must run in a read action.
     */
    private List<SModule> modulesToMake(Project project) {
        List<SModule> result = new ArrayList<>();
        Set<String> missing = new LinkedHashSet<>(request.moduleIds());
        for (SModule module : project.getProjectModulesWithGenerators()) {
            if (missing.remove(module.getModuleReference().getModuleId().toString())) result.add(module);
        }
        for (String id : missing) errors.add("No module with the ID " + id + " is loaded.");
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
     * Checks that every required external module ID in the request is present in the MPS repository (or registered
     * as a deployed language). Must run in a read action.
     */
    private void checkExternalModules(Project project) {
        if (request.externalModuleIds().isEmpty()) return;
        MPSModuleRepository repository = component(env, MPSModuleRepository.class);
        LanguageRegistry registry = LanguageRegistry.getInstance(repository);
        for (String id : request.externalModuleIds()) {
            SModuleId moduleId = parseModuleId(id);
            if (moduleId != null && repository.getModule(moduleId) != null) continue;
            if (isRegisteredLanguage(registry, id)) continue;
            String nameHint = findModuleNameHint(project, id);
            String label = nameHint != null ? nameHint + " (" + id + ")" : id;
            errors.add("Required external module " + label + " is not loaded. "
                    + "Check that the Gradle project or external library providing it is declared as a dependency and published.");
        }
    }

    private static @Nullable SModuleId parseModuleId(String id) {
        if (id.isEmpty()) return null;
        try {
            return PersistenceFacade.getInstance().createModuleId(id);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static boolean isRegisteredLanguage(LanguageRegistry registry, String id) {
        try {
            return registry.getLanguage(new SLanguageId(UUID.fromString(id))) != null;
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    private static @Nullable String findModuleNameHint(Project project, String id) {
        for (SModule module : project.getProjectModulesWithGenerators()) {
            for (SDependency dep : module.getDeclaredDependencies()) {
                String hint = hintFromReference(dep.getTargetModule(), id);
                if (hint != null) return hint;
            }
            for (SLanguage lang : module.getUsedLanguages()) {
                String hint = hintFromLanguage(lang, id);
                if (hint != null) return hint;
            }
            if (!(module instanceof AbstractModule abstractModule)) continue;
            ModuleDescriptor descriptor = abstractModule.getModuleDescriptor();
            if (descriptor == null) continue;
            String descriptorHint = findHintInDescriptor(descriptor, id);
            if (descriptorHint != null) return descriptorHint;
        }
        return null;
    }

    private static @Nullable String findHintInDescriptor(ModuleDescriptor descriptor, String id) {
        for (SLanguage lang : descriptor.getLanguageVersions().keySet()) {
            String hint = hintFromLanguage(lang, id);
            if (hint != null) return hint;
        }
        List<SModuleReference> refs = new ArrayList<>();
        refs.addAll(descriptor.getUsedDevkits());
        refs.addAll(descriptor.getDependencyVersions().keySet());
        if (descriptor instanceof LanguageDescriptor ld) {
            refs.addAll(ld.getExtendedLanguages());
            refs.addAll(ld.getRuntimeModules());
        } else if (descriptor instanceof GeneratorDescriptor gd) {
            refs.addAll(gd.getDepGenerators());
        } else if (descriptor instanceof DevkitDescriptor dd) {
            refs.addAll(dd.getExtendedDevkits());
            refs.addAll(dd.getExportedLanguages());
            refs.addAll(dd.getExportedSolutions());
        }
        for (SModuleReference ref : refs) {
            String hint = hintFromReference(ref, id);
            if (hint != null) return hint;
        }
        return null;
    }

    private static @Nullable String hintFromLanguage(SLanguage language, String id) {
        SModuleReference ref = language.getSourceModuleReference();
        if (ref == null) return null;
        String fromRef = hintFromReference(ref, id);
        if (fromRef != null) return fromRef;
        SModuleId moduleId = ref.getModuleId();
        return moduleId != null && id.equals(moduleId.toString()) ? language.getQualifiedName() : null;
    }

    private static @Nullable String hintFromReference(@Nullable SModuleReference ref, String id) {
        if (ref == null) return null;
        SModuleId moduleId = ref.getModuleId();
        if (moduleId == null || !id.equals(moduleId.toString())) return null;
        String name = ref.getModuleName();
        return name != null && !name.isEmpty() ? name : null;
    }

    /**
     * Finds a language that a module to make uses but that has no runtime because it isn't compiled. MPS would only
     * report that there are no facets to make. Must run in a read action.
     */
    private @Nullable String findLanguageWithoutRuntime(List<SModule> modules) {
        Set<SModuleReference> languagesToMake = new HashSet<>();
        for (SModule module : modules) {
            if (module instanceof Language) languagesToMake.add(module.getModuleReference());
        }
        LanguageRegistry registry = LanguageRegistry.getInstance(component(env, MPSModuleRepository.class));
        for (SModule module : modules) {
            for (SLanguage language : module.getUsedLanguages()) {
                if (languagesToMake.contains(language.getSourceModuleReference())
                        || registry.getLanguage(language) != null) {
                    continue;
                }
                return "Module " + module.getModuleName() + " uses language " + language
                        + ", which has no runtime: it is not compiled or not loaded for this task.";
            }
        }
        return null;
    }

    /**
     * Finds a devkit imported by a model to make that is not loaded in the repository, or whose associated generation
     * plan model is not loaded. MPS's {@code GenPlanExtractor} otherwise silently skips an unloaded devkit and falls
     * back to the default generation plan. Must run in a read action.
     */
    private @Nullable String findMissingDevKitOrGenPlan(List<SModule> modules) {
        MPSModuleRepository repository = component(env, MPSModuleRepository.class);
        for (SModule module : modules) {
            for (SModel model : module.getModels()) {
                if (SModelStereotype.isStubModel(model) || SModelStereotype.isDescriptorModel(model)) continue;
                if (!(model instanceof SModelInternal internal)) continue;
                for (SModuleReference devkitRef : internal.importedDevkits()) {
                    SModule resolved = devkitRef.resolve(repository);
                    if (resolved == null) {
                        return "Module " + module.getModuleName() + " (model " + model.getName().getValue()
                                + ") imports devkit " + devkitRef + ", which is not loaded for this task. "
                                + "Run './gradlew updateModuleDeps' if module deps files are out of date.";
                    }
                    if (resolved instanceof DevKit devkit && devkit.getModuleDescriptor() != null) {
                        SModelReference planRef = devkit.getModuleDescriptor().getAssociatedGenPlan();
                        if (planRef != null && planRef.resolve(repository) == null) {
                            return "Devkit " + devkit.getModuleName() + " (imported by " + module.getModuleName()
                                    + ") references generation plan model " + planRef
                                    + ", which is not loaded for this task. "
                                    + "Run './gradlew updateModuleDeps' if module deps files are out of date.";
                        }
                    }
                }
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
