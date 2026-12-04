package com.specificlanguages.mps.internal.worker;

import com.specificlanguages.mps.internal.worker.protocol.MakeRequest;
import com.specificlanguages.mps.internal.worker.protocol.MakeResult;
import com.specificlanguages.mps.internal.worker.protocol.MakeWorker;
import com.specificlanguages.mps.internal.worker.protocol.WorkerIdentity;
import de.itemis.mps.gradle.project.loader.EnvironmentKind;
import de.itemis.mps.gradle.project.loader.Macro;
import de.itemis.mps.gradle.project.loader.ProjectLoader;
import jetbrains.mps.tool.environment.Environment;
import kotlin.Unit;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * The MPS environment of a worker process. The plugin creates one instance per worker process and keeps it for the
 * life of the process.
 *
 * <p>This class is loaded by a class loader that sees MPS (loaded from the MPS home), project-loader and the protocol
 * types, but not Gradle.
 *
 * <p>MPS is initialized once, on a dedicated thread that stays inside {@code ProjectLoader.execute} (which disposes
 * the environment when its action returns) and runs makes from a queue. Only the MPS platform, plugins and the
 * packaged libraries registered at start persist between makes.
 */
public final class MpsMakeWorker implements MakeWorker {
    private final BlockingQueue<FutureTask<MakeResult>> queue = new LinkedBlockingQueue<>();
    private volatile Environment environment;
    private volatile WorkerIdentity startedWith;
    private volatile Throwable startFailure;

    @Override
    public synchronized void start(WorkerIdentity identity) throws InterruptedException {
        if (environment != null) {
            if (!identity.equals(startedWith)) {
                throw new IllegalStateException("MPS in this worker was started with " + startedWith
                        + " and cannot make modules for " + identity);
            }
            return;
        }
        if (startFailure != null) throw new IllegalStateException("MPS failed to start earlier", startFailure);

        Path mpsHome = Path.of(identity.mpsHome());
        CountDownLatch ready = new CountDownLatch(1);
        Thread thread = new Thread(() -> {
            try {
                ProjectLoader loader = ProjectLoader.Companion.build(builder -> {
                    builder.setEnvironmentKind(EnvironmentKind.MPS);
                    builder.setVerbose(false);
                    var environmentConfig = builder.getEnvironmentConfigBuilder();
                    environmentConfig.addPluginsRecursivelyFrom(mpsHome.resolve("plugins"));
                    for (String root : identity.libraryRoots()) {
                        Path rootPath = Path.of(root);
                        if (Files.isDirectory(rootPath)) {
                            environmentConfig.addPluginsRecursivelyFrom(rootPath);
                        }
                    }
                    for (String root : identity.libraryRoots()) {
                        for (Path library : PackagedLibraries.librariesOutsidePlugins(Path.of(root))) {
                            environmentConfig.getLibraries().add(library.toString());
                        }
                    }
                    identity.macros().forEach((name, value) -> environmentConfig.getMacros().add(new Macro(name, value)));
                    return Unit.INSTANCE;
                });
                loader.execute(env -> {
                    environment = env;
                    startedWith = identity;
                    ready.countDown();
                    try {
                        while (true) queue.take().run();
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
        thread.setContextClassLoader(MpsMakeWorker.class.getClassLoader());
        thread.setDaemon(true);
        thread.start();
        ready.await();
        if (environment == null) {
            throw new IllegalStateException("MPS failed to start", startFailure);
        }
    }

    /** Runs one module make on the MPS thread. */
    @Override
    public MakeResult make(MakeRequest request) throws Exception {
        FutureTask<MakeResult> task = new FutureTask<>(() -> new ModuleMake(environment, request).run());
        queue.put(task);
        try {
            return task.get();
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof Exception) throw (Exception) cause;
            throw e;
        }
    }
}
