package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.modelparser.JavaCompile
import com.specificlanguages.mps.modelparser.JavaFacet
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.ModuleKind
import java.nio.file.Path
import org.gradle.api.GradleException
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class ModuleCycleTest {
    private fun module(
        name: String,
        kind: ModuleKind = ModuleKind.SOLUTION,
        dependencies: List<String> = emptyList(),
        usedLanguages: List<String> = emptyList(),
        generators: List<ModuleDescriptor> = emptyList(),
        javaCompile: JavaCompile? = JavaCompile.MPS,
        exportedLanguages: List<String> = emptyList(),
        exportedSolutions: List<String> = emptyList(),
    ) =
        ModuleDescriptor(
            /* kind = */ kind,
            /* name = */ name,
            /* id = */ "id-$name",
            /* file = */ Path.of("/p/$name/$name.msd"),
            /* dependencies = */ dependencies.map { "id-$it" },
            /* designDependencies = */ emptyList(),
            /* generateIntoDependencies = */ emptyList(),
            /* usedLanguages = */ usedLanguages.map { "id-$it" },
            /* extendedLanguages = */ emptyList(),
            /* runtimes = */ emptyList(),
            /* generators = */ generators,
            /* externalTemplateGenerators = */ emptyList(),
            /* javaFacet = */ javaCompile?.let { JavaFacet(it, null, emptyList()) },
            /* testsFacet = */ null,
            /* plainTextFacet = */ null,
            /* documentationFacet = */ null,
            /* modelRootDirectories = */ emptyList(),
            /* exportedLanguages = */ exportedLanguages.map { "id-$it" },
            /* exportedSolutions = */ exportedSolutions.map { "id-$it" },
            /* extendedDevKits = */ emptyList(),
            /* outputRoot = */ null,
        )

    /** Plans the module cycles of [modulesByBuild] in a graph of those modules. */
    private fun planModuleCycles(
        modulesByBuild: Map<String, List<ModuleDescriptor>>,
        madeElsewhere: Set<String> = emptySet(),
    ) =
        com.specificlanguages.mps.internal.make.planModuleCycles(
            ModuleGraph(modulesByBuild.values.flatten()),
            modulesByBuild,
            madeElsewhere,
        )

    private fun List<ModuleCycle>.cycle(taskName: String) = single { makeTaskName(it) == taskName }

    private fun List<ModuleCycle>.taskNames() = map(::makeTaskName)

    @Test
    fun `module cycles become one make task named after the first module`() {
        val cycles =
            planModuleCycles(
                mapOf(
                    "main" to
                        listOf(
                            module("c", dependencies = listOf("b")),
                            module("b", dependencies = listOf("a")),
                            module("a", dependencies = listOf("b", "x")),
                            module("x"),
                        )
                )
            )

        assertEquals(listOf("make_x", "make_a_cycle", "make_c"), cycles.taskNames())
        assertEquals(listOf("a", "b"), cycles.cycle("make_a_cycle").modules.map { it.name() })
        assertEquals(setOf("make_a_cycle", "make_x"), cycles.cycle("make_c").cyclesBefore.taskNames().toSet())
        assertEquals(listOf("b", "a", "x"), cycles.cycle("make_c").dependencies.map { it.name() })
    }

    @Test
    fun `devkits and ext modules get no make task but are loaded`() {
        val cycles =
            planModuleCycles(
                mapOf(
                    "main" to
                        listOf(
                            module("lib", javaCompile = JavaCompile.EXT),
                            module("lang", kind = ModuleKind.LANGUAGE),
                            module(
                                "kit",
                                kind = ModuleKind.DEVKIT,
                                javaCompile = null,
                                exportedLanguages = listOf("lang"),
                            ),
                            // The devkit is loaded because the descriptor of user refers to it.
                            module("user", dependencies = listOf("lib", "kit"), usedLanguages = listOf("lang")),
                        )
                )
            )

        assertEquals(listOf("make_lang", "make_user"), cycles.taskNames().sorted())
        assertEquals(setOf("lib", "lang", "kit"), cycles.cycle("make_user").dependencies.map { it.name() }.toSet())
        assertEquals(listOf("make_lang"), cycles.cycle("make_user").cyclesBefore.taskNames())
    }

    @Test
    fun `modules without a facet that MPS generates into get no make task unless one of their generators has one`() {
        val generator = module("lang.generator", kind = ModuleKind.GENERATOR)
        val cycles =
            planModuleCycles(
                mapOf(
                    "main" to
                        listOf(
                            module("plain", javaCompile = null),
                            module(
                                "lang",
                                kind = ModuleKind.LANGUAGE,
                                javaCompile = null,
                                generators = listOf(generator),
                            ),
                            module("user", dependencies = listOf("plain"), usedLanguages = listOf("lang")),
                        )
                )
            )

        assertEquals(listOf("make_lang", "make_user"), cycles.taskNames().sorted())
        assertEquals(setOf("plain", "lang"), cycles.cycle("make_user").dependencies.map { it.name() }.toSet())
    }

    @Test
    fun `generators belong to the make task of their language`() {
        val generator = module("lang.generator", kind = ModuleKind.GENERATOR, dependencies = listOf("runtime"))
        val cycles =
            planModuleCycles(
                mapOf(
                    "main" to
                        listOf(
                            module("runtime"),
                            module("lang", kind = ModuleKind.LANGUAGE, generators = listOf(generator)),
                            module("user", usedLanguages = listOf("lang.generator")),
                        )
                )
            )

        assertEquals(listOf("make_runtime"), cycles.cycle("make_lang").cyclesBefore.taskNames())
        assertEquals(setOf("make_lang", "make_runtime"), cycles.cycle("make_user").cyclesBefore.taskNames().toSet())
    }

    @Test
    fun `modules made elsewhere belong to no cycle, and make tasks that load them say so`() {
        val cycles =
            planModuleCycles(
                mapOf(
                    "main" to
                        listOf(
                            module("build", dependencies = listOf("lang")),
                            module("lang", kind = ModuleKind.LANGUAGE),
                            module("user", dependencies = listOf("build")),
                        )
                ),
                madeElsewhere = setOf("id-build"),
            )

        assertEquals(listOf("make_lang", "make_user"), cycles.taskNames().sorted())
        assertFalse(cycles.cycle("make_lang").loadsModulesMadeElsewhere)
        assertTrue(cycles.cycle("make_user").loadsModulesMadeElsewhere)
    }

    @Test
    fun `make tasks don't load devkits that export a language that their modules use`() {
        val cycles =
            planModuleCycles(
                mapOf(
                    "main" to
                        listOf(
                            module("lang", kind = ModuleKind.LANGUAGE),
                            module("user", usedLanguages = listOf("lang")),
                            module(
                                "kit",
                                kind = ModuleKind.DEVKIT,
                                javaCompile = null,
                                exportedLanguages = listOf("lang"),
                                exportedSolutions = listOf("plan"),
                            ),
                            module("plan"),
                        )
                )
            )

        assertEquals(listOf("make_lang", "make_plan", "make_user"), cycles.taskNames().sorted())
        assertEquals(setOf("lang"), cycles.cycle("make_user").dependencies.map { it.name() }.toSet())
    }

    @Test
    fun `fails on a module in two builds`() {
        val e =
            assertThrows<GradleException> {
                planModuleCycles(mapOf("one" to listOf(module("a")), "two" to listOf(module("a"))))
            }
        assertThat(e.message, containsString("part of builds one and two"))
    }

    @Test
    fun `fails on a cycle across builds`() {
        val e =
            assertThrows<GradleException> {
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
