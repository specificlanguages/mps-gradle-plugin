package com.specificlanguages.mps

import com.specificlanguages.jbrtoolchain.JbrToolchainExtension
import com.specificlanguages.jbrtoolchain.JbrToolchainPlugin
import com.specificlanguages.mps.internal.*
import com.specificlanguages.mps.internal.make.*
import com.specificlanguages.mpsplatformcache.MpsPlatformCache
import com.specificlanguages.mpsplatformcache.MpsPlatformCachePlugin
import org.gradle.api.*
import org.gradle.api.artifacts.*
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.type.ArtifactTypeDefinition
import org.gradle.api.attributes.Usage
import org.gradle.api.component.SoftwareComponentContainer
import org.gradle.api.component.SoftwareComponentFactory
import org.gradle.api.file.FileCollection
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.file.ProjectLayout
import org.gradle.api.model.ObjectFactory
import org.gradle.api.plugins.BasePlugin
import org.gradle.api.plugins.ExtensionContainer
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.TaskContainer
import org.gradle.api.tasks.TaskProvider
import org.gradle.api.tasks.bundling.Zip
import org.gradle.jvm.toolchain.JavaToolchainService
import org.gradle.kotlin.dsl.*
import org.gradle.language.base.plugins.LifecycleBasePlugin
import java.io.File
import java.nio.file.Files
import java.util.concurrent.Callable
import javax.inject.Inject

/**
 * Finds directories with MPS-generated files under [roots]. Does not follow symbolic links and does not descend into
 * hidden directories or [excludedDirs].
 */
private fun allGeneratedDirs(roots: Set<File>, excludedDirs: Set<File>): Set<File> {
    val dirsToFind = arrayOf("source_gen", "source_gen.caches", "classes_gen", "test_gen", "test_gen.caches")
    val result = mutableSetOf<File>()
    val stack = roots.toMutableList()

    while (stack.isNotEmpty()) {
        val top = stack.removeAt(stack.size - 1)
        val files = top.listFiles() ?: continue

        for (file in files) {
            if (file.name.startsWith(".") || file in excludedDirs) { continue }
            if (Files.isSymbolicLink(file.toPath()) || !file.isDirectory) { continue }

            if (file.name in dirsToFind) {
                result.add(file)
            } else {
                stack.add(file)
            }
        }
    }

    return result
}

private const val CLEAN_MPS_GENERATED_TASK_NAME = "cleanMpsGenerated"

