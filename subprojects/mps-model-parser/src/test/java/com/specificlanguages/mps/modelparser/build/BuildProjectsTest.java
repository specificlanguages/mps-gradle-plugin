package com.specificlanguages.mps.modelparser.build;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.specificlanguages.mps.modelparser.ModelXmlParser;
import com.specificlanguages.mps.modelparser.MpsFileFormatException;
import com.specificlanguages.mps.modelparser.ParsedModel;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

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
                    <child id="322010710375956261" name="path" index="ap" />
                  </concept>
                  <concept id="3189788309731840247" name="BuildMps_Solution" index="s" />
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
                BuildProjects.read(model, "com.specificlanguages.json.build.mps", buildSolution, Map.of()).get(0);

        assertEquals("com.specificlanguages.json", project.name());
        assertEquals(fixture.resolve("build.xml"), project.buildFile());
        assertEquals(
                List.of(
                        new BuildModule(
                                "com.specificlanguages.json",
                                BuildModuleKind.LANGUAGE,
                                fixture.resolve("languages/com.specificlanguages.json/com.specificlanguages.json.mpl")),
                        new BuildModule(
                                "com.specificlanguages.json.build",
                                BuildModuleKind.SOLUTION,
                                buildSolution.resolve("com.specificlanguages.json.build.msd"))),
                project.modules());
        assertEquals(Optional.empty(), project.generatorOptions());
        assertEquals(false, project.appliesModuleTestsPlugin());
    }

    @Test
    void resolvesModulePathsThroughChainedFolderMacrosWithOverridesTakingPrecedence() {
        ParsedModel model = ModelXmlParser.parse(MACRO_MODEL.getBytes(StandardCharsets.UTF_8), "macros.mps");
        Path root = Path.of("/work").toAbsolutePath();
        Path base = root.resolve("code/build/solution");

        BuildProject project = BuildProjects.read(model, "macros.mps", base, Map.of()).get(0);
        assertEquals(root.resolve("code/modules/a/a.msd"), project.modules().get(0).descriptor());
        assertEquals(root.resolve("build/generated/build.xml"), project.buildFile());
        assertEquals(
                Optional.of(new BuildGeneratorOptions(true, 16, true, false, false)), project.generatorOptions());
        assertEquals(Optional.of("11"), project.javaLevel());
        assertEquals(true, project.appliesModuleTestsPlugin());
        assertEquals(Map.of("home", root, "code", root.resolve("code")), project.folderMacros());

        Path elsewhere = Path.of("/elsewhere").toAbsolutePath();
        BuildProject overridden = BuildProjects.read(model, "macros.mps", base, Map.of("home", elsewhere)).get(0);
        assertEquals(elsewhere.resolve("code/modules/a/a.msd"), overridden.modules().get(0).descriptor());
    }

    @Test
    void failsOnAMacroWithoutDefaultPathAndValue() {
        ParsedModel model = ModelXmlParser.parse(
                MACRO_MODEL_TEMPLATE.replace("HOME_DEFAULT_PATH", "").getBytes(StandardCharsets.UTF_8), "macros.mps");

        MpsFileFormatException e = assertThrows(
                MpsFileFormatException.class,
                () -> BuildProjects.read(model, "macros.mps", Path.of("/base"), Map.of()));
        assertTrue(e.getMessage().contains("folder macro home"), e.getMessage());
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
                        Path.of("/base"),
                        Map.of()));
    }
}
