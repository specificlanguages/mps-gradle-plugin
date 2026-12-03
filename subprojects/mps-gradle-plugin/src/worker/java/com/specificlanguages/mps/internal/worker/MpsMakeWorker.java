package com.specificlanguages.mps.internal.worker;

import de.itemis.mps.gradle.project.loader.EnvironmentKind;
import de.itemis.mps.gradle.project.loader.ProjectLoader;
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
import kotlin.Unit;
import org.jetbrains.mps.openapi.language.SLanguage;
import org.jetbrains.mps.openapi.model.SModel;
import org.jetbrains.mps.openapi.module.SModule;
import org.jetbrains.mps.openapi.module.SModuleId;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.jar.JarFile;
import java.util.stream.Stream;

/**
 * Runs module makes in an MPS environment that lives as long as the worker process.
 *
 * <p>This class is loaded by a class loader that sees MPS (loaded from the MPS home) and project-loader, but not
 * Gradle. It is called reflectively with plain Java types only.
 *
 * <p>MPS is initialized once, on a dedicated thread that stays inside {@code ProjectLoader.execute} (which disposes
 * the environment when its action returns) and takes makes from a queue. Each make creates a temporary project with
 * the target modules and the modules they need, makes the targets' models, and closes the project again, which
 * unregisters its modules. Only the MPS platform, plugins and the packaged libraries registered at start persist
 * between makes.
 */
public final class MpsMakeWorker {
    private static final BlockingQueue<FutureTask<Map<String, Object>>> QUEUE = new LinkedBlockingQueue<>();
    private static volatile Environment environment;
    private static volatile Throwable startFailure;

    private MpsMakeWorker() {
    }

    /**
     * Starts MPS unless it is already running.
     *
     * @param config {@code mpsHome} (String), {@code libraryRoots} (List of String: folders and jars of packaged
     *               artifacts, searched for plugins and libraries), {@code macros} (Map of String to String)
     */
    @SuppressWarnings("unchecked")
    public static synchronized void start(Map<String, Object> config) throws InterruptedException {
        if (environment != null) return;
        if (startFailure != null) throw new IllegalStateException("MPS failed to start earlier", startFailure);

        Path mpsHome = Path.of((String) config.get("mpsHome"));
        List<String> libraryRoots = (List<String>) config.get("libraryRoots");
        Map<String, String> macros = (Map<String, String>) config.get("macros");
        ClassLoader contextLoader = MpsMakeWorker.class.getClassLoader();

        CountDownLatch ready = new CountDownLatch(1);
        Thread thread = new Thread(() -> {
            try {
                ProjectLoader loader = ProjectLoader.Companion.build(builder -> {
                    builder.setEnvironmentKind(EnvironmentKind.MPS);
                    builder.setVerbose(false);
                    var environmentConfig = builder.getEnvironmentConfigBuilder();
                    environmentConfig.addPluginsRecursivelyFrom(mpsHome.resolve("plugins"));
                    for (String root : libraryRoots) {
                        Path rootPath = Path.of(root);
                        if (Files.isDirectory(rootPath)) {
                            environmentConfig.addPluginsRecursivelyFrom(rootPath);
                        }
                        for (Path library : librariesOutsidePlugins(rootPath)) {
                            environmentConfig.getLibraries().add(library.toString());
                        }
                    }
                    macros.forEach((name, value) ->
                            environmentConfig.getMacros().add(new de.itemis.mps.gradle.project.loader.Macro(name, value)));
                    return Unit.INSTANCE;
                });
                loader.execute(env -> {
                    environment = env;
                    ready.countDown();
                    try {
                        while (true) QUEUE.take().run();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    return Unit.INSTANCE;
                });
            } catch (Throwable t) {
                startFailure = t;
            } finally {
                ready.countDown();
            }
        }, "mps-module-make");
        thread.setContextClassLoader(contextLoader);
        thread.setDaemon(true);
        thread.start();
        ready.await();
        if (environment == null) {
            throw new IllegalStateException("MPS failed to start", startFailure);
        }
    }

    /**
     * Runs one module make on the MPS thread.
     *
     * @param request {@code targets} and {@code closure} (List of String: module descriptor files),
     *                {@code generatorOptions} (Map of String to Object), {@code javaLevel} (String or null)
     * @return {@code outcome} (String: SUCCESS, FAILED or NOTHING_TO_GENERATE) and {@code messages} (List of
     * String arrays: kind, text)
     */
    public static Map<String, Object> make(Map<String, Object> request) throws Exception {
        FutureTask<Map<String, Object>> task = new FutureTask<>(() -> new Make(environment, request).run());
        QUEUE.put(task);
        try {
            return task.get();
        } catch (java.util.concurrent.ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof Exception) throw (Exception) cause;
            throw e;
        }
    }

