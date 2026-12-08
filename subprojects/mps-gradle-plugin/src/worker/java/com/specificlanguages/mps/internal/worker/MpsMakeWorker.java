package com.specificlanguages.mps.internal.worker;

import com.specificlanguages.mps.internal.worker.protocol.MakeRequest;
import com.specificlanguages.mps.internal.worker.protocol.MakeResult;
import com.specificlanguages.mps.internal.worker.protocol.MakeWorker;
import com.specificlanguages.mps.internal.worker.protocol.WorkerIdentity;
import de.itemis.mps.gradle.logging.IdeaLogKt;
import de.itemis.mps.gradle.project.loader.EnvironmentKind;
import de.itemis.mps.gradle.project.loader.Macro;
import de.itemis.mps.gradle.project.loader.ProjectLoader;
import jetbrains.mps.tool.environment.Environment;
import kotlin.Unit;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * MPS in a worker process. The plugin creates one instance per worker process and keeps it for the life of the process.
 *
 * <p>This class is loaded by a class loader that sees MPS (loaded from the MPS home), project-loader and the protocol
 * types, but not Gradle.
 *
 * <p>project-loader disposes the MPS environment when its action returns, so MPS runs on a thread of its own that stays
 * inside that action and runs make requests from a queue.
 */
public final class MpsMakeWorker implements MakeWorker {
    private final BlockingQueue<FutureTask<MakeResult>> queue = new LinkedBlockingQueue<>();
    private @Nullable WorkerIdentity identity;
    private volatile @Nullable Environment environment;
    private volatile @Nullable Throwable startFailure;

    @Override
    public MakeResult make(WorkerIdentity identity, MakeRequest request) throws Exception {
        Environment environment = start(identity);
        FutureTask<MakeResult> task = new FutureTask<>(() -> new MakeRequestRunner(environment, request).run());
        queue.put(task);
        try {
            return task.get();
        } catch (ExecutionException e) {
            if (e.getCause() instanceof Exception cause) throw cause;
            throw e;
        }
    }

    @Override
    public String logFile() {
        return IdeaLogKt.ideaLogFile().getPath();
    }

    private synchronized Environment start(WorkerIdentity identity) throws InterruptedException {
        if (this.identity == null) {
            this.identity = identity;
            CountDownLatch ready = new CountDownLatch(1);
            Thread thread = new Thread(() -> runMps(identity, ready), "mps-make-worker");
            thread.setContextClassLoader(MpsMakeWorker.class.getClassLoader());
            thread.setDaemon(true);
            thread.start();
            ready.await();
        } else if (!this.identity.equals(identity)) {
            throw new IllegalStateException(
                    "MPS in this worker was started with " + this.identity + " and cannot make modules for " + identity);
        }
        Environment environment = this.environment;
        if (environment == null) throw new IllegalStateException("MPS failed to start", startFailure);
        return environment;
    }

    private void runMps(WorkerIdentity identity, CountDownLatch ready) {
        try {
            ProjectLoader loader = ProjectLoader.Companion.build(builder -> {
                builder.setEnvironmentKind(EnvironmentKind.MPS);
                // Writes MPS's log to idea.log instead of to the console.
                builder.setVerbose(false);
                var environmentConfig = builder.getEnvironmentConfigBuilder();
                environmentConfig.addPluginsRecursivelyFrom(Path.of(identity.mpsHome(), "plugins"));
                for (String root : identity.artifactRoots()) environmentConfig.addPluginsRecursivelyFrom(Path.of(root));
                identity.pathVariables().forEach((name, value) ->
                        environmentConfig.getMacros().add(new Macro(name, value)));
                return Unit.INSTANCE;
            });
            loader.execute(env -> {
                environment = env;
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
    }
}
