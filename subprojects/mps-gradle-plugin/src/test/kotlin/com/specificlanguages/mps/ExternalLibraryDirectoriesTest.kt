package com.specificlanguages.mps

import com.specificlanguages.mps.internal.make.TestModules
import com.specificlanguages.mps.scenario.FakeMps
import java.io.File
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsInRelativeOrder
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.hasItems
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class ExternalLibraryDirectoriesTest {

    @TempDir lateinit var projectDir: File

    @Test
    fun `customizing resolveMpsLibraries destination and exclusions flows through externalLibraryDirectories`() {
        val repoDir = projectDir.resolve("repo")
        val probeDir = projectDir.resolve("probe")
        projectDir.resolve(".mps").mkdirs()
        val modules = TestModules(projectDir)
        val mainSol = modules.solution("mainSol")
        val buildSol = modules.buildSolution("main", buildProjects = mapOf("main" to listOf(mainSol)))
        val buildSolPath = buildSol.relativeTo(projectDir).invariantSeparatorsPath
        writeZip(
            repoDir.resolve("com/example/ext/1.0/ext-1.0.zip"),
            mapOf("keepLib/marker.txt" to "keep", "skipLib/marker.txt" to "skip"),
        )

        projectDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "custom-resolve"""")
        projectDir.resolve("echo.xml").writeText(echoBuildXml("artifacts.keepLib", "artifacts.skipLib"))
        projectDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild
                import com.specificlanguages.mps.MakeBuildSolutions
                import com.specificlanguages.mps.RunAnt

                plugins {
                    `java-base`
                    id("com.specificlanguages.mps")
                }

                repositories {
                    mavenCentral()
                    maven {
                        url = uri("${repoDir.toURI()}")
                        metadataSources { artifact() }
                    }
                }

                ${antClasspathBuildScript(
                    """
                    mpsHome = file("${FakeMps.home.invariantSeparatorsPath}")
                    pathVariables.put("probe.dir", file("${probeDir.invariantSeparatorsPath}"))
                    """.trimIndent()
                )}

                dependencies {
                    api("com.example:ext:1.0@zip")
                    mpsMakeWorker(files("${FakeMps.moduleDepsProbeWorkerJar.invariantSeparatorsPath}"))
                    executeGenerators(files())
                }

                tasks.named<Sync>("resolveMpsLibraries") {
                    into(layout.buildDirectory.dir("custom-deps"))
                    exclude("skipLib/**")
                }

                mps.builds {
                    create<MainBuild>("main") {
                        buildSolutionDescriptor = file("$buildSolPath")
                        antBuildScript = file("main.xml")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/main")
                    }
                }

                mps.makeModulesSeparately()

                tasks.named<RunAnt>("antGenerateMain") {
                    buildFile = file("echo.xml")
                    targets = listOf("echo")
                }

                ${printMakeBuildSolutionsInputs()}
                """
                    .trimIndent()
            )

        val antResult = runner(projectDir, ":antGenerateMain", "-x", ":generateAntBuildScripts").build()
        val canonicalRoot = projectDir.canonicalFile
        assertNotNull(antResult.task(":resolveMpsLibraries"))
        assertTrue(projectDir.resolve("build/custom-deps/keepLib/marker.txt").isFile)
        assertFalse(projectDir.resolve("build/custom-deps/skipLib").exists())
        assertThat(
            antResult.output.lines().map(String::trim),
            hasItems(
                "[echo] artifacts.keepLib=${canonicalRoot.resolve("build/custom-deps/keepLib").path}",
                "[echo] artifacts.skipLib=${'$'}{artifacts.skipLib}",
            ),
        )

        val makeResult = runner(projectDir, ":generateAntBuildScripts").build()
        assertThat(makeResult.output.lines(), hasItem("makeInput=build/custom-deps"))

        runner(projectDir, ":updateModuleDeps", ":checkModuleDeps").build()
        val extractRoots = readExtractArtifactRoots(probeDir, canonicalRoot)
        assertEquals(mapOf("false" to listOf("build/custom-deps"), "true" to listOf("build/custom-deps")), extractRoots)
    }

    @Test
    fun `overriding externalLibraryDirectories shares an externally-managed directory without running or wiping resolveMpsLibraries`() {
        val repoDir = projectDir.resolve("repo")
        writeZip(repoDir.resolve("com/example/ext/1.0/ext-1.0.zip"), "ext/marker.txt")
        projectDir.resolve("settings.gradle.kts").writeText("""include("external-libs", "a", "b")""")

        projectDir.resolve("external-libs").mkdirs()
        projectDir
            .resolve("external-libs/build.gradle.kts")
            .writeText(
                """
                import org.gradle.api.file.ArchiveOperations
                import org.gradle.kotlin.dsl.support.serviceOf

                val sharedLibs = configurations.create("sharedLibs")

                repositories {
                    maven {
                        url = uri("${repoDir.toURI()}")
                        metadataSources { artifact() }
                    }
                }

                dependencies {
                    sharedLibs("com.example:ext:1.0@zip")
                }

                val resolveShared =
                    tasks.register<Sync>("resolveShared") {
                        val archives = serviceOf<ArchiveOperations>()
                        from(sharedLibs.elements.map { files -> files.map { archives.zipTree(it.asFile) } })
                        into(rootProject.layout.buildDirectory.dir("shared-dependencies"))
                    }

                configurations.consumable("sharedExternalLibs") {
                    outgoing.artifact(resolveShared)
                }
                """
                    .trimIndent()
            )

        // Subproject :a declares an api external library (e.g. for Maven publishing) AND uses the shared directory.
        // Subproject :b declares no external libraries and uses the same shared directory.
        val probeDir = projectDir.resolve("probe")
        projectDir.resolve("a/.mps").mkdirs()
        val aModules = TestModules(projectDir.resolve("a"))
        val aSol = aModules.solution("solA")
        val aBuildSol = aModules.buildSolution("a", buildProjects = mapOf("main" to listOf(aSol)))
        val aBuildSolPath = aBuildSol.relativeTo(projectDir.resolve("a")).invariantSeparatorsPath

        projectDir.resolve("a/echo.xml").writeText(echoBuildXml("artifacts.ext"))
        projectDir
            .resolve("a/build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild
                import com.specificlanguages.mps.MakeModuleCycle
                import com.specificlanguages.mps.RunAnt

                plugins {
                    `java-base`
                    id("com.specificlanguages.mps")
                }

                repositories {
                    mavenCentral()
                    maven {
                        url = uri("${repoDir.toURI()}")
                        metadataSources { artifact() }
                    }
                }

                ${antClasspathBuildScript(
                    """
                    mpsHome = file("${FakeMps.home.invariantSeparatorsPath}")
                    pathVariables.put("probe.dir", file("${probeDir.invariantSeparatorsPath}"))
                    """.trimIndent()
                )}

                val sharedExternalLibsDeps = configurations.dependencyScope("sharedExternalLibsDeps")
                val sharedExternalLibs = configurations.resolvable("sharedExternalLibs") {
                    extendsFrom(sharedExternalLibsDeps.get())
                }

                dependencies {
                    api("com.example:ext:1.0@zip")
                    mpsMakeWorker(
                        files(
                            "${FakeMps.workerJar.invariantSeparatorsPath}",
                            "${FakeMps.moduleDepsProbeWorkerJar.invariantSeparatorsPath}",
                        )
                    )
                    "sharedExternalLibsDeps"(project(path = ":external-libs", configuration = "sharedExternalLibs"))
                }

                mps.externalLibraryDirectories.setFrom(sharedExternalLibs)

                mps.builds {
                    create<MainBuild>("main") {
                        buildSolutionDescriptor = file("$aBuildSolPath")
                        antBuildScript = file("main.xml")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/main")
                    }
                }

                mps.makeModulesSeparately()

                tasks.named<RunAnt>("antGenerateMain") {
                    buildFile = file("echo.xml")
                    targets = listOf("echo")
                }

                ${printTaskInputsTask("printMakeRoots", "make_solA")}
                """
                    .trimIndent()
            )

        projectDir.resolve("b").mkdirs()
        projectDir
            .resolve("b/build.gradle.kts")
            .writeText(
                """
                plugins {
                    id("com.specificlanguages.mps")
                }

                val sharedExternalLibsDeps = configurations.dependencyScope("sharedExternalLibsDeps")
                val sharedExternalLibs = configurations.resolvable("sharedExternalLibs") {
                    extendsFrom(sharedExternalLibsDeps.get())
                }

                dependencies {
                    "sharedExternalLibsDeps"(project(path = ":external-libs", configuration = "sharedExternalLibs"))
                }

                mps.mpsHome = layout.projectDirectory.dir("fake-mps")
                mps.externalLibraryDirectories.setFrom(sharedExternalLibs)
                """
                    .trimIndent()
            )

        // Run antGenerateMain from a cold shared directory with --configuration-cache first to prove RunAnt depends
        // on :external-libs:resolveShared and evaluates subdirectories lazily after extraction.
        val canonicalRoot = projectDir.canonicalFile
        val antResult =
            runner(projectDir, ":a:antGenerateMain", "-x", ":a:generateAntBuildScripts", "--configuration-cache")
                .build()
        assertNotNull(antResult.task(":external-libs:resolveShared"))
        assertNull(antResult.task(":a:resolveMpsLibraries"), ":a:resolveMpsLibraries should not run")
        assertThat(
            antResult.output.lines().map(String::trim),
            hasItem("[echo] artifacts.ext=${canonicalRoot.resolve("build/shared-dependencies/ext").path}"),
        )

        val antCached =
            runner(projectDir, ":a:antGenerateMain", "-x", ":a:generateAntBuildScripts", "--configuration-cache")
                .build()
        assertThat(antCached.output, containsString("Reusing configuration cache."))
        assertNull(antCached.task(":a:resolveMpsLibraries"))

        val setupResult = runner(projectDir, ":a:setup", ":b:setup").build()
        assertNotNull(setupResult.task(":external-libs:resolveShared"))
        assertNull(setupResult.task(":a:resolveMpsLibraries"), ":a:resolveMpsLibraries should not run")
        assertNull(setupResult.task(":b:resolveMpsLibraries"), ":b:resolveMpsLibraries should not run")
        assertTrue(projectDir.resolve("build/shared-dependencies/ext/marker.txt").isFile)
        assertFalse(projectDir.resolve("a/build/dependencies").exists())

        val makeDryRun = runner(projectDir, ":a:make_solA", "--dry-run").build().output.lines()
        assertThat(makeDryRun, containsInRelativeOrder(":external-libs:resolveShared SKIPPED", ":a:make_solA SKIPPED"))
        assertThat(makeDryRun, not(hasItem(":a:resolveMpsLibraries SKIPPED")))

        val updateDryRun = runner(projectDir, ":a:updateModuleDeps", "--dry-run").build().output.lines()
        assertThat(
            updateDryRun,
            containsInRelativeOrder(":external-libs:resolveShared SKIPPED", ":a:updateModuleDeps SKIPPED"),
        )
        assertThat(updateDryRun, not(hasItem(":a:resolveMpsLibraries SKIPPED")))

        val rootsOutput = runner(projectDir, ":a:printMakeRoots", "-x", ":a:make_solA").build().output.lines()
        assertThat(rootsOutput, hasItem("input=build/shared-dependencies"))

        runner(projectDir, ":a:updateModuleDeps", ":a:checkModuleDeps").build()
        val extractRoots = readExtractArtifactRoots(probeDir, canonicalRoot)
        assertEquals(
            mapOf("false" to listOf("build/shared-dependencies"), "true" to listOf("build/shared-dependencies")),
            extractRoots,
        )
    }

    @Test
    fun `externalLibraryDirectories from appends an additional directory to resolveMpsLibraries`() {
        val repoDir = projectDir.resolve("repo")
        val probeDir = projectDir.resolve("probe")
        projectDir.resolve(".mps").mkdirs()
        val modules = TestModules(projectDir)
        val mainSol = modules.solution("mainSol")
        val buildSol = modules.buildSolution("main", buildProjects = mapOf("main" to listOf(mainSol)))
        val buildSolPath = buildSol.relativeTo(projectDir).invariantSeparatorsPath
        writeZip(repoDir.resolve("com/example/local/1.0/local-1.0.zip"), "localLib/marker.txt")
        val extraDir = projectDir.resolve("extra-deps")
        extraDir.resolve("sharedLib").mkdirs()
        extraDir.resolve("sharedLib/marker.txt").writeText("shared")

        projectDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "combined-libs"""")
        projectDir.resolve("echo.xml").writeText(echoBuildXml("artifacts.localLib", "artifacts.sharedLib"))
        projectDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild
                import com.specificlanguages.mps.MakeBuildSolutions
                import com.specificlanguages.mps.RunAnt

                plugins {
                    `java-base`
                    id("com.specificlanguages.mps")
                }

                repositories {
                    mavenCentral()
                    maven {
                        url = uri("${repoDir.toURI()}")
                        metadataSources { artifact() }
                    }
                }

                ${antClasspathBuildScript(
                    """
                    mpsHome = file("${FakeMps.home.invariantSeparatorsPath}")
                    pathVariables.put("probe.dir", file("${probeDir.invariantSeparatorsPath}"))
                    """.trimIndent()
                )}

                dependencies {
                    api("com.example:local:1.0@zip")
                    mpsMakeWorker(files("${FakeMps.moduleDepsProbeWorkerJar.invariantSeparatorsPath}"))
                    executeGenerators(files())
                }

                mps.externalLibraryDirectories.from(layout.projectDirectory.dir("extra-deps"))

                mps.builds {
                    create<MainBuild>("main") {
                        buildSolutionDescriptor = file("$buildSolPath")
                        antBuildScript = file("main.xml")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/main")
                    }
                }

                mps.makeModulesSeparately()

                tasks.named<RunAnt>("antGenerateMain") {
                    buildFile = file("echo.xml")
                    targets = listOf("echo")
                }

                ${printMakeBuildSolutionsInputs()}
                """
                    .trimIndent()
            )

        val antResult = runner(projectDir, ":antGenerateMain", "-x", ":generateAntBuildScripts").build()
        val canonicalRoot = projectDir.canonicalFile
        assertNotNull(antResult.task(":resolveMpsLibraries"))
        assertThat(
            antResult.output.lines().map(String::trim),
            hasItems(
                "[echo] artifacts.localLib=${canonicalRoot.resolve("build/dependencies/localLib").path}",
                "[echo] artifacts.sharedLib=${canonicalRoot.resolve("extra-deps/sharedLib").path}",
            ),
        )

        val makeResult = runner(projectDir, ":generateAntBuildScripts").build()
        assertThat(makeResult.output.lines(), hasItems("makeInput=build/dependencies", "makeInput=extra-deps"))

        runner(projectDir, ":updateModuleDeps", ":checkModuleDeps").build()
        val extractRoots = readExtractArtifactRoots(probeDir, canonicalRoot)
        assertEquals(
            mapOf(
                "false" to listOf("build/dependencies", "extra-deps"),
                "true" to listOf("build/dependencies", "extra-deps"),
            ),
            extractRoots,
        )
    }

    private fun printMakeBuildSolutionsInputs(): String =
        """
        tasks.named<MakeBuildSolutions>("makeBuildSolutionsUsingWorker") {
            val root = rootDir
            doFirst {
                for (f in inputs.files.files.filter { it.startsWith(root) }) {
                    println("makeInput=" + f.relativeTo(root).invariantSeparatorsPath)
                }
                throw StopExecutionException()
            }
        }
        """
            .trimIndent()

    private fun readExtractArtifactRoots(probeDir: File, canonicalRoot: File): Map<String, List<String>> =
        readProbeRecords(probeDir).associate { props ->
            val roots =
                props
                    .getProperty("artifactRoots")
                    .split(',')
                    .filter { it.isNotEmpty() }
                    .map { File(it).canonicalFile.relativeTo(canonicalRoot).invariantSeparatorsPath }
                    .sorted()
            props.getProperty("checkOnly") to roots
        }

    @Test
    fun `clearing externalLibraryDirectories skips resolveMpsLibraries`() {
        projectDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "empty-libs"""")
        projectDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                plugins {
                    id("com.specificlanguages.mps")
                }

                mps.mpsHome = layout.projectDirectory.dir("fake-mps")
                mps.externalLibraryDirectories.setFrom()
                """
                    .trimIndent()
            )

        val result = runner(projectDir, ":setup").build()
        assertNull(result.task(":resolveMpsLibraries"))
        assertFalse(projectDir.resolve("build/dependencies").exists())
    }
}
