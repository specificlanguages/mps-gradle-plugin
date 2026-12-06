package com.specificlanguages.mps.internal.worker;

import com.specificlanguages.mps.internal.worker.protocol.MakeRequest;
import com.specificlanguages.mps.internal.worker.protocol.MakeResult;
import jetbrains.mps.compiler.JavaCompilerOptionsComponent;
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
import jetbrains.mps.smodel.ModelAccessHelper;
import jetbrains.mps.smodel.resources.ModelsToResources;
import jetbrains.mps.tool.environment.Environment;
import jetbrains.mps.tool.environment.ProjectModulesFiller;
import jetbrains.mps.tool.environment.ProjectStrategy;
import jetbrains.mps.vfs.IFileSystem;
import jetbrains.mps.vfs.VFSManager;
import org.jetbrains.mps.openapi.model.SModel;
import org.jetbrains.mps.openapi.module.SModule;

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
 * One make: creates a temporary MPS project with the modules to make and their dependencies, makes the models of the
 * modules to make, and closes the project again, which removes its modules from the repository. Runs on the MPS thread.
 */
final class ModuleMake {
    private static final Logger LOG = Logger.getLogger(ModuleMake.class.getName());

    private final Environment env;
    private final MakeRequest request;
    private final List<String> errors = new ArrayList<>();

    ModuleMake(Environment env, MakeRequest request) {
        this.env = env;
        this.request = request;
    }

    MakeResult run() {
        List<String> descriptorFiles = new ArrayList<>(request.modules());
        descriptorFiles.addAll(request.dependencies());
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
        MakeSession session = new MakeSession(project, this::handle, true);
        MakeSequence sequence = new ModelAccessHelper(project.getModelAccess()).runReadAction(() -> {
            List<SModel> models = new ArrayList<>();
            Set<File> modulesToMake = new HashSet<>();
            for (String file : request.modules()) modulesToMake.add(canonicalFile(file));
            for (SModule module : project.getProjectModulesWithGenerators()) {
                if (module instanceof AbstractModule abstractModule && abstractModule.getDescriptorFile() != null
                        && modulesToMake.contains(canonicalFile(abstractModule.getDescriptorFile().getPath()))) {
                    module.getModels().forEach(models::add);
                }
            }
            List<IResource> resources = new ArrayList<>();
            new ModelsToResources(models).resources().forEach(resources::add);
            return resources.isEmpty() ? null : new MakeSequence(resources, null, session);
        });
        if (sequence == null) return;

        JavaCompileFacetInitializer javaCompile = new JavaCompileFacetInitializer()
                .skipCompilation(false)
                .setJavaCompileOptions(JavaCompilerOptionsComponent.DEFAULT_JAVA_COMPILER_OPTIONS);
        CoreMakeTask task = new CoreMakeTask(sequence, new IScriptController.Stub2(session, javaCompile), this::handle);
        env.flushAllEvents();
        task.run(new EmptyProgressMonitor());
        env.flushAllEvents();
        IResult result = task.getResult();
        if ((result == null || !result.isSucessful()) && errors.isEmpty()) {
            errors.add("The make was not successful, but MPS reported no error.");
        }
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

    /** A project made of the modules with the given descriptor files. */
    private record ModuleFilesStrategy(List<String> descriptorFiles) implements ProjectStrategy {
        @Override
        public Project create(Environment env) {
            IFileSystem fs = env.getPlatform().findComponent(VFSManager.class).getFileSystem(VFSManager.JAVA_IO_FILE_FS);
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
