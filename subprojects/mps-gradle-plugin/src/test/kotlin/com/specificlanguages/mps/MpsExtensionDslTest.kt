package com.specificlanguages.mps

import com.specificlanguages.mps.internal.make.TestModules
import com.specificlanguages.mps.scenario.FakeMps
import java.io.File
import org.gradle.testfixtures.ProjectBuilder
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.hasItems
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class MpsExtensionDslTest {

    @Test
    fun `registers only the unified mps extension`(@TempDir projectDir: File) {
        val project = ProjectBuilder.builder().withProjectDir(projectDir).build()
        project.plugins.apply("com.specificlanguages.mps")

        assertTrue(project.extensions.getByName("mps") is MpsExtension)
        assertNull(project.extensions.findByName("mpsDefaults"))
        assertNull(project.extensions.findByName("mpsBuilds"))
        assertNull(project.extensions.findByName("bundledDependencies"))
    }

    @Test
    fun `Kotlin DSL supports unified mps block, direct container calls, dependencies mps, and components mps`(
        @TempDir projectDir: File
    ) {
        val modules = TestModules(projectDir)
        val sol = modules.solution("sol")
        val buildSol =
            modules.buildSolution(
                buildProjects = mapOf("main" to listOf(sol), "tests" to emptyList(), "extra" to emptyList())
            )
        val buildSolPath = buildSol.relativeTo(projectDir).invariantSeparatorsPath

        projectDir.resolve("settings.gradle.kts").writeText("""rootProject.name = "kotlin-dsl-test"""")
        projectDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild
                import com.specificlanguages.mps.RunAnt
                import com.specificlanguages.mps.TestBuild

                plugins {
                    `java-base`
                    `maven-publish`
                    id("com.specificlanguages.mps")
                }

                dependencies {
                    mps(files("fake-mps.zip"))
                    mpsMakeWorker(files("${FakeMps.workerJar.invariantSeparatorsPath}"))
                }

                mps {
                    mpsHome = layout.projectDirectory.dir("fake-mps")
                    externalLibraryDirectories.setFrom(layout.buildDirectory.dir("custom-libs"))
                    javaLauncher = javaToolchains.launcherFor { }
                    maxHeapSize = "3g"
                    mpsProjectDirectories.from(layout.projectDirectory.dir("extra-mps"))
                    pathVariables.put("custom", layout.projectDirectory.dir("custom-dir").asFile)

                    builds {
                        val main = create<MainBuild>("main") {
                            buildSolutionDescriptor = file("$buildSolPath")
                            antBuildScript = layout.projectDirectory.file("main.xml")
                            artifactsDirectory = layout.buildDirectory.dir("artifacts/main")
                        }
                        create<TestBuild>("tests") {
                            dependsOn(main)
                            buildSolutionDescriptor = file("$buildSolPath")
                            antBuildScript = layout.projectDirectory.file("tests.xml")
                            artifactsDirectory = layout.buildDirectory.dir("artifacts/tests")
                        }
                        named<MainBuild>("main") {
                            published = false
                        }
                    }

                    bundledDependencies {
                        create("deps") {
                            destinationDir = layout.projectDirectory.dir("libs")
                            dependency(files("a.jar"))
                        }
                    }
                }

                mps.builds {
                    create<MainBuild>("extra") {
                        buildSolutionDescriptor = file("$buildSolPath")
                        antBuildScript = layout.projectDirectory.file("extra.xml")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/extra")
                    }
                }

                mps.bundledDependencies {
                    create("extraDeps") {
                        destinationDir = layout.projectDirectory.dir("extra-libs")
                        dependency(files("b.jar"))
                    }
                }

                mps.makeModulesSeparately()

                publishing {
                    publications {
                        create<MavenPublication>("mpsPub") {
                            from(components["mps"])
                        }
                    }
                }

                tasks.register("inspectMps") {
                    usesService(mps.parallelismService)
                    val libsDirs = mps.externalLibraryDirectories.elements
                    val heapSize = mps.maxHeapSize
                    val projectDirs = mps.mpsProjectDirectories.elements
                    val antGenerateMain = tasks.named<RunAnt>("antGenerateMain")
                    val antCustomPath = antGenerateMain.flatMap { it.pathProperties.map { props -> props.getValue("custom") } }
                    val antMpsHome = antGenerateMain.flatMap { it.pathProperties.map { props -> props.getValue("mps.home") } }
                    val antHasJavaLauncher = antGenerateMain.flatMap { it.javaLauncher.map { true }.orElse(false) }
                    val mpsComponentExists = components.findByName("mps") != null
                    val mpsDepCount = configurations["mps"].dependencies.size
                    val extraPublished = mps.builds.named<MainBuild>("extra").flatMap { it.published }
                    val mainPublished = mps.builds.named<MainBuild>("main").flatMap { it.published }
                    doLast {
                        println("libsDirs=" + libsDirs.get().map { it.asFile.relativeTo(projectDir).invariantSeparatorsPath })
                        println("maxHeapSize=" + heapSize.get())
                        println("projectDirs=" + projectDirs.get().map { it.asFile.relativeTo(projectDir).invariantSeparatorsPath })
                        println("antCustomPath=" + antCustomPath.get().relativeTo(projectDir).invariantSeparatorsPath)
                        println("antMpsHome=" + antMpsHome.get().relativeTo(projectDir).invariantSeparatorsPath)
                        println("antHasJavaLauncher=" + antHasJavaLauncher.get())
                        println("mpsComponentExists=${'$'}mpsComponentExists")
                        println("mpsDepCount=${'$'}mpsDepCount")
                        println("extraPublished=${'$'}{extraPublished.get()}")
                        println("mainPublished=${'$'}{mainPublished.get()}")
                    }
                }
                """
                    .trimIndent()
            )

        val inspect = runner(projectDir, "inspectMps", "--warning-mode=fail").build()
        val lines = inspect.output.lines()
        assertThat(lines, hasItem("libsDirs=[build/custom-libs]"))
        assertThat(lines, hasItem("maxHeapSize=3g"))
        assertThat(lines, hasItem("projectDirs=[, extra-mps]"))
        assertThat(lines, hasItem("antCustomPath=custom-dir"))
        assertThat(lines, hasItem("antMpsHome=fake-mps"))
        assertThat(lines, hasItem("antHasJavaLauncher=true"))
        assertThat(lines, hasItem("mpsComponentExists=true"))
        assertThat(lines, hasItem("mpsDepCount=1"))
        assertThat(lines, hasItem("extraPublished=true"))
        assertThat(lines, hasItem("mainPublished=false"))

        val generateDryRun = runner(projectDir, "generate", "--dry-run", "--warning-mode=fail").build().output.lines()
        assertThat(
            generateDryRun,
            hasItems(":make_sol SKIPPED", ":generateAntBuildScripts SKIPPED", ":generate SKIPPED"),
        )
        assertThat(generateDryRun, not(hasItem(":antGenerateMain SKIPPED")))
    }

    @Test
    fun `Groovy DSL supports unified mps block, direct container calls, dependencies mps, and components mps`(
        @TempDir projectDir: File
    ) {
        val modules = TestModules(projectDir)
        val sol = modules.solution("sol")
        val buildSol =
            modules.buildSolution(
                buildProjects = mapOf("main" to listOf(sol), "tests" to emptyList(), "extra" to emptyList())
            )
        val buildSolPath = buildSol.relativeTo(projectDir).invariantSeparatorsPath

        projectDir.resolve("settings.gradle").writeText("rootProject.name = 'groovy-dsl-test'")
        projectDir
            .resolve("build.gradle")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild
                import com.specificlanguages.mps.RunAnt
                import com.specificlanguages.mps.TestBuild

                plugins {
                    id 'java-base'
                    id 'maven-publish'
                    id 'com.specificlanguages.mps'
                }

                dependencies {
                    mps files('fake-mps.zip')
                    mpsMakeWorker files('${FakeMps.workerJar.invariantSeparatorsPath}')
                }

                mps {
                    mpsHome = layout.projectDirectory.dir('fake-mps')
                    externalLibraryDirectories.setFrom(layout.buildDirectory.dir('custom-libs'))
                    javaLauncher = javaToolchains.launcherFor { }
                    maxHeapSize = '3g'
                    mpsProjectDirectories.from(layout.projectDirectory.dir('extra-mps'))
                    pathVariables.put('custom', layout.projectDirectory.dir('custom-dir').asFile)

                    builds {
                        main(MainBuild) {
                            buildSolutionDescriptor = file('$buildSolPath')
                            antBuildScript = layout.projectDirectory.file('main.xml')
                            artifactsDirectory = layout.buildDirectory.dir('artifacts/main')
                        }
                        tests(TestBuild) {
                            dependsOn(main)
                            buildSolutionDescriptor = file('$buildSolPath')
                            antBuildScript = layout.projectDirectory.file('tests.xml')
                            artifactsDirectory = layout.buildDirectory.dir('artifacts/tests')
                        }
                    }

                    bundledDependencies {
                        deps {
                            destinationDir = layout.projectDirectory.dir('libs')
                            dependency(files('a.jar'))
                        }
                    }
                }

                mps.builds {
                    extra(MainBuild) {
                        buildSolutionDescriptor = file('$buildSolPath')
                        antBuildScript = layout.projectDirectory.file('extra.xml')
                        artifactsDirectory = layout.buildDirectory.dir('artifacts/extra')
                    }
                }

                mps.bundledDependencies {
                    extraDeps {
                        destinationDir = layout.projectDirectory.dir('extra-libs')
                        dependency(files('b.jar'))
                    }
                }

                mps.makeModulesSeparately()

                publishing {
                    publications {
                        mpsPub(MavenPublication) {
                            from components.mps
                        }
                    }
                }

                tasks.register('inspectMps') {
                    usesService(mps.parallelismService)
                    def libsDirs = mps.externalLibraryDirectories.elements
                    def heapSize = mps.maxHeapSize
                    def projectDirs = mps.mpsProjectDirectories.elements
                    def antGenerateMain = tasks.named('antGenerateMain', RunAnt)
                    def antCustomPath = antGenerateMain.flatMap { it.pathProperties.map { props -> props['custom'] } }
                    def antMpsHome = antGenerateMain.flatMap { it.pathProperties.map { props -> props['mps.home'] } }
                    def antHasJavaLauncher = antGenerateMain.flatMap { it.javaLauncher.map { true }.orElse(false) }
                    def rootPath = projectDir.toPath()
                    def mpsComponentExists = components.findByName('mps') != null
                    def mpsDepCount = configurations.mps.dependencies.size()
                    def buildNames = mps.builds.names.toSorted()
                    def bundledNames = mps.bundledDependencies.names.toSorted()
                    doLast {
                        println 'libsDirs=' + libsDirs.get().collect { rootPath.relativize(it.asFile.toPath()).toString().replace('\\', '/') }
                        println 'maxHeapSize=' + heapSize.get()
                        println 'projectDirs=' + projectDirs.get().collect { rootPath.relativize(it.asFile.toPath()).toString().replace('\\', '/') }
                        println 'antCustomPath=' + rootPath.relativize(antCustomPath.get().toPath()).toString().replace('\\', '/')
                        println 'antMpsHome=' + rootPath.relativize(antMpsHome.get().toPath()).toString().replace('\\', '/')
                        println 'antHasJavaLauncher=' + antHasJavaLauncher.get()
                        println "mpsComponentExists=${'$'}mpsComponentExists"
                        println "mpsDepCount=${'$'}mpsDepCount"
                        println "builds=${'$'}buildNames"
                        println "bundled=${'$'}bundledNames"
                    }
                }
                """
                    .trimIndent()
            )

        val inspect = runner(projectDir, "inspectMps", "--warning-mode=fail").build()
        val lines = inspect.output.lines()
        assertThat(lines, hasItem("libsDirs=[build/custom-libs]"))
        assertThat(lines, hasItem("maxHeapSize=3g"))
        assertThat(lines, hasItem("projectDirs=[, extra-mps]"))
        assertThat(lines, hasItem("antCustomPath=custom-dir"))
        assertThat(lines, hasItem("antMpsHome=fake-mps"))
        assertThat(lines, hasItem("antHasJavaLauncher=true"))
        assertThat(lines, hasItem("mpsComponentExists=true"))
        assertThat(lines, hasItem("mpsDepCount=1"))
        assertThat(lines, hasItem("builds=[extra, main, tests]"))
        assertThat(lines, hasItem("bundled=[deps, extraDeps]"))

        val generateDryRun = runner(projectDir, "generate", "--dry-run", "--warning-mode=fail").build().output.lines()
        assertThat(
            generateDryRun,
            hasItems(":make_sol SKIPPED", ":generateAntBuildScripts SKIPPED", ":generate SKIPPED"),
        )
        assertThat(generateDryRun, not(hasItem(":antGenerateMain SKIPPED")))

        projectDir
            .resolve("build.gradle")
            .appendText(
                """

                mps.builds {
                    late(MainBuild) {
                        buildSolutionDescriptor = file('$buildSolPath')
                    }
                }
                """
                    .trimIndent()
            )
        val afterFreeze = runner(projectDir, "help").buildAndFail()
        assertThat(
            afterFreeze.output,
            containsString("cannot be created after mps.makeModulesSeparately() was called."),
        )
    }
}
