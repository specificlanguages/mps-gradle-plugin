package com.specificlanguages.mps.modelparser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
    void parsesOnTheSameThreadAfterAFailedParse() {
        Path file = PROJECT.resolve("solutions/s/s.msd");
        String content = """
                <?xml version="1.0" encoding="UTF-8"?>
                <solution name="sample.solution" uuid="33333333-3333-3333-3333-333333333333" moduleVersion="0" />
                """;
        assertEquals(new ModuleId("33333333-3333-3333-3333-333333333333"), parse(file, content).id());
        assertThrows(MpsFileFormatException.class, () -> parse(file, "<solution"));

        assertEquals(new ModuleId("33333333-3333-3333-3333-333333333333"), parse(file, content).id());
        assertThrows(
                MpsFileFormatException.class,
                () -> parse(file, "<?xml version=\"1.0\"?><!DOCTYPE solution [<!ENTITY e \"x\">]><solution/>"));
    }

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
                        <dependency reexport="false" scope="design">88888888-8888-8888-8888-888888888888(other.generator)</dependency>
                      </dependencies>
                    </generator>
                  </generators>
                  <dependencies>
                    <dependency reexport="false"> 55555555-5555-5555-5555-555555555555(JDK) </dependency>
                    <dependency reexport="false" scope="generate-into">99999999-9999-9999-9999-999999999999(target)</dependency>
                  </dependencies>
                  <runtime>
                    <dependency reexport="false">66666666-6666-6666-6666-666666666666(runtime)</dependency>
                  </runtime>
                  <extendedLanguages>
                    <extendedLanguage>77777777-7777-7777-7777-777777777777(base)</extendedLanguage>
                  </extendedLanguages>
                </language>
                """;

        List<ModuleDescriptor> modules = parseAll(file, content);
        ModuleDescriptor language = modules.get(0);

        assertEquals(2, modules.size());
        assertEquals(ModuleKind.LANGUAGE, language.kind());
        assertEquals("sample.lang", language.name());
        assertEquals(new ModuleId("11111111-1111-1111-1111-111111111111"), language.id());
        assertEquals(file.getParent(), language.moduleDirectory());
        assertEquals(
                Map.of(
                        ModuleDescriptor.SCOPE_DEFAULT,
                        List.of(new ModuleId("55555555-5555-5555-5555-555555555555")),
                        ModuleDescriptor.SCOPE_GENERATE_INTO,
                        List.of(new ModuleId("99999999-9999-9999-9999-999999999999"))),
                language.dependencies());
        assertEquals(
                List.of(
                        new ModuleId("55555555-5555-5555-5555-555555555555"),
                        new ModuleId("99999999-9999-9999-9999-999999999999")),
                language.allDependencies());
        assertEquals(
                List.of(new ModuleId("99999999-9999-9999-9999-999999999999")),
                language.dependencies(ModuleDescriptor.SCOPE_GENERATE_INTO));
        assertEquals(List.of(), language.dependencies(ModuleDescriptor.SCOPE_DESIGN));
        assertEquals(List.of(new ModuleId("66666666-6666-6666-6666-666666666666")), language.runtimes());
        assertEquals(List.of(new ModuleId("77777777-7777-7777-7777-777777777777")), language.extendedLanguages());
        assertEquals(
                new JavaFacet(JavaCompile.MPS, file.getParent().resolve("classes_gen"), List.of()), language.javaFacet());
        assertEquals(
                List.of(file.getParent().resolve("models"), file.getParent().resolve("more")),
                language.modelRootDirectories());
        assertEquals(language.modelRootDirectories(), language.defaultModelRootDirectories());
        assertNull(language.testsFacet());

        assertNull(language.sourceLanguage());

        ModuleDescriptor generator = modules.get(1);
        assertEquals(List.of(generator.id()), language.generators());
        assertEquals(language.id(), generator.sourceLanguage());
        assertEquals(List.of(), generator.generators());
        assertEquals(ModuleKind.GENERATOR, generator.kind());
        assertEquals("sample.lang.generator", generator.name());
        assertEquals(file, generator.file());
        assertEquals(new JavaFacet(JavaCompile.OFF, null, List.of()), generator.javaFacet());
        assertEquals(List.of(file.getParent().resolve("generator")), generator.modelRootDirectories());
        assertEquals(List.of(file.getParent().resolve("generator")), generator.defaultModelRootDirectories());
        assertEquals(
                List.of(new ModuleId("33333333-3333-3333-3333-333333333333")), generator.externalTemplateGenerators());
        assertEquals(
                Map.of(
                        ModuleDescriptor.SCOPE_DEFAULT,
                        List.of(new ModuleId("44444444-4444-4444-4444-444444444444")),
                        ModuleDescriptor.SCOPE_DESIGN,
                        List.of(new ModuleId("88888888-8888-8888-8888-888888888888"))),
                generator.dependencies());
        assertEquals(
                List.of(
                        new ModuleId("44444444-4444-4444-4444-444444444444"),
                        new ModuleId("88888888-8888-8888-8888-888888888888")),
                generator.allDependencies());
        assertEquals(
                List.of(new ModuleId("88888888-8888-8888-8888-888888888888")),
                generator.dependencies(ModuleDescriptor.SCOPE_DESIGN));
        assertEquals(List.of(), generator.dependencies(ModuleDescriptor.SCOPE_GENERATE_INTO));
        assertEquals(file.getParent().resolve("source_gen"), language.outputRoot());
        assertEquals(file.getParent().resolve("generator/source_gen"), generator.outputRoot());
    }

    @Test
    void fallsBackToGeneratorUidForOldStyleGeneratorNames() {
        Path file = PROJECT.resolve("languages/l/l.mpl");
        List<ModuleDescriptor> modules = parseAll(file, """
                <language namespace="l" uuid="11111111-1111-1111-1111-111111111111">
                  <generators>
                    <generator name="main" generatorUID="l#12345" uuid="22222222-2222-2222-2222-222222222222" />
                  </generators>
                </language>
                """);

        assertEquals("l#12345", modules.get(1).name());
    }

    @Test
    void readsTheOutputDirectoriesOfAGeneratorOutsideTheGeneratorDirectory() {
        Path file = PROJECT.resolve("languages/l/l.mpl");
        String content = """
                <language namespace="l" uuid="11111111-1111-1111-1111-111111111111">
                  <generators>
                    <generator namespace="l#g2" uuid="22222222-2222-2222-2222-222222222222"
                               generatorOutputPath="${module}/gen2/source_gen">
                      <facets>
                        <facet type="java">
                          <classes generated="true" path="${module}/gen2/classes_gen" />
                        </facet>
                      </facets>
                    </generator>
                    <generator namespace="l#g3" uuid="33333333-3333-3333-3333-333333333333" generatorOutputPath="">
                      <facets>
                        <facet type="java" />
                      </facets>
                    </generator>
                  </generators>
                </language>
                """;

        List<ModuleDescriptor> modules = parseAll(file, content);

        Path directory = file.getParent();
        ModuleDescriptor g2 = modules.get(1);
        assertEquals(directory.resolve("gen2/source_gen"), g2.outputRoot());
        assertEquals(directory.resolve("gen2/classes_gen"), Objects.requireNonNull(g2.javaFacet()).classesDirectory());
        ModuleDescriptor g3 = modules.get(2);
        assertNull(g3.outputRoot());
        // A Java facet without attributes and children gets the default classes directory of MPS.
        assertEquals(directory.resolve("classes_gen"), Objects.requireNonNull(g3.javaFacet()).classesDirectory());
    }

    @Test
    void takesTheClassesDirectoryFromTheGeneratedClassesEntry() {
        Path file = PROJECT.resolve("solutions/s/s.msd");
        ModuleDescriptor solution = parse(file, """
                <solution name="s" uuid="u">
                  <facets>
                    <facet type="java" compile="mps">
                      <classes path="${module}/other" />
                      <classes generated="true" path="${module}/classes_gen" />
                    </facet>
                  </facets>
                </solution>
                """);

        assertEquals(file.getParent().resolve("classes_gen"), Objects.requireNonNull(solution.javaFacet()).classesDirectory());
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
        assertEquals(JavaCompile.EXT, Objects.requireNonNull(solution.javaFacet()).compile());
        assertEquals(new TestsFacet(file.getParent().resolve("test_gen")), solution.testsFacet());
        assertEquals(List.of(), solution.generators());
    }

    @Test
    void readsPlainTextAndDocumentationFacets() {
        Path file = PROJECT.resolve("solutions/s/s.msd");
        Path directory = file.getParent();

        ModuleDescriptor defaults = parse(file, """
                <solution name="s" uuid="88888888-8888-8888-8888-888888888888">
                  <facets>
                    <facet type="plaintext" folders="true" />
                    <facet type="documentation" />
                  </facets>
                </solution>
                """);
        ModuleDescriptor configured = parse(file, """
                <solution name="s" uuid="88888888-8888-8888-8888-888888888888" generatorOutputPath="">
                  <facets>
                    <facet type="plaintext" root="${module}/text_gen" />
                    <facet type="documentation" doc_src="${module}/docs" />
                  </facets>
                </solution>
                """);
        ModuleDescriptor unresolved = parse(file, """
                <solution name="s" uuid="88888888-8888-8888-8888-888888888888" generatorOutputPath="">
                  <facets>
                    <facet type="plaintext" />
                    <facet type="documentation" doc_src="${mps_home}/docs" />
                  </facets>
                </solution>
                """);

        assertEquals(new PlainTextFacet(directory.resolve("source_gen")), defaults.plainTextFacet());
        assertEquals(new DocumentationFacet(directory.resolve("doc_gen")), defaults.documentationFacet());
        assertEquals(new PlainTextFacet(directory.resolve("text_gen")), configured.plainTextFacet());
        assertEquals(new DocumentationFacet(directory.resolve("docs")), configured.documentationFacet());
        assertEquals(new PlainTextFacet(null), unresolved.plainTextFacet());
        assertEquals(new DocumentationFacet(null), unresolved.documentationFacet());
    }

    @Test
    void hasAGenerationTargetWithAnyFacetThatMpsGeneratesInto() {
        Path file = PROJECT.resolve("solutions/s/s.msd");
        for (String facet : List.of("java", "plaintext", "documentation", "tests")) {
            String content = """
                    <solution name="s" uuid="88888888-8888-8888-8888-888888888888">
                      <facets><facet type="%s" /></facets>
                    </solution>
                    """.formatted(facet);
            assertTrue(parse(file, content).hasGenerationTarget(), facet);
        }
        assertFalse(parse(file, """
                <solution name="s" uuid="88888888-8888-8888-8888-888888888888">
                  <facets><facet type="other" /></facets>
                </solution>
                """).hasGenerationTarget());
    }

    @Test
    void keepsModelRootsAndLibrariesInsideTheModuleAndDropsThoseUnderOtherPathMacros() {
        Path file = PROJECT.resolve("solutions/s/s.msd");
        String content = """
                <solution name="s" uuid="88888888-8888-8888-8888-888888888888">
                  <models>
                    <modelRoot contentPath="${module}" type="default"><sourceRoot location="models" /></modelRoot>
                    <modelRoot contentPath="${module}" type="java_classes">
                      <sourceRoot path="${module}/lib/a.jar" />
                    </modelRoot>
                    <modelRoot contentPath="${mps_home}/lib" type="java_classes">
                      <sourceRoot location="b.jar" />
                    </modelRoot>
                  </models>
                  <facets>
                    <facet type="java" compile="ext">
                      <library location="${module}/lib/a.jar" />
                      <library location="${mps_home}/lib/b.jar" />
                    </facet>
                  </facets>
                </solution>
                """;

        ModuleDescriptor solution = parse(file, content);

        Path directory = file.getParent();
        assertEquals(
                List.of(directory.resolve("models"), directory.resolve("lib/a.jar")), solution.modelRootDirectories());
        assertEquals(List.of(directory.resolve("models")), solution.defaultModelRootDirectories());
        assertEquals(List.of(directory.resolve("lib/a.jar")), Objects.requireNonNull(solution.javaFacet()).libraries());
        assertEquals(
                List.of(directory.resolve("models"), directory.resolve("lib/a.jar"), directory.resolve("lib/a.jar")),
                solution.modelRootsAndLibraries());
    }

    @Test
    void failsOnADefaultModelRootUnderAnotherPathVariable() {
        Path file = PROJECT.resolve("solutions/s/s.msd");

        MpsFileFormatException contentPath = assertThrows(MpsFileFormatException.class, () -> parse(file, """
                <solution name="s" uuid="88888888-8888-8888-8888-888888888888">
                  <models>
                    <modelRoot contentPath="${other}/s" type="default"><sourceRoot location="models" /></modelRoot>
                  </models>
                </solution>
                """));
        assertEquals(
                "A model root of s in " + file + " is under a path variable other than ${module}, which is not supported.",
                contentPath.getMessage());
        assertThrows(MpsFileFormatException.class, () -> parse(file, """
                <solution name="s" uuid="88888888-8888-8888-8888-888888888888">
                  <models>
                    <modelRoot contentPath="${module}" type="default"><sourceRoot path="${other}/models" /></modelRoot>
                  </models>
                </solution>
                """));
    }

    @Test
    void failsOnAModelRootOfAnUnknownType() {
        Path file = PROJECT.resolve("solutions/s/s.msd");

        MpsFileFormatException e = assertThrows(MpsFileFormatException.class, () -> parse(file, """
                <solution name="s" uuid="88888888-8888-8888-8888-888888888888">
                  <models>
                    <modelRoot contentPath="${module}/stubs" type="kotlin_common" />
                    <modelRoot contentPath="${module}/data" type="custom_persistence" />
                  </models>
                </solution>
                """));
        assertEquals(
                "A model root of s in " + file + " has the type 'custom_persistence', which is not supported. Supported"
                        + " are 'default' and the stub model roots [java_classes, java_source_stubs, jdk, kotlin_common].",
                e.getMessage());
    }

    @Test
    void groupsDependenciesByScope() {
        Path file = PROJECT.resolve("solutions/s/s.msd");
        ModuleDescriptor solution = parse(file, """
                <solution name="s" uuid="88888888-8888-8888-8888-888888888888">
                  <dependencies>
                    <dependency>11111111-1111-1111-1111-111111111111(implicit)</dependency>
                    <dependency scope="default">22222222-2222-2222-2222-222222222222(explicit)</dependency>
                    <dependency scope="design">33333333-3333-3333-3333-333333333333(design)</dependency>
                    <dependency scope="generate-into">44444444-4444-4444-4444-444444444444(target)</dependency>
                    <dependency scope="extends">55555555-5555-5555-5555-555555555555(base)</dependency>
                    <dependency scope="custom">66666666-6666-6666-6666-666666666666(custom)</dependency>
                  </dependencies>
                </solution>
                """);

        ModuleId implicit = new ModuleId("11111111-1111-1111-1111-111111111111");
        ModuleId explicit = new ModuleId("22222222-2222-2222-2222-222222222222");
        ModuleId design = new ModuleId("33333333-3333-3333-3333-333333333333");
        ModuleId target = new ModuleId("44444444-4444-4444-4444-444444444444");
        ModuleId base = new ModuleId("55555555-5555-5555-5555-555555555555");
        ModuleId custom = new ModuleId("66666666-6666-6666-6666-666666666666");

        assertEquals(
                Map.of(
                        ModuleDescriptor.SCOPE_DEFAULT, List.of(implicit, explicit),
                        ModuleDescriptor.SCOPE_DESIGN, List.of(design),
                        ModuleDescriptor.SCOPE_GENERATE_INTO, List.of(target),
                        ModuleDescriptor.SCOPE_EXTENDS, List.of(base),
                        "custom", List.of(custom)),
                solution.dependencies());
        assertEquals(List.of(implicit, explicit), solution.dependencies(ModuleDescriptor.SCOPE_DEFAULT));
        assertEquals(List.of(design), solution.dependencies(ModuleDescriptor.SCOPE_DESIGN));
        assertEquals(List.of(target), solution.dependencies(ModuleDescriptor.SCOPE_GENERATE_INTO));
        assertEquals(List.of(base), solution.dependencies(ModuleDescriptor.SCOPE_EXTENDS));
        assertEquals(List.of(custom), solution.dependencies("custom"));
        assertEquals(List.of(), solution.dependencies("absent"));
        assertEquals(List.of(implicit, explicit, design, target, base, custom), solution.allDependencies());
        assertThrows(UnsupportedOperationException.class, () -> solution.dependencies().put("other", List.of()));
        assertThrows(
                UnsupportedOperationException.class,
                () -> solution.dependencies(ModuleDescriptor.SCOPE_DEFAULT).add(custom));
    }

    @Test
    void failsOnABlankDependencyScope() {
        Path file = PROJECT.resolve("solutions/s/s.msd");

        MpsFileFormatException empty = assertThrows(MpsFileFormatException.class, () -> parse(file, """
                <solution name="s" uuid="88888888-8888-8888-8888-888888888888">
                  <dependencies>
                    <dependency scope="">11111111-1111-1111-1111-111111111111(dep)</dependency>
                  </dependencies>
                </solution>
                """));
        assertEquals(
                "A dependency of s in " + file + " has a blank scope attribute.",
                empty.getMessage());

        MpsFileFormatException whitespace = assertThrows(MpsFileFormatException.class, () -> parse(file, """
                <solution name="s" uuid="88888888-8888-8888-8888-888888888888">
                  <dependencies>
                    <dependency scope="   ">11111111-1111-1111-1111-111111111111(dep)</dependency>
                  </dependencies>
                </solution>
                """));
        assertEquals(
                "A dependency of s in " + file + " has a blank scope attribute.",
                whitespace.getMessage());

        Path languageFile = PROJECT.resolve("languages/l/l.mpl");
        MpsFileFormatException generator = assertThrows(MpsFileFormatException.class, () -> parseAll(languageFile, """
                <language namespace="l" uuid="11111111-1111-1111-1111-111111111111">
                  <generators>
                    <generator namespace="l.generator" uuid="22222222-2222-2222-2222-222222222222">
                      <dependencies>
                        <dependency scope=" ">33333333-3333-3333-3333-333333333333(dep)</dependency>
                      </dependencies>
                    </generator>
                  </generators>
                </language>
                """));
        assertEquals(
                "A dependency of l.generator in " + languageFile + " has a blank scope attribute.",
                generator.getMessage());
    }

    @Test
    void rejectsBlankDependencyScopesAndDefensivelyCopiesDependenciesMap() {
        Path file = PROJECT.resolve("solutions/s/s.msd");
        ModuleId id = new ModuleId("88888888-8888-8888-8888-888888888888");
        ModuleId dep = new ModuleId("11111111-1111-1111-1111-111111111111");
        ModuleId other = new ModuleId("22222222-2222-2222-2222-222222222222");

        for (String blank : List.of("", "   ")) {
            assertThrows(
                    IllegalArgumentException.class,
                    () -> new ModuleDescriptor(
                            ModuleKind.SOLUTION,
                            "s",
                            id,
                            file,
                            Map.of(blank, List.of(dep)),
                            List.of(),
                            List.of(),
                            List.of(),
                            List.of(),
                            null,
                            null,
                            null,
                            null,
                            List.of(),
                            List.of(),
                            List.of(),
                            List.of(),
                            List.of(),
                            null,
                            null));
        }

        List<ModuleId> mutableList = new ArrayList<>(List.of(dep));
        Map<String, List<ModuleId>> mutableMap = new LinkedHashMap<>();
        mutableMap.put(ModuleDescriptor.SCOPE_DEFAULT, mutableList);
        ModuleDescriptor descriptor = new ModuleDescriptor(
                ModuleKind.SOLUTION,
                "s",
                id,
                file,
                mutableMap,
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                null,
                null,
                null,
                null,
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                null,
                null);

        mutableList.add(other);
        mutableMap.put(ModuleDescriptor.SCOPE_DESIGN, List.of(other));

        assertEquals(Map.of(ModuleDescriptor.SCOPE_DEFAULT, List.of(dep)), descriptor.dependencies());
        assertEquals(List.of(dep), descriptor.dependencies(ModuleDescriptor.SCOPE_DEFAULT));
        assertEquals(List.of(), descriptor.dependencies(ModuleDescriptor.SCOPE_DESIGN));
    }

    @Test
    void moduleWithoutJavaFacetIsNotCompiled() {
        ModuleDescriptor solution = parse(PROJECT.resolve("s.msd"), "<solution name=\"s\" uuid=\"u\" />");

        assertNull(solution.javaFacet());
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
        assertEquals(Map.of(), devkit.dependencies());
        assertEquals(List.of(), devkit.allDependencies());
        assertEquals(List.of(new ModuleId("11111111-1111-1111-1111-111111111111")), devkit.exportedLanguages());
        assertEquals(List.of(new ModuleId("88888888-8888-8888-8888-888888888888")), devkit.exportedSolutions());
        assertEquals(List.of(new ModuleId("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa")), devkit.extendedDevKits());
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

    /** The module that the descriptor {@code content} describes, without the generators of a language. */
    private static ModuleDescriptor parse(Path file, String content) {
        return parseAll(file, content).get(0);
    }

    private static List<ModuleDescriptor> parseAll(Path file, String content) {
        return ModuleDescriptors.parse(file, content.getBytes(StandardCharsets.UTF_8));
    }
}
