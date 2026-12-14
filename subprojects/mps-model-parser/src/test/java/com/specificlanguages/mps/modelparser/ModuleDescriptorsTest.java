package com.specificlanguages.mps.modelparser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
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
                    <modelRoot contentPath="${module}/stubs" type="java_classes" />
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
                        <modelRoot contentPath="${module}/generator/stubs" type="java_classes" />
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

        assertEquals(2, modules.size());
        Language language = assertInstanceOf(Language.class, modules.get(0));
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
                new JavaFacet(JavaCompile.MPS, file.getParent().resolve("classes_gen"), List.of()),
                language.javaFacet());
        assertEquals(
                List.of(
                        file.getParent().resolve("models"),
                        file.getParent().resolve("more"),
                        file.getParent().resolve("stubs")),
                language.modelRootDirectories());
        assertEquals(
                List.of(file.getParent().resolve("models"), file.getParent().resolve("more")),
                language.defaultModelRootDirectories());
        assertNull(language.testsFacet());

        Generator generator = assertInstanceOf(Generator.class, modules.get(1));
        assertEquals(List.of(generator.id()), language.generators());
        assertEquals(language.id(), generator.sourceLanguage());
        assertEquals("sample.lang.generator", generator.name());
        assertEquals(file, generator.file());
        assertEquals(new JavaFacet(JavaCompile.OFF, null, List.of()), generator.javaFacet());
        assertEquals(
                List.of(file.getParent().resolve("generator"), file.getParent().resolve("generator/stubs")),
                generator.modelRootDirectories());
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
        assertThrows(UnsupportedOperationException.class, () -> modules.add(language));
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

        Generator generator = assertInstanceOf(Generator.class, modules.get(1));
        assertEquals("l#12345", generator.name());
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
        Generator g2 = assertInstanceOf(Generator.class, modules.get(1));
        assertEquals(directory.resolve("gen2/source_gen"), g2.outputRoot());
        assertEquals(directory.resolve("gen2/classes_gen"), Objects.requireNonNull(g2.javaFacet()).classesDirectory());
        Generator g3 = assertInstanceOf(Generator.class, modules.get(2));
        assertNull(g3.outputRoot());
        // A Java facet without attributes and children gets the default classes directory of MPS.
        assertEquals(directory.resolve("classes_gen"), Objects.requireNonNull(g3.javaFacet()).classesDirectory());
    }

    @Test
    void takesTheClassesDirectoryFromTheGeneratedClassesEntry() {
        Path file = PROJECT.resolve("solutions/s/s.msd");
        Solution solution = assertInstanceOf(
                Solution.class,
                parse(file, """
                <solution name="s" uuid="u">
                  <facets>
                    <facet type="java" compile="mps">
                      <classes path="${module}/other" />
                      <classes generated="true" path="${module}/classes_gen" />
                    </facet>
                  </facets>
                </solution>
                """));

        assertEquals(
                file.getParent().resolve("classes_gen"),
                Objects.requireNonNull(solution.javaFacet()).classesDirectory());
    }

    @Test
    void ignoresOutputRootAndClassesDirectoryUnderOtherPathVariables() {
        Path file = PROJECT.resolve("solutions/s/s.msd");
        Solution solution = assertInstanceOf(
                Solution.class,
                parse(file, """
                <solution name="s" uuid="u" generatorOutputPath="${other}/source_gen">
                  <facets>
                    <facet type="java" compile="mps">
                      <classes generated="true" path="${other}/classes_gen" />
                    </facet>
                  </facets>
                </solution>
                """));

        assertNull(solution.outputRoot());
        assertNull(Objects.requireNonNull(solution.javaFacet()).classesDirectory());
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

        Solution solution = assertInstanceOf(Solution.class, parse(file, content));

        assertEquals("sample.solution", solution.name());
        assertEquals(JavaCompile.EXT, Objects.requireNonNull(solution.javaFacet()).compile());
        assertEquals(new TestsFacet(file.getParent().resolve("test_gen")), solution.testsFacet());
    }

    @Test
    void readsPlainTextAndDocumentationFacets() {
        Path file = PROJECT.resolve("solutions/s/s.msd");
        Path directory = file.getParent();

        Solution defaults = assertInstanceOf(
                Solution.class,
                parse(file, """
                <solution name="s" uuid="88888888-8888-8888-8888-888888888888">
                  <facets>
                    <facet type="plaintext" folders="true" />
                    <facet type="documentation" />
                  </facets>
                </solution>
                """));
        Solution configured = assertInstanceOf(
                Solution.class,
                parse(file, """
                <solution name="s" uuid="88888888-8888-8888-8888-888888888888" generatorOutputPath="">
                  <facets>
                    <facet type="plaintext" root="${module}/text_gen" />
                    <facet type="documentation" doc_src="${module}/docs" />
                  </facets>
                </solution>
                """));
        Solution unresolved = assertInstanceOf(
                Solution.class,
                parse(file, """
                <solution name="s" uuid="88888888-8888-8888-8888-888888888888" generatorOutputPath="">
                  <facets>
                    <facet type="plaintext" />
                    <facet type="documentation" doc_src="${mps_home}/docs" />
                  </facets>
                </solution>
                """));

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
            assertTrue(assertInstanceOf(ModelModule.class, parse(file, content)).hasGenerationTarget(), facet);
        }
        assertFalse(assertInstanceOf(
                        ModelModule.class,
                        parse(file, """
                <solution name="s" uuid="88888888-8888-8888-8888-888888888888">
                  <facets><facet type="other" /></facets>
                </solution>
                """))
                .hasGenerationTarget());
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

        Solution solution = assertInstanceOf(Solution.class, parse(file, content));

        Path directory = file.getParent();
        assertEquals(
                List.of(directory.resolve("models"), directory.resolve("lib/a.jar")), solution.modelRootDirectories());
        assertEquals(List.of(directory.resolve("models")), solution.defaultModelRootDirectories());
        assertEquals(List.of(directory.resolve("lib/a.jar")), Objects.requireNonNull(solution.javaFacet()).libraries());
        assertEquals(
                List.of(directory.resolve("models"), directory.resolve("lib/a.jar"), directory.resolve("lib/a.jar")),
                solution.modelRootsAndLibraries());
        assertThrows(
                UnsupportedOperationException.class,
                () -> solution.modelRootsAndLibraries().add(directory.resolve("extra")));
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
        Solution solution = assertInstanceOf(
                Solution.class,
                parse(file, """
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
                """));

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
        Path solutionFile = PROJECT.resolve("solutions/s/s.msd");
        Path languageFile = PROJECT.resolve("languages/l/l.mpl");
        ModuleId id = new ModuleId("88888888-8888-8888-8888-888888888888");
        ModuleId sourceLanguage = new ModuleId("77777777-7777-7777-7777-777777777777");
        ModuleId dep = new ModuleId("11111111-1111-1111-1111-111111111111");
        ModuleId other = new ModuleId("22222222-2222-2222-2222-222222222222");

        for (String blank : List.of("", "   ")) {
            Map<String, List<ModuleId>> bad = Map.of(blank, List.of(dep));
            assertThrows(
                    IllegalArgumentException.class,
                    () -> new Solution("s", id, solutionFile, bad, null, null, null, null, List.of(), List.of(), null));
            assertThrows(
                    IllegalArgumentException.class,
                    () -> new Language(
                            "l",
                            id,
                            languageFile,
                            bad,
                            List.of(),
                            List.of(),
                            List.of(),
                            null,
                            null,
                            null,
                            null,
                            List.of(),
                            List.of(),
                            null));
            assertThrows(
                    IllegalArgumentException.class,
                    () -> new Generator(
                            "g",
                            id,
                            languageFile,
                            sourceLanguage,
                            bad,
                            List.of(),
                            null,
                            null,
                            null,
                            null,
                            List.of(),
                            List.of(),
                            null));
        }

        List<ModuleId> mutableList = new ArrayList<>(List.of(dep));
        Map<String, List<ModuleId>> mutableMap = new LinkedHashMap<>();
        mutableMap.put(ModuleDescriptor.SCOPE_DEFAULT, mutableList);
        List<ModelModule> descriptors = List.of(
                new Solution("s", id, solutionFile, mutableMap, null, null, null, null, List.of(), List.of(), null),
                new Language(
                        "l",
                        id,
                        languageFile,
                        mutableMap,
                        List.of(),
                        List.of(),
                        List.of(),
                        null,
                        null,
                        null,
                        null,
                        List.of(),
                        List.of(),
                        null),
                new Generator(
                        "g",
                        id,
                        languageFile,
                        sourceLanguage,
                        mutableMap,
                        List.of(),
                        null,
                        null,
                        null,
                        null,
                        List.of(),
                        List.of(),
                        null));

        mutableList.add(other);
        mutableMap.put(ModuleDescriptor.SCOPE_DESIGN, List.of(other));

        for (ModelModule descriptor : descriptors) {
            assertEquals(Map.of(ModuleDescriptor.SCOPE_DEFAULT, List.of(dep)), descriptor.dependencies());
            assertEquals(List.of(dep), descriptor.dependencies(ModuleDescriptor.SCOPE_DEFAULT));
            assertEquals(List.of(), descriptor.dependencies(ModuleDescriptor.SCOPE_DESIGN));
            assertThrows(NullPointerException.class, () -> descriptor.dependencies(null));
        }

        Map<String, List<ModuleId>> nullScopeMap = new LinkedHashMap<>();
        nullScopeMap.put(null, List.of(dep));
        assertThrows(
                NullPointerException.class,
                () -> new Solution(
                        "s", id, solutionFile, nullScopeMap, null, null, null, null, List.of(), List.of(), null));

        Map<String, List<ModuleId>> nullListMap = new LinkedHashMap<>();
        nullListMap.put(ModuleDescriptor.SCOPE_DEFAULT, null);
        assertThrows(
                NullPointerException.class,
                () -> new Solution(
                        "s", id, solutionFile, nullListMap, null, null, null, null, List.of(), List.of(), null));

        List<ModuleId> listWithNull = new ArrayList<>();
        listWithNull.add(null);
        assertThrows(
                NullPointerException.class,
                () -> new Solution(
                        "s",
                        id,
                        solutionFile,
                        Map.of(ModuleDescriptor.SCOPE_DEFAULT, listWithNull),
                        null,
                        null,
                        null,
                        null,
                        List.of(),
                        List.of(),
                        null));
    }

    @Test
    void enforcesSubtypeInvariantsAndDefensivelyCopiesLists() {
        Path solutionFile = PROJECT.resolve("solutions/s/s.msd");
        Path languageFile = PROJECT.resolve("languages/l/l.mpl");
        Path devKitFile = PROJECT.resolve("devkits/d/d.devkit");
        ModuleId id = new ModuleId("88888888-8888-8888-8888-888888888888");
        ModuleId first = new ModuleId("11111111-1111-1111-1111-111111111111");
        ModuleId second = new ModuleId("22222222-2222-2222-2222-222222222222");
        ModuleId third = new ModuleId("33333333-3333-3333-3333-333333333333");
        Path models = PROJECT.resolve("models");
        Path stubs = PROJECT.resolve("stubs");

        assertThrows(
                NullPointerException.class,
                () -> new Generator(
                        "g",
                        id,
                        languageFile,
                        null,
                        Map.of(),
                        List.of(),
                        null,
                        null,
                        null,
                        null,
                        List.of(),
                        List.of(),
                        null));

        List<Path> solutionModelRoots = new ArrayList<>(List.of(models, stubs));
        List<Path> solutionDefaultRoots = new ArrayList<>(List.of(models));
        Solution solution = new Solution(
                "s",
                id,
                solutionFile,
                Map.of(),
                null,
                null,
                null,
                null,
                solutionModelRoots,
                solutionDefaultRoots,
                null);
        solutionModelRoots.clear();
        solutionDefaultRoots.clear();
        assertEquals(List.of(models, stubs), solution.modelRootDirectories());
        assertEquals(List.of(models), solution.defaultModelRootDirectories());
        assertThrows(UnsupportedOperationException.class, () -> solution.modelRootDirectories().add(models));
        assertThrows(UnsupportedOperationException.class, () -> solution.defaultModelRootDirectories().add(models));

        List<ModuleId> extendedLanguages = new ArrayList<>(List.of(first));
        List<ModuleId> runtimes = new ArrayList<>(List.of(second));
        List<ModuleId> generators = new ArrayList<>(List.of(third));
        List<Path> languageModelRoots = new ArrayList<>(List.of(models, stubs));
        List<Path> languageDefaultRoots = new ArrayList<>(List.of(models));
        Language language = new Language(
                "l",
                id,
                languageFile,
                Map.of(),
                extendedLanguages,
                runtimes,
                generators,
                null,
                null,
                null,
                null,
                languageModelRoots,
                languageDefaultRoots,
                null);
        extendedLanguages.clear();
        runtimes.clear();
        generators.clear();
        languageModelRoots.clear();
        languageDefaultRoots.clear();
        assertEquals(List.of(first), language.extendedLanguages());
        assertEquals(List.of(second), language.runtimes());
        assertEquals(List.of(third), language.generators());
        assertEquals(List.of(models, stubs), language.modelRootDirectories());
        assertEquals(List.of(models), language.defaultModelRootDirectories());
        assertThrows(UnsupportedOperationException.class, () -> language.extendedLanguages().add(id));
        assertThrows(UnsupportedOperationException.class, () -> language.runtimes().add(id));
        assertThrows(UnsupportedOperationException.class, () -> language.generators().add(id));
        assertThrows(UnsupportedOperationException.class, () -> language.modelRootDirectories().add(models));
        assertThrows(UnsupportedOperationException.class, () -> language.defaultModelRootDirectories().add(models));

        List<ModuleId> externalTemplates = new ArrayList<>(List.of(second));
        List<Path> generatorModelRoots = new ArrayList<>(List.of(models, stubs));
        List<Path> generatorDefaultRoots = new ArrayList<>(List.of(models));
        Generator generator = new Generator(
                "g",
                id,
                languageFile,
                first,
                Map.of(),
                externalTemplates,
                null,
                null,
                null,
                null,
                generatorModelRoots,
                generatorDefaultRoots,
                null);
        externalTemplates.clear();
        generatorModelRoots.clear();
        generatorDefaultRoots.clear();
        assertEquals(first, generator.sourceLanguage());
        assertEquals(List.of(second), generator.externalTemplateGenerators());
        assertEquals(List.of(models, stubs), generator.modelRootDirectories());
        assertEquals(List.of(models), generator.defaultModelRootDirectories());
        assertThrows(UnsupportedOperationException.class, () -> generator.externalTemplateGenerators().add(id));
        assertThrows(UnsupportedOperationException.class, () -> generator.modelRootDirectories().add(models));
        assertThrows(UnsupportedOperationException.class, () -> generator.defaultModelRootDirectories().add(models));

        List<ModuleId> exportedLanguages = new ArrayList<>(List.of(first));
        List<ModuleId> exportedSolutions = new ArrayList<>(List.of(second));
        List<ModuleId> extendedDevKits = new ArrayList<>(List.of(third));
        DevKit devKit = new DevKit("d", id, devKitFile, exportedLanguages, exportedSolutions, extendedDevKits);
        exportedLanguages.clear();
        exportedSolutions.clear();
        extendedDevKits.clear();

        assertEquals(List.of(first), devKit.exportedLanguages());
        assertEquals(List.of(second), devKit.exportedSolutions());
        assertEquals(List.of(third), devKit.extendedDevKits());
        assertThrows(UnsupportedOperationException.class, () -> devKit.exportedLanguages().add(id));
        assertThrows(UnsupportedOperationException.class, () -> devKit.exportedSolutions().add(id));
        assertThrows(UnsupportedOperationException.class, () -> devKit.extendedDevKits().add(id));
    }

    @Test
    void moduleWithoutJavaFacetIsNotCompiled() {
        Solution solution =
                assertInstanceOf(Solution.class, parse(PROJECT.resolve("s.msd"), "<solution name=\"s\" uuid=\"u\" />"));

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

        DevKit devkit = assertInstanceOf(DevKit.class, parse(PROJECT.resolve("d.devkit"), content));

        assertEquals("sample.devkit", devkit.name());
        assertEquals(new ModuleId("99999999-9999-9999-9999-999999999999"), devkit.id());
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
