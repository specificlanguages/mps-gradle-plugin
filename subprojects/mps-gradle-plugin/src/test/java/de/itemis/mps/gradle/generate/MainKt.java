package de.itemis.mps.gradle.generate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Fake {@code execute-generators} main class for tests verifying that {@code MakeBuildSolutions} launches the backend
 * with configured environment variables without starting MPS. Writes a record file under {@code records/} in the
 * directory passed via {@code --macro=probe.dir::<path>}.
 */
public final class MainKt {
    private MainKt() {}

    public static void main(String[] args) throws IOException {
        Path probeDir = null;
        for (String arg : args) {
            if (arg.startsWith("--macro=probe.dir::")) {
                probeDir = Path.of(arg.substring("--macro=probe.dir::".length()));
            }
        }
        if (probeDir == null) {
            throw new IllegalStateException("Missing --macro=probe.dir::<path> argument");
        }
        Path recordsDir = Files.createDirectories(probeDir.resolve("records"));
        Properties props = new Properties();
        String testEnv = System.getenv("MPS_TEST_ENV");
        if (testEnv != null) {
            props.setProperty("env.MPS_TEST_ENV", testEnv);
        }
        props.setProperty("env.PATH_PRESENT", Boolean.toString(System.getenv("PATH") != null));
        try (var out = Files.newOutputStream(recordsDir.resolve("execute-generators.properties"))) {
            props.store(out, null);
        }
    }
}
