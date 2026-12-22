package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.modelparser.Generator
import com.specificlanguages.mps.modelparser.ModuleDescriptor
import com.specificlanguages.mps.modelparser.ModuleId
import java.io.File
import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class ModuleGraphTest {
    @TempDir lateinit var dir: File

    private val modules
        get() = TestModules(dir)

    @Test
    fun `the runtime closure follows dependencies transitively, without the roots`() {
        val build = modules.solution("build", "1", dependencies = listOf("2"))
        val runtime = modules.solution("runtime", "2", dependencies = listOf("3"))
        val util = modules.solution("util", "3")
        val unrelated = modules.solution("unrelated", "4")
        val graph = graph(build, runtime, util, unrelated)

        assertEquals(listOf(runtime, util), graph.runtimeClosure(graph.modulesOf(listOf(build))).files())
    }

    @Test
    fun `the runtime closure has the runtimes of used languages, not the languages`() {
        val user = modules.solution("user", "1", usedLanguages = listOf("lang"))
        val lang =
            modules.language(
                "lang",
                "lang",
                dependencies = listOf("dep-lang"),
                runtimes = listOf("rt"),
                extended = listOf("base"),
                generateInto = listOf("target"),
            )
        val depLang = modules.language("dep-lang", "dep-lang", runtimes = listOf("dep-lang-rt"))
        val depLangRuntime = modules.solution("dep-lang-rt", "dep-lang-rt")
        val base = modules.language("base", "base", runtimes = listOf("base-rt"), extended = listOf("core"))
        val core = modules.language("core", "core", runtimes = listOf("core-rt"))
        val target = modules.language("target", "target", runtimes = listOf("target-rt"))
        val runtimes = listOf("rt", "base-rt", "core-rt", "target-rt").map { modules.solution(it, it) }
        val graph = graph(user, lang, depLang, depLangRuntime, base, core, target, *runtimes.toTypedArray())

        assertEquals(runtimes.sorted(), graph.runtimeClosure(graph.modulesOf(listOf(user))).files())
    }

    @Test
    fun `the runtime closure leaves out design and generate-into dependencies`() {
        val user = modules.solution("user", "1", dependencies = listOf("lang-generator"))
        val lang =
            modules.language(
                "lang",
                "lang",
                generateInto = listOf("target"),
                generatorDesign = listOf("other-generator"),
            )
        val target = modules.language("target", "target")
        val other = modules.language("other", "other")
        val graph = graph(user, lang, target, other)

        assertEquals(listOf(lang), graph.runtimeClosure(graph.modulesOf(listOf(user))).files())
    }

    @Test
    fun `a dependency with both default and non-runtime scope stays in the runtime closure`() {
        val lang =
            modules.language(
                "lang",
                "lang",
                dependencies = listOf("shared-target"),
                generateInto = listOf("shared-target", "only-target"),
                generatorDependencies = listOf("shared-design"),
                generatorDesign = listOf("shared-design", "only-design"),
            )
        val sharedTarget = modules.language("shared-target", "shared-target", generator = false)
        val onlyTarget = modules.language("only-target", "only-target", generator = false)
        val sharedDesign = modules.solution("shared-design", "shared-design")
        val onlyDesign = modules.solution("only-design", "only-design")
        val graph = graph(lang, sharedTarget, onlyTarget, sharedDesign, onlyDesign)

        val language = listOfNotNull(graph.module(ModuleId("lang")))
        val generator = listOfNotNull(graph.module(ModuleId("lang-generator")))

        assertEquals(listOf(sharedTarget), graph.runtimeClosure(language).files())
        assertEquals(
            listOf(lang, sharedDesign, sharedTarget).sorted(),
            graph.runtimeClosure(generator).files(),
        )
        val makeOrder = MakeOrder(graph)
        assertEquals(ids("shared-target", "only-target"), makeOrder.reachableFrom(ids("lang")))
        assertEquals(
            ids("lang", "shared-target", "only-target", "shared-design", "only-design"),
            makeOrder.reachableFrom(ids("lang-generator")),
        )

        val descriptors =
            mapOf(
                ModuleId("lang") to lang,
                ModuleId("lang-generator") to lang,
                ModuleId("shared-target") to sharedTarget,
                ModuleId("only-target") to onlyTarget,
                ModuleId("shared-design") to sharedDesign,
                ModuleId("only-design") to onlyDesign,
            )
        val reached = reader().reachableGraph(generator, descriptors)
        assertEquals(
            ids("lang", "lang-generator", "shared-target", "only-target", "shared-design", "only-design"),
            reached.modules.map { it.id() }.toSet(),
        )
    }

    @Test
    fun `the runtime closure keeps dependencies with explicit default, extends and unknown scopes`() {
        val user =
            modules.solution(
                "user",
                "user",
                scopedDependencies =
                    mapOf(
                        ModuleDescriptor.SCOPE_DEFAULT to listOf("explicit-default"),
                        ModuleDescriptor.SCOPE_EXTENDS to listOf("extended"),
                        "custom" to listOf("custom"),
                    ),
            )
        val explicitDefault = modules.solution("explicit-default")
        val extended = modules.solution("extended")
        val custom = modules.solution("custom")
        val graph = graph(user, explicitDefault, extended, custom)

        assertEquals(
            listOf(explicitDefault, extended, custom).sorted(),
            graph.runtimeClosure(graph.modulesOf(listOf(user))).files(),
        )
        assertEquals(ids("explicit-default", "extended", "custom"), MakeOrder(graph).reachableFrom(ids("user")))
    }

    @Test
    fun `the runtime closure leaves out devkits that export a used language`() {
        val user = modules.solution("user", "1", usedLanguages = listOf("lang"))
        val lang = modules.language("lang", "lang")
        val kit = modules.devkit("kit", "kit", exportedLanguages = listOf("lang"), exportedSolutions = listOf("plan"))
        val plan = modules.solution("plan", "plan")
        val graph = graph(user, lang, kit, plan)

        assertEquals(emptyList<File>(), graph.runtimeClosure(graph.modulesOf(listOf(user))).files())
    }

    @Test
    fun `a devkit needs the solutions it exports and the devkits it extends`() {
        val user = modules.solution("user", "1", dependencies = listOf("kit"))
        val kit = modules.devkit("kit", "kit", exportedSolutions = listOf("plan"), extended = listOf("base-kit"))
        val plan = modules.solution("plan", "plan")
        val baseKit = modules.devkit("base-kit", "base-kit", exportedSolutions = listOf("base-plan"))
        val basePlan = modules.solution("base-plan", "base-plan")
        val graph = graph(user, kit, plan, baseKit, basePlan)

        assertEquals(
            listOf(kit, plan, baseKit, basePlan).sorted(),
            graph.runtimeClosure(graph.modulesOf(listOf(user))).files(),
        )
        assertEquals(ids("kit", "plan", "base-kit", "base-plan"), MakeOrder(graph).reachableFrom(ids("1")))
    }

    @Test
    fun `a language needs the languages it extends, but not the modules that its generators need`() {
        val user = modules.solution("user", "1", dependencies = listOf("lang"))
        val lang =
            modules.language(
                "lang",
                "lang",
                runtimes = listOf("rt"),
                extended = listOf("base"),
                generatorDependencies = listOf("helper"),
                generatorExternalTemplates = listOf("templates-generator"),
            )
        val base = modules.language("base", "base")
        val runtime = modules.solution("rt", "rt")
        val helper = modules.solution("helper", "helper")
        val templates = modules.language("templates", "templates")
        val graph = graph(user, lang, base, runtime, helper, templates)

        assertEquals(listOf(lang, base).sorted(), graph.runtimeClosure(graph.modulesOf(listOf(user))).files())
    }

    @Test
    fun `a generator needs its language, the runtimes of the language, its dependencies and external templates`() {
        val user = modules.solution("user", "1", dependencies = listOf("lang-generator"))
        val lang =
            modules.language(
                "lang",
                "lang",
                runtimes = listOf("rt"),
                extended = listOf("base"),
                generatorDependencies = listOf("helper"),
                generatorExternalTemplates = listOf("templates-generator"),
            )
        val base = modules.language("base", "base")
        val runtime = modules.solution("rt", "rt")
        val helper = modules.solution("helper", "helper")
        val templates = modules.language("templates", "templates", runtimes = listOf("templates-rt"))
        val templatesRuntime = modules.solution("templates-rt", "templates-rt")
        val graph = graph(user, lang, base, runtime, helper, templates, templatesRuntime)

        assertEquals(
            listOf(lang, base, runtime, helper, templates, templatesRuntime).sorted(),
            graph.runtimeClosure(graph.modulesOf(listOf(user))).files(),
        )
    }

    @Test
    fun `languages that models engage on generation count like used languages`() {
        val user = modules.solution("user")
        modules.model(user, "user.main", engaged = listOf("engaged"))
        val engaged = modules.language("engaged", runtimes = listOf("rt"), generatorDependencies = listOf("helper"))
        val runtime = modules.solution("rt")
        val helper = modules.solution("helper")
        val graph = graph(user, engaged, runtime, helper)
        val users = graph.modulesOf(listOf(user))

        assertEquals(listOf(runtime), graph.runtimeClosure(users).files())
        assertEquals(listOf(engaged, runtime, helper).sorted(), graph.generationClosure(users).files())
        assertEquals(listOf(ModuleId("engaged-generator")), graph.generationClosure(users).generators())
        assertEquals(ids("engaged", "engaged-generator", "rt", "helper"), MakeOrder(graph).reachableFrom(ids("user")))
    }

    @Test
    fun `generation closure follows languages that a used language's generator engages`() {
        val user = modules.solution("user", usedLanguages = listOf("lang"))
        val lang = modules.language("lang", generatorEngagedLanguages = listOf("engaged"))
        val engaged = modules.language("engaged")
        val graph = graph(user, lang, engaged)

        val closure = graph.generationClosure(graph.modulesOf(listOf(user)))
        assertEquals(listOf(lang, engaged).sorted(), closure.files())
        assertEquals(
            setOf(ModuleId("lang-generator"), ModuleId("engaged-generator")),
            closure.generators().toSet(),
        )
    }

    @Test
    fun `closures include the IDs of modules and used languages that the graph doesn't have`() {
        val user = modules.solution("user", "1", dependencies = listOf("jdk"), usedLanguages = listOf("baseLanguage"))
        val graph = graph(user)

        val closure = graph.runtimeClosure(graph.modulesOf(listOf(user)))

        assertEquals(emptyList<File>(), closure.files())
        assertEquals(ids("jdk", "baseLanguage"), closure.external)
    }

    @Test
    fun `the generation closure has the used languages with their generators and the modules that those need at runtime`() {
        val user = modules.solution("user", "1", usedLanguages = listOf("lang"))
        val lang =
            modules.language(
                "lang",
                "lang",
                runtimes = listOf("rt"),
                generatorDependencies = listOf("generator-rt"),
                generatorUsedLanguages = listOf("target"),
            )
        val runtime = modules.solution("rt", "rt")
        val generatorRuntime = modules.solution("generator-rt", "generator-rt")
        val target = modules.language("target", "target", runtimes = listOf("target-rt"))
        val targetRuntime = modules.solution("target-rt", "target-rt")
        val unrelated = modules.language("unrelated", "unrelated")
        val graph = graph(user, lang, runtime, generatorRuntime, target, targetRuntime, unrelated)

        assertEquals(
            listOf(lang, runtime, generatorRuntime, target, targetRuntime).sorted(),
            graph.generationClosure(graph.modulesOf(listOf(user))).files(),
        )
        assertEquals(listOf(runtime), graph.runtimeClosure(graph.modulesOf(listOf(user))).files())
    }

    @Test
    fun `the generation closure follows extended languages and external templates to the languages they use`() {
        val user = modules.solution("user", "1", usedLanguages = listOf("lang"))
        val lang =
            modules.language(
                "lang",
                "lang",
                extended = listOf("base"),
                generatorExternalTemplates = listOf("templates-generator"),
                generatorUsedLanguages = listOf("mps"),
            )
        val base = modules.language("base", "base", generatorUsedLanguages = listOf("base-target"))
        val baseTarget = modules.language("base-target", "base-target")
        val templates = modules.language("templates", "templates", generatorUsedLanguages = listOf("templates-target"))
        val templatesTarget = modules.language("templates-target", "templates-target")
        val graph = graph(user, lang, base, baseTarget, templates, templatesTarget)

        val closure = graph.generationClosure(graph.modulesOf(listOf(user)))

        assertEquals(listOf(lang, base, baseTarget, templates, templatesTarget).sorted(), closure.files())
        assertEquals(ids("mps"), closure.external)
    }

    @Test
    fun `the generation closure of a generator has the modules that it needs, that of its language doesn't`() {
        val lang =
            modules.language(
                "lang",
                "lang",
                generatorDependencies = listOf("helper"),
                generatorExternalTemplates = listOf("templates-generator"),
            )
        val helper = modules.solution("helper", "helper")
        val templates = modules.language("templates", "templates")
        val graph = graph(lang, helper, templates)

        val language = listOfNotNull(graph.module(lang))
        val generator = listOfNotNull(graph.module(ModuleId("lang-generator")))

        assertEquals(listOf(lang, helper, templates).sorted(), graph.generationClosure(generator).files())
        assertEquals(listOf(ModuleId("templates-generator")), graph.generationClosure(generator).generators())
        assertEquals(emptyList<File>(), graph.generationClosure(language).files())
        assertEquals(emptyList<File>(), graph.runtimeClosure(language).files())
    }

    @Test
    fun `a module is made after the languages it uses, their generators and runtimes, a generator after its language`() {
        val user = modules.solution("user", "user", usedLanguages = listOf("lang"))
        val lang =
            modules.language("lang", "lang", generator = false, runtimes = listOf("rt"), extended = listOf("base"))
        val base = modules.language("base", "base", generator = false, runtimes = listOf("base-rt"))
        // A runtime written in its own language, which makes no cycle with a language without generators.
        val rt = modules.solution("rt", "rt", usedLanguages = listOf("lang"))
        val baseRt = modules.solution("base-rt", "base-rt")
        // MPS counts the runtimes of a language as dependencies of its generators.
        val generated = modules.language("generated", "generated", runtimes = listOf("generated-rt"))
        val generatedRt = modules.solution("generated-rt", "generated-rt")
        val graph = graph(user, lang, base, rt, baseRt, generated, generatedRt)

        val makeOrder = MakeOrder(graph)
        assertEquals(ids("lang", "base", "rt", "base-rt"), makeOrder.reachableFrom(ids("user")))
        assertEquals(ids("base"), makeOrder.reachableFrom(ids("lang")))
        assertEquals(ids("lang", "base", "base-rt"), makeOrder.reachableFrom(ids("rt")))
        assertEquals(emptySet<ModuleId>(), makeOrder.reachableFrom(ids("generated")))
        assertEquals(ids("generated", "generated-rt"), makeOrder.reachableFrom(ids("generated-generator")))
    }

    @Test
    fun `a generator is made after its dependencies of every scope and the generators whose templates it uses`() {
        val lang =
            modules.language(
                "lang",
                generateInto = listOf("target"),
                generatorDesign = listOf("design"),
                generatorExternalTemplates = listOf("templates-generator"),
            )
        val graph =
            graph(
                lang,
                modules.language("target", generator = false),
                modules.solution("design"),
                modules.language("templates", generator = true),
            )

        val makeOrder = MakeOrder(graph)
        assertEquals(ids("target"), makeOrder.reachableFrom(ids("lang")))
        assertEquals(
            ids("lang", "target", "design", "templates", "templates-generator"),
            makeOrder.reachableFrom(ids("lang-generator")),
        )
    }

    @Test
    fun `a closure has each module once and never a root`() {
        val build = modules.solution("build", "1", dependencies = listOf("2", "3"))
        val otherBuild = modules.solution("other-build", "2", dependencies = listOf("1", "3"))
        val runtime = modules.solution("runtime", "3")
        val graph = graph(build, otherBuild, runtime)

        assertEquals(listOf(runtime), graph.runtimeClosure(graph.modulesOf(listOf(build, otherBuild))).files())
    }

    @Test
    fun `leaves out descriptors that do not exist`() {
        val missing = dir.resolve("missing/missing.msd")

        assertEquals(emptyList<ModuleDescriptor>(), reader().modules(listOf(missing)))
    }

    @Test
    fun `the runtime closure has the devkits that models use and the solutions they export`() {
        val user = modules.solution("user", "1")
        modules.model(user, "user.main", devKits = listOf("kit"))
        val kit = modules.devkit("kit", "kit", exportedSolutions = listOf("plan"), extended = listOf("base-kit"))
        val plan = modules.solution("plan", "plan")
        val baseKit = modules.devkit("base-kit", "base-kit", exportedSolutions = listOf("base-plan"))
        val basePlan = modules.solution("base-plan", "base-plan")
        val graph = graph(user, kit, plan, baseKit, basePlan)

        assertEquals(
            listOf(baseKit, basePlan, kit, plan).sorted(),
            graph.runtimeClosure(graph.modulesOf(listOf(user))).files(),
        )
    }

    @Test
    fun `a module is made after the devkits that its models use and the solutions they export`() {
        val user = modules.solution("user", "1")
        modules.model(user, "user.main", devKits = listOf("kit"))
        val kit = modules.devkit("kit", "kit", exportedSolutions = listOf("plan"))
        val plan = modules.solution("plan", "plan")
        val graph = graph(user, kit, plan)

        val makeOrder = MakeOrder(graph)
        assertEquals(ids("kit", "plan"), makeOrder.reachableFrom(ids("1")))
        assertEquals(listOf("plan", "kit", "1").map { listOf(ModuleId(it)) }, makeOrder.stronglyConnectedComponents())
    }

    @Test
    fun `used languages come from the descriptor, the models and the devkits that models use`() {
        val user = modules.solution("user", "1", usedLanguages = listOf("declared"))
        modules.model(user, "user.main", languages = listOf("model-used"), devKits = listOf("kit"))
        val kit = modules.devkit("kit", "kit", exportedLanguages = listOf("exported"), extended = listOf("base-kit"))
        val baseKit = modules.devkit("base-kit", "base-kit", exportedLanguages = listOf("base-exported"))
        val languages =
            listOf("declared", "model-used", "exported", "base-exported").map {
                modules.language(it, it, generator = false, runtimes = listOf("$it-rt"))
            }
        val runtimes = listOf("declared", "model-used", "exported", "base-exported").map { modules.solution("$it-rt") }
        val graph = graph(user, kit, baseKit, *languages.toTypedArray(), *runtimes.toTypedArray())

        assertEquals(
            (listOf(baseKit, kit) + runtimes).sorted(),
            graph.runtimeClosure(graph.modulesOf(listOf(user))).files(),
        )
        assertEquals(
            (listOf(baseKit, kit) + languages + runtimes).sorted(),
            graph.generationClosure(graph.modulesOf(listOf(user))).files(),
        )
        assertEquals(
            ids("kit", "base-kit") +
                ids(
                    *listOf("declared", "model-used", "exported", "base-exported")
                        .flatMap { listOf(it, "$it-rt") }
                        .toTypedArray()
                ),
            MakeOrder(graph).reachableFrom(ids("1")),
        )
    }

    @Test
    fun `the languages of models in the file-per-root persistence count`() {
        val user = modules.solution("user", "1")
        dir.resolve("user/models/user.main/.model").apply {
            parentFile.mkdirs()
            writeText(
                """
                <model ref="r:user.main(user.main)" content="header">
                  <persistence version="9" />
                  <attribute name="content" value="header" />
                  <languages><devkit ref="kit(kit)" /></languages>
                </model>
                """
                    .trimIndent()
            )
        }
        val kit = modules.devkit("kit", "kit")
        val graph = graph(user, kit)

        assertEquals(listOf(kit), graph.runtimeClosure(graph.modulesOf(listOf(user))).files())
    }

    @Test
    fun `a file-per-root model directly at a model root counts`() {
        val user = modules.solution("user", "1")
        dir.resolve("user/models/.model").apply {
            parentFile.mkdirs()
            writeText(
                """
                <model ref="r:user.main(user.main)" content="header">
                  <persistence version="9" />
                  <languages><devkit ref="kit(kit)" /></languages>
                </model>
                """
                    .trimIndent()
            )
        }
        val kit = modules.devkit("kit", "kit")
        val graph = graph(user, kit)

        assertEquals(listOf(kit), graph.runtimeClosure(graph.modulesOf(listOf(user))).files())
    }

    @Test
    fun `binary models fail`() {
        val user = modules.solution("user", "1")
        val binary = dir.resolve("user/models/user.main.mpb")
        binary.parentFile.mkdirs()
        binary.writeText("")
        val failure = assertThrows(GradleException::class.java) { graph(user) }
        assertEquals("$binary is a model in binary persistence, which is not supported.", failure.message)
    }

    @Test
    fun `export closure of a solution has itself, its runtime closure and external IDs`() {
        val sol =
            modules.solution(
                "sol",
                dependencies = listOf("dep", "ext-dep"),
                design = listOf("design-dep"),
                usedLanguages = listOf("used-ext"),
            )
        val dep = modules.solution("dep", dependencies = listOf("trans"))
        val trans = modules.solution("trans")
        val designDep = modules.solution("design-dep")
        val graph = graph(sol, dep, trans, designDep)

        val closure = graph.exportClosure(graph.module(ModuleId("sol"))!!)

        assertEquals(listOf(sol, dep, trans).sorted(), closure.files())
        assertEquals(ids("ext-dep", "used-ext"), closure.external)
    }

    @Test
    fun `export closure of a language includes itself, extended languages, generators, used languages and runtimes`() {
        val lang =
            modules.language(
                "lang",
                runtimes = listOf("rt"),
                extended = listOf("base", "ext-lang"),
                generateInto = listOf("target"),
                generatorDependencies = listOf("gen-dep"),
                generatorUsedLanguages = listOf("tmpl-lang", "ext-tmpl-lang"),
                generatorExternalTemplates = listOf("ext-gen-tmpl"),
            )
        val base = modules.language("base", generator = false, runtimes = listOf("base-rt"))
        val target = modules.language("target", generator = false, runtimes = listOf("target-rt"))
        val tmplLang = modules.language("tmpl-lang", runtimes = listOf("tmpl-rt"))
        val rt = modules.solution("rt")
        val baseRt = modules.solution("base-rt")
        val targetRt = modules.solution("target-rt")
        val genDep = modules.solution("gen-dep")
        val tmplRt = modules.solution("tmpl-rt")
        val unrelated = modules.solution("unrelated")
        val graph = graph(lang, base, target, tmplLang, rt, baseRt, targetRt, genDep, tmplRt, unrelated)

        val closure = graph.exportClosure(graph.module(ModuleId("lang"))!!)

        assertEquals(
            listOf(lang, base, tmplLang, rt, baseRt, targetRt, genDep, tmplRt).sorted(),
            closure.files(),
        )
        assertEquals(ids("lang-generator", "tmpl-lang-generator"), closure.generators().toSet())
        assertEquals(ids("ext-lang", "ext-tmpl-lang", "ext-gen-tmpl"), closure.external)
    }

    @Test
    fun `export closure of a generator includes its language, language runtimes, dependencies and external templates`() {
        val lang =
            modules.language(
                "lang",
                runtimes = listOf("rt"),
                extended = listOf("base"),
                generateInto = listOf("target"),
                generatorDependencies = listOf("gen-dep"),
                generatorDesign = listOf("gen-design"),
                generatorExternalTemplates = listOf("ext-gen-generator", "missing-gen"),
            )
        val base = modules.language("base", generator = true, runtimes = listOf("base-rt"))
        val target = modules.language("target", generator = false, runtimes = listOf("target-rt"))
        val extGen = modules.language("ext-gen", runtimes = listOf("ext-gen-rt"))
        val rt = modules.solution("rt")
        val baseRt = modules.solution("base-rt")
        val targetRt = modules.solution("target-rt")
        val genDep = modules.solution("gen-dep")
        val genDesign = modules.solution("gen-design")
        val extGenRt = modules.solution("ext-gen-rt")
        val graph = graph(lang, base, target, extGen, rt, baseRt, targetRt, genDep, genDesign, extGenRt)

        val closure = graph.exportClosure(graph.module(ModuleId("lang-generator"))!!)

        assertEquals(
            listOf(lang, base, extGen, rt, baseRt, targetRt, genDep, extGenRt).sorted(),
            closure.files(),
        )
        assertEquals(ids("lang-generator", "ext-gen-generator"), closure.generators().toSet())
        assertEquals(ids("missing-gen"), closure.external)
    }

    @Test
    fun `export closure of a devkit includes extended devkits, exported languages, exported solutions and external IDs`() {
        val kit =
            modules.devkit(
                "kit",
                exportedLanguages = listOf("lang", "missing-lang"),
                exportedSolutions = listOf("sol", "missing-sol"),
                extended = listOf("base-kit", "missing-kit"),
            )
        val baseKit =
            modules.devkit("base-kit", exportedLanguages = listOf("base-lang"), exportedSolutions = listOf("base-sol"))
        val lang = modules.language("lang", generator = false, runtimes = listOf("lang-rt"))
        val baseLang = modules.language("base-lang", runtimes = listOf("base-lang-rt"))
        val sol = modules.solution("sol", dependencies = listOf("sol-dep"))
        val solDep = modules.solution("sol-dep")
        val baseSol = modules.solution("base-sol")
        val langRt = modules.solution("lang-rt")
        val baseLangRt = modules.solution("base-lang-rt")
        val graph = graph(kit, baseKit, lang, baseLang, sol, solDep, baseSol, langRt, baseLangRt)

        val closure = graph.exportClosure(graph.module(ModuleId("kit"))!!)

        assertEquals(
            listOf(kit, baseKit, lang, baseLang, sol, solDep, baseSol, langRt, baseLangRt).sorted(),
            closure.files(),
        )
        assertEquals(ids("base-lang-generator"), closure.generators().toSet())
        assertEquals(ids("missing-lang", "missing-sol", "missing-kit"), closure.external)
    }

    @Test
    fun `export closure of a language includes extended-language runtimes of external template generators`() {
        val tmplBaseRt = modules.solution("tmpl-base-rt")
        val tmplBase = modules.language("tmpl-base", generator = false, runtimes = listOf("tmpl-base-rt"))
        val tmpl = modules.language("tmpl", extended = listOf("tmpl-base"))
        val lang = modules.language("lang", generatorExternalTemplates = listOf("tmpl-generator"))
        val graph = graph(lang, tmpl, tmplBase, tmplBaseRt)

        val closure = graph.exportClosure(graph.module(lang)!!)

        assertEquals(listOf(lang, tmpl, tmplBase, tmplBaseRt).sorted(), closure.files())
    }

    @Test
    fun `used devkits include direct, extended own, and referenced external devkits without looping on cycles`() {
        val ownKit = modules.devkit("ownKit", "ownKit", extended = listOf("baseKit"))
        val baseKit = modules.devkit("baseKit", "baseKit", extended = listOf("ownKit", "extKit"))
        val directExternalUser = modules.solution("directExternalUser", "directExternalUser")
        modules.model(directExternalUser, "m1", devKits = listOf("directExtKit"))
        val ownChainUser = modules.solution("ownChainUser", "ownChainUser")
        modules.model(ownChainUser, "m1", devKits = listOf("ownKit"))
        val plain = modules.solution("plain", "plain")
        val graph = graph(ownKit, baseKit, directExternalUser, ownChainUser, plain)

        assertEquals(listOf(ModuleId("directExtKit")), graph.usedDevKitsOf(ModuleId("directExternalUser")))
        assertEquals(
            listOf(ModuleId("ownKit"), ModuleId("baseKit"), ModuleId("extKit")),
            graph.usedDevKitsOf(ModuleId("ownChainUser")),
        )
        assertEquals(emptyList<ModuleId>(), graph.usedDevKitsOf(ModuleId("plain")))
        assertEquals(emptyList<ModuleId>(), graph.usedDevKitsOf(ModuleId("missing")))
    }

    /** A graph of the modules [descriptors] with the languages and devkits that their models use. */
    private fun graph(vararg descriptors: File): ModuleGraph {
        val reader = reader()
        return reader.graph(reader.modules(descriptors.toList()))
    }

    private fun reader() = ModuleReader(readFromDisk, readModelLanguageImportsFromDisk)

    private fun ModuleClosure.files() = files

    /** The IDs of the generators in the closure. */
    private fun ModuleClosure.generators() = modules.filterIsInstance<Generator>().map { it.id() }

    private fun ids(vararg ids: String) = ids.map(::ModuleId).toSet()
}
