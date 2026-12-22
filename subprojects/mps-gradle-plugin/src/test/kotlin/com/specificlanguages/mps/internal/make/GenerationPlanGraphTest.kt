package com.specificlanguages.mps.internal.make

import com.specificlanguages.mps.deps.GenerationPlanDeps
import com.specificlanguages.mps.deps.GeneratorDeps
import com.specificlanguages.mps.deps.ModuleId
import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class GenerationPlanGraphTest {
    @TempDir lateinit var dir: File
    private lateinit var modules: TestModules

    @BeforeEach
    fun setUp() {
        modules = TestModules(dir)
    }

    @Test
    fun `devkit generation plan adds plan modules, required languages, and required generators for direct imports only`() {
        val planSolution = modules.solution("plan-sol")
        val planLangRt = modules.solution("plan-lang-rt")
        val planLang = modules.language("plan-lang", runtimes = listOf("plan-lang-rt"))
        val genLang = modules.language("gen-lang")
        val kit =
            modules.devkit(
                "kit",
                generationPlan =
                    GenerationPlanDeps(
                        listOf(ModuleId("plan-sol"), ModuleId("ext-plan-mod")),
                        listOf(ModuleId("plan-lang"), ModuleId("ext-plan-lang")),
                        listOf(ModuleId("gen-lang-generator"), ModuleId("ext-plan-gen")),
                    ),
            )
        val wrapperKit = modules.devkit("wrapper-kit", extended = listOf("kit"))
        val directUser = modules.solution("direct-user")
        modules.model(directUser, "m1", devKits = listOf("kit"))
        val indirectUser = modules.solution("indirect-user")
        modules.model(indirectUser, "m1", devKits = listOf("wrapper-kit"))

        val reader = ModuleDepsReader(readFromDisk)
        val graph =
            reader.graph(
                reader.modules(
                    listOf(planSolution, planLangRt, planLang, genLang, kit, wrapperKit, directUser, indirectUser)
                )
            )

        val directGen = graph.generationClosure(graph.modulesOf(listOf(directUser)))
        assertEquals(
            listOf(genLang, kit, planLang, planLangRt, planSolution).sorted(),
            directGen.files,
        )
        assertEquals(
            setOf(ModuleId("plan-lang-generator"), ModuleId("gen-lang-generator")),
            directGen.modules.filter { it.deps is GeneratorDeps }.map { it.id }.toSet(),
        )
        assertEquals(
            setOf(ModuleId("ext-plan-mod"), ModuleId("ext-plan-lang"), ModuleId("ext-plan-gen")),
            directGen.external,
        )

        // Extended devkit does NOT contribute its generation plan to indirectUser (matches MPS GenPlanExtractor).
        val indirectGen = graph.generationClosure(graph.modulesOf(listOf(indirectUser)))
        assertEquals(listOf(kit, wrapperKit).sorted(), indirectGen.files)
        assertEquals(emptySet<ModuleId>(), indirectGen.external)

        // MakeOrder orders directUser after plan modules, required languages/generators, and their runtimes.
        assertEquals(
            setOf(
                ModuleId("kit"),
                ModuleId("plan-sol"),
                ModuleId("plan-lang"),
                ModuleId("plan-lang-generator"),
                ModuleId("plan-lang-rt"),
                ModuleId("gen-lang"),
                ModuleId("gen-lang-generator"),
            ),
            MakeOrder(graph).reachableFrom(listOf(ModuleId("direct-user"))),
        )

        // Export closure of the devkit exposes its generation plan modules, required languages, and required
        // generators.
        val kitExport = graph.exportClosure(graph.module(ModuleId("kit"))!!)
        assertEquals(
            listOf(genLang, kit, planLang, planLangRt, planSolution).sorted(),
            kitExport.files,
        )
        assertEquals(
            setOf(ModuleId("plan-lang-generator"), ModuleId("gen-lang-generator")),
            kitExport.modules.filter { it.deps is GeneratorDeps }.map { it.id }.toSet(),
        )
        assertEquals(
            setOf(ModuleId("ext-plan-mod"), ModuleId("ext-plan-lang"), ModuleId("ext-plan-gen")),
            kitExport.external,
        )
    }
}
