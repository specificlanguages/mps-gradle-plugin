package com.specificlanguages.mps.scenario;

import com.specificlanguages.mps.internal.worker.protocol.ExtractModuleDepsRequest;
import com.specificlanguages.mps.internal.worker.protocol.ExtractModuleDepsResult;
import com.specificlanguages.mps.internal.worker.protocol.ModuleDepsWorker;
import com.specificlanguages.mps.internal.worker.protocol.WorkerIdentity;

import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

/**
 * A {@link ModuleDepsWorker} for tests of {@code updateModuleDeps} and {@code checkModuleDeps} wiring (artifact roots,
 * MPS project directories, JVM heap options, environment variables, and check-only mode) without launching MPS.
 * Controlled via the {@code probe.dir} path variable.
 */
public final class ProbeModuleDepsWorker implements ModuleDepsWorker {
    @Override
    public ExtractModuleDepsResult extract(WorkerIdentity identity, ExtractModuleDepsRequest request) throws Exception {
        Path probeDir = ProbeRecords.probeDir(identity.pathVariables());
        Properties props = new Properties();
        props.setProperty("checkOnly", Boolean.toString(request.checkOnly()));
        props.setProperty("mpsProjectDirectories", String.join(",", request.mpsProjectDirectories()));
        props.setProperty("artifactRoots", String.join(",", identity.artifactRoots()));
        String mode = request.checkOnly() ? "check" : "update";
        ProbeRecords.write(probeDir, mode + "_" + UUID.randomUUID() + ".properties", props);
        return new ExtractModuleDepsResult(List.of(), List.of());
    }

    @Override
    public String logFile() {
        return "(the probe module deps worker writes no log)";
    }
}
