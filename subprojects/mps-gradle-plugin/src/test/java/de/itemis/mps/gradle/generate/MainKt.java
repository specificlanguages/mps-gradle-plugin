package de.itemis.mps.gradle.generate;

import com.specificlanguages.mps.scenario.ProbeRecords;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Fake {@code execute-generators} main class for tests verifying that {@code makeBuildSolutionsUsingBackend} launches the
 * backend with configured environment variables and JVM heap options without starting MPS. Writes a record file under
 * {@code records/} in the directory passed via {@code --macro=probe.dir::<path>}.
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
        ProbeRecords.write(probeDir, "execute-generators.properties", new Properties());
    }
}
