package com.specificlanguages.mps.deps.xml;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.specificlanguages.mps.deps.NodeReference;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BuildModelXmlParserTest {

    private static final String MINIMAL_REGISTRY = """
              <registry>
                <language id="798100da-4f0a-421a-b991-71f8c50ce5d2" name="jetbrains.mps.build">
                  <concept id="5617550519002745363" name="jetbrains.mps.build.structure.BuildProject" index="bp">
                    <property id="5204048710541015587" name="internalBaseDirectory" index="ib" />
                    <property id="4915877860348071612" name="fileName" index="fn" />
                    <child id="4796668409958418110" name="scriptsDir" index="sd" />
                    <child id="6647099934206700656" name="plugins" index="pl" />
                    <child id="5617550519002745381" name="dependencies" index="dp" />
                    <child id="7389400916848080626" name="parts" index="pa" />
                  </concept>
                  <concept id="4993211115183325728" name="jetbrains.mps.build.structure.BuildProjectDependency" index="pd">
                    <reference id="5617550519002745380" name="script" index="ds" />
                    <child id="4129895186893471026" name="artifacts" index="ar" />
                  </concept>
                  <concept id="5481553824944787378" name="jetbrains.mps.build.structure.BuildSourceProjectRelativePath" index="pr" />
                  <concept id="7389400916848153117" name="jetbrains.mps.build.structure.BuildSourceMacroRelativePath" index="mr" />
                  <concept id="7321017245476976379" name="jetbrains.mps.build.structure.BuildRelativePath" index="rp">
                    <child id="7321017245477039051" name="compositePart" index="cp" />
                  </concept>
                  <concept id="8618885170173601777" name="jetbrains.mps.build.structure.BuildCompositePath" index="c">
                    <property id="8618885170173601779" name="head" index="h" />
                    <child id="8618885170173601778" name="tail" index="t" />
                  </concept>
                  <concept id="6647099934206700647" name="jetbrains.mps.build.structure.BuildJavaPlugin" index="jp" />
                </language>
                <language id="ceab5195-25ea-4f22-9b92-103b95ca8c0c" name="jetbrains.mps.lang.core">
                  <concept id="1169194658468" name="jetbrains.mps.lang.core.structure.INamedConcept" index="nc">
                    <property id="1169194664001" name="name" index="nn" />
                  </concept>
                </language>
                <language id="3600cb0a-44dd-4a5b-9968-22924406419e" name="jetbrains.mps.build.mps.tests">
                  <concept id="4005526075820600484" name="jetbrains.mps.build.mps.tests.structure.BuildModuleTestsPlugin" index="tp" />
                </language>
                <language id="11111111-2222-3333-4444-555555555555" name="other.lang">
                  <concept id="99" name="other.lang.structure.OtherRoot" index="or" />
                </language>
              </registry>
            """;

    @Test
    void readsTheBuildProjectOfTheMpsJsonFixture() throws IOException {
        Path fixture = Path.of("/fixture/mps-json").toAbsolutePath();
        Path buildSolution = fixture.resolve("solutions/com.specificlanguages.json.build");
        List<XmlBuildProject> projects;
        try (InputStream in = Objects.requireNonNull(
                getClass().getResourceAsStream("/com.specificlanguages.json.build.mps"))) {
            projects = BuildModelXmlParser.parse(in, "com.specificlanguages.json.build.mps", buildSolution);
        }

        assertEquals(1, projects.size());
        XmlBuildProject project = projects.get(0);
        assertEquals(
                new NodeReference("r:1044fb59-f691-4b27-8b09-aa9b966feb0e", "2Hp7a1emEW"),
                project.reference());
        assertEquals("com.specificlanguages.json", project.name());
        assertEquals(fixture.resolve("build.xml"), project.antBuildScript());
        assertFalse(project.testBuild());
        assertEquals(
                List.of(new NodeReference("r:874d959d-e3b4-4d04-b931-ca849af130dd", "3IKDaVZmzS6")),
                project.dependencies());
    }

    @Test
    void resolvesScriptsDirCustomFileNameTestPluginMultipleRootsAndSkipsNonBuildRoots() {
        String xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <model ref="r:00000000-0000-0000-0000-000000000001(sample.build)">
                  <persistence version="9" />
                  <imports>
                    <import index="ext" ref="mod-id/r:00000000-0000-0000-0000-000000000002(other.build)" />
                  </imports>
                """
                + MINIMAL_REGISTRY
                + """
                  <node concept="or" id="other1">
                    <node concept="bp" id="nestedNotARoot">
                      <property role="nn" value="ignored" />
                    </node>
                  </node>
                  <node concept="bp" id="pMain">
                    <property role="nn" value="main.build" />
                    <property role="ib" value="../.." />
                    <property role="fn" value="custom-main.xml" />
                    <node concept="pr" id="sd1" role="sd">
                      <node concept="c" id="c1" role="cp">
                        <property role="h" value="build" />
                        <node concept="c" id="c2" role="t">
                          <property role="h" value="scripts" />
                        </node>
                      </node>
                    </node>
                    <node concept="jp" id="j1" role="pl" />
                    <node concept="or" id="ignoredPart" role="pa">
                      <node concept="tp" id="nestedPluginInParts" role="pl" />
                    </node>
                  </node>
                  <node concept="bp" id="pTests">
                    <property role="nn" value="tests.build" />
                    <node concept="tp" id="t1" role="pl" />
                    <node concept="pd" id="d1" role="dp">
                      <ref role="ds" node="pMain" resolve="main.build" />
                      <node concept="or" id="art1" role="ar" />
                    </node>
                    <node concept="pd" id="d2" role="dp">
                      <ref role="ds" to="ext:extNode" resolve="other" />
                    </node>
                  </node>
                </model>
                """;

        Path solutionDir = Path.of("/repo/solutions/build").toAbsolutePath();
        List<XmlBuildProject> projects = BuildModelXmlParser.parse(
                xml.getBytes(StandardCharsets.UTF_8), "sample.mps", solutionDir);

        assertEquals(2, projects.size());
        XmlBuildProject main = projects.get(0);
        assertEquals(new NodeReference("r:00000000-0000-0000-0000-000000000001", "pMain"), main.reference());
        assertEquals("main.build", main.name());
        assertEquals(
                Path.of("/repo/build/scripts/custom-main.xml").toAbsolutePath(),
                main.antBuildScript());
        assertFalse(main.testBuild());
        assertEquals(List.of(), main.dependencies());

        XmlBuildProject tests = projects.get(1);
        assertEquals(new NodeReference("r:00000000-0000-0000-0000-000000000001", "pTests"), tests.reference());
        assertEquals("tests.build", tests.name());
        assertEquals(solutionDir.resolve("build.xml"), tests.antBuildScript());
        assertTrue(tests.testBuild());
        assertEquals(
                List.of(
                        new NodeReference("r:00000000-0000-0000-0000-000000000001", "pMain"),
                        new NodeReference("r:00000000-0000-0000-0000-000000000002", "extNode")),
                tests.dependencies());
    }

    @Test
    void readsBuildProjectsFromFilePerRootModelAndTracksOpenedFiles(@TempDir Path tempDir) throws IOException {
        String header = """
                <model ref="r:00000000-0000-0000-0000-000000000000(build)" content="header">
                  <persistence version="9" />
                  <languages />
                  <imports />
                  <registry />
                </model>
                """;
        String mainRoot = """
                <model ref="r:00000000-0000-0000-0000-000000000000(build)" content="root">
                  <persistence version="9" />
                  <imports />
                """
                + MINIMAL_REGISTRY
                + """
                  <node concept="bp" id="pMain">
                    <property role="nn" value="main" />
                    <property role="ib" value="." />
                  </node>
                </model>
                """;
        String testsRoot = """
                <model ref="r:00000000-0000-0000-0000-000000000000(build)" content="root">
                  <persistence version="9" />
                  <imports />
                """
                + MINIMAL_REGISTRY
                + """
                  <node concept="bp" id="pTests">
                    <property role="nn" value="tests" />
                    <property role="ib" value="." />
                    <property role="fn" value="tests.xml" />
                    <node concept="tp" id="t1" role="pl" />
                    <node concept="pd" id="d1" role="dp">
                      <ref role="ds" node="pMain" resolve="main" />
                    </node>
                  </node>
                </model>
                """;
        Path headerFile = tempDir.resolve(".model");
        Path mainFile = tempDir.resolve("main.mpsr");
        Path testsFile = tempDir.resolve("tests.mpsr");
        Files.writeString(headerFile, header);
        Files.writeString(testsFile, testsRoot);
        Files.writeString(mainFile, mainRoot);

        List<Path> opened = new ArrayList<>();
        List<XmlBuildProject> projects = BuildModelXmlParser.parse(headerFile, Path.of("/base"), file -> {
            opened.add(file);
            return Files.newInputStream(file);
        });

        assertEquals(List.of(headerFile, mainFile, testsFile), opened);
        assertEquals(2, projects.size());
        assertEquals("main", projects.get(0).name());
        assertFalse(projects.get(0).testBuild());
        assertEquals("tests", projects.get(1).name());
        assertTrue(projects.get(1).testBuild());
        assertEquals(
                List.of(new NodeReference("r:00000000-0000-0000-0000-000000000000", "pMain")),
                projects.get(1).dependencies());

        // Also works when given the directory directly.
        assertEquals(projects, BuildModelXmlParser.parse(tempDir, Path.of("/base")));
    }

    @Test
    void readsCompositePathEvenWhenTailAppearsBeforeHead() {
        String xml = """
                <model ref="r:00000000-0000-0000-0000-000000000001(sample.build)">
                  <persistence version="9" />
                """
                + MINIMAL_REGISTRY
                + """
                  <node concept="bp" id="p1">
                    <property role="nn" value="ordered" />
                    <node concept="pr" id="sd1" role="sd">
                      <node concept="c" id="c1" role="cp">
                        <node concept="c" id="c2" role="t">
                          <property role="h" value="scripts" />
                        </node>
                        <property role="h" value="build" />
                      </node>
                    </node>
                  </node>
                </model>
                """;
        Path solutionDir = Path.of("/repo/solutions/build").toAbsolutePath();

        List<XmlBuildProject> projects =
                BuildModelXmlParser.parse(xml.getBytes(StandardCharsets.UTF_8), "ordered.mps", solutionDir);

        assertEquals(solutionDir.resolve("build/scripts/build.xml"), projects.get(0).antBuildScript());
    }

    @Test
    void returnsEmptyListWhenFileOpenerReturnsNull(@TempDir Path tempDir) {
        assertEquals(
                List.of(),
                BuildModelXmlParser.parse(tempDir.resolve("missing.mps"), tempDir, ignored -> null));
        assertEquals(
                List.of(),
                BuildModelXmlParser.parse(tempDir.resolve(".model"), tempDir, ignored -> null));
    }

    @Test
    void rejectsUnsupportedFormatAndInvalidBuildProjects() {
        MpsFileFormatException nonModel = assertThrows(
                MpsFileFormatException.class,
                () -> parse("<solution name=\"s\" />", "s.msd"));
        assertThat(nonModel.getMessage(), containsString("<solution>"));

        MpsFileFormatException oldPersistence = assertThrows(
                MpsFileFormatException.class,
                () -> parse("<model ref=\"r:1\"><persistence version=\"8\" /></model>", "old.mps"));
        assertThat(oldPersistence.getMessage(), containsString("version 8"));

        MpsFileFormatException missingPersistence = assertThrows(
                MpsFileFormatException.class,
                () -> parse("<model ref=\"r:1\"></model>", "no-ver.mps"));
        assertThat(missingPersistence.getMessage(), containsString("version null"));

        assertThrows(MpsFileFormatException.class, () -> parse("<model>", "broken.mps"));
        assertThrows(
                MpsFileFormatException.class,
                () -> parse("<?xml version=\"1.0\"?><!DOCTYPE model [<!ENTITY e \"x\">]><model/>", "dtd.mps"));

        MpsFileFormatException unnamed = assertThrows(
                MpsFileFormatException.class,
                () -> parse(
                        "<model ref=\"r:1\"><persistence version=\"9\" />"
                                + MINIMAL_REGISTRY
                                + "<node concept=\"bp\" id=\"p1\" /></model>",
                        "unnamed.mps"));
        assertThat(unnamed.getMessage(), containsString("has no name"));

        MpsFileFormatException missingDepTarget = assertThrows(
                MpsFileFormatException.class,
                () -> parse(
                        "<model ref=\"r:1\"><persistence version=\"9\" />"
                                + MINIMAL_REGISTRY
                                + "<node concept=\"bp\" id=\"p1\"><property role=\"nn\" value=\"a\" />"
                                + "<node concept=\"pd\" id=\"d1\" role=\"dp\"><ref role=\"ds\" to=\"unknown:1\" /></node>"
                                + "</node></model>",
                        "baddep.mps"));
        assertThat(missingDepTarget.getMessage(), containsString("has no target script"));

        MpsFileFormatException badScriptsDir = assertThrows(
                MpsFileFormatException.class,
                () -> parse(
                        "<model ref=\"r:1\"><persistence version=\"9\" />"
                                + MINIMAL_REGISTRY
                                + "<node concept=\"bp\" id=\"p1\"><property role=\"nn\" value=\"a\" />"
                                + "<node concept=\"mr\" id=\"s1\" role=\"sd\" />"
                                + "</node></model>",
                        "badscripts.mps"));
        assertThat(badScriptsDir.getMessage(), containsString("unsupported path"));

        MpsFileFormatException missingConcept = assertThrows(
                MpsFileFormatException.class,
                () -> parse(
                        "<model ref=\"r:1\"><persistence version=\"9\" />"
                                + MINIMAL_REGISTRY
                                + "<node concept=\"zz\" id=\"p1\" /></model>",
                        "unknown-concept.mps"));
        assertThat(missingConcept.getMessage(), containsString("concept index zz"));
    }

    @Test
    void rejectsInvalidFilePerRootModels(@TempDir Path tempDir) throws IOException {
        Path emptyDir = Files.createDirectory(tempDir.resolve("empty"));
        assertThrows(MpsFileFormatException.class, () -> BuildModelXmlParser.parse(emptyDir, tempDir));

        Path badHeader = Files.createDirectory(tempDir.resolve("bad-header"));
        Files.writeString(
                badHeader.resolve(".model"),
                "<model ref=\"r:1\" content=\"root\"><persistence version=\"9\" /></model>");
        assertThrows(MpsFileFormatException.class, () -> BuildModelXmlParser.parse(badHeader, tempDir));

        Path headerWithNode = Files.createDirectory(tempDir.resolve("header-with-node"));
        Files.writeString(
                headerWithNode.resolve(".model"),
                "<model ref=\"r:1\" content=\"header\"><persistence version=\"9\" />"
                        + MINIMAL_REGISTRY
                        + "<node concept=\"or\" id=\"n1\" /></model>");
        assertThrows(MpsFileFormatException.class, () -> BuildModelXmlParser.parse(headerWithNode, tempDir));

        Path wrongModelId = Files.createDirectory(tempDir.resolve("wrong-model-id"));
        Files.writeString(
                wrongModelId.resolve(".model"),
                "<model ref=\"r:1\" content=\"header\"><persistence version=\"9\" /></model>");
        Files.writeString(
                wrongModelId.resolve("a.mpsr"),
                "<model ref=\"r:2\" content=\"root\"><persistence version=\"9\" /></model>");
        assertThrows(MpsFileFormatException.class, () -> BuildModelXmlParser.parse(wrongModelId, tempDir));

        Path multipleRoots = Files.createDirectory(tempDir.resolve("multiple-roots"));
        Files.writeString(
                multipleRoots.resolve(".model"),
                "<model ref=\"r:1\" content=\"header\"><persistence version=\"9\" /></model>");
        Files.writeString(
                multipleRoots.resolve("a.mpsr"),
                "<model ref=\"r:1\" content=\"root\"><persistence version=\"9\" />"
                        + MINIMAL_REGISTRY
                        + "<node concept=\"or\" id=\"n1\" /><node concept=\"or\" id=\"n2\" /></model>");
        assertThrows(MpsFileFormatException.class, () -> BuildModelXmlParser.parse(multipleRoots, tempDir));
    }

    private static List<XmlBuildProject> parse(String xml, String fileName) {
        return BuildModelXmlParser.parse(xml.getBytes(StandardCharsets.UTF_8), fileName, Path.of("/base"));
    }
}
