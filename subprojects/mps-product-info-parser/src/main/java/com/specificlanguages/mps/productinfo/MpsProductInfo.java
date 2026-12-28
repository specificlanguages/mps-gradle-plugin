package com.specificlanguages.mps.productinfo;

import com.eclipsesource.json.Json;
import com.eclipsesource.json.JsonArray;
import com.eclipsesource.json.JsonObject;
import com.eclipsesource.json.JsonValue;
import com.eclipsesource.json.ParseException;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * How to launch the MPS runtime of an MPS installation: its class path and the JVM arguments that extend the boot class
 * path.
 *
 * <p>Both are read from the {@code launch} entry of the installation's {@code product-info.json} that matches the host
 * platform. The descriptor is looked up in the MPS home and, for the {@code Contents} directory of a macOS application
 * bundle, in its {@code Resources} subdirectory. An installation without a descriptor uses every jar in {@code lib} and
 * {@code lib/modules}, and no boot class path arguments.
 *
 * <p>The class path also includes {@code lib/mpsant/mps-tool.jar} if the installation has it.
 */
public final class MpsProductInfo {
    private static final String BOOT_CLASS_PATH_ARGUMENT = "-Xbootclasspath/a:";
    private static final String MPS_TOOL_JAR = "lib/mpsant/mps-tool.jar";

    private final List<Path> classPath;
    private final List<String> bootClassPathJvmArguments;

    private MpsProductInfo(List<Path> classPath, List<String> bootClassPathJvmArguments) {
        this.classPath = Collections.unmodifiableList(classPath);
        this.bootClassPathJvmArguments = Collections.unmodifiableList(bootClassPathJvmArguments);
    }

    /**
     * Reads the launch information of the MPS installation at {@code mpsHome} for the platform this JVM runs on.
     *
     * @throws MpsProductInfoException if the product descriptor is invalid or none of its launch entries can be
     *     selected for the host platform
     */
    public static MpsProductInfo read(Path mpsHome) {
        String osName = Objects.requireNonNull(System.getProperty("os.name"), "os.name system property");
        String osArch = Objects.requireNonNull(System.getProperty("os.arch"), "os.arch system property");
        return read(mpsHome, osName, osArch);
    }

    /**
     * Reads the launch information of the MPS installation at {@code mpsHome} for the platform given by the values of
     * the {@code os.name} and {@code os.arch} system properties.
     *
     * <p>The launch entry for the platform is used. If there is none, the only entry is used, as in the generic MPS
     * distribution that declares only Linux on amd64, or the first entry if all entries are the same apart from the
     * platform.
     *
     * @throws MpsProductInfoException if the product descriptor is invalid or none of its launch entries can be
     *     selected for the platform
     */
    public static MpsProductInfo read(Path mpsHome, String osName, String osArch) {
        Objects.requireNonNull(mpsHome, "mpsHome");
        Objects.requireNonNull(osName, "osName");
        Objects.requireNonNull(osArch, "osArch");

        Path descriptor = findDescriptor(mpsHome);
        List<Path> classPath;
        List<String> bootClassPathJvmArguments;
        if (descriptor == null) {
            classPath = new ArrayList<>(jarsIn(mpsHome.resolve("lib")));
            classPath.addAll(jarsIn(mpsHome.resolve("lib").resolve("modules")));
            bootClassPathJvmArguments = List.of();
        } else {
            Platform platform = hostPlatform(osName, osArch, descriptor);
            Launch launch = selectLaunch(readLaunches(descriptor), platform, descriptor);
            Path lib = mpsHome.resolve("lib");
            classPath = launch.bootClassPathJarNames().stream()
                    .map(lib::resolve)
                    .filter(Files::isRegularFile)
                    .collect(Collectors.toCollection(ArrayList::new));
            String home = mpsHome.toString();
            bootClassPathJvmArguments = launch.bootClassPathJvmArguments().stream()
                    .map(argument -> argument.replace("%IDE_HOME%", home).replace("$IDE_HOME", home))
                    .collect(Collectors.toList());
        }

        Path mpsTool = mpsHome.resolve(MPS_TOOL_JAR);
        if (Files.isRegularFile(mpsTool) && !classPath.contains(mpsTool)) {
            classPath.add(mpsTool);
        }
        return new MpsProductInfo(classPath, bootClassPathJvmArguments);
    }

    /** The jars to put on the class path of the MPS runtime, in order. */
    public List<Path> classPath() {
        return classPath;
    }

    /**
     * The {@code -Xbootclasspath/a:} arguments to pass to the JVM of the MPS runtime, with the IDE home placeholders
     * replaced by the MPS home.
     */
    public List<String> bootClassPathJvmArguments() {
        return bootClassPathJvmArguments;
    }

