package com.specificlanguages.mps.internal.modulemake

import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.*
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.File

class BuildModelTest {
    private val fixture = File("etc/test-projects/mps-json").absoluteFile
    private val buildSolution = fixture.resolve("solutions/com.specificlanguages.json.build")

    private fun readFixtureBuildModel(): List<BuildProjectInfo> {
        val modelFile = buildSolution.resolve("models/com.specificlanguages.json.build.mps")
        return readBuildProjects(parseModelXml(modelFile.readBytes(), modelFile.path), modelFile.path, buildSolution, emptyMap())
    }

    @Test
    fun `reads the build project of the mps-json fixture`() {
        val project = readFixtureBuildModel().single()

        assertEquals("com.specificlanguages.json", project.name)
        assertEquals(fixture.resolve("build.xml"), project.buildFile)
        assertEquals(
            listOf(
                BuildModuleEntry(
                    "com.specificlanguages.json", BuildModuleKind.LANGUAGE,
                    fixture.resolve("languages/com.specificlanguages.json/com.specificlanguages.json.mpl"),
                    listOf(BuildFileSet(fixture.resolve("languages/com.specificlanguages.json"), listOf("icons/**"), emptyList())),
                ),
                BuildModuleEntry(
                    "com.specificlanguages.json.build", BuildModuleKind.SOLUTION,
                    buildSolution.resolve("com.specificlanguages.json.build.msd")
                ),
            ),
            project.modules
        )
        assertEquals(GeneratorOptions(), project.generatorOptions, "no generator options in the model means defaults")
        assertEquals(false, project.appliesModuleTestsPlugin)
    }

    @Test
    fun `resolves module paths through chained folder macros, with overrides taking precedence`() {
        val model = parseModelXml(macroModel.toByteArray(), "macros.mps")
        val base = File("/work/code/build/solution")

        val project = readBuildProjects(model, "macros.mps", base, emptyMap()).single()
        assertEquals(File("/work/code/modules/a/a.msd"), project.modules.single().descriptor)
        assertEquals(File("/work/build/generated/build.xml"), project.buildFile)
        assertEquals(
            GeneratorOptions(strict = true, parallelThreads = 16, inplace = true, createStaticRefs = false),
            project.generatorOptions
        )
        assertEquals("11", project.javaLevel)
        assertEquals(true, project.appliesModuleTestsPlugin)

        val overridden = readBuildProjects(model, "macros.mps", base, mapOf("home" to File("/elsewhere"))).single()
        assertEquals(File("/elsewhere/code/modules/a/a.msd"), overridden.modules.single().descriptor)
    }

    @Test
    fun `reads module resources with include and exclude patterns`() {
        val model = parseModelXml(macroModel.toByteArray(), "macros.mps")

        val module = readBuildProjects(model, "macros.mps", File("/work/code/build/solution"), emptyMap()).single().modules.single()
        assertEquals(
            listOf(BuildFileSet(File("/work/code/modules/a"), listOf("icons/**", "resources/**", "extra/**"), listOf("icons/tmp/**"))),
            module.resources
        )
    }

    @Test
    fun `fails on a macro without default path and value`() {
        val model = parseModelXml(macroModelTemplate.replace("HOME_DEFAULT_PATH", "").toByteArray(), "macros.mps")

        val e = assertThrows<MpsFileFormatException> {
            readBuildProjects(model, "macros.mps", File("/base"), emptyMap())
        }
        assertThat(e.message, containsString("folder macro home"))
    }

    @Test
    fun `fails on unsupported persistence`() {
        val e = assertThrows<MpsFileFormatException> {
            parseModelXml(macroModel.replace("<persistence version=\"9\" />", "<persistence version=\"8\" />").toByteArray(), "old.mps")
        }
        assertThat(e.message, allOf(containsString("old.mps"), containsString("version 8")))
    }

    companion object {
        private const val HOME_DEFAULT_PATH = """
          <node concept="b" id="h1" role="d">
            <node concept="c" id="h2" role="e">
              <property role="f" value=".." />
              <node concept="c" id="h3" role="g">
                <property role="f" value=".." />
              </node>
            </node>
          </node>"""

        // A build project with base directory ../../../build/generated (relative to the build solution), macro
        // `home` = <base>/../.. and macro `code` = ${home}/code, and a solution at ${code}/modules/a/a.msd.
        private val macroModelTemplate = """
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
                  <concept id="5248329904287794596" name="BuildInputFiles" index="if">
                    <child id="5248329904287794598" name="dir" index="id" />
                    <child id="5248329904287794679" name="selectors" index="is" />
                  </concept>
                  <concept id="8654221991637384182" name="BuildFileIncludesSelector" index="in">
                    <property id="8654221991637384184" name="pattern" index="ip" />
                  </concept>
                  <concept id="5248329904288051111" name="BuildFileExcludeSelector" index="ex">
                    <property id="5248329904288051112" name="pattern" index="ep" />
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
                  <concept id="5253498789149381388" name="BuildMps_Module" index="mo">
                    <child id="5253498789149547825" name="sources" index="so" />
                  </concept>
                  <concept id="763829979718664966" name="BuildMps_ModuleResources" index="rs">
                    <child id="763829979718664967" name="files" index="rf" />
                  </concept>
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
                    <node concept="rs" id="r1" role="so">
                      <node concept="if" id="r2" role="rf">
                        <node concept="mr" id="r3" role="id">
                          <ref role="mm" node="code" resolve="code" />
                          <node concept="c" id="r4" role="e">
                            <property role="f" value="modules" />
                            <node concept="c" id="r5" role="g">
                              <property role="f" value="a" />
                            </node>
                          </node>
                        </node>
                        <node concept="in" id="r6" role="is">
                          <property role="ip" value="icons/**, resources/**" />
                        </node>
                        <node concept="in" id="r7" role="is">
                          <property role="ip" value="extra/" />
                        </node>
                        <node concept="ex" id="r8" role="is">
                          <property role="ep" value="icons/tmp/**" />
                        </node>
                      </node>
                    </node>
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
        """

        private val macroModel = macroModelTemplate.replace("HOME_DEFAULT_PATH", HOME_DEFAULT_PATH)
    }
}
