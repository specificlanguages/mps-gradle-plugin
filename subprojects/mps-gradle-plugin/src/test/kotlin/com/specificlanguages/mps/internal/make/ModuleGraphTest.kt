package com.specificlanguages.mps.internal.make

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class ModuleGraphTest {
    @TempDir lateinit var dir: File

    @Test
    fun `the runtime closure follows dependencies transitively, without the roots`() {
        val build = solution("build", "1", dependencies = listOf("2"))
        val runtime = solution("runtime", "2", dependencies = listOf("3"))
        val util = solution("util", "3")
        val unrelated = solution("unrelated", "4")
        val graph = graph(build, runtime, util, unrelated)

        assertEquals(listOf(runtime, util), graph.runtimeClosure(graph.modulesOf(listOf(build))).files())
    }

    @Test
    fun `the runtime closure has the runtimes of used languages, not the languages`() {
        val user = solution("user", "1", usedLanguages = listOf("lang"))
        val lang =
            language(
                "lang",
                "lang",
                runtimes = listOf("rt"),
                extended = listOf("base"),
                generateInto = listOf("target"),
            )
        val base = language("base", "base", runtimes = listOf("base-rt"), extended = listOf("core"))
        val core = language("core", "core", runtimes = listOf("core-rt"))
        val target = language("target", "target", runtimes = listOf("target-rt"))
        val runtimes = listOf("rt", "base-rt", "core-rt", "target-rt").map { solution(it, it) }
        val graph = graph(user, lang, base, core, target, *runtimes.toTypedArray())

        assertEquals(runtimes.sorted(), graph.runtimeClosure(graph.modulesOf(listOf(user))).files())
    }

    @Test
    fun `the runtime closure leaves out design and generate-into dependencies`() {
        val user = solution("user", "1", dependencies = listOf("lang-generator"))
        val lang =
            language("lang", "lang", generateInto = listOf("target"), generatorDesign = listOf("other-generator"))
        val target = language("target", "target")
        val other = language("other", "other")
        val graph = graph(user, lang, target, other)

        assertEquals(listOf(lang), graph.runtimeClosure(graph.modulesOf(listOf(user))).files())
    }

    @Test
    fun `the runtime closure leaves out devkits that export a used language`() {
        val user = solution("user", "1", usedLanguages = listOf("lang"))
        val lang = language("lang", "lang")
        val kit = devkit("kit", "kit", exportedLanguages = listOf("lang"), exportedSolutions = listOf("plan"))
        val plan = solution("plan", "plan")
        val graph = graph(user, lang, kit, plan)

        assertEquals(emptyList<File>(), graph.runtimeClosure(graph.modulesOf(listOf(user))).files())
    }

    @Test
    fun `a devkit needs the solutions it exports and the devkits it extends`() {
        val user = solution("user", "1", dependencies = listOf("kit"))
        val kit = devkit("kit", "kit", exportedSolutions = listOf("plan"), extended = listOf("base-kit"))
        val plan = solution("plan", "plan")
        val baseKit = devkit("base-kit", "base-kit", exportedSolutions = listOf("base-plan"))
        val basePlan = solution("base-plan", "base-plan")
        val graph = graph(user, kit, plan, baseKit, basePlan)

        assertEquals(
            listOf(kit, plan, baseKit, basePlan).sorted(),
            graph.runtimeClosure(graph.modulesOf(listOf(user))).files(),
        )
    }

    @Test
    fun `a language needs the languages it extends, but not the modules that its generators need`() {
        val user = solution("user", "1", dependencies = listOf("lang"))
        val lang =
            language(
                "lang",
                "lang",
                runtimes = listOf("rt"),
                extended = listOf("base"),
                generatorDependencies = listOf("helper"),
                generatorExternalTemplates = listOf("templates-generator"),
            )
        val base = language("base", "base")
        val runtime = solution("rt", "rt")
        val helper = solution("helper", "helper")
        val templates = language("templates", "templates")
        val graph = graph(user, lang, base, runtime, helper, templates)

        assertEquals(listOf(lang, base).sorted(), graph.runtimeClosure(graph.modulesOf(listOf(user))).files())
    }

    @Test
    fun `a generator needs its language, the runtimes of the language, its dependencies and external templates`() {
        val user = solution("user", "1", dependencies = listOf("lang-generator"))
        val lang =
            language(
                "lang",
                "lang",
                runtimes = listOf("rt"),
                extended = listOf("base"),
                generatorDependencies = listOf("helper"),
                generatorExternalTemplates = listOf("templates-generator"),
            )
        val base = language("base", "base")
        val runtime = solution("rt", "rt")
        val helper = solution("helper", "helper")
        val templates = language("templates", "templates", runtimes = listOf("templates-rt"))
        val templatesRuntime = solution("templates-rt", "templates-rt")
        val graph = graph(user, lang, base, runtime, helper, templates, templatesRuntime)

        assertEquals(
            listOf(lang, base, runtime, helper, templates, templatesRuntime).sorted(),
            graph.runtimeClosure(graph.modulesOf(listOf(user))).files(),
        )
    }

    @Test
    fun `closures include the IDs of modules and used languages that the graph doesn't have`() {
        val user = solution("user", "1", dependencies = listOf("jdk"), usedLanguages = listOf("baseLanguage"))
        val graph = graph(user)

        val closure = graph.runtimeClosure(graph.modulesOf(listOf(user)))

        assertEquals(emptyList<File>(), closure.files())
        assertEquals(setOf("jdk", "baseLanguage"), closure.external)
    }

    @Test
    fun `the generation closure has the used languages with their generators and the modules that those need at runtime`() {
        val user = solution("user", "1", usedLanguages = listOf("lang"))
        val lang =
            language(
                "lang",
                "lang",
                runtimes = listOf("rt"),
                generatorDependencies = listOf("generator-rt"),
                generatorUsedLanguages = listOf("target"),
            )
        val runtime = solution("rt", "rt")
        val generatorRuntime = solution("generator-rt", "generator-rt")
        val target = language("target", "target", runtimes = listOf("target-rt"))
        val targetRuntime = solution("target-rt", "target-rt")
        val unrelated = language("unrelated", "unrelated")
        val graph = graph(user, lang, runtime, generatorRuntime, target, targetRuntime, unrelated)

        assertEquals(
            listOf(lang, runtime, generatorRuntime, target, targetRuntime).sorted(),
            graph.generationClosure(graph.modulesOf(listOf(user))).files(),
        )
        assertEquals(listOf(runtime), graph.runtimeClosure(graph.modulesOf(listOf(user))).files())
    }

    @Test
    fun `the generation closure follows extended languages and external templates to the languages they use`() {
        val user = solution("user", "1", usedLanguages = listOf("lang"))
        val lang =
            language(
                "lang",
                "lang",
                extended = listOf("base"),
                generatorExternalTemplates = listOf("templates-generator"),
                generatorUsedLanguages = listOf("mps"),
            )
        val base = language("base", "base", generatorUsedLanguages = listOf("base-target"))
        val baseTarget = language("base-target", "base-target")
        val templates = language("templates", "templates", generatorUsedLanguages = listOf("templates-target"))
        val templatesTarget = language("templates-target", "templates-target")
        val graph = graph(user, lang, base, baseTarget, templates, templatesTarget)

        val closure = graph.generationClosure(graph.modulesOf(listOf(user)))

        assertEquals(listOf(lang, base, baseTarget, templates, templatesTarget).sorted(), closure.files())
        assertEquals(setOf("mps"), closure.external)
    }

    @Test
    fun `the generation closure of a language has the modules that its generators need`() {
        val lang =
            language(
                "lang",
                "lang",
                generatorDependencies = listOf("helper"),
                generatorExternalTemplates = listOf("templates-generator"),
            )
        val helper = solution("helper", "helper")
        val templates = language("templates", "templates")
        val graph = graph(lang, helper, templates)

        assertEquals(listOf(helper, templates).sorted(), graph.generationClosure(graph.modulesOf(listOf(lang))).files())
        assertEquals(emptyList<File>(), graph.runtimeClosure(graph.modulesOf(listOf(lang))).files())
    }

    @Test
    fun `a closure has each module once and never a root`() {
        val build = solution("build", "1", dependencies = listOf("2", "3"))
        val otherBuild = solution("other-build", "2", dependencies = listOf("1", "3"))
        val runtime = solution("runtime", "3")
        val graph = graph(build, otherBuild, runtime)

        assertEquals(listOf(runtime), graph.runtimeClosure(graph.modulesOf(listOf(build, otherBuild))).files())
    }

    @Test
    fun `leaves out descriptors that do not exist`() {
        val missing = dir.resolve("missing/missing.msd")

        assertNull(ModuleGraph.read(listOf(missing)).module(missing))
    }

    private fun graph(vararg descriptors: File) = ModuleGraph.read(descriptors.toList())

    private fun ModuleClosure.files() = modules.map { it.file().toFile() }

    private fun solution(
        name: String,
        id: String,
        dependencies: List<String> = emptyList(),
        usedLanguages: List<String> = emptyList(),
    ): File =
        write(
            "$name/$name.msd",
            """
            <solution name="$name" uuid="$id">
              ${dependencies(dependencies)}
              ${languageVersions(usedLanguages)}
            </solution>
            """,
        )

    /** A language with one generator, whose ID is the language ID followed by `-generator`. */
    private fun language(
        name: String,
        id: String,
        runtimes: List<String> = emptyList(),
        extended: List<String> = emptyList(),
        generateInto: List<String> = emptyList(),
        generatorDependencies: List<String> = emptyList(),
        generatorDesign: List<String> = emptyList(),
        generatorUsedLanguages: List<String> = emptyList(),
        generatorExternalTemplates: List<String> = emptyList(),
    ): File =
        write(
            "$name/$name.mpl",
            """
            <language namespace="$name" uuid="$id">
              <generators>
                <generator namespace="$name.generator" uuid="$id-generator">
                  ${dependencies(generatorDependencies, design = generatorDesign)}
                  ${languageVersions(generatorUsedLanguages)}
                  <external-templates>
                    ${generatorExternalTemplates.joinToString("") { """<generator generatorUID="$it($it)" />""" }}
                  </external-templates>
                </generator>
              </generators>
              ${dependencies(emptyList(), generateInto = generateInto)}
              <runtime>${runtimes.joinToString("") { "<dependency>$it($it)</dependency>" }}</runtime>
              <extendedLanguages>
                ${extended.joinToString("") { "<extendedLanguage>$it($it)</extendedLanguage>" }}
              </extendedLanguages>
            </language>
            """,
        )

    private fun devkit(
        name: String,
        id: String,
        exportedLanguages: List<String> = emptyList(),
        exportedSolutions: List<String> = emptyList(),
        extended: List<String> = emptyList(),
    ): File =
        write(
            "$name/$name.devkit",
            """
            <dev-kit name="$name" uuid="$id">
              <extendedDevKits>
                ${extended.joinToString("") { "<extendedDevKit>$it($it)</extendedDevKit>" }}
              </extendedDevKits>
              ${exportedLanguages.joinToString("") { """<exported-language name="$it($it)" />""" }}
              <exported-solutions>
                ${exportedSolutions.joinToString("") { "<exported-solution>$it($it)</exported-solution>" }}
              </exported-solutions>
            </dev-kit>
            """,
        )

    private fun dependencies(
        ids: List<String>,
        design: List<String> = emptyList(),
        generateInto: List<String> = emptyList(),
    ): String {
        val dependencies = buildList {
            ids.mapTo(this) { "<dependency>$it($it)</dependency>" }
            design.mapTo(this) { """<dependency scope="design">$it($it)</dependency>""" }
            generateInto.mapTo(this) { """<dependency scope="generate-into">$it($it)</dependency>""" }
        }
        return dependencies.joinToString("", "<dependencies>", "</dependencies>")
    }

    private fun languageVersions(ids: List<String>) =
        ids.joinToString("", "<languageVersions>", "</languageVersions>") {
            """<language slang="l:$it:$it" version="0" />"""
        }

    private fun write(path: String, content: String): File {
        val file = dir.resolve(path)
        file.parentFile.mkdirs()
        file.writeText("""<?xml version="1.0" encoding="UTF-8"?>""" + "\n" + content.trimIndent())
        return file
    }
}
