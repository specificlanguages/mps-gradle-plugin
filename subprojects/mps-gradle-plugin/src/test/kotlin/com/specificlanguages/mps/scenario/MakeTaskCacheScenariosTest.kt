package com.specificlanguages.mps.scenario

import com.specificlanguages.mps.scenario.MpsJsonFixture.LANGUAGE
import java.io.File
import java.util.UUID
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicContainer
import org.junit.jupiter.api.TestFactory

class MakeTaskCacheScenariosTest {
    @TestFactory
    fun scenarios(): List<DynamicContainer> =
        listOf(
            cacheScenario("a clean rebuild takes all make tasks from the build cache") {
                mpsProject {
                    solution("a")
                    solution("b", dependsOn = "a")
                    language("l")
                }
                build("generateMain")
                clean()
                expect { fromCache("make_a", "make_b", "make_l", "generateBuildScripts") }
            },
            cacheScenario("editing a model reruns its module and the modules that depend on it") {
                mpsProject {
                    solution("a")
                    solution("b", dependsOn = "a")
                    solution("c", dependsOn = "b")
                    solution("d")
                }
                build("generateMain")
                edit { model("a").touch() }
                expect {
                    rerun("make_a", "make_b", "make_c")
                    upToDate("make_d", "generateBuildScripts")
                }
                edit { model("a").restore() }
                expect {
                    fromCache("make_a", "make_b", "make_c")
                    upToDate("make_d", "generateBuildScripts")
                }
            },
            cacheScenario(
                "an icon in a model root reruns its module and dependents, one elsewhere in the module doesn't"
            ) {
                mpsProject {
                    language("l")
                    solution("a", dependsOn = "l")
                    solution("b")
                }
                build("generateMain")
                edit { moduleFile("l", "models/icons/concept.svg").write("<svg/>") }
                expect {
                    rerun("make_l", "make_a")
                    upToDate("make_b", "generateBuildScripts")
                }
                edit { moduleFile("l", "icons/concept.svg").write("<svg/>") }
                expect { upToDate("make_l", "make_a", "make_b", "generateBuildScripts") }
            },
            cacheScenario("a test build makes its modules after those of the build it uses") {
                mpsProject {
                    language("l")
                    solution("a")
                    testSolution("t", dependsOn = "l")
                }
                build("generateTests") { rerun("make_l", "make_t", "generateBuildScripts") }
                clean()
                expect { fromCache("make_l", "make_t", "generateBuildScripts") }
                verify { projectDir ->
                    assertTrue(projectDir.resolve("solutions/t/test_gen/GeneratedTest.java").isFile)
                }
                edit { model("l").touch() }
                expect {
                    rerun("make_l", "make_t")
                    upToDate("generateBuildScripts")
                }
                edit { model("t").touch() }
                expect {
                    rerun("make_t")
                    upToDate("make_l", "generateBuildScripts")
                }
            },
            cacheScenario(
                "extra output directories are deleted before make, cleaned, cached, and invalidated selectively"
            ) {
                mpsProject {
                    language("doc", uuid = UUID.fromString(FakeMakeWorker.DOC_LANGUAGE_ID))
                    solution("a", usedLanguages = listOf("doc"))
                    solution("b")
                    extraOutputs(
                        """
                        language("${moduleReference("doc")}") { directory("doc_gen") }
                        """
                    )
                }
                build("generateMain")
                verify { projectDir ->
                    assertTrue(projectDir.resolve("solutions/a/doc_gen/Doc.html").isFile)
                }
                clean()
                verify { projectDir ->
                    assertFalse(projectDir.resolve("solutions/a/doc_gen").exists())
                }
                expect { fromCache("make_doc", "make_a", "make_b", "generateBuildScripts") }
                verify { projectDir ->
                    assertTrue(projectDir.resolve("solutions/a/doc_gen/Doc.html").isFile)
                }
                edit {
                    moduleFile("a", "doc_gen/stale.txt").write("stale")
                    model("a").touch()
                }
                expect {
                    rerun("make_a")
                    upToDate("make_doc", "make_b", "generateBuildScripts")
                }
                verify { projectDir ->
                    assertFalse(projectDir.resolve("solutions/a/doc_gen/stale.txt").exists())
                    assertTrue(projectDir.resolve("solutions/a/doc_gen/Doc.html").isFile)
                }
                edit {
                    val buildGradle = projectFile("build.gradle.kts")
                    buildGradle.write(
                        buildGradle
                            .readText()
                            .replace("""directory("doc_gen")""", """directory("doc_gen"); directory("doc_gen2")""")
                    )
                }
                expect {
                    rerun("make_a")
                    upToDate("make_doc", "make_b", "generateBuildScripts")
                }
                clean()
                verify { projectDir ->
                    assertFalse(projectDir.resolve("solutions/a/doc_gen").exists())
                }
            },
        )

    /** The checks of [scenarios] on an MPS project that MPS makes, with checks of what it writes. */
    @TestFactory
    fun mpsJsonMadeByMps(): DynamicContainer =
        cacheScenario("mps-json made by MPS") {
            val makeTasks = arrayOf("make_$LANGUAGE", "make_$LANGUAGE.build.common", "generateBuildScripts")
            fun classes(projectDir: File): Set<String> {
                val classes = projectDir.resolve("${MpsJsonFixture.moduleDirectory(LANGUAGE)}/classes_gen")
                return classes.walkTopDown().filter { it.isFile }.map { it.relativeTo(classes).path }.toSet()
            }
            var madeClasses = emptySet<String>()
            var buildScript = ""

            mpsProject(MpsJsonFixture)
            build("generateMain") { rerun(*makeTasks) }
            verify { projectDir ->
                madeClasses = classes(projectDir)
                buildScript = projectDir.resolve("build.xml").readText()
                // The build script can be taken from the cache in another checkout only if it has no path of this one.
                assertThat(buildScript, not(containsString(projectDir.canonicalFile.parentFile.path)))
                assertThat(buildScript, not(containsString(projectDir.absoluteFile.parentFile.path)))
            }
            edit { projectFile("build.xml").remove() }
            clean()
            expect { fromCache(*makeTasks) }
            verify { projectDir ->
                assertEquals(madeClasses, classes(projectDir))
                assertEquals(buildScript, projectDir.resolve("build.xml").readText())
            }
            edit { moduleFile(LANGUAGE, "icons/new.svg").write("<svg/>") }
            expect { upToDate(*makeTasks) }
            edit { model(LANGUAGE).touch() }
            expect {
                rerun("make_$LANGUAGE")
                upToDate("make_$LANGUAGE.build.common", "generateBuildScripts")
            }
        }
}
