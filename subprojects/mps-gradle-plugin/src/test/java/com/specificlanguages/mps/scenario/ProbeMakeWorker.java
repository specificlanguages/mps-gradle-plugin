package com.specificlanguages.mps.scenario;

import com.specificlanguages.mps.internal.worker.protocol.MakeRequest;
import com.specificlanguages.mps.internal.worker.protocol.MakeResult;
import com.specificlanguages.mps.internal.worker.protocol.MakeWorker;
import com.specificlanguages.mps.internal.worker.protocol.WorkerIdentity;

import java.nio.file.Path;
import java.util.Properties;
import java.util.UUID;

/**
 * A {@link MakeWorker} for tests of parallel worker execution, concurrency caps, worker reuse, JVM heap options, and
 * isolated worker directories. Controlled through files in the directory passed via the {@code probe.dir} path variable.
 */
public final class ProbeMakeWorker implements MakeWorker {
    private final FakeMakeWorker delegate = new FakeMakeWorker();

    @Override
    public MakeResult make(WorkerIdentity identity, MakeRequest request) throws Exception {
        Path probeDir = ProbeRecords.probeDir(identity.pathVariables());
        String taskLabel = String.join("_", request.moduleIds());

        ConcurrencyProbe.enter(probeDir, taskLabel, () -> {
            Properties props = new Properties();
            props.setProperty("moduleIds", String.join(",", request.moduleIds()));
            props.setProperty("pid", Long.toString(ProcessHandle.current().pid()));
            String configPath = System.getProperty("idea.config.path");
            String systemPath = System.getProperty("idea.system.path");
            props.setProperty("ideaConfigPath", configPath != null ? configPath : "");
            props.setProperty("ideaSystemPath", systemPath != null ? systemPath : "");
            String recordName = taskLabel + "_" + UUID.randomUUID() + ".properties";
            ProbeRecords.write(probeDir, recordName, props);
        });
        return delegate.make(identity, request);
    }

    @Override
    public String logFile() {
        String systemPath = System.getProperty("idea.system.path");
        return systemPath != null ? Path.of(systemPath, "log", "idea.log").toString() : delegate.logFile();
    }
}
