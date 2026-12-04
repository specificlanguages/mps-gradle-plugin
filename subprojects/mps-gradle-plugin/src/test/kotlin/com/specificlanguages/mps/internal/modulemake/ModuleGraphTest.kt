package com.specificlanguages.mps.internal.modulemake

import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.File

class ModuleGraphTest {
    private fun module(
        name: String,
        kind: ModuleKind = ModuleKind.SOLUTION,
        dependencies: List<String> = emptyList(),
        usedLanguages: List<String> = emptyList(),
        generators: List<ModuleDescriptor> = emptyList(),
        javaCompile: JavaCompile = JavaCompile.MPS,
        exportedLanguages: List<String> = emptyList(),
    ) = ModuleDescriptor(
        kind = kind, name = name, uuid = "uuid-$name", file = File("/p/$name/$name.msd"),
        dependencies = dependencies.map { "uuid-$it" }, usedLanguages = usedLanguages.map { "uuid-$it" },
        generators = generators, javaCompile = javaCompile, exportedLanguages = exportedLanguages.map { "uuid-$it" },
    )

    private fun List<ModuleCycle>.cycle(taskName: String) = single { it.taskName == taskName }

    @Test
    fun `module cycles become one make named after the first module`() {
        val graph = planModuleCycles(
            mapOf(
                "main" to listOf(
                    module("c", dependencies = listOf("b")),
                    module("b", dependencies = listOf("a")),
                    module("a", dependencies = listOf("b", "x")),
                    module("x"),
                )
            )
        )

        assertEquals(listOf("make_x", "make_a_cycle", "make_c"), graph.map { it.taskName })
        assertEquals(listOf("a", "b"), graph.cycle("make_a_cycle").targets.map { it.name })
        assertEquals(setOf("make_a_cycle", "make_x"), graph.cycle("make_c").dependencies.map { it.taskName }.toSet())
        assertEquals(listOf("b", "a", "x"), graph.cycle("make_c").closure.map { it.name })
    }

    @Test
    fun `devkits and ext modules get no make but stay in the closure`() {
        val graph = planModuleCycles(
            mapOf(
                "main" to listOf(
                    module("lib", javaCompile = JavaCompile.EXT),
                    module("lang", kind = ModuleKind.LANGUAGE),
                    module("kit", kind = ModuleKind.DEVKIT, javaCompile = JavaCompile.NONE, exportedLanguages = listOf("lang")),
                    module("user", dependencies = listOf("lib"), usedLanguages = listOf("lang")),
                )
            )
        )

        assertEquals(listOf("make_lang", "make_user"), graph.map { it.taskName }.sorted())
        assertEquals(setOf("lib", "lang", "kit"), graph.cycle("make_user").closure.map { it.name }.toSet())
        assertEquals(listOf("make_lang"), graph.cycle("make_user").dependencies.map { it.taskName })
    }

    @Test
    fun `generators belong to the make of their language`() {
        val generator = module("lang.generator", kind = ModuleKind.GENERATOR, dependencies = listOf("runtime"))
        val graph = planModuleCycles(
            mapOf(
                "main" to listOf(
                    module("runtime"),
                    module("lang", kind = ModuleKind.LANGUAGE, generators = listOf(generator)),
                    module("user", usedLanguages = listOf("lang.generator")),
                )
            )
        )

        assertEquals(listOf("make_runtime"), graph.cycle("make_lang").dependencies.map { it.taskName })
        assertEquals(setOf("make_lang", "make_runtime"), graph.cycle("make_user").dependencies.map { it.taskName }.toSet())
    }

    @Test
    fun `fails when a module of a build needs a module of the MPS project that no build lists`() {
        val e = assertThrows<GradleException> {
            planModuleCycles(
                mapOf("main" to listOf(module("lang", kind = ModuleKind.LANGUAGE, dependencies = listOf("util")))),
                projectModules = listOf(module("util")),
            )
        }
        assertThat(e.message, containsString("Module lang of build main needs util"))
    }

    @Test
    fun `modules of a build may use languages of devkits of the MPS project that no build lists`() {
        val graph = planModuleCycles(
            mapOf(
                "main" to listOf(
                    module("lang", kind = ModuleKind.LANGUAGE),
                    module("user", usedLanguages = listOf("lang")),
                )
            ),
            projectModules = listOf(
                module("kit", kind = ModuleKind.DEVKIT, javaCompile = JavaCompile.NONE, exportedLanguages = listOf("lang"))
                    .copy(exportedSolutions = listOf("uuid-plan")),
                module("plan"),
            ),
        )

        assertEquals(listOf("make_lang", "make_user"), graph.map { it.taskName }.sorted())
        assertEquals(setOf("lang", "kit", "plan"), graph.cycle("make_user").closure.map { it.name }.toSet())
    }

    @Test
    fun `fails on a module in two builds`() {
        val e = assertThrows<GradleException> {
            planModuleCycles(mapOf("one" to listOf(module("a")), "two" to listOf(module("a"))))
        }
        assertThat(e.message, containsString("part of builds one and two"))
    }

    @Test
    fun `fails on a cycle across builds`() {
        val e = assertThrows<GradleException> {
            planModuleCycles(
                mapOf(
                    "one" to listOf(module("a", dependencies = listOf("b"))),
                    "two" to listOf(module("b", dependencies = listOf("a"))),
                )
            )
        }
        assertThat(e.message, containsString("different builds"))
    }
}