    private static @Nullable Path findDescriptor(Path mpsHome) {
        for (Path candidate : List.of(
                mpsHome.resolve("product-info.json"), mpsHome.resolve("Resources").resolve("product-info.json"))) {
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private static List<Launch> readLaunches(Path descriptor) {
        String text;
        try {
            text = Files.readString(descriptor, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read MPS product descriptor " + descriptor, e);
        }
        try {
            JsonValue root = Json.parse(text);
            if (!root.isObject()) {
                throw new IllegalArgumentException("the descriptor is not a JSON object");
            }
            JsonValue launchesValue = root.asObject().get("launch");
            if (launchesValue == null) {
                throw new IllegalArgumentException("missing launch array");
            }
            JsonArray launches = asArray(launchesValue, "launch");
            if (launches.isEmpty()) {
                throw new IllegalArgumentException("launch array is empty");
            }
            List<Launch> result = new ArrayList<>();
            for (int index = 0; index < launches.size(); index++) {
                result.add(readLaunch(launches.get(index), "launch[" + index + "]"));
            }
            return result;
        } catch (ParseException | IllegalArgumentException e) {
            throw new MpsProductInfoException(
                    "Invalid MPS product descriptor " + descriptor + ": " + e.getMessage(), e);
        }
    }

    private static Launch readLaunch(JsonValue value, String path) {
        if (!value.isObject()) {
            throw new IllegalArgumentException(path + " is not an object");
        }
        JsonObject launch = value.asObject();
        JsonValue os = launch.get("os");
        if (os == null) {
            throw new IllegalArgumentException(path + " is missing os");
        }
        JsonValue arch = launch.get("arch");
        JsonValue bootClassPathJarNames = launch.get("bootClassPathJarNames");
        if (bootClassPathJarNames == null) {
            throw new IllegalArgumentException(path + " is missing bootClassPathJarNames");
        }
        JsonValue additionalJvmArguments = launch.get("additionalJvmArguments");
        return new Launch(
                asString(os, path + ".os"),
                arch == null || arch.isNull() ? null : asString(arch, path + ".arch"),
                asStrings(bootClassPathJarNames, path + ".bootClassPathJarNames"),
                additionalJvmArguments == null
                        ? List.of()
                        : asStrings(additionalJvmArguments, path + ".additionalJvmArguments").stream()
                                .filter(argument -> argument.startsWith(BOOT_CLASS_PATH_ARGUMENT))
                                .collect(Collectors.toList()));
    }

    private static JsonArray asArray(JsonValue value, String path) {
        if (!value.isArray()) {
            throw new IllegalArgumentException(path + " is not an array");
        }
        return value.asArray();
    }

    private static String asString(JsonValue value, String path) {
        if (!value.isString()) {
            throw new IllegalArgumentException(path + " is not a string");
        }
        return value.asString();
    }

    private static List<String> asStrings(JsonValue value, String path) {
        JsonArray array = asArray(value, path);
        List<String> result = new ArrayList<>(array.size());
        for (int index = 0; index < array.size(); index++) {
            result.add(asString(array.get(index), path + "[" + index + "]"));
        }
        return result;
    }

    private static Launch selectLaunch(List<Launch> launches, Platform platform, Path descriptor) {
        List<Launch> exactMatches = launches.stream()
                .filter(launch -> launch.os().equals(platform.os()) && platform.arch().equals(launch.arch()))
                .collect(Collectors.toList());
        if (exactMatches.size() == 1) {
            return exactMatches.get(0);
        }
        if (launches.size() == 1) {
            return launches.get(0);
        }
        long distinctLaunches = launches.stream()
                .map(launch -> List.of(launch.bootClassPathJarNames(), launch.bootClassPathJvmArguments()))
                .distinct()
                .count();
        if (distinctLaunches == 1) {
            return launches.get(0);
        }
        throw new MpsProductInfoException("Ambiguous launch entries in MPS product descriptor " + descriptor + " for "
                + platform.os() + "/" + platform.arch());
    }

    private static Platform hostPlatform(String osName, String osArch, Path descriptor) {
        String lowerOsName = osName.toLowerCase(Locale.ROOT);
        String os;
        if (lowerOsName.startsWith("mac")) {
            os = "macOS";
        } else if (lowerOsName.startsWith("linux")) {
            os = "Linux";
        } else if (lowerOsName.startsWith("windows")) {
            os = "Windows";
        } else {
            throw new MpsProductInfoException("Cannot select a launch entry from MPS product descriptor " + descriptor
                    + ": unsupported host OS " + osName);
        }
        String arch = switch (osArch.toLowerCase(Locale.ROOT)) {
            case "amd64", "x86_64" -> "amd64";
            case "aarch64", "arm64" -> "aarch64";
            default -> throw new MpsProductInfoException("Cannot select a launch entry from MPS product descriptor "
                    + descriptor + ": unsupported host architecture " + osArch);
        };
        return new Platform(os, arch);
    }

    private static List<Path> jarsIn(Path directory) {
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        try (Stream<Path> entries = Files.list(directory)) {
            return entries
                    .filter(entry -> Files.isRegularFile(entry)
                            && Objects.requireNonNull(entry.getFileName()).toString().endsWith(".jar"))
                    .sorted()
                    .collect(Collectors.toList());
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot list " + directory, e);
        }
    }

    private record Platform(String os, String arch) {
    }

    private record Launch(
            String os, @Nullable String arch, List<String> bootClassPathJarNames, List<String> bootClassPathJvmArguments) {
    }
}
