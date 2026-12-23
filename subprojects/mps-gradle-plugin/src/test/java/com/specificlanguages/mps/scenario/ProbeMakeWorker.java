package com.specificlanguages.mps.scenario;

import com.specificlanguages.mps.internal.worker.protocol.MakeRequest;
import com.specificlanguages.mps.internal.worker.protocol.MakeResult;
import com.specificlanguages.mps.internal.worker.protocol.MakeWorker;
import com.specificlanguages.mps.internal.worker.protocol.WorkerIdentity;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * A {@link MakeWorker} for tests of parallel worker execution, concurrency caps, worker reuse, JVM heap options, and
 * isolated worker directories. Controlled through files in the directory passed via the {@code probe.dir} path variable.
 */
public final class ProbeMakeWorker implements MakeWorker {
    private final FakeMakeWorker delegate = new FakeMakeWorker();

    @Override
    public MakeResult make(WorkerIdentity identity, MakeRequest request) throws Exception {
        String probeDirPath = identity.pathVariables().get("probe.dir");
        if (probeDirPath == null) {
            throw new IllegalStateException("Missing 'probe.dir' path variable in " + identity.pathVariables());
        }
        Path probeDir = Path.of(probeDirPath);
        Path recordsDir = Files.createDirectories(probeDir.resolve("records"));
        String taskLabel = String.join("_", request.moduleIds());

        ConcurrencyProbe.enter(probeDir, taskLabel, () -> {
            String recordName = taskLabel + "_" + UUID.randomUUID() + ".properties";
            writeRecord(recordsDir.resolve(recordName), request.moduleIds());
        });
        return delegate.make(identity, request);
    }

    @Override
    public String logFile() {
        String systemPath = System.getProperty("idea.system.path");
        return systemPath != null ? Path.of(systemPath, "log", "idea.log").toString() : delegate.logFile();
    }

    private static void writeRecord(Path recordFile, List<String> moduleIds) throws IOException {
        Properties props = new Properties();
        props.setProperty("moduleIds", String.join(",", moduleIds));
        props.setProperty("pid", Long.toString(ProcessHandle.current().pid()));
        String configPath = System.getProperty("idea.config.path");
        String systemPath = System.getProperty("idea.system.path");
        props.setProperty("ideaConfigPath", configPath != null ? configPath : "");
        props.setProperty("ideaSystemPath", systemPath != null ? systemPath : "");
        String xmxArgs = ManagementFactory.getRuntimeMXBean().getInputArguments().stream()
                .filter(arg -> arg.startsWith("-Xmx"))
                .collect(Collectors.joining(","));
        props.setProperty("xmxArgs", xmxArgs);
        String testEnv = System.getenv("MPS_TEST_ENV");
        if (testEnv != null) {
            props.setProperty("env.MPS_TEST_ENV", testEnv);
        }
        props.setProperty("env.PATH_PRESENT", Boolean.toString(System.getenv("PATH") != null));
        try (var out = Files.newOutputStream(recordFile)) {
            props.store(out, null);
        }
    }
}
