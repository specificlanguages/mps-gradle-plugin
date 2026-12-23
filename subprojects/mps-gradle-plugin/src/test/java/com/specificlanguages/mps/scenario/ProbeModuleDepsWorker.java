package com.specificlanguages.mps.scenario;

import com.specificlanguages.mps.internal.worker.protocol.ExtractModuleDepsRequest;
import com.specificlanguages.mps.internal.worker.protocol.ExtractModuleDepsResult;
import com.specificlanguages.mps.internal.worker.protocol.ModuleDepsWorker;
import com.specificlanguages.mps.internal.worker.protocol.WorkerIdentity;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

/**
 * A {@link ModuleDepsWorker} for tests of {@code ExtractModuleDeps} wiring (artifact roots, environment variables, and
 * check-only mode) without launching MPS. Controlled via the {@code probe.dir} path variable.
 */
public final class ProbeModuleDepsWorker implements ModuleDepsWorker {
    @Override
    public ExtractModuleDepsResult extract(WorkerIdentity identity, ExtractModuleDepsRequest request) throws Exception {
        String probeDirPath = identity.pathVariables().get("probe.dir");
        if (probeDirPath == null) {
            throw new IllegalStateException("Missing 'probe.dir' path variable in " + identity.pathVariables());
        }
        Path recordsDir = Files.createDirectories(Path.of(probeDirPath).resolve("records"));
        Properties props = new Properties();
        props.setProperty("checkOnly", Boolean.toString(request.checkOnly()));
        props.setProperty("artifactRoots", String.join(",", identity.artifactRoots()));
        String testEnv = System.getenv("MPS_TEST_ENV");
        if (testEnv != null) {
            props.setProperty("env.MPS_TEST_ENV", testEnv);
        }
        props.setProperty("env.PATH_PRESENT", Boolean.toString(System.getenv("PATH") != null));
        String mode = request.checkOnly() ? "check" : "update";
        Path recordFile = recordsDir.resolve(mode + "_" + UUID.randomUUID() + ".properties");
        try (var out = Files.newOutputStream(recordFile)) {
            props.store(out, null);
        }
        return new ExtractModuleDepsResult(List.of(), List.of());
    }

    @Override
    public String logFile() {
        return "(the probe module deps worker writes no log)";
    }
}