    /**
     * Folders and files under {@code root} to register as libraries: everything except IDEA plugins, whose modules
     * are loaded as plugins.
     */
    static List<Path> librariesOutsidePlugins(Path root) {
        List<Path> result = new ArrayList<>();
        collectLibraries(root, result);
        return result;
    }

    private static void collectLibraries(Path path, List<Path> result) {
        if (!Files.isDirectory(path)) {
            if (Files.isRegularFile(path)) result.add(path);
            return;
        }
        if (isPlugin(path)) return;
        if (!containsPlugin(path)) {
            result.add(path);
            return;
        }
        try (Stream<Path> children = Files.list(path)) {
            children.sorted().forEach(child -> collectLibraries(child, result));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static boolean containsPlugin(Path dir) {
        try (Stream<Path> paths = Files.walk(dir)) {
            return paths.filter(Files::isDirectory).anyMatch(MpsMakeWorker::isPlugin);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static boolean isPlugin(Path dir) {
        if (Files.isRegularFile(dir.resolve("META-INF/plugin.xml"))) return true;
        Path lib = dir.resolve("lib");
        if (!Files.isDirectory(lib)) return false;
        try (Stream<Path> jars = Files.list(lib)) {
            return jars.filter(p -> p.toString().endsWith(".jar")).anyMatch(MpsMakeWorker::jarHasPluginDescriptor);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static boolean jarHasPluginDescriptor(Path jar) {
        try (JarFile file = new JarFile(jar.toFile())) {
            return file.getEntry("META-INF/plugin.xml") != null;
        } catch (IOException e) {
            return false;
        }
    }

    private static final class Make {
        private final Environment env;
        private final List<File> targets;
        private final List<File> closure;
        private final Map<String, Object> generatorOptions;
        private final String javaLevel;
        private final List<String[]> messages = new ArrayList<>();
        private boolean errorSeen;

        @SuppressWarnings("unchecked")
        Make(Environment env, Map<String, Object> request) {
            this.env = env;
            this.targets = ((List<String>) request.get("targets")).stream().map(File::new).toList();
            this.closure = ((List<String>) request.get("closure")).stream().map(File::new).toList();
            this.generatorOptions = (Map<String, Object>) request.get("generatorOptions");
            this.javaLevel = (String) request.get("javaLevel");
        }

        Map<String, Object> run() {
            String outcome;
            String duplicate = findDuplicateModule();
            if (duplicate != null) {
                error(duplicate);
                outcome = "FAILED";
            } else {
                Project project = env.createProject(new ModuleFilesStrategy(concat(targets, closure)));
                try {
                    outcome = make(project);
                } finally {
                    env.closeProject(project);
                    env.flushAllEvents();
                }
            }
            Map<String, Object> result = new HashMap<>();
            result.put("outcome", outcome);
            result.put("messages", messages);
            return result;
        }

        private String make(Project project) {
            IMessageHandler handler = new IMessageHandler() {
                @Override
                public void handle(IMessage msg) {
                    String kind = msg.getKind() == MessageKind.ERROR ? "ERROR"
                            : msg.getKind() == MessageKind.WARNING ? "WARNING" : "INFO";
                    if (msg.getKind() == MessageKind.ERROR) errorSeen = true;
                    String text = msg.getText();
                    if (msg.getException() != null) text = text + ": " + msg.getException();
                    messages.add(new String[]{kind, text});
                }
            };

            List<SModel> targetModels = new ModelAccessHelper(project.getModelAccess()).runReadAction(() -> {
                List<SModel> models = new ArrayList<>();
                for (SModule module : project.getProjectModulesWithGenerators()) {
                    SModule owner = owner(module);
                    if (owner != null && isTarget(owner)) {
                        module.getModels().forEach(models::add);
                    }
                }
                return models;
            });

            String missingRuntime = checkLanguageRuntimes(project);
            if (missingRuntime != null) {
                error(missingRuntime);
                return "FAILED";
            }

            applyGeneratorOptions();
            MakeSession session = new MakeSession(project, handler, true);
            MakeSequence sequence = new ModelAccessHelper(project.getModelAccess()).runReadAction(() -> {
                List<IResource> resources = new ArrayList<>();
                new ModelsToResources(targetModels).resources().forEach(resources::add);
                return resources.isEmpty() ? null : new MakeSequence(resources, null, session);
            });
            if (sequence == null) return "NOTHING_TO_GENERATE";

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
            return succeeded ? "SUCCESS" : "FAILED";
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
         * packaged library: MPS would silently keep the registered one.
         */
        private String findDuplicateModule() {
            IFileSystem fs = env.getPlatform().findComponent(VFSManager.class).getFileSystem(VFSManager.JAVA_IO_FILE_FS);
            ModulesMiner miner = new ModulesMiner(env.getPlatform());
            for (File file : concat(targets, closure)) miner.collectModules(fs.getFile(file));
            MPSModuleRepository repository = env.getPlatform().findComponent(MPSModuleRepository.class);
            return new ModelAccessHelper(repository.getModelAccess()).runReadAction(() -> {
                for (ModulesMiner.ModuleHandle handle : miner.getCollectedModules()) {
                    SModuleId id = handle.getDescriptor().getId();
                    SModule existing = repository.getModule(id);
                    if (existing != null) {
                        IFile existingFile = existing instanceof AbstractModule m ? m.getDescriptorFile() : null;
                        return "Module " + handle.getDescriptor().getNamespace() + " (" + id + ") from "
                                + handle.getFile().getPath() + " is also loaded from "
                                + (existingFile != null ? existingFile.getPath() : "a packaged library or plugin")
                                + ". A module made by the build must not also be in a library or plugin.";
                    }
                }
                return null;
            });
        }

        /**
         * Without a runtime for a used language, MPS only reports that there are no facets to make. Checking first
         * names the language instead.
         */
        private String checkLanguageRuntimes(Project project) {
            MPSModuleRepository repository = env.getPlatform().findComponent(MPSModuleRepository.class);
            return new ModelAccessHelper(project.getModelAccess()).runReadAction(() -> {
                Set<String> targetLanguageNames = new HashSet<>();
                List<SModule> targetModules = new ArrayList<>();
                for (SModule module : project.getProjectModulesWithGenerators()) {
                    SModule owner = owner(module);
                    if (owner != null && isTarget(owner)) {
                        targetModules.add(module);
                        if (module instanceof jetbrains.mps.smodel.Language) {
                            targetLanguageNames.add(module.getModuleName());
                        }
                    }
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

        /** Applies the build's generator options the way MPS's Ant {@code generate} task does. */
        private void applyGeneratorOptions() {
            IModifiableGenerationSettings settings = env.getPlatform()
                    .findComponent(GenerationSettingsProvider.class).getGenerationSettings();
            boolean strict = Boolean.TRUE.equals(generatorOptions.get("strict"));
            int threads = (Integer) generatorOptions.get("parallelThreads");
            settings.setStrictMode(strict);
            if (strict) {
                settings.setParallelGenerator(threads > 1);
                if (threads > 1) settings.setNumberOfParallelThreads(threads);
            }
            settings.enableInplaceTransformations(Boolean.TRUE.equals(generatorOptions.get("inplace")));
            settings.setShowBadChildWarning(!Boolean.TRUE.equals(generatorOptions.get("hideWarnings")));
            settings.setCreateStaticReferences(Boolean.TRUE.equals(generatorOptions.get("createStaticRefs")));
            settings.setCheckModelsBeforeGeneration(false);
        }

        private JavaCompilerOptions javaCompilerOptions() {
            JavaCompilerOptionsComponent.JavaVersion version =
                    javaLevel == null ? null : JavaCompilerOptionsComponent.JavaVersion.parse(javaLevel);
            return version == null ? JavaCompilerOptionsComponent.DEFAULT_JAVA_COMPILER_OPTIONS : new JavaCompilerOptions(version);
        }

        private void error(String text) {
            errorSeen = true;
            messages.add(new String[]{"ERROR", text});
        }
    }

    /** A project made of the given module descriptor files, like MPS's package-private {@code ModuleSetForProject}. */
    private record ModuleFilesStrategy(List<File> moduleFiles) implements ProjectStrategy {
        @Override
        public Project create(Environment env) {
            IFileSystem fs = env.getPlatform().findComponent(VFSManager.class).getFileSystem(VFSManager.JAVA_IO_FILE_FS);
            ModulesMiner miner = new ModulesMiner(env.getPlatform());
            for (File file : moduleFiles) miner.collectModules(fs.getFile(file));
            Project project = env.createEmptyProject();
            return new ProjectModulesFiller(project, miner.getCollectedModules()).load();
        }

        @Override
        public boolean isApplicable() {
            return true;
        }
    }

    private static boolean sameFile(File a, File b) {
        try {
            return a.getCanonicalFile().equals(b.getCanonicalFile());
        } catch (IOException e) {
            return a.getAbsoluteFile().equals(b.getAbsoluteFile());
        }
    }

    private static <T> List<T> concat(List<T> a, List<T> b) {
        List<T> result = new ArrayList<>(a);
        result.addAll(b);
        return result;
    }
}
