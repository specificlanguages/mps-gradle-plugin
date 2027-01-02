package com.specificlanguages.mps

import java.io.File
import org.gradle.testkit.runner.GradleRunner
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.containsInRelativeOrder
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.empty
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.hasItems
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * Project `:a` depends on project `:b`, which depends on an external library `com.example:ext`. Project `:b` has one
 * main build, `bLibs`. Project `:a` has four: `main` depends on `lib`, which depends on `base`, and `other` is
 * unrelated to them.
 */
class ProjectDependenciesTest {

    @TempDir lateinit var projectDir: File

    @BeforeEach
    fun setUp() {
        val repoDir = projectDir.resolve("repo")
        writeZip(repoDir.resolve("com/example/ext/1.0/ext-1.0.zip"), "ext/marker.txt")

        projectDir
            .resolve("settings.gradle.kts")
            .writeText(
                """
                include("a", "b")
                """
                    .trimIndent()
            )

        val common =
            """
            repositories {
                maven {
                    url = uri("${repoDir.toURI()}")
                    metadataSources { artifact() }
                }
            }

            // Avoids resolving MPS to compute the dependencies of RunAnt tasks.
            mps.mpsHome = layout.projectDirectory.dir("fake-mps")
        """
                .trimIndent()

        projectDir.resolve("b").mkdirs()
        projectDir
            .resolve("b/build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild

                plugins {
                    id("com.specificlanguages.mps")
                }

                $common

                dependencies {
                    api("com.example:ext:1.0@zip")
                }

                mps.builds {
                    create<MainBuild>("bLibs") {
                        buildSolutionDescriptor = file("b.msd")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/bLibs")
                    }
                }
            """
                    .trimIndent()
            )

        projectDir.resolve("a").mkdirs()
        projectDir
            .resolve("a/build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild
                import com.specificlanguages.mps.RunAnt

                plugins {
                    id("com.specificlanguages.mps")
                }

                $common

                dependencies {
                    api(project(":b"))
                }

                mps.builds {
                    val base = create<MainBuild>("base") {
                        buildSolutionDescriptor = file("a.msd")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/base")
                    }
                    val lib = create<MainBuild>("lib") {
                        buildSolutionDescriptor = file("a.msd")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/lib")
                        dependsOn(base)
                    }
                    create<MainBuild>("main") {
                        buildSolutionDescriptor = file("a.msd")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/main")
                        dependsOn(lib)
                    }
                    create<MainBuild>("other") {
                        buildSolutionDescriptor = file("a.msd")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/other")
                    }
                }
            """
                    .trimIndent()
            )
    }

    @Test
    fun `setup resolves external libraries of project dependencies without building them`() {
        val result = runner(":a:setup").build()

        assertNotNull(result.task(":b:setup"), ":b:setup should run")
        assertNull(result.task(":b:assembleBLibs"), ":b:assembleBLibs should not run")
        assertNull(result.task(":b:zip"), ":b:zip should not run")

        assertTrue(
            projectDir.resolve("a/build/dependencies/ext/marker.txt").isFile,
            "external library of :b should be extracted into :a",
        )
        assertThat(projectDir.resolve("a/build/dependencies").list()!!.toList(), contains("ext"))
    }

    @Test
    fun `setup works with Isolated Projects and reuses the configuration cache`() {
        val first = runner(":a:setup", *ISOLATED_PROJECTS_ARGS).build()
        assertNotNull(first.task(":b:setup"), ":b:setup should run")
        assertTrue(
            projectDir.resolve("a/build/dependencies/ext/marker.txt").isFile,
            "external library of :b should be extracted into :a",
        )

        val second = runner(":a:setup", *ISOLATED_PROJECTS_ARGS).build()
        assertThat(second.output, containsString("Reusing configuration cache."))
        assertNotNull(second.task(":b:setup"), ":b:setup should run on cached invocation")
    }

