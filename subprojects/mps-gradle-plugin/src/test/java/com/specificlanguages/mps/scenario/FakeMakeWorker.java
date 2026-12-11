package com.specificlanguages.mps.scenario;

import com.specificlanguages.mps.internal.worker.protocol.MakeRequest;
import com.specificlanguages.mps.internal.worker.protocol.MakeResult;
import com.specificlanguages.mps.internal.worker.protocol.MakeWorker;
import com.specificlanguages.mps.internal.worker.protocol.WorkerIdentity;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * A make worker that stands in for MPS in tests of make tasks. For each module to make it writes {@code source_gen}
 * and {@code classes_gen} next to the module descriptor, and {@code test_gen} if the module has the tests facet, with a
 * digest of the module's model files. It fails if a module that the request loads but doesn't make has no
 * {@code classes_gen}, which MPS would need to load it. It finds the modules to make by the {@code uuid} attributes of
 * their descriptors, so it doesn't make generators, and fails if no loaded module has an ID of the request.
 *
 * <p>The plugin loads it as the {@link MakeWorker} service of the {@code mpsMakeWorker} configuration. It runs in a
 * class loader without Kotlin, so it is written in Java.
 */
public final class FakeMakeWorker implements MakeWorker {
    /** The module ID in a descriptor: the first {@code uuid} attribute, which is that of the module element. */
    private static final Pattern MODULE_ID = Pattern.compile("uuid=\"([^\"]+)\"");

    @Override
    public MakeResult make(WorkerIdentity identity, MakeRequest request) throws Exception {
        List<String> errors = new ArrayList<>();
        Set<String> missing = new LinkedHashSet<>(request.moduleIds());
        List<Path> modulesToMake = new ArrayList<>();
        for (String file : request.descriptors()) {
            Path descriptor = Path.of(file);
            String content = Files.readString(descriptor);
            Matcher id = MODULE_ID.matcher(content);
            if (id.find() && missing.remove(id.group(1))) {
                modulesToMake.add(descriptor);
            } else if (content.contains("classes_gen") && !Files.isDirectory(descriptor.resolveSibling("classes_gen"))) {
                errors.add("Module " + descriptor.getFileName() + " is loaded but was not made.");
            }
        }
        for (String id : missing) errors.add("No module with the ID " + id + " is loaded.");
        if (!errors.isEmpty()) return new MakeResult(errors);

        for (Path module : modulesToMake) {
            Path moduleDirectory = module.getParent();
            String digest = digestOfModels(moduleDirectory);
            write(moduleDirectory.resolve("source_gen/Generated.java"), "// models " + digest + "\n");
            write(moduleDirectory.resolve("classes_gen/Generated.class"), digest);
            if (Files.readString(module).contains("<facet type=\"tests\"")) {
                write(moduleDirectory.resolve("test_gen/GeneratedTest.java"), "// models " + digest + "\n");
            }
        }
        return new MakeResult(List.of());
    }

    @Override
    public String logFile() {
        return "(the fake make worker writes no log)";
    }

    private static String digestOfModels(Path moduleDirectory) throws IOException, NoSuchAlgorithmException {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (Stream<Path> files = Files.walk(moduleDirectory)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".mps")).sorted().toList()) {
                digest.update(moduleDirectory.relativize(file).toString().getBytes(StandardCharsets.UTF_8));
                digest.update(Files.readAllBytes(file));
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static void write(Path file, String content) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, content);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
