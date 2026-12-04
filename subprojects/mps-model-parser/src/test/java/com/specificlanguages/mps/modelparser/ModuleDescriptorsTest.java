package com.specificlanguages.mps.modelparser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModuleDescriptorsTest {
    private static final Path PROJECT = Path.of("/project").toAbsolutePath();

    private static final String MODULES_XML = """
            <?xml version="1.0" encoding="UTF-8"?>
            <project version="4">
              <component name="MPSProject">
                <projectModules>
                  <modulePath path="$PROJECT_DIR$/languages/l/l.mpl" folder="" />
                  <modulePath path="solutions/s/../s/s.msd" folder="" />
                  <modulePath path="$OTHER$/x.msd" folder="" />
                </projectModules>
              </component>
            </project>
            """;

    @Test
    void readsALanguageWithItsGenerator() {
        Path file = PROJECT.resolve("languages/l/l.mpl");
        String content = """
                <?xml version="1.0" encoding="UTF-8"?>
                <language namespace="sample.lang" uuid="11111111-1111-1111-1111-111111111111" languageVersion="0">
                  <models>
                    <modelRoot contentPath="${module}" type="default">
                      <sourceRoot location="models" />
                      <sourceRoot location="more" />
                    </modelRoot>
                  </models>
                  <facets>
                    <facet type="java" compile="mps" classes="mps" ext="yes">
                      <classes generated="true" path="${module}/classes_gen" />
                    </facet>
                  </facets>
                  <generators>
                    <generator alias="main" namespace="sample.lang.generator"
                               uuid="22222222-2222-2222-2222-222222222222">
                      <models>
                        <modelRoot contentPath="${module}/generator" type="default" />
                      </models>
                      <facets>
                        <facet type="java" compile="off" />
                      </facets>
                      <external-templates>
                        <generator generatorUID="33333333-3333-3333-3333-333333333333(other.generator)" />
                      </external-templates>
                      <dependencies>
                        <dependency reexport="false">44444444-4444-4444-4444-444444444444(dep)</dependency>
                      </dependencies>
                    </generator>
                  </generators>
                  <dependencies>
                    <dependency reexport="false"> 55555555-5555-5555-5555-555555555555(JDK) </dependency>
                  </dependencies>
                  <languageVersions>
                    <language slang="l:f3061a53-9226-4cc5-a443-f952ceaf5816:jetbrains.mps.baseLanguage" version="12" />
                    <language slang="not a language reference" version="0" />
                  </languageVersions>
                  <runtime>
                    <dependency reexport="false">66666666-6666-6666-6666-666666666666(runtime)</dependency>
                  </runtime>
                  <extendedLanguages>
                    <extendedLanguage>77777777-7777-7777-7777-777777777777(base)</extendedLanguage>
                  </extendedLanguages>
                </language>
                """;

        ModuleDescriptor language = parse(file, content);

        assertEquals(ModuleKind.LANGUAGE, language.kind());
        assertEquals("sample.lang", language.name());
        assertEquals("11111111-1111-1111-1111-111111111111", language.uuid());
        assertEquals(file.getParent(), language.moduleDirectory());
        assertEquals(List.of("55555555-5555-5555-5555-555555555555"), language.dependencies());
        assertEquals(List.of("f3061a53-9226-4cc5-a443-f952ceaf5816"), language.usedLanguages());
        assertEquals(List.of("66666666-6666-6666-6666-666666666666"), language.runtimes());
        assertEquals(List.of("77777777-7777-7777-7777-777777777777"), language.extendedLanguages());
        assertEquals(JavaCompile.MPS, language.javaCompile());
        assertEquals(Optional.of(file.getParent().resolve("classes_gen")), language.classesDirectory());
        assertEquals(
                List.of(file.getParent().resolve("models"), file.getParent().resolve("more")),
                language.modelRootDirectories());
        assertFalse(language.hasTestsFacet());

        ModuleDescriptor generator = language.generators().get(0);
        assertEquals(List.of(language, generator), language.allModules());
        assertEquals(ModuleKind.GENERATOR, generator.kind());
        assertEquals("sample.lang.generator", generator.name());
        assertEquals(file, generator.file());
        assertEquals(JavaCompile.OFF, generator.javaCompile());
        assertEquals(Optional.empty(), generator.classesDirectory());
        assertEquals(List.of(file.getParent().resolve("generator")), generator.modelRootDirectories());
        assertEquals(List.of("33333333-3333-3333-3333-333333333333"), generator.externalTemplateGenerators());
        assertEquals(List.of("44444444-4444-4444-4444-444444444444"), generator.dependencies());
    }

    @Test
    void readsASolution() {
        Path file = PROJECT.resolve("solutions/s/s.msd");
        String content = """
                <solution name="sample.solution" uuid="88888888-8888-8888-8888-888888888888" moduleVersion="0">
                  <facets>
                    <facet type="java" compile="ext" />
                    <facet type="tests" />
                  </facets>
                </solution>
                """;

        ModuleDescriptor solution = parse(file, content);

        assertEquals(ModuleKind.SOLUTION, solution.kind());
        assertEquals("sample.solution", solution.name());
        assertEquals(JavaCompile.EXT, solution.javaCompile());
        assertTrue(solution.hasTestsFacet());
        assertEquals(List.of(), solution.generators());
    }

    @Test
    void moduleWithoutJavaFacetIsNotCompiled() {
        ModuleDescriptor solution = parse(PROJECT.resolve("s.msd"), "<solution name=\"s\" uuid=\"u\" />");

        assertEquals(JavaCompile.NONE, solution.javaCompile());
    }

    @Test
    void readsADevKit() {
        String content = """
                <dev-kit name="sample.devkit" uuid="99999999-9999-9999-9999-999999999999">
                  <exported-language name="11111111-1111-1111-1111-111111111111(sample.lang)" />
                  <exported-solutions>
                    <exported-solution>88888888-8888-8888-8888-888888888888(sample.solution)</exported-solution>
                  </exported-solutions>
                  <extendedDevKits>
                    <extendedDevKit>aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa(base.devkit)</extendedDevKit>
                  </extendedDevKits>
                </dev-kit>
                """;

        ModuleDescriptor devkit = parse(PROJECT.resolve("d.devkit"), content);

        assertEquals(ModuleKind.DEVKIT, devkit.kind());
        assertEquals("sample.devkit", devkit.name());
        assertEquals(List.of("11111111-1111-1111-1111-111111111111"), devkit.exportedLanguages());
        assertEquals(List.of("88888888-8888-8888-8888-888888888888"), devkit.exportedSolutions());
        assertEquals(List.of("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"), devkit.extendedDevKits());
    }

    @Test
    void failsOnAFileThatIsNotAModuleDescriptor() {
        MpsFileFormatException e = assertThrows(
                MpsFileFormatException.class, () -> parse(PROJECT.resolve("m.mps"), "<model ref=\"r:x\" />"));

        assertTrue(e.getMessage().contains("<model>"), e.getMessage());
    }

    @Test
    void readsProjectModulePathsRelativeToTheProjectDirectory() {
        assertEquals(
                List.of(PROJECT.resolve("languages/l/l.mpl"), PROJECT.resolve("solutions/s/s.msd")),
                ModuleDescriptors.readProjectModulePaths(
                        PROJECT.resolve(".mps/modules.xml"), MODULES_XML.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void readsProjectModulePathsFromAFile(@TempDir Path project) throws IOException {
        Path modulesXml = Files.createDirectories(project.resolve(".mps")).resolve("modules.xml");
        Files.writeString(modulesXml, MODULES_XML);

        assertEquals(
                List.of(project.resolve("languages/l/l.mpl"), project.resolve("solutions/s/s.msd")),
                ModuleDescriptors.readProjectModulePaths(modulesXml));
    }

    @Test
    void namesTheModuleListInErrors() {
        Path modulesXml = PROJECT.resolve(".mps/modules.xml");
        byte[] malformed = "<project".getBytes(StandardCharsets.UTF_8);
        MpsFileFormatException e = assertThrows(
                MpsFileFormatException.class, () -> ModuleDescriptors.readProjectModulePaths(modulesXml, malformed));

        assertTrue(e.getMessage().contains(modulesXml.toString()), e.getMessage());
    }

    @Test
    void rejectsAModuleListOutsideAProject() {
        byte[] content = MODULES_XML.getBytes(StandardCharsets.UTF_8);
        assertThrows(
                IllegalArgumentException.class,
                () -> ModuleDescriptors.readProjectModulePaths(Path.of("modules.xml"), content));
    }

    private static ModuleDescriptor parse(Path file, String content) {
        return ModuleDescriptors.parse(file, content.getBytes(StandardCharsets.UTF_8));
    }
}
