package com.specificlanguages.mps.productinfo;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.jar.JarOutputStream;
import java.util.stream.Collectors;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MpsProductInfoTest {
    @TempDir
    Path tempDir;

    @Test
    void productDescriptorDefinesClassPathMembershipAndOrder() throws IOException {
        Path mpsHome = Files.createDirectories(tempDir.resolve("mps"));
        Path zJar = emptyJar(mpsHome.resolve("lib/z.jar"));
        Path aJar = emptyJar(mpsHome.resolve("lib/a.jar"));
        emptyJar(mpsHome.resolve("lib/undeclared.jar"));
        emptyJar(mpsHome.resolve("lib/modules/module.jar"));
        Path mpsTool = emptyJar(mpsHome.resolve("lib/mpsant/mps-tool.jar"));
        productInfo(
                mpsHome.resolve("product-info.json"),
                launch("Linux", "amd64", "z.jar", "missing.jar", "a.jar", "mpsant/mps-tool.jar"));

        List<Path> classPath = MpsProductInfo.read(mpsHome, "Linux", "x86_64").classPath();

        assertEquals(List.of(zJar, aJar, mpsTool), classPath);
    }

    @Test
    void mpsToolIsAppendedWhenNotDeclared() throws IOException {
        Path mpsHome = Files.createDirectories(tempDir.resolve("mps"));
        Path bootJar = emptyJar(mpsHome.resolve("lib/boot.jar"));
        Path mpsTool = emptyJar(mpsHome.resolve("lib/mpsant/mps-tool.jar"));
        productInfo(mpsHome.resolve("product-info.json"), launch("Linux", "amd64", "boot.jar"));

        assertEquals(List.of(bootJar, mpsTool), MpsProductInfo.read(mpsHome, "Linux", "amd64").classPath());
    }

    @Test
    void bootClassPathUsesDeclaredJvmArgumentAndResolvesIdeHome() throws IOException {
        Path mpsHome = Files.createDirectories(tempDir.resolve("MPS app/Contents"));
        write(
                mpsHome.resolve("Resources/product-info.json"),
                "{\"launch\":[{\"os\":\"macOS\",\"arch\":\"aarch64\",\"bootClassPathJarNames\":[],"
                        + "\"additionalJvmArguments\":[\"-Xbootclasspath/a:$IDE_HOME/lib/nio-fs.jar\","
                        + "\"-Dunrelated=true\"]}]}");

        MpsProductInfo info = MpsProductInfo.read(mpsHome, "Mac OS X", "arm64");

        assertEquals(List.of("-Xbootclasspath/a:" + mpsHome + "/lib/nio-fs.jar"), info.bootClassPathJvmArguments());
        assertEquals(List.of(), info.classPath());
    }

    @Test
    void bootClassPathResolvesWindowsIdeHomePlaceholderInAPathWithSpaces() throws IOException {
        Path mpsHome = Files.createDirectories(tempDir.resolve("Program Files/JetBrains/MPS 2026.2"));
        write(
                mpsHome.resolve("product-info.json"),
                "{\"launch\":[{\"os\":\"Windows\",\"arch\":\"amd64\",\"bootClassPathJarNames\":[],"
                        + "\"additionalJvmArguments\":[\"-Xbootclasspath/a:%IDE_HOME%/lib/nio-fs.jar\"]}]}");

        assertEquals(
                List.of("-Xbootclasspath/a:" + mpsHome + "/lib/nio-fs.jar"),
                MpsProductInfo.read(mpsHome, "Windows 11", "amd64").bootClassPathJvmArguments());
    }

    @Test
    void exactHostLaunchEntryIsPreferred() throws IOException {
        Path mpsHome = Files.createDirectories(tempDir.resolve("mps"));
        Path linuxJar = emptyJar(mpsHome.resolve("lib/linux.jar"));
        emptyJar(mpsHome.resolve("lib/mac.jar"));
        productInfo(
                mpsHome.resolve("product-info.json"),
                launch("macOS", "aarch64", "mac.jar"),
                launch("Linux", "amd64", "linux.jar"));

        assertEquals(List.of(linuxJar), MpsProductInfo.read(mpsHome, "Linux", "amd64").classPath());
    }

    @Test
    void soleNonMatchingLaunchEntryIsAcceptedForGenericDistributions() throws IOException {
        Path mpsHome = Files.createDirectories(tempDir.resolve("mps"));
        Path bootJar = emptyJar(mpsHome.resolve("lib/boot.jar"));
        productInfo(mpsHome.resolve("product-info.json"), launch("Linux", "amd64", "boot.jar"));

        assertEquals(List.of(bootJar), MpsProductInfo.read(mpsHome, "Mac OS X", "aarch64").classPath());
    }

    @Test
    void identicalLaunchEntriesAreAcceptedWhenNoneMatches() throws IOException {
        Path mpsHome = Files.createDirectories(tempDir.resolve("mps"));
        Path bootJar = emptyJar(mpsHome.resolve("lib/boot.jar"));
        productInfo(
                mpsHome.resolve("product-info.json"),
                launch("Linux", "amd64", "boot.jar"),
                launch("Windows", "amd64", "boot.jar"));

        assertEquals(List.of(bootJar), MpsProductInfo.read(mpsHome, "Mac OS X", "arm64").classPath());
    }

    @Test
    void ambiguousNonMatchingLaunchEntriesFailWithDescriptorPath() throws IOException {
        Path mpsHome = Files.createDirectories(tempDir.resolve("mps"));
        Path descriptor = mpsHome.resolve("product-info.json");
        productInfo(descriptor, launch("Linux", "amd64", "linux.jar"), launch("Windows", "amd64", "windows.jar"));

        MpsProductInfoException exception = assertThrows(
                MpsProductInfoException.class, () -> MpsProductInfo.read(mpsHome, "Mac OS X", "aarch64"));

        assertThat(exception.getMessage(), containsString("Ambiguous launch entries"));
        assertThat(exception.getMessage(), containsString(descriptor.toString()));
    }

    @Test
    void unsupportedHostFails() throws IOException {
        Path mpsHome = Files.createDirectories(tempDir.resolve("mps"));
        productInfo(mpsHome.resolve("product-info.json"), launch("Linux", "amd64"));

        assertThrows(MpsProductInfoException.class, () -> MpsProductInfo.read(mpsHome, "FreeBSD", "amd64"));
        assertThrows(MpsProductInfoException.class, () -> MpsProductInfo.read(mpsHome, "Linux", "riscv64"));
    }

    @Test
    void missingProductDescriptorUsesJarsInLibAndLibModules() throws IOException {
        Path mpsHome = Files.createDirectories(tempDir.resolve("mps"));
        Path aJar = emptyJar(mpsHome.resolve("lib/a.jar"));
        Path zJar = emptyJar(mpsHome.resolve("lib/z.jar"));
        Files.writeString(mpsHome.resolve("lib/readme.txt"), "not a jar");
        Path moduleJar = emptyJar(mpsHome.resolve("lib/modules/module.jar"));
        Path mpsTool = emptyJar(mpsHome.resolve("lib/mpsant/mps-tool.jar"));

        MpsProductInfo info = MpsProductInfo.read(mpsHome, "Linux", "amd64");

        assertEquals(List.of(aJar, zJar, moduleJar, mpsTool), info.classPath());
        assertEquals(List.of(), info.bootClassPathJvmArguments());
    }

    @Test
    void malformedProductDescriptorFailsWithDescriptorPath() throws IOException {
        Path mpsHome = Files.createDirectories(tempDir.resolve("mps"));
        Path descriptor = mpsHome.resolve("product-info.json");
        write(descriptor, "{\"launch\":[{\"os\":1,\"arch\":\"amd64\",\"bootClassPathJarNames\":[]}]}");
        emptyJar(mpsHome.resolve("lib/fallback.jar"));

        MpsProductInfoException exception =
                assertThrows(MpsProductInfoException.class, () -> MpsProductInfo.read(mpsHome, "Linux", "amd64"));

        assertThat(exception.getMessage(), containsString("Invalid MPS product descriptor"));
        assertThat(exception.getMessage(), containsString(descriptor.toString()));
        assertThat(exception.getMessage(), containsString("launch[0].os is not a string"));
    }

    @Test
    void productDescriptorThatIsNotJsonFails() throws IOException {
        Path mpsHome = Files.createDirectories(tempDir.resolve("mps"));
        write(mpsHome.resolve("product-info.json"), "{\"launch\": [");

        assertThrows(MpsProductInfoException.class, () -> MpsProductInfo.read(mpsHome, "Linux", "amd64"));
    }

    @Test
    void missingOrEmptyLaunchArrayFails() throws IOException {
        Path mpsHome = Files.createDirectories(tempDir.resolve("mps"));
        Path descriptor = mpsHome.resolve("product-info.json");

        write(descriptor, "{\"name\":\"MPS\"}");
        assertThrows(MpsProductInfoException.class, () -> MpsProductInfo.read(mpsHome, "Linux", "amd64"));

        write(descriptor, "{\"launch\":[]}");
        assertThrows(MpsProductInfoException.class, () -> MpsProductInfo.read(mpsHome, "Linux", "amd64"));
    }

    private static Path emptyJar(Path path) throws IOException {
        Files.createDirectories(Objects.requireNonNull(path.getParent(), "path should have a parent"));
        new JarOutputStream(Files.newOutputStream(path)).close();
        return path;
    }

    private static void productInfo(Path path, String... launches) throws IOException {
        write(path, "{\"launch\":[" + String.join(",", launches) + "]}");
    }

    private static void write(Path path, String content) throws IOException {
        Files.createDirectories(Objects.requireNonNull(path.getParent(), "path should have a parent"));
        Files.writeString(path, content);
    }

    private static String launch(String os, String arch, String... jars) {
        String jarList = Arrays.stream(jars).map(jar -> "\"" + jar + "\"").collect(Collectors.joining(","));
        return "{\"os\":\"" + os + "\",\"arch\":\"" + arch + "\",\"bootClassPathJarNames\":[" + jarList + "]}";
    }
}