@Suppress("unused", "DEPRECATION")
open class MpsPlugin @Inject constructor(
    private val softwareComponentFactory: SoftwareComponentFactory,
    private val toolchains: JavaToolchainService,
    private val fileSystemOperations: FileSystemOperations
) : Plugin<Project> {

    override fun apply(project: Project) {
        project.run {
            pluginManager.apply(BasePlugin::class.java)
            pluginManager.apply(MpsPlatformCachePlugin::class.java)
            pluginManager.apply(JbrToolchainPlugin::class.java)

            val mpsConfiguration = registerMpsConfiguration(configurations)

            val mpsPlatformCache = MpsPlatformCachePlugin.getMpsPlatformCache(project)

            val makeModulesSeparatelyOptIn = MakeModulesSeparatelyOptIn()
            val mpsDefaults =
                registerMpsDefaultsExtension(
                    extensions, layout, mpsConfiguration, mpsPlatformCache, makeModulesSeparatelyOptIn
                )

            val bundledDependencies = createBundledDependenciesContainer(objects, tasks, configurations)
            extensions.add(
                typeOf<NamedDomainObjectContainer<BundledDependency>>(), "bundledDependencies",
                bundledDependencies
            )

            val apiConfiguration = configurations.dependencyScope(ConfigurationNames.API)

            val testImplementationConfiguration =
                configurations.dependencyScope(ConfigurationNames.TEST_IMPLEMENTATION) {
                    extendsFrom(apiConfiguration.get())
                }

            val embeddedConfiguration = configurations.dependencyScope(ConfigurationNames.EMBEDDED)

            val mpsLibraries = configurations.resolvable(ConfigurationNames.MPS_LIBRARIES) {
                extendsFrom(apiConfiguration.get(), testImplementationConfiguration.get(), embeddedConfiguration.get())
            }

            val resolveMpsLibraries = tasks.register("resolveMpsLibraries", Sync::class.java) {
                // Project dependencies are skipped: setup expects their sources to be MPS project libraries, and the
                // Ant tasks use their artifacts directories directly (see configureArtifactsDirectories), so they don't
                // need to be zipped and unzipped.
                val externalLibraries = mpsLibraries.map { cfg ->
                    cfg.incoming.artifactView { componentFilter { it !is ProjectComponentIdentifier } }.files
                }
                dependsOn(externalLibraries)
                from(externalLibraries.map { files -> files.map(project::zipTree) })

                into(mpsDefaults.mpsLibrariesDirectory)
                // Without external libraries, the library directory is still created, empty: make tasks pass it to
                // the make worker as an artifact root, and MPS fails to start if an artifact root does not exist.
                skipWhenSourceIsEmpty = false
                group = "build setup"
                description = "Downloads and extracts all external MPS libraries."
            }

            val setupTask = tasks.register("setup") {
                dependsOn(resolveMpsLibraries)
                dependsOn(Callable { bundledDependencies.map(BundledDependency::resolveTask) })
                dependsOn(Callable {
                    listOf(apiConfiguration.get(), testImplementationConfiguration.get(), embeddedConfiguration.get())
                        .flatMap { it.dependencies.withType(ProjectDependency::class.java) }
                        .map { dependency -> if (dependency.path == ":") ":setup" else "${dependency.path}:setup" }
                        .distinct()
                })

                group = "build setup"
                description = "Sets up the project and the projects it depends on so that it can be opened in MPS."
            }

            val mpsMakeWorkerConfiguration = configurations.register(ConfigurationNames.MPS_MAKE_WORKER) {
                isCanBeConsumed = false
                isTransitive = false

                defaultDependencies {
                    add(project.dependencies.create(DEFAULT_PROJECT_LOADER_DEPENDENCY))
                }
            }

            configureTaskDefaults(tasks, providers, mpsDefaults)

            val generateBuildScriptsTask = tasks.register("generateBuildScripts", MakeBuildSolutions::class.java)

            val mpsBuilds = createMpsBuildsContainer(objects, tasks, generateBuildScriptsTask)
            extensions.add(typeOf<PolymorphicDomainObjectContainer<MpsBuild>>(), "mpsBuilds", mpsBuilds)
            configureArtifactsDirectories(mpsBuilds, mpsLibraries, resolveMpsLibraries, providers)
            val moduleGraph = projectModuleGraph(mpsBuilds, providers, objects)

            configureMbeddrIntegration(project, mpsDefaults)

            val makeWorkerSlot = registerMakeWorkerSlot(project)
            tasks.withType(MakeTask::class.java).configureEach {
                // Make tasks write into directories that the clean tasks delete.
                mustRunAfter(BasePlugin.CLEAN_TASK_NAME, CLEAN_MPS_GENERATED_TASK_NAME)
                usesService(makeWorkerSlot)
                mpsHome.set(mpsDefaults.mpsHome)
                // The library directory is one artifact root, which the make worker searches recursively for modules.
                artifactRoots.from(resolveMpsLibraries.flatMap { it.destinationDirectory })
                pathVariables.set(mpsDefaults.pathVariables)
                workerClasspath.from(workerCodeLocation(), mpsMakeWorkerConfiguration)
                javaLauncher.convention(mpsDefaults.javaLauncher)
                maxHeapSize.convention("2g")
                workerDirectory.convention(layout.buildDirectory.dir("tmp/mpsMakeWorker"))
            }

            configureMakeTasks(
                mpsBuilds, makeModulesSeparatelyOptIn, moduleGraph, generateBuildScriptsTask, resolveMpsLibraries,
                bundledDependencies, mpsDefaults, mpsDistribution(mpsDefaults, mpsConfiguration, mpsPlatformCache),
                mpsLibraries,
            )

            generateBuildScriptsTask.configure {
                group = LifecycleBasePlugin.BUILD_GROUP
                description = "Generates the Ant build scripts of all MPS builds by making their build solutions."

                val otherProjects = otherProjectsBuildSolutions(mpsLibraries)
                dependsOn(setupTask, otherProjects)
                if (!makeModulesSeparatelyOptIn.requested) {
                    doNotTrackState("The Ant build scripts are declared only after mpsDefaults.makeModulesSeparately()")
                }

                val buildSolutions = provider { mpsBuilds.map { it.buildSolutionDescriptor.get().asFile } }
                buildSolutionDescriptors.from(buildSolutions)
                modulesToLoad.from(
                    moduleGraph.zip(buildSolutions, ModuleGraph::dependencies),
                    otherProjects.map { it.filter(::isModuleDescriptor) },
                )
                outputDirectories.from(moduleGraph.zip(buildSolutions) { graph, files ->
                    outputDirectoriesOf(graph.modulesOf(files))
                })
            }

            // Directories with MPS-generated files are searched for when the task runs, so that the search does not
            // make the files of the project inputs of the configuration cache. Directories of subprojects are skipped,
            // they belong to the subprojects.
            val cleanMpsGeneratedTask = tasks.register(CLEAN_MPS_GENERATED_TASK_NAME) {
                group = LifecycleBasePlugin.BUILD_GROUP
                description = "Deletes directories with MPS-generated files (source_gen, source_gen.caches, " +
                        "classes_gen, test_gen, test_gen.caches) in the MPS projects of all MPS builds."

                val mpsProjectDirectories = provider { mpsBuilds.map { it.mpsProjectDirectory.get().asFile }.toSet() }
                val buildDirectory = layout.buildDirectory.asFile
                val subprojectDirectories = subprojects.map { it.projectDir }.toSet()
                val fileSystemOperations = fileSystemOperations
                doLast {
                    val generatedDirs = allGeneratedDirs(
                        mpsProjectDirectories.get(),
                        subprojectDirectories + buildDirectory.get()
                    )
                    fileSystemOperations.delete { delete(generatedDirs) }
                }
            }

            tasks.named(BasePlugin.CLEAN_TASK_NAME) {
                dependsOn(cleanMpsGeneratedTask)
            }

            val zipTask = registerZipTask(mpsBuilds, this.tasks)

            configureLifecycleTasks(tasks, mpsBuilds, zipTask)

            val apiElementsConfiguration =
                registerApiElementsConfiguration(apiConfiguration, zipTask, configurations, objects)
            registerArtifactDirectoriesVariant(apiElementsConfiguration, mpsBuilds, providers, dependencies.attributesSchema)
            registerBuildSolutionsVariant(apiElementsConfiguration, mpsBuilds, moduleGraph, bundledDependencies)

            configurations[Dependency.DEFAULT_CONFIGURATION].apply {
                extendsFrom(apiElementsConfiguration.get())
                outgoing.artifact(zipTask)
            }

            registerMpsComponent(components, apiElementsConfiguration)
        }
    }

    private fun registerApiElementsConfiguration(
        apiConfiguration: Provider<out Configuration>,
        zipTask: TaskProvider<Zip>,
        configurations: ConfigurationContainer,
        objects: ObjectFactory
    ): NamedDomainObjectProvider<ConsumableConfiguration> = configurations.consumable(ConfigurationNames.API_ELEMENTS) {
        extendsFrom(apiConfiguration.get())
        this.outgoing.artifact(zipTask)
        this.attributes.attribute(
            Usage.USAGE_ATTRIBUTE,
            objects.named(Usage::class, Usage.JAVA_API)
        )
    }

    private fun registerZipTask(
        mpsBuilds: DomainObjectCollection<MpsBuild>,
        tasks: TaskContainer
    ): TaskProvider<Zip> = tasks.register("zip", Zip::class.java) {
        this.group = LifecycleBasePlugin.BUILD_GROUP
        this.description = "Packages the artifacts of all main published MPS builds into a ZIP archive."

        fun addToZipIfPublished(build: MainBuild) {
            val task = this
            val published = build.published

            task.dependsOn(build.published.map { if (it) build.assembleTask else emptyList<Task>() })

            task.into(build.published.map { if (it) build.buildArtifactsDirectory.asFile.map(File::getName) else "" }) {
                from(build.published.map {
                    if (it) build.buildArtifactsDirectory
                    else project.layout.buildDirectory.dir("nonexistent")
                })
                exclude { !published.getOrElse(false) }
            }
        }

        mpsBuilds.withType(MainBuild::class.java).all { addToZipIfPublished(this) }
    }

    private fun configureLifecycleTasks(
        tasks: TaskContainer,
        mpsBuilds: DomainObjectCollection<MpsBuild>,
        zipTask: TaskProvider<out Task>
    ) {
        tasks.named(LifecycleBasePlugin.ASSEMBLE_TASK_NAME) {
            dependsOn(zipTask)
        }

        val test = tasks.register("test") {
            group = LifecycleBasePlugin.VERIFICATION_GROUP
            description = "Runs 'check' tasks of all MPS test builds."

            dependsOn(Callable { mpsBuilds.withType(TestBuild::class.java).map { it.assembleAndCheckTask } })
        }

        tasks.named(LifecycleBasePlugin.CHECK_TASK_NAME) { dependsOn(test) }
    }

    private fun registerMpsComponent(
        components: SoftwareComponentContainer,
        apiElements: Provider<out Configuration>
    ) {
        val mpsComponent = softwareComponentFactory.adhoc("mps")
        val unpublished = setOf(ARTIFACT_DIRECTORIES_VARIANT, BUILD_SOLUTIONS_VARIANT)
        mpsComponent.addVariantsFromConfiguration(apiElements.get()) {
            if (configurationVariant.name in unpublished) {
                skip()
            } else {
                mapToMavenScope("compile")
            }
        }
        components.add(mpsComponent)
    }

    private fun registerMpsConfiguration(configurations: ConfigurationContainer): NamedDomainObjectProvider<Configuration> =
        configurations.register(ConfigurationNames.MPS) {
            isCanBeResolved = true
            isCanBeConsumed = false
        }

    /**
     * Registers the make tasks of the main builds once the project opts in with
     * [MpsDefaultsExtension.makeModulesSeparately], declares the Ant build scripts and source inputs of
     * `generateBuildScripts`, and makes `generate<Name>` depend on the make tasks instead of on `antGenerate<Name>`.
     */
    private fun Project.configureMakeTasks(
        mpsBuilds: PolymorphicDomainObjectContainer<MpsBuild>,
        optIn: MakeModulesSeparatelyOptIn,
        moduleGraph: Provider<ModuleGraph>,
        generateBuildScriptsTask: TaskProvider<MakeBuildSolutions>,
        resolveMpsLibraries: TaskProvider<Sync>,
        bundledDependencies: Collection<BundledDependency>,
        mpsDefaults: MpsDefaultsExtension,
        mpsDistribution: FileCollection,
        mpsLibraries: Provider<ResolvableConfiguration>,
    ) {
        var makeTasksByBuild = emptyMap<String, List<TaskProvider<MakeModuleCycle>>>()
        optIn.whenRequested {
            mpsBuilds.whenObjectAdded {
                throw GradleException(
                    "MPS build $name cannot be created after mpsDefaults.makeModulesSeparately() was called."
                )
            }
            val builds = mpsBuilds.withType(MainBuild::class.java).map { build ->
                PlannedBuild(build.name, build.buildSolutionDescriptor.get().asFile, build.buildFile.get().asFile)
            }
            val makeTasks = planModuleCycleMakeTasks(
                builds = builds,
                buildSolutions = mpsBuilds.map { it.buildSolutionDescriptor.get().asFile },
                graph = moduleGraph.get(),
                pathVariables = mpsDefaults.pathVariables.get(),
                read = gradleFileReader(providers, objects),
            )
            val buildSolutionMakeTask = planBuildSolutionMakeTask(
                buildSolutions = mpsBuilds.map { it.buildSolutionDescriptor.get().asFile },
                graph = moduleGraph.get(),
                pathVariables = mpsDefaults.pathVariables.get(),
                read = gradleFileReader(providers, objects),
            )
            makeTasksByBuild = registerMakeTasks(
                tasks, objects, makeTasks, buildSolutionMakeTask, generateBuildScriptsTask, bundledDependencies,
            )
            generateBuildScriptsTask.configure {
                // Loaded as source modules, so their models are inputs too.
                dependencySources.from(otherProjectsBuildSolutions(mpsLibraries))
            }
            tasks.withType(MakeTask::class.java).configureEach {
                dependsOn(resolveMpsLibraries)
                this.mpsDistribution.from(mpsDistribution)
            }
        }

        mpsBuilds.configureEach {
            val build = this
            generateTask.configure {
                dependsOn(Callable {
                    if (optIn.requested && build is MainBuild) {
                        // The build solutions are made by generateBuildScripts.
                        makeTasksByBuild[build.name].orEmpty() + generateBuildScriptsTask
                    } else {
                        listOf(build.antGenerateTask)
                    }
                })
            }
        }
    }

    /**
     * The files that identify the MPS distribution in `mpsDefaults.mpsHome`: the archive that the platform cache
     * extracted it from, or the `lib`, `plugins` and `languages` directories of an MPS home that the build sets.
     */
    private fun Project.mpsDistribution(
        mpsDefaults: MpsDefaultsExtension,
        mpsConfiguration: Provider<out Configuration>,
        mpsPlatformCache: MpsPlatformCache,
    ): FileCollection = files(mpsDefaults.mpsHome.map { home ->
        val directory = home.asFile
        val extractedByPlatformCache = directory.startsWith(mpsPlatformCache.cacheRoot.get().asFile) &&
                directory == mpsPlatformCache.getMpsRoot(mpsConfiguration).get()
        if (extractedByPlatformCache) mpsPlatformCache.getMpsDistribution(mpsConfiguration).get()
        else home.asFileTree.matching { include("lib/**", "plugins/**", "languages/**") }
    })

    private fun registerMpsDefaultsExtension(
        extensions: ExtensionContainer,
        layout: ProjectLayout,
        mpsConfiguration: Provider<out Configuration>,
        mpsPlatformCache: MpsPlatformCache,
        makeModulesSeparatelyOptIn: MakeModulesSeparatelyOptIn,
    ): MpsDefaultsExtension =
        (extensions.create(
            MpsDefaultsExtension::class.java, "mpsDefaults", DefaultMpsDefaultsExtension::class.java,
            makeModulesSeparatelyOptIn,
        ) as MpsDefaultsExtension).apply {
            mpsHome.convention(layout.dir(mpsPlatformCache.getMpsRoot(mpsConfiguration)))
            mpsLibrariesDirectory.convention(layout.buildDirectory.dir("dependencies"))
            javaLauncher.convention(extensions.getByType<JbrToolchainExtension>().javaLauncher)
            antClasspath.convention(mpsHome.dir("lib/ant/lib").map {
                it.asFileTree.matching {
                    include("*.jar")
                    // ant-mps.jar contains MpsLoadTask which depends on JDOM which is not found among the Ant
                    // libraries. If the jar is left on the classpath, Ant loads MpsLoadTask from its own classloader
                    // and does not use the classpath specified in the <taskdef> in the build script, leading to
                    // a NoClassDefFoundError.
                    exclude("ant-mps.jar")
                }
            })
        }

    private fun configureTaskDefaults(
        tasks: TaskContainer,
        providers: ProviderFactory,
        mpsDefaults: MpsDefaultsExtension,
    ) {
        tasks.withType(RunAnt::class.java).configureEach {
            // RunAnt tasks declare no outputs, and the cleanMpsGenerated task does not declare the directories it
            // deletes, so Gradle would not otherwise keep the clean tasks from running at the same time.
            mustRunAfter(BasePlugin.CLEAN_TASK_NAME, CLEAN_MPS_GENERATED_TASK_NAME)

            javaLauncher.convention(mpsDefaults.javaLauncher)
            pathProperties.put("mps_home", mpsDefaults.mpsHome.asFile)
            pathProperties.put("mps.home", mpsDefaults.mpsHome.asFile)
            pathProperties.put(
                "build.jna.library.path",
                mpsDefaults.mpsHome.zip(providers.systemProperty("os.arch")) { mpsHome, osArch ->
                    val jnaArch = when (osArch) {
                        "x86_64" -> "amd64"
                        else -> osArch
                    }

                    mpsHome.dir("lib/jna/$jnaArch").asFile }
            )
            pathProperties.put("build.mps.config.path", temporaryDir.resolve("config"))
            pathProperties.put("build.mps.system.path", temporaryDir.resolve("system"))
            pathProperties.put("mps.log.dir", temporaryDir.resolve("log"))

            pathProperties.putAll(mpsDefaults.pathVariables)

            valueProperties.put("version", providers.provider { project.version.toString() })
            classpath.convention(mpsDefaults.antClasspath)
        }
    }
}


/**
 * The sources that other projects in [mpsLibraries] publish for the build solutions of their published main builds and
 * the modules that they depend on: their descriptors, model roots and Java libraries.
 */
private fun otherProjectsBuildSolutions(mpsLibraries: Provider<ResolvableConfiguration>): Provider<FileCollection> =
    mpsLibraries.map { configuration ->
        configuration.incoming.artifactView {
            componentFilter { it is ProjectComponentIdentifier }
            attributes.attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, BUILD_SOLUTION_ARTIFACT_TYPE)
        }.files
    }