    @Test
    fun `setup leaves an empty external libraries directory once the last external library is removed`() {
        runner(":a:setup").build()
        val b = projectDir.resolve("b/build.gradle.kts")
        b.writeText(b.readText().replace("api(\"com.example:ext:1.0@zip\")", ""))

        runner(":a:setup").build()

        val externalLibrariesDirectory = projectDir.resolve("a/build/dependencies")
        assertTrue(externalLibrariesDirectory.isDirectory, "the external libraries directory should exist")
        assertThat(externalLibrariesDirectory.list()!!.toList(), empty())
    }

    @Test
    fun `artifacts directories are not published`() {
        projectDir
            .resolve("b/build.gradle.kts")
            .appendText(
                """

                apply(plugin = "maven-publish")

                version = "1.0"

                configure<PublishingExtension> {
                    publications {
                        create<MavenPublication>("mps") {
                            from(components["mps"])
                        }
                    }
                }
                """
                    .trimIndent()
            )
        // Building the published zip needs MPS. The metadata task reads the zip, so a stand-in is written instead.
        writeZip(projectDir.resolve("b/build/distributions/b-1.0.zip"), "bLibs/marker.txt")

        runner(":b:generateMetadataFileForMpsPublication", "-x", ":b:zip").build()

        val metadata = projectDir.resolve("b/build/publications/mps/module.json").readText()
        assertThat(metadata, containsString("b-1.0.zip"))
        assertThat(metadata, containsString(""""com.specificlanguages.mps.contents": "artifacts""""))
        assertThat(metadata, not(containsString("artifactDirectories")))
        assertThat(metadata, not(containsString("buildSolution")))
    }

    @Test
    fun `per-module variants and makes-modules-separately are not published when opted in`() {
        val mpsProject = com.specificlanguages.mps.internal.make.TestModules(projectDir.resolve("b"))
        val lib = mpsProject.solution("lib")
        val buildSol = mpsProject.buildSolution("b", buildProjects = mapOf("bLibs" to listOf(lib)))
        projectDir
            .resolve("b/build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild

                plugins {
                    id("com.specificlanguages.mps")
                    `maven-publish`
                }

                version = "1.0"
                mps.mpsHome = layout.projectDirectory.dir("fake-mps")

                mps.builds {
                    create<MainBuild>("bLibs") {
                        buildSolutionDescriptor = file("${buildSol.relativeTo(projectDir.resolve("b")).invariantSeparatorsPath}")
                        antBuildScript = file("bLibs.xml")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/bLibs")
                    }
                }

                mps.makeModulesSeparately()

                configure<PublishingExtension> {
                    publications {
                        create<MavenPublication>("mps") {
                            from(components["mps"])
                        }
                    }
                }
                """
                    .trimIndent()
            )
        writeZip(projectDir.resolve("b/build/distributions/b-1.0.zip"), "bLibs/marker.txt")

        runner(":b:generateMetadataFileForMpsPublication", "-x", ":b:zip").build()

        val metadata = projectDir.resolve("b/build/publications/mps/module.json").readText()
        assertThat(metadata, containsString("b-1.0.zip"))
        assertThat(metadata, not(containsString("mpsModule_")))
        assertThat(metadata, not(containsString("makes-modules-separately")))
        assertThat(metadata, not(containsString("module-outputs")))
        assertThat(metadata, not(containsString("artifactDirectories")))
        assertThat(metadata, not(containsString("buildSolution")))
    }

    @Test
    fun `selecting artifacts or build solutions remains unambiguous when a project opts in`() {
        val mpsProject = com.specificlanguages.mps.internal.make.TestModules(projectDir.resolve("b"))
        val lib = mpsProject.solution("lib")
        val buildSol = mpsProject.buildSolution("b", buildProjects = mapOf("bLibs" to listOf(lib)))
        projectDir
            .resolve("b/build.gradle.kts")
            .writeText(
                """
                import com.specificlanguages.mps.MainBuild

                plugins {
                    id("com.specificlanguages.mps")
                }

                version = "1.0"
                mps.mpsHome = layout.projectDirectory.dir("fake-mps")

                mps.builds {
                    create<MainBuild>("bLibs") {
                        buildSolutionDescriptor = file("${buildSol.relativeTo(projectDir.resolve("b")).invariantSeparatorsPath}")
                        antBuildScript = file("bLibs.xml")
                        artifactsDirectory = layout.buildDirectory.dir("artifacts/bLibs")
                    }
                }

                mps.makeModulesSeparately()
                """
                    .trimIndent()
            )
        projectDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                val contents = Attribute.of("com.specificlanguages.mps.contents", String::class.java)
                val makesSeparately = Attribute.of("com.specificlanguages.mps.makes-modules-separately", String::class.java)
                val b = configurations.create("b")
                dependencies {
                    b(project(":b"))
                }
                fun view(configure: AttributeContainer.() -> Unit): FileCollection = b.incoming.artifactView {
                    componentFilter { it is ProjectComponentIdentifier }
                    attributes(configure)
                }.files
                tasks.register("printSelections") {
                    val zipFiles = view {
                        attribute(contents, "artifacts")
                        attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, ArtifactTypeDefinition.ZIP_TYPE)
                    }
                    val dirFiles = view {
                        attribute(contents, "artifacts")
                        attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, ArtifactTypeDefinition.DIRECTORY_TYPE)
                    }
                    val nonOptedIn = view {
                        attribute(contents, "artifacts")
                        attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, ArtifactTypeDefinition.DIRECTORY_TYPE)
                        attribute(makesSeparately, "false")
                    }
                    val buildSolFiles = view {
                        attribute(contents, "build-solutions")
                    }
                    val root = rootDir
                    doLast {
                        println("zip=" + zipFiles.files.map { it.name })
                        println("dir=" + dirFiles.files.map { it.relativeTo(root).invariantSeparatorsPath })
                        println("nonOptedIn=" + nonOptedIn.files.map { it.name })
                        println("buildSol=" + buildSolFiles.files.map { it.relativeTo(root).invariantSeparatorsPath }.sorted())
                    }
                }
                """
                    .trimIndent()
            )

        val lines = runner("printSelections", "-x", ":b:zip", "-x", ":b:assembleBLibs").build().output.lines()

        assertThat(
            lines,
            hasItems(
                "zip=[b-1.0.zip]",
                "dir=[b/build/artifacts/bLibs]",
                "nonOptedIn=[]",
                "buildSol=[b/b/b.msd, b/b/models]",
            ),
        )
    }

    @Test
    fun `mpsLibraries asks for the artifacts of its dependencies`() {
        projectDir
            .resolve("a/build.gradle.kts")
            .appendText(
                """

                tasks.register("printContents") {
                    val contents = configurations["mpsLibraries"].attributes
                        .getAttribute(Attribute.of("com.specificlanguages.mps.contents", String::class.java))
                    doLast {
                        println("contents=" + contents)
                    }
                }
                """
                    .trimIndent()
            )

        val lines = runner(":a:printContents").build().output.lines()

        assertThat(lines, hasItem("contents=artifacts"))
    }

    @Test
    fun `consumers select the zip or the artifacts directories of a project dependency by contents and type`() {
        projectDir.resolve("b/build.gradle.kts").appendText("\nversion = \"1.0\"\n")
        projectDir
            .resolve("build.gradle.kts")
            .writeText(
                """
            repositories {
                maven {
                    url = uri("${projectDir.resolve("repo").toURI()}")
                    metadataSources { artifact() }
                }
            }

            val contents = Attribute.of("com.specificlanguages.mps.contents", String::class.java)
            val b = configurations.create("b")
            dependencies {
                b(project(":b"))
            }
            fun view(configure: AttributeContainer.() -> Unit): FileCollection = b.incoming.artifactView {
                componentFilter { it is ProjectComponentIdentifier }
                attributes(configure)
            }.files
            tasks.register("printFiles") {
                val artifacts = view {
                    attribute(contents, "artifacts")
                    attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, ArtifactTypeDefinition.ZIP_TYPE)
                }
                val directories = view {
                    attribute(contents, "artifacts")
                    attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, ArtifactTypeDefinition.DIRECTORY_TYPE)
                }
                val root = rootDir
                doLast {
                    println("artifacts=" + artifacts.files.map { it.name })
                    println("directories=" + directories.files.map { it.relativeTo(root).invariantSeparatorsPath })
                }
            }
            """
                    .trimIndent()
            )

        // Building the zip and the artifacts directories needs MPS. Only the resolved file names are of interest.
        val lines = runner("printFiles", "-x", ":b:zip", "-x", ":b:assembleBLibs").build().output.lines()

        assertThat(lines, hasItems("artifacts=[b-1.0.zip]", "directories=[b/build/artifacts/bLibs]"))
    }

    @Test
    fun `non-plugin consumer resolves zip with custom archiveBaseName via attributes in both make modes`() {
        configureOptedInBuildSolutions(projectDir)
        projectDir
            .resolve("b/build.gradle.kts")
            .appendText(
                """

                version = "1.0"
                tasks.named<Zip>("zip") {
                    archiveBaseName = "custom-b"
                }
                """
                    .trimIndent()
            )
        projectDir
            .resolve("build.gradle.kts")
            .writeText(
                """
                import org.gradle.api.artifacts.type.ArtifactTypeDefinition

                repositories {
                    maven {
                        url = uri("${projectDir.resolve("repo").toURI()}")
                        metadataSources { artifact() }
                    }
                }

                val mpsContents = Attribute.of("com.specificlanguages.mps.contents", String::class.java)
                val myConfig = configurations.register("myConfig") {
                    isCanBeConsumed = false
                    attributes {
                        attribute(mpsContents, "artifacts")
                        attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, ArtifactTypeDefinition.ZIP_TYPE)
                    }
                }

                dependencies {
                    myConfig(project(":b"))
                }

                tasks.register("printZip") {
                    val files = myConfig.get()
                    dependsOn(files)
                    doLast {
                        println("zips=" + files.files.map { it.name }.sorted())
                    }
                }
                """
                    .trimIndent()
            )

        val dryRunLines = runner("printZip", "--dry-run", "--warning-mode=fail").build().output.lines()
        assertThat(dryRunLines, hasItem(":b:zip SKIPPED"))

        val defaultModeLines = runner("printZip", "-x", ":b:zip", "--warning-mode=fail").build().output.lines()
        assertThat(defaultModeLines, hasItem("zips=[custom-b-1.0.zip, ext-1.0.zip]"))

        val antModeLines =
            runner("printZip", "-Pmps.makeModulesSeparately=false", "-x", ":b:zip", "--warning-mode=fail")
                .build()
                .output
                .lines()
        assertThat(antModeLines, hasItem("zips=[custom-b-1.0.zip, ext-1.0.zip]"))
    }

    @Test
    fun `artifactDirectories variant excludes unpublished main builds`() {
        projectDir
            .resolve("b/build.gradle.kts")
            .appendText(
                """

                mps.builds.create<MainBuild>("bSandboxes") {
                    published = false
                    buildSolutionDescriptor = file("bSandboxes.msd")
                    artifactsDirectory = layout.buildDirectory.dir("artifacts/bSandboxes")
                }
                """
                    .trimIndent()
            )
        appendPrintMpsLibrariesView(
            taskName = "printArtifactDirs",
            label = "dirs",
            attributeConfiguration =
                """
                attributes.attribute(
                    ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE,
                    ArtifactTypeDefinition.DIRECTORY_TYPE,
                )
                """,
        )

        val dryRun = runner(":a:antGenerateMain", "--dry-run").build().output.lines()
        assertThat(dryRun, hasItem(":b:assembleBLibs SKIPPED"))
        assertThat(dryRun, not(hasItem(":b:assembleBSandboxes SKIPPED")))

        val dirsOutput = runner(":a:printArtifactDirs", "-x", ":b:assembleBLibs").build().output.lines()
        assertThat(dirsOutput, hasItem("dirs=[b/build/artifacts/bLibs]"))
    }

    @Test
    fun `opted-in project dependencies expose and load build solutions`() {
        configureOptedInBuildSolutions(projectDir)
        appendPrintMpsLibrariesView(
            taskName = "printFiles",
            label = "files",
            attributeConfiguration =
                """attributes.attribute(Attribute.of("com.specificlanguages.mps.contents", String::class.java), "build-solutions")""",
        )

        val filesLines = runner(":a:printFiles", "-x", ":b:setup").build().output.lines()
        assertThat(filesLines, hasItem("files=[b/b/b.msd, b/b/models]"))

        val loadLines = runner(":a:printModulesToLoad", "-x", ":b:setup").build().output.lines()
        assertThat(loadLines, hasItems("input=a/a/a.msd", "input=b/b/b.msd"))
    }

    @Test
    fun `Ant tasks depend on assembling builds of project dependencies`() {
        val lines = runner(":a:generateMain", "--dry-run").build().output.lines()

        assertThat(lines, containsInRelativeOrder(":b:assembleBLibs SKIPPED", ":a:generateMain SKIPPED"))
        assertThat(lines, not(hasItem(":b:zip SKIPPED")))
    }

    @Test
    fun `Ant tasks get artifacts properties for project dependencies, external libraries and builds depended on`() {
        val lines =
            runEchoingGenerateMain(
                listOf(
                    "artifacts.bLibs",
                    "artifacts.ext",
                    "artifacts.lib",
                    "artifacts.base",
                    "artifacts.other",
                    "artifacts.main",
                )
            )

        val root = projectDir.canonicalFile
        assertThat(
            lines,
            hasItems(
                "[echo] artifacts.bLibs=${root.resolve("b/build/artifacts/bLibs").path}",
                "[echo] artifacts.ext=${root.resolve("a/build/dependencies/ext").path}",
                "[echo] artifacts.lib=${root.resolve("a/build/artifacts/lib").path}",
                "[echo] artifacts.base=${root.resolve("a/build/artifacts/base").path}",
                "[echo] artifacts.other=${'$'}{artifacts.other}",
                "[echo] artifacts.main=${'$'}{artifacts.main}",
            ),
        )
    }

    @Test
    fun `make tasks load the external libraries extracted in a run with the configuration cache`() {
        val aSol =
            com.specificlanguages.mps.internal.make
                .TestModules(projectDir.resolve("a"))
                .buildSolution(
                    "a",
                    buildProjects =
                        mapOf(
                            "base" to emptyList(),
                            "lib" to emptyList(),
                            "main" to emptyList(),
                            "other" to emptyList(),
                        ),
                )
        val aPath = aSol.relativeTo(projectDir.resolve("a")).invariantSeparatorsPath
        projectDir
            .resolve("a/build.gradle.kts")
            .appendText(
                """

                apply(plugin = "java-base")

                mps.javaLauncher = the<JavaToolchainService>().launcherFor { }
                mps.builds.configureEach {
                    buildSolutionDescriptor = file("$aPath")
                    antBuildScript = layout.projectDirectory.file("${'$'}name.xml")
                }
                mps.makeModulesSeparately()

                // Replaces the default project-loader, which the test repository does not have.
                dependencies {
                    "mpsMakeWorker"(files())
                }

                // Prints the external library directory from task inputs instead of making the build solutions.
                tasks.named<com.specificlanguages.mps.MakeTask>("makeBuildSolutionsUsingWorker") {
                    val inputFiles = inputs.files
                    val expectedDepsDir = layout.buildDirectory.dir("dependencies")
                    doFirst {
                        val depsDir = expectedDepsDir.get().asFile
                        val matchingRoots = inputFiles.files.filter { it == depsDir }
                        println("artifact roots: " + matchingRoots.joinToString())
                        println(
                            "artifact root contents: " +
                                matchingRoots.flatMap { root -> root.walkTopDown().filter { it.isFile }.toList() }.joinToString()
                        )
                        throw StopExecutionException()
                    }
                }
                """
                    .trimIndent()
            )

        val lines = runner(":a:generateAntBuildScripts", "--configuration-cache").build().output.lines()

        val externalLibrariesDirectory = projectDir.canonicalFile.resolve("a/build/dependencies")
        assertThat(lines, hasItem("artifact roots: ${externalLibrariesDirectory.path}"))
        assertThat(
            lines,
            hasItem("artifact root contents: ${externalLibrariesDirectory.resolve("ext/marker.txt").path}"),
        )
    }

    @Test
    fun `path variables take precedence over artifacts properties`() {
        val lines =
            runEchoingGenerateMain(
                listOf("artifacts.bLibs", "artifacts.ext"),
                """
                mps.pathVariables.put("artifacts.bLibs", file("bLibsOverride"))
                mps.pathVariables.put("artifacts.ext", file("extOverride"))
            """,
            )

        val root = projectDir.canonicalFile
        assertThat(
            lines,
            hasItems(
                "[echo] artifacts.bLibs=${root.resolve("a/bLibsOverride").path}",
                "[echo] artifacts.ext=${root.resolve("a/extOverride").path}",
            ),
        )
    }

    /**
     * Runs `:a:antGenerateMain` with a build file that echoes [properties], using a real Ant. The build scripts are not
     * generated and the builds `:a:main` depends on are excluded, everything else `:a:antGenerateMain` depends on does.
     */
    private fun runEchoingGenerateMain(properties: List<String>, extraConfiguration: String = ""): List<String> {
        projectDir.resolve("a/echo.xml").writeText(echoBuildXml(properties))
        projectDir
            .resolve("a/build.gradle.kts")
            .appendText(
                """

                apply(plugin = "java-base")

                repositories {
                    mavenCentral()
                }

                """
                    .trimIndent() +
                    "\n" +
                    antClasspathBuildScript() +
                    "\n\n" +
                    """
                    tasks.named<RunAnt>("antGenerateMain") {
                        buildFile = file("echo.xml")
                        targets = listOf("echo")
                    }
                    """
                        .trimIndent() +
                    "\n" +
                    extraConfiguration.trimIndent()
            )

        return runner(
                ":a:antGenerateMain",
                "-x",
                ":a:generateAntBuildScripts",
                "-x",
                ":b:assembleBLibs",
                "-x",
                ":a:assembleLib",
                "-x",
                ":a:assembleBase",
            )
            .build()
            .output
            .lines()
            .map { it.trim() }
    }

    private fun appendPrintMpsLibrariesView(taskName: String, label: String, attributeConfiguration: String) {
        projectDir
            .resolve("a/build.gradle.kts")
            .appendText(
                """

                tasks.register("$taskName") {
                    val files = configurations["mpsLibraries"].incoming.artifactView {
                        componentFilter { it is ProjectComponentIdentifier }
                        ${attributeConfiguration.trimIndent().replaceIndent("                        ").trimStart()}
                    }.files
                    val root = rootDir
                    doLast {
                        println("$label=" + files.files.map { it.relativeTo(root).invariantSeparatorsPath }.sorted())
                    }
                }
                """
                    .trimIndent()
            )
    }

    private fun runner(vararg arguments: String): GradleRunner = runner(projectDir, *arguments)
}

private fun configureOptedInBuildSolutions(projectDir: File) {
    val bSol =
        com.specificlanguages.mps.internal.make
            .TestModules(projectDir.resolve("b"))
            .buildSolution("b", buildProjects = mapOf("bLibs" to emptyList()))
    val bPath = bSol.relativeTo(projectDir.resolve("b")).invariantSeparatorsPath
    projectDir
        .resolve("b/build.gradle.kts")
        .appendText(
            """

            mps.builds.named("bLibs") {
                buildSolutionDescriptor = file("$bPath")
                antBuildScript = layout.projectDirectory.file("bLibs.xml")
            }
            mps.makeModulesSeparately()
            """
                .trimIndent()
        )
    val aSol =
        com.specificlanguages.mps.internal.make
            .TestModules(projectDir.resolve("a"))
            .buildSolution(
                "a",
                buildProjects =
                    mapOf(
                        "base" to emptyList(),
                        "lib" to emptyList(),
                        "main" to emptyList(),
                        "other" to emptyList(),
                    ),
            )
    val aPath = aSol.relativeTo(projectDir.resolve("a")).invariantSeparatorsPath
    projectDir
        .resolve("a/build.gradle.kts")
        .appendText(
            """

            dependencies {
                "mpsMakeWorker"(files())
            }
            mps.builds.configureEach {
                buildSolutionDescriptor = file("$aPath")
                antBuildScript = layout.projectDirectory.file("${'$'}name.xml")
            }
            mps.makeModulesSeparately()
            ${printTaskInputsTask("printModulesToLoad", "makeBuildSolutionsUsingWorker", "com.specificlanguages.mps.MakeTask")}
            """
                .trimIndent()
        )
}
