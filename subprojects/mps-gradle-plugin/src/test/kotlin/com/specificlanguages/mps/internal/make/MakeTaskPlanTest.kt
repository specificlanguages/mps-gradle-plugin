package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.scenario.MpsProjectBuilder
import com.specificlanguages.mps.scenario.MpsProjectBuilder.MpsBuildProject
import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class MakeTaskPlanTest {
    @Test
    fun `reading the module graph and planning the make tasks read each file once`(@TempDir projectDir: File) {
        MpsProjectBuilder()
            .apply {
                language("l")
                solution("a", dependsOn = "l")
                testSolution("t", dependsOn = "a")
            }
            .writeTo(projectDir, projectDir.resolve("build-cache"))
        val reads = mutableMapOf<File, Int>()
        val read: FileReader = { file ->
            reads.merge(file.canonicalFile, 1, Int::plus)
            readFromDisk(file)
        }
        // The main and tests builds share the build solution.
        val buildSolution = projectDir.resolve(MpsProjectBuilder.BUILD_SOLUTION_DESCRIPTOR)
        val builds =
            MpsBuildProject.entries.map {
                ResolvedMpsBuild(it.buildName, buildSolution, projectDir.resolve(it.buildFile))
            }
        val buildSolutions = builds.map { it.buildSolutionDescriptor }
        val mpsBuildProjects = MpsBuildProjects({ emptyMap() }, read)

        val graph = readModuleGraph(buildSolutions, builds, mpsBuildProjects)
        val makeTasks = planModuleCycleMakeTasks(builds, buildSolutions, graph, mpsBuildProjects)
        val buildSolutionMakeTask = planBuildSolutionMakeTask(buildSolutions, graph, mpsBuildProjects)

        assertEquals(
            listOf("languages/l/l.mpl", "solutions/a/a.msd", "solutions/build/build.msd", "solutions/t/t.msd"),
            graph.modules.map { it.file().toFile().relativeTo(projectDir).invariantSeparatorsPath }.sorted(),
        )
        assertEquals(listOf("make_a", "make_l", "make_t"), makeTasks.map { makeTaskName(it.cycle) }.sorted())
        assertEquals(
            listOf("build.xml", "tests.xml"),
            buildSolutionMakeTask.antBuildScripts.map { it.relativeTo(projectDir).path }.sorted(),
        )
        assertEquals(emptyMap<File, Int>(), reads.filterValues { it > 1 })
    }
}
