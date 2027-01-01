package com.specificlanguages.mps.scenario;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Collectors;

/**
 * Writes {@code .properties} probe records under {@code <probeDir>/records/} for test workers and fake backends,
 * recording common JVM heap ({@code -Xmx}) arguments and environment variables ({@code MPS_TEST_ENV}, {@code PATH})
 * alongside caller-specific properties.
 */
public final class ProbeRecords {
    private ProbeRecords() {}

    /** Resolves the {@code probe.dir} path variable, failing if it was not passed. */
    public static Path probeDir(Map<String, String> pathVariables) {
        String probeDirPath = pathVariables.get("probe.dir");
        if (probeDirPath == null) {
            throw new IllegalStateException("Missing 'probe.dir' path variable in " + pathVariables);
        }
        return Path.of(probeDirPath);
    }

    /**
     * Writes {@code extra} together with {@code xmxArgs}, {@code env.MPS_TEST_ENV} (when set), and
     * {@code env.PATH_PRESENT} to {@code <probeDir>/records/<recordName>}.
     */
    public static void write(Path probeDir, String recordName, Properties extra) throws IOException {
        Properties props = new Properties();
        props.putAll(extra);
        String xmxArgs = ManagementFactory.getRuntimeMXBean().getInputArguments().stream()
                .filter(arg -> arg.startsWith("-Xmx"))
                .collect(Collectors.joining(","));
        props.setProperty("xmxArgs", xmxArgs);
        String testEnv = System.getenv("MPS_TEST_ENV");
        if (testEnv != null) {
            props.setProperty("env.MPS_TEST_ENV", testEnv);
        }
        props.setProperty("env.PATH_PRESENT", Boolean.toString(System.getenv("PATH") != null));
        Path recordsDir = Files.createDirectories(probeDir.resolve("records"));
        try (var out = Files.newOutputStream(recordsDir.resolve(recordName))) {
            props.store(out, null);
        }
    }
}
