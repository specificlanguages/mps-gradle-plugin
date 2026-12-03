package com.specificlanguages.mps.internal.modulemake

import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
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

    private fun ModuleGraph.unit(taskName: String) = units.single { it.taskName == taskName }

    @Test
    fun `module cycles become one make named after the first module`() {
        val graph = ModuleGraph(
            mapOf(
                "main" to listOf(
                    module("c", dependencies = listOf("b")),
                    module("b", dependencies = listOf("a")),
                    module("a", dependencies = listOf("b", "x")),
                    module("x"),
                )
            )
        )

        assertEquals(listOf("make_x", "make_a_cycle", "make_c"), graph.units.map { it.taskName })
        assertEquals(listOf("a", "b"), graph.unit("make_a_cycle").targets.map { it.name })
        assertEquals(setOf("make_a_cycle", "make_x"), graph.unit("make_c").dependencies.map { it.taskName }.toSet())
        assertEquals(listOf("b", "a", "x"), graph.unit("make_c").closure.map { it.name })
    }

    @Test
    fun `devkits and ext modules get no make but stay in the closure`() {
        val graph = ModuleGraph(
            mapOf(
                "main" to listOf(
                    module("lib", javaCompile = JavaCompile.EXT),
                    module("lang", kind = ModuleKind.LANGUAGE),
                    module("kit", kind = ModuleKind.DEVKIT, javaCompile = JavaCompile.NONE, exportedLanguages = listOf("lang")),
                    module("user", dependencies = listOf("lib"), usedLanguages = listOf("lang")),
                )
            )
        )

        assertEquals(listOf("make_lang", "make_user"), graph.units.map { it.taskName }.sorted())
        assertEquals(setOf("lib", "lang", "kit"), graph.unit("make_user").closure.map { it.name }.toSet())
        assertEquals(listOf("make_lang"), graph.unit("make_user").dependencies.map { it.taskName })
    }

    @Test
    fun `generators belong to the make of their language`() {
        val generator = module("lang.generator", kind = ModuleKind.GENERATOR, dependencies = listOf("runtime"))
        val graph = ModuleGraph(
            mapOf(
                "main" to listOf(
                    module("runtime"),
                    module("lang", kind = ModuleKind.LANGUAGE, generators = listOf(generator)),
                    module("user", usedLanguages = listOf("lang.generator")),
                )
            )
        )

        assertEquals(listOf("make_runtime"), graph.unit("make_lang").dependencies.map { it.taskName })
        assertEquals(setOf("make_lang", "make_runtime"), graph.unit("make_user").dependencies.map { it.taskName }.toSet())
    }

    @Test
    fun `modules generated elsewhere get no make but stay in the closure`() {
        val graph = ModuleGraph(
            mapOf("main" to listOf(module("build"), module("user", dependencies = listOf("build")))),
            generatedElsewhere = setOf("uuid-build"),
        )

        assertEquals(listOf("make_user"), graph.units.map { it.taskName })
        assertEquals(listOf("build"), graph.unit("make_user").closure.map { it.name })
        assertEquals(emptyList<MakeUnit>(), graph.unit("make_user").dependencies)
    }

    @Test
    fun `lists the makes a module generated elsewhere needs`() {
        val graph = ModuleGraph(
            mapOf(
                "main" to listOf(
                    module("plugin.runtime"),
                    module("plugin", kind = ModuleKind.LANGUAGE, dependencies = listOf("plugin.runtime")),
                    module("build", usedLanguages = listOf("plugin")),
                    module("unrelated"),
                )
            ),
            generatedElsewhere = setOf("uuid-build"),
        )

        assertEquals(setOf("make_plugin", "make_plugin.runtime"), graph.makesNeededBy("uuid-build").map { it.taskName }.toSet())
    }

    @Test
    fun `fails on a module in two builds`() {
        val e = assertThrows<IllegalStateException> {
            ModuleGraph(mapOf("one" to listOf(module("a")), "two" to listOf(module("a"))))
        }
        assertThat(e.message, containsString("part of builds one and two"))
    }

    @Test
    fun `fails on a cycle across builds`() {
        val e = assertThrows<IllegalStateException> {
            ModuleGraph(
                mapOf(
                    "one" to listOf(module("a", dependencies = listOf("b"))),
                    "two" to listOf(module("b", dependencies = listOf("a"))),
                )
            )
        }
        assertThat(e.message, containsString("different builds"))
    }
}
