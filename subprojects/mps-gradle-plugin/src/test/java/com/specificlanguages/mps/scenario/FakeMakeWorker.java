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
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * A make worker that stands in for MPS in tests of make tasks. For each module to make it writes {@code source_gen}
 * and {@code classes_gen} next to the module descriptor (or under {@code generator/} for nested generators), and
 * {@code test_gen} if the module has the tests facet, with a digest of the module's model files. It fails if a module
 * that the request loads but doesn't make has no {@code classes_gen} (unless {@code compile="ext"}), if no loaded
 * module has an ID of {@code moduleIds}, or if an ID in {@code externalModuleIds} is not among the loaded descriptors
 * or packaged modules in {@code artifactRoots}.
 *
 * <p>The plugin loads it as the {@link MakeWorker} service of the {@code mpsMakeWorker} configuration. It runs in a
 * class loader without Kotlin, so it is written in Java.
 */
public final class FakeMakeWorker implements MakeWorker {
    /** Language ID recognized by the fake worker to simulate an unrecorded {@code doc_gen} extra output directory. */
    public static final String DOC_LANGUAGE_ID = "2374bc90-7e37-41f1-a9c4-c2e35194c36a";

    /**
     * Language ID recognized by the fake worker to simulate a module whose models generate zero files into standard
     * output directories ({@code source_gen}, {@code classes_gen}, {@code test_gen}).
     */
    public static final String EMPTY_OUTPUT_LANGUAGE_ID = "7ab1a6fa-0a11-4b95-9e48-75f363d6cb00";

    private static final Pattern MODULE_ID = Pattern.compile("uuid=\"([^\"]+)\"");

    private record MakeTarget(Path descriptor, boolean generator) {}

    @Override
    public MakeResult make(WorkerIdentity identity, MakeRequest request) throws Exception {
        List<String> errors = new ArrayList<>();
        Set<String> missing = new LinkedHashSet<>(request.moduleIds());
        Set<String> packagedIds = new LinkedHashSet<>();
        collectPackagedModuleIds(identity.artifactRoots(), packagedIds);
        Set<String> loadedIds = new LinkedHashSet<>(packagedIds);
        List<MakeTarget> targets = new ArrayList<>();
        Set<String> docTriggerIds = new LinkedHashSet<>();
        docTriggerIds.add(DOC_LANGUAGE_ID);
        for (String file : request.descriptors()) {
            Path descriptor = Path.of(file);
            String content = Files.readString(descriptor);
            List<String> ids = extractModuleIds(content);
            for (String id : ids) {
                if (packagedIds.contains(id)) {
                    errors.add("Module " + id + " from " + file + " is also loaded from a packaged library or plugin.");
                }
            }
            loadedIds.addAll(ids);
            String topId = ids.isEmpty() ? null : ids.get(0);
            if (topId != null && file.endsWith(".devkit") && content.contains(DOC_LANGUAGE_ID)) {
                docTriggerIds.add(topId);
            }
            boolean topMade = topId != null && missing.remove(topId);
            if (topMade) {
                targets.add(new MakeTarget(descriptor, false));
            } else if (!content.contains("compile=\"ext\"")
                    && content.contains("${module}/classes_gen")
                    && !isBuildSolution(descriptor)
                    && !Files.isDirectory(descriptor.resolveSibling("classes_gen"))) {
                errors.add("Module " + descriptor.getFileName() + " is loaded but was not made.");
            }
            for (int i = 1; i < ids.size(); i++) {
                if (missing.remove(ids.get(i))) {
                    targets.add(new MakeTarget(descriptor, true));
                }
            }
        }
        for (String id : missing) errors.add("No module with the ID " + id + " is loaded.");
        for (String externalId : request.externalModuleIds()) {
            if (!loadedIds.contains(externalId)) {
                errors.add("Required external module " + externalId + " is not loaded.");
            }
        }
        if (!errors.isEmpty()) return new MakeResult(errors);

        for (MakeTarget target : targets) {
            Path moduleDirectory = Objects.requireNonNull(target.descriptor().getParent());
            Path outputBase = target.generator() ? moduleDirectory.resolve("generator") : moduleDirectory;
            Path modelRoot = outputBase.resolve(target.generator() ? "templates" : "models");
            String digest = digestOfModels(outputBase);
            if (!modelsContainAny(modelRoot, Set.of(EMPTY_OUTPUT_LANGUAGE_ID))) {
                write(outputBase.resolve("source_gen/Generated.java"), "// models " + digest + "\n");
                write(outputBase.resolve("classes_gen/Generated.class"), digest);
                if (!target.generator() && Files.readString(target.descriptor()).contains("<facet type=\"tests\"")) {
                    write(moduleDirectory.resolve("test_gen/GeneratedTest.java"), "// models " + digest + "\n");
                }
            }
            if (modelsContainAny(modelRoot, docTriggerIds)) {
                write(outputBase.resolve("doc_gen/Doc.html"), "<html>" + digest + "</html>\n");
            }
        }
        return new MakeResult(List.of());
    }

    private static boolean modelsContainAny(Path modelRoot, Set<String> texts) throws IOException {
        if (!Files.isDirectory(modelRoot)) return false;
        try (Stream<Path> files = Files.walk(modelRoot)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".mps")).toList()) {
                String content = Files.readString(file);
                for (String text : texts) {
                    if (content.contains(text)) return true;
                }
            }
        }
        return false;
    }

    private static boolean isBuildSolution(Path descriptor) throws IOException {
        return modelsContainAny(descriptor.resolveSibling("models"), Set.of("jetbrains.mps.build"));
    }

    private static List<String> extractModuleIds(String content) {
        List<String> ids = new ArrayList<>();
        Matcher matcher = MODULE_ID.matcher(content);
        while (matcher.find()) ids.add(Objects.requireNonNull(matcher.group(1)));
        return ids;
    }

    private static void collectPackagedModuleIds(List<String> artifactRoots, Set<String> loadedIds) throws IOException {
        for (String rootPath : artifactRoots) {
            Path root = Path.of(rootPath);
            if (!Files.isDirectory(root)) continue;
            try (Stream<Path> files = Files.walk(root)) {
                for (Path path : files.filter(Files::isRegularFile).toList()) {
                    String name = Objects.requireNonNull(path.getFileName()).toString();
                    if (isDescriptorName(name)) {
                        loadedIds.addAll(extractModuleIds(Files.readString(path)));
                    } else if (name.endsWith(".jar")) {
                        collectPackagedModuleIdsFromJar(path, loadedIds);
                    }
                }
            }
        }
    }

    private static void collectPackagedModuleIdsFromJar(Path jarPath, Set<String> loadedIds) throws IOException {
        try (ZipFile zip = new ZipFile(jarPath.toFile())) {
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (!entry.isDirectory() && isDescriptorName(entry.getName())) {
                    String content = new String(
                            Objects.requireNonNull(zip.getInputStream(entry)).readAllBytes(), StandardCharsets.UTF_8);
                    loadedIds.addAll(extractModuleIds(content));
                }
            }
        }
    }

    private static boolean isDescriptorName(String name) {
        return name.endsWith(".msd")
                || name.endsWith(".mpl")
                || name.endsWith(".devkit")
                || name.equals("module.xml")
                || name.endsWith("/module.xml");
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
            Files.createDirectories(Objects.requireNonNull(file.getParent()));
            Files.writeString(file, content);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
