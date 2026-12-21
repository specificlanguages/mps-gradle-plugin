package com.specificlanguages.mps.modelparser.build;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.specificlanguages.mps.modelparser.ModelXmlParser;
import com.specificlanguages.mps.modelparser.ModuleId;
import com.specificlanguages.mps.modelparser.MpsFileFormatException;
import com.specificlanguages.mps.modelparser.NodeReference;
import com.specificlanguages.mps.modelparser.ParsedModel;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BuildProjectsTest {
    private static final String HOME_DEFAULT_PATH = """
            <node concept="b" id="h1" role="d">
              <node concept="c" id="h2" role="e">
                <property role="f" value=".." />
                <node concept="c" id="h3" role="g">
                  <property role="f" value=".." />
                </node>
              </node>
            </node>
            """;

    /**
     * A build project with base directory ../../../build/generated (relative to the build solution), macro {@code home}
     * = &lt;base&gt;/../.. and macro {@code code} = ${home}/code, and a solution at ${code}/modules/a/a.msd.
     */
    private static final String MACRO_MODEL_TEMPLATE = """
            <model ref="r:00000000-0000-0000-0000-000000000000(macros)">
              <persistence version="9" />
              <registry>
                <language id="798100da-4f0a-421a-b991-71f8c50ce5d2" name="jetbrains.mps.build">
                  <concept id="5617550519002745363" name="BuildProject" index="p">
                    <property id="5204048710541015587" name="internalBaseDirectory" index="ib" />
                    <property id="4915877860348071612" name="fileName" index="fn" />
                    <child id="4796668409958418110" name="scriptsDir" index="sd" />
                    <child id="6647099934206700656" name="plugins" index="pl" />
                    <child id="7389400916848080626" name="parts" index="pa" />
                    <child id="5617550519002745378" name="macros" index="m" />
                  </concept>
                  <concept id="7389400916848136194" name="BuildFolderMacro" index="fm">
                    <child id="7389400916848144618" name="defaultPath" index="d" />
                  </concept>
                  <concept id="5481553824944787378" name="BuildSourceProjectRelativePath" index="b" />
                  <concept id="7389400916848153117" name="BuildSourceMacroRelativePath" index="mr">
                    <reference id="7389400916848153130" name="macro" index="mm" />
                  </concept>
                  <concept id="7321017245476976379" name="BuildRelativePath" index="rp">
                    <child id="7321017245477039051" name="compositePart" index="e" />
                  </concept>
                  <concept id="8618885170173601777" name="BuildCompositePath" index="c">
                    <property id="8618885170173601779" name="head" index="f" />
                    <child id="8618885170173601778" name="tail" index="g" />
                  </concept>
                  <concept id="927724900262033858" name="BuildSource_JavaOptions" index="jo">
                    <property id="6998860900671147996" name="javaLevel" index="jl" />
                  </concept>
                </language>
                <language id="ceab5195-25ea-4f22-9b92-103b95ca8c0c" name="jetbrains.mps.lang.core">
                  <concept id="1169194658468" name="INamedConcept" index="n">
                    <property id="1169194664001" name="name" index="nn" />
                  </concept>
                </language>
                <language id="0cf935df-4699-4e9c-a132-fa109541cba3" name="jetbrains.mps.build.mps">
                  <concept id="1500819558095907805" name="BuildMps_Group" index="gr">
                    <child id="1500819558095907806" name="modules" index="gm" />
                  </concept>
                  <concept id="322010710375871467" name="BuildMps_AbstractModule" index="am">
                    <property id="322010710375892619" name="uuid" index="id" />
                    <child id="322010710375956261" name="path" index="ap" />
                  </concept>
                  <concept id="3189788309731840247" name="BuildMps_Solution" index="s" />
                  <concept id="3189788309731840248" name="BuildMps_Language" index="l">
                    <child id="9200313594498201639" name="generator" index="lg" />
                  </concept>
                  <concept id="5507251971038816436" name="BuildMps_Generator" index="ge" />
                  <concept id="4297162197620964123" name="BuildMps_GeneratorOptions" index="go">
                    <property id="4297162197620978188" name="strict" index="g1" />
                    <property id="4297162197620978190" name="parallel" index="g2" />
                    <property id="4297162197620978193" name="parallelThreads" index="g3" />
                    <property id="4297162197621031140" name="inplace" index="g4" />
                  </concept>
                </language>
                <language id="3600cb0a-44dd-4a5b-9968-22924406419e" name="jetbrains.mps.build.mps.tests">
                  <concept id="4005526075820600484" name="BuildModuleTestsPlugin" index="tp" />
                </language>
              </registry>
              <node concept="p" id="root">
                <property role="nn" value="macros" />
                <property role="ib" value="../../../build/generated" />
                <node concept="tp" id="plugin" role="pl" />
                <node concept="fm" id="home" role="m">
                  <property role="nn" value="home" />HOME_DEFAULT_PATH
                </node>
                <node concept="fm" id="code" role="m">
                  <property role="nn" value="code" />
                  <node concept="mr" id="c1" role="d">
                    <ref role="mm" node="home" resolve="home" />
                    <node concept="c" id="c2" role="e">
                      <property role="f" value="code" />
                    </node>
                  </node>
                </node>
                <node concept="go" id="options" role="pa">
                  <property role="g1" value="true" />
                  <property role="g2" value="true" />
                  <property role="g3" value="16" />
                  <property role="g4" value="true" />
                </node>
                <node concept="jo" id="java" role="pa">
                  <property role="jl" value="11" />
                </node>
                <node concept="gr" id="group" role="pa">
                  <property role="nn" value="group" />
                  <node concept="s" id="a" role="gm">
                    <property role="nn" value="a" />
                    <property role="id" value="a-id" />
                    <node concept="mr" id="a1" role="ap">
                      <ref role="mm" node="code" resolve="code" />
                      <node concept="c" id="a2" role="e">
                        <property role="f" value="modules" />
                        <node concept="c" id="a3" role="g">
                          <property role="f" value="a" />
                          <node concept="c" id="a4" role="g">
                            <property role="f" value="a.msd" />
                          </node>
                        </node>
                      </node>
                    </node>
                  </node>
                  <node concept="l" id="l" role="gm">
                    <property role="nn" value="l" />
                    <property role="id" value="l-id" />
                    <node concept="ge" id="lg1" role="lg">
                      <property role="nn" value="l#1" />
                      <property role="id" value="l-generator-id" />
                    </node>
                    <node concept="mr" id="l1" role="ap">
                      <ref role="mm" node="code" resolve="code" />
                      <node concept="c" id="l2" role="e">
                        <property role="f" value="l.mpl" />
                      </node>
                    </node>
                  </node>
                </node>
              </node>
            </model>

            """;

    private static final String MACRO_MODEL = MACRO_MODEL_TEMPLATE.replace("HOME_DEFAULT_PATH", HOME_DEFAULT_PATH);

    @Test
    void readsTheBuildProjectOfTheMpsJsonFixture() throws IOException {
        Path fixture = Path.of("/fixture/mps-json").toAbsolutePath();
        Path buildSolution = fixture.resolve("solutions/com.specificlanguages.json.build");
        ParsedModel model;
        try (InputStream in = getClass().getResourceAsStream("/com.specificlanguages.json.build.mps")) {
            model = ModelXmlParser.parse(in.readAllBytes(), "com.specificlanguages.json.build.mps");
        }

        BuildProject project =
                BuildProjects.read(model, "com.specificlanguages.json.build.mps", buildSolution).get(0);

        assertEquals(
                new NodeReference("r:1044fb59-f691-4b27-8b09-aa9b966feb0e", "2Hp7a1emEW"),
                project.reference());
        assertEquals("com.specificlanguages.json", project.name());
        assertEquals(fixture.resolve("build.xml"), project.antBuildScript());
        assertEquals(
                List.of(new NodeReference("r:874d959d-e3b4-4d04-b931-ca849af130dd", "3IKDaVZmzS6")),
                project.dependencies());
        assertEquals(
                List.of(
                        new ListedModule(
                                new ModuleId("f3f42ddf-d692-4c29-90fb-7360196f01ab"),
                                "com.specificlanguages.json",
                                ListedModuleKind.LANGUAGE,
                                fixture.resolve("languages/com.specificlanguages.json/com.specificlanguages.json.mpl"),
                                List.of()),
                        new ListedModule(
                                new ModuleId("84f0ad52-c7ca-45dd-99c5-9605c96bf808"),
                                "com.specificlanguages.json.build",
                                ListedModuleKind.SOLUTION,
                                buildSolution.resolve("com.specificlanguages.json.build.msd"),
                                List.of())),
                project.listedModules(Map.of()));
        assertNull(project.generatorOptions());
        assertFalse(project.appliesModuleTestsPlugin());
    }

    @Test
    void readsSameModelAndImportedBuildProjectDependenciesWhileIgnoringExternalLayouts() {
        String xml = """
                <model ref="r:00000000-0000-0000-0000-000000000000(deps)">
                  <persistence version="9" />
                  <imports>
                    <import index="ext" ref="r:11111111-1111-1111-1111-111111111111(ext.build)" />
                  </imports>
                  <registry>
                    <language id="798100da-4f0a-421a-b991-71f8c50ce5d2" name="jetbrains.mps.build">
                      <concept id="5617550519002745363" name="BuildProject" index="p">
                        <property id="5204048710541015587" name="internalBaseDirectory" index="ib" />
                        <child id="5617550519002745381" name="dependencies" index="dp" />
                      </concept>
                      <concept id="4993211115183325728" name="BuildProjectDependency" index="pd">
                        <reference id="5617550519002745380" name="script" index="ds" />
                      </concept>
                      <concept id="7181125477683417252" name="BuildExternalLayoutDependency" index="ed">
                        <reference id="7181125477683417255" name="layout" index="el" />
                      </concept>
                    </language>
                    <language id="ceab5195-25ea-4f22-9b92-103b95ca8c0c" name="jetbrains.mps.lang.core">
                      <concept id="1169194658468" name="INamedConcept" index="n">
                        <property id="1169194664001" name="name" index="nn" />
                      </concept>
                    </language>
                  </registry>
                  <node concept="p" id="root">
                    <property role="nn" value="main" />
                    <property role="ib" value="." />
                    <node concept="pd" id="d1" role="dp">
                      <ref role="ds" node="dep1" resolve="dep1" />
                    </node>
                    <node concept="ed" id="d2" role="dp">
                      <ref role="el" to="ext:layout1" resolve="layout1" />
                    </node>
                    <node concept="pd" id="d3" role="dp">
                      <ref role="ds" to="ext:ext1" resolve="ext1" />
                    </node>
                  </node>
                </model>
                """;
        ParsedModel model = ModelXmlParser.parse(xml.getBytes(StandardCharsets.UTF_8), "deps.mps");

        BuildProject project = BuildProjects.read(model, "deps.mps", Path.of("/base")).get(0);

        assertEquals(
                List.of(
                        new NodeReference("r:00000000-0000-0000-0000-000000000000", "dep1"),
                        new NodeReference("r:11111111-1111-1111-1111-111111111111", "ext1")),
                project.dependencies());
    }

    @Test
    void failsOnBuildProjectDependencyWithMissingScriptReference() {
        String xml = """
                <model ref="r:00000000-0000-0000-0000-000000000000(deps)">
                  <persistence version="9" />
                  <registry>
                    <language id="798100da-4f0a-421a-b991-71f8c50ce5d2" name="jetbrains.mps.build">
                      <concept id="5617550519002745363" name="BuildProject" index="p">
                        <property id="5204048710541015587" name="internalBaseDirectory" index="ib" />
                        <child id="5617550519002745381" name="dependencies" index="dp" />
                      </concept>
                      <concept id="4993211115183325728" name="BuildProjectDependency" index="pd">
                        <reference id="5617550519002745380" name="script" index="ds" />
                      </concept>
                    </language>
                    <language id="ceab5195-25ea-4f22-9b92-103b95ca8c0c" name="jetbrains.mps.lang.core">
                      <concept id="1169194658468" name="INamedConcept" index="n">
                        <property id="1169194664001" name="name" index="nn" />
                      </concept>
                    </language>
                  </registry>
                  <node concept="p" id="root">
                    <property role="nn" value="main" />
                    <property role="ib" value="." />
                    <node concept="pd" id="d1" role="dp">
                      <ref role="ds" to="missing:m1" resolve="m1" />
                    </node>
                  </node>
                </model>
                """;
        ParsedModel model = ModelXmlParser.parse(xml.getBytes(StandardCharsets.UTF_8), "deps.mps");

        MpsFileFormatException e = assertThrows(
                MpsFileFormatException.class,
                () -> BuildProjects.read(model, "deps.mps", Path.of("/base")));
        assertTrue(e.getMessage().contains("has no target script"), e.getMessage());
    }

    @Test
    void resolvesModulePathsThroughChainedFolderMacrosWithOverridesTakingPrecedence() {
        ParsedModel model = ModelXmlParser.parse(MACRO_MODEL.getBytes(StandardCharsets.UTF_8), "macros.mps");
        Path root = Path.of("/work").toAbsolutePath();
        Path base = root.resolve("code/build/solution");

        BuildProject project = BuildProjects.read(model, "macros.mps", base).get(0);
        assertEquals(
                List.of(
                        new ListedModule(
                                new ModuleId("a-id"),
                                "a",
                                ListedModuleKind.SOLUTION,
                                root.resolve("code/modules/a/a.msd"),
                                List.of()),
                        new ListedModule(
                                new ModuleId("l-id"),
                                "l",
                                ListedModuleKind.LANGUAGE,
                                root.resolve("code/l.mpl"),
                                List.of(new ModuleId("l-generator-id")))),
                project.listedModules(Map.of()));
        assertEquals(root.resolve("build/generated/build.xml"), project.antBuildScript());
        assertEquals(
                new BuildGeneratorOptions(true, 16, true, false, false), project.generatorOptions());
        assertEquals("11", project.javaLevel());
        assertEquals(true, project.appliesModuleTestsPlugin());

        Path elsewhere = Path.of("/elsewhere").toAbsolutePath();
        assertEquals(
                elsewhere.resolve("code/modules/a/a.msd"),
                project.listedModules(Map.of("home", elsewhere)).get(0).descriptor());
    }

    @Test
    void resolvesMacrosLazilyAndFailsOnlyWhenListedModulesNeedAMissingMacro() {
        ParsedModel model = ModelXmlParser.parse(
                MACRO_MODEL_TEMPLATE.replace("HOME_DEFAULT_PATH", "").getBytes(StandardCharsets.UTF_8), "macros.mps");
        Path root = Path.of("/work").toAbsolutePath();
        Path base = root.resolve("code/build/solution");

        BuildProject project = BuildProjects.read(model, "macros.mps", base).get(0);

        MpsFileFormatException e = assertThrows(
                MpsFileFormatException.class,
                () -> project.listedModules(Map.of()));
        assertTrue(e.getMessage().contains("folder macro home"), e.getMessage());

        Path elsewhere = Path.of("/elsewhere").toAbsolutePath();
        assertEquals(
                elsewhere.resolve("code/modules/a/a.msd"),
                project.listedModules(Map.of("home", elsewhere)).get(0).descriptor());
    }

    @Test
    void rejectsMacroReferencePointingToAnotherModelEvenWithMatchingNodeId() {
        String xml = MACRO_MODEL
                .replace(
                        "<persistence version=\"9\" />",
                        "<persistence version=\"9\" />\n"
                                + "  <imports><import index=\"other\" ref=\"r:99999999-9999-9999-9999-999999999999(other)\" /></imports>")
                .replace(
                        "<ref role=\"mm\" node=\"code\" resolve=\"code\" />",
                        "<ref role=\"mm\" to=\"other:code\" resolve=\"code\" />");
        ParsedModel model = ModelXmlParser.parse(xml.getBytes(StandardCharsets.UTF_8), "macros.mps");

        MpsFileFormatException e = assertThrows(
                MpsFileFormatException.class,
                () -> BuildProjects.read(model, "macros.mps", Path.of("/base")));
        assertTrue(e.getMessage().contains("not a folder macro"), e.getMessage());
    }

    @Test
    void failsEagerlyOnUnsupportedModulePathConcept() {
        String xml = MACRO_MODEL.replace(
                "<node concept=\"mr\" id=\"l1\" role=\"ap\">",
                "<node concept=\"rp\" id=\"l1\" role=\"ap\">");
        ParsedModel model = ModelXmlParser.parse(xml.getBytes(StandardCharsets.UTF_8), "macros.mps");

        MpsFileFormatException e = assertThrows(
                MpsFileFormatException.class,
                () -> BuildProjects.read(model, "macros.mps", Path.of("/base")));
        assertTrue(e.getMessage().contains("unsupported path"), e.getMessage());
    }

    @Test
    void failsOnAModuleWithoutUuid() {
        ParsedModel model = ModelXmlParser.parse(
                MACRO_MODEL.replace("<property role=\"id\" value=\"a-id\" />", "").getBytes(StandardCharsets.UTF_8),
                "macros.mps");

        MpsFileFormatException e = assertThrows(
                MpsFileFormatException.class, () -> BuildProjects.read(model, "macros.mps", Path.of("/base")));
        assertEquals("macros.mps: module a of build project macros has no module ID (uuid)", e.getMessage());
    }

    @Test
    void resolvesAntBuildScriptInProjectRelativeScriptsDir() {
        String xml = MACRO_MODEL
                .replace(
                        "<property role=\"ib\" value=\"../../../build/generated\" />",
                        """
                        <property role="ib" value="../.." />
                        <property role="fn" value="test-testing.xml" />
                        <node concept="b" id="sd" role="sd">
                          <node concept="c" id="sd1" role="e">
                            <property role="f" value=".." />
                            <node concept="c" id="sd2" role="g">
                              <property role="f" value=".." />
                              <node concept="c" id="sd3" role="g">
                                <property role="f" value=".." />
                                <node concept="c" id="sd4" role="g">
                                  <property role="f" value="build" />
                                  <node concept="c" id="sd5" role="g">
                                    <property role="f" value="scripts" />
                                  </node>
                                </node>
                              </node>
                            </node>
                          </node>
                        </node>""");
        ParsedModel model = ModelXmlParser.parse(xml.getBytes(StandardCharsets.UTF_8), "project-scripts.mps");
        Path root = Path.of("/work").toAbsolutePath();
        Path buildSolution = root.resolve("code/languages/org.mpsqa.testing/solutions/org.mpsqa.testing.tests.build");

        BuildProject project = BuildProjects.read(model, "project-scripts.mps", buildSolution).get(0);

        assertEquals(root.resolve("build/scripts/test-testing.xml"), project.antBuildScript());
    }

    @Test
    void failsWhenScriptsDirIsNotProjectRelative() {
        String xml = MACRO_MODEL
                .replace(
                        "<property role=\"ib\" value=\"../../../build/generated\" />",
                        """
                        <property role="ib" value="../../../build/generated" />
                        <node concept="mr" id="sd" role="sd">
                          <ref role="mm" node="code" resolve="code" />
                          <node concept="c" id="sd1" role="e">
                            <property role="f" value="scripts" />
                          </node>
                        </node>""");
        ParsedModel model = ModelXmlParser.parse(xml.getBytes(StandardCharsets.UTF_8), "macro-scripts.mps");
        Path root = Path.of("/work").toAbsolutePath();
        Path base = root.resolve("code/build/solution");

        MpsFileFormatException e = assertThrows(
                MpsFileFormatException.class,
                () -> BuildProjects.read(model, "macro-scripts.mps", base));
        assertTrue(e.getMessage().contains("scripts directory"), e.getMessage());
        assertTrue(e.getMessage().contains("unsupported path"), e.getMessage());
    }

    @Test
    void fallsBackToBaseDirectoryWithCustomFileNameWhenScriptsDirIsAbsent() {
        String xml = MACRO_MODEL.replace(
                "<property role=\"ib\" value=\"../../../build/generated\" />",
                """
                <property role="ib" value="../../../build/generated" />
                <property role="fn" value="custom.xml" />""");
        ParsedModel model = ModelXmlParser.parse(xml.getBytes(StandardCharsets.UTF_8), "no-scripts-dir.mps");
        Path root = Path.of("/work").toAbsolutePath();
        Path base = root.resolve("code/build/solution");

        BuildProject project = BuildProjects.read(model, "no-scripts-dir.mps", base).get(0);

        assertEquals(root.resolve("build/generated/custom.xml"), project.antBuildScript());
    }

    @Test
    void ignoresRootsThatAreNotBuildProjects() {
        String model = """
            <model ref="r:00000000-0000-0000-0000-000000000000(other)">
              <persistence version="9" />
              <registry>
                <language id="ceab5195-25ea-4f22-9b92-103b95ca8c0c" name="jetbrains.mps.lang.core">
                  <concept id="1133920641626" name="BaseConcept" index="b" />
                </language>
              </registry>
              <node concept="b" id="root" />
            </model>
            """;

        assertEquals(
                List.of(),
                BuildProjects.read(
                        ModelXmlParser.parse(model.getBytes(StandardCharsets.UTF_8), "other.mps"),
                        "other.mps",
                        Path.of("/base")));
    }

    @Test
    void readsBuildProjectsFromAFilePerRootModelWithSameModelDependencies(@TempDir Path tempDir) throws IOException {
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
                  <registry>
                    <language id="798100da-4f0a-421a-b991-71f8c50ce5d2" name="jetbrains.mps.build">
                      <concept id="5617550519002745363" name="BuildProject" index="p">
                        <property id="5204048710541015587" name="internalBaseDirectory" index="ib" />
                      </concept>
                    </language>
                    <language id="ceab5195-25ea-4f22-9b92-103b95ca8c0c" name="jetbrains.mps.lang.core">
                      <concept id="1169194658468" name="INamedConcept" index="n">
                        <property id="1169194664001" name="name" index="nn" />
                      </concept>
                    </language>
                  </registry>
                  <node concept="p" id="pMain">
                    <property role="nn" value="main" />
                    <property role="ib" value="." />
                  </node>
                </model>
                """;
        String testsRoot = """
                <model ref="r:00000000-0000-0000-0000-000000000000(build)" content="root">
                  <persistence version="9" />
                  <imports />
                  <registry>
                    <language id="798100da-4f0a-421a-b991-71f8c50ce5d2" name="jetbrains.mps.build">
                      <concept id="5617550519002745363" name="BuildProject" index="bp">
                        <property id="5204048710541015587" name="internalBaseDirectory" index="base" />
                        <property id="4915877860348071612" name="fileName" index="fn" />
                        <child id="6647099934206700656" name="plugins" index="pl" />
                        <child id="5617550519002745381" name="dependencies" index="dp" />
                      </concept>
                      <concept id="4993211115183325728" name="BuildProjectDependency" index="pd">
                        <reference id="5617550519002745380" name="script" index="ds" />
                      </concept>
                    </language>
                    <language id="ceab5195-25ea-4f22-9b92-103b95ca8c0c" name="jetbrains.mps.lang.core">
                      <concept id="1169194658468" name="INamedConcept" index="nc">
                        <property id="1169194664001" name="name" index="nm" />
                      </concept>
                    </language>
                    <language id="3600cb0a-44dd-4a5b-9968-22924406419e" name="jetbrains.mps.build.mps.tests">
                      <concept id="4005526075820600484" name="BuildModuleTestsPlugin" index="tp" />
                    </language>
                  </registry>
                  <node concept="bp" id="pTests">
                    <property role="nm" value="tests" />
                    <property role="base" value="." />
                    <property role="fn" value="tests.xml" />
                    <node concept="tp" id="t1" role="pl" />
                    <node concept="pd" id="d1" role="dp">
                      <ref role="ds" node="pMain" resolve="main" />
                    </node>
                  </node>
                </model>
                """;
        Files.writeString(tempDir.resolve(".model"), header);
        Files.writeString(tempDir.resolve("tests.mpsr"), testsRoot);
        Files.writeString(tempDir.resolve("main.mpsr"), mainRoot);
        ParsedModel model = ModelXmlParser.parse(tempDir);

        List<BuildProject> projects = BuildProjects.read(model, "build", Path.of("/base"));

        assertEquals(2, projects.size());
        assertEquals("main", projects.get(0).name());
        assertFalse(projects.get(0).appliesModuleTestsPlugin());
        assertEquals("tests", projects.get(1).name());
        assertTrue(projects.get(1).appliesModuleTestsPlugin());
        assertEquals(
                List.of(new NodeReference("r:00000000-0000-0000-0000-000000000000", "pMain")),
                projects.get(1).dependencies());
    }
}
