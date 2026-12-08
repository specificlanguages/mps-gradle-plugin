package com.specificlanguages.mps.scenario

import com.specificlanguages.mps.scenario.MpsJsonFixture.LANGUAGE
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DynamicContainer
import org.junit.jupiter.api.TestFactory
import java.io.File

class MakeTaskCacheScenariosTest {
    @TestFactory
    fun scenarios(): List<DynamicContainer> = listOf(
        cacheScenario("a clean rebuild takes all make tasks from the build cache") {
            mpsProject { solution("a"); solution("b", dependsOn = "a"); language("l") }
            build("generateMain")
            clean()
            expect { fromCache("make_a", "make_b", "make_l", "generateBuildScripts") }
            alsoWith(configurationCache, isolatedProjects, relocatedCheckout)
        },
        cacheScenario("editing a model reruns its module and the modules that depend on it") {
            mpsProject { solution("a"); solution("b", dependsOn = "a"); solution("c", dependsOn = "b"); solution("d") }
            build("generateMain")
            edit { model("a").touch() }
            expect { rerun("make_a", "make_b", "make_c"); upToDate("make_d", "generateBuildScripts") }
            edit { model("a").restore() }
            expect { fromCache("make_a", "make_b", "make_c"); upToDate("make_d", "generateBuildScripts") }
            alsoWith(configurationCache, isolatedProjects, relocatedCheckout)
        },
        cacheScenario("an icon in a model root reruns its module and dependents, one elsewhere in the module doesn't") {
            mpsProject { language("l"); solution("a", dependsOn = "l"); solution("b") }
            build("generateMain")
            edit { moduleFile("l", "models/icons/concept.svg").write("<svg/>") }
            expect { rerun("make_l", "make_a"); upToDate("make_b", "generateBuildScripts") }
            edit { moduleFile("l", "icons/concept.svg").write("<svg/>") }
            expect { upToDate("make_l", "make_a", "make_b", "generateBuildScripts") }
            alsoWith(configurationCache, isolatedProjects, relocatedCheckout)
        },
    )

    /** The checks of [scenarios] on an MPS project that MPS makes, with checks of what it writes. */
    @TestFactory
    fun mpsJsonMadeByMps(): DynamicContainer = cacheScenario("mps-json made by MPS") {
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
        expect { rerun("make_$LANGUAGE"); upToDate("make_$LANGUAGE.build.common", "generateBuildScripts") }
        // Isolated projects is checked by the scenarios with the fake MPS, which have the same single Gradle project.
        alsoWith(configurationCache, relocatedCheckout)
    }
}
