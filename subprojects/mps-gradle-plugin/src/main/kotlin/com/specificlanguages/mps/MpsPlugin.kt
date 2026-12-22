package com.specificlanguages.mps

import com.specificlanguages.jbrtoolchain.JbrToolchainExtension
import com.specificlanguages.jbrtoolchain.JbrToolchainPlugin
import com.specificlanguages.mps.internal.ConfigurationNames
import com.specificlanguages.mps.internal.MpsLibraries
import com.specificlanguages.mps.internal.configureArtifactsDirectories
import com.specificlanguages.mps.internal.configureMbeddrIntegration
import com.specificlanguages.mps.internal.configurePublication
import com.specificlanguages.mps.internal.createBundledDependenciesContainer
import com.specificlanguages.mps.internal.createMpsBuildsContainer
import com.specificlanguages.mps.internal.make.ModuleDepsReader
import com.specificlanguages.mps.internal.make.configureMakeTaskDefaults
import com.specificlanguages.mps.internal.make.gradleFileReader
import com.specificlanguages.mps.internal.make.registerExecuteGeneratorsConfiguration
import com.specificlanguages.mps.internal.make.registerGenerateBuildScriptsTask
import com.specificlanguages.mps.internal.make.registerModuleDepsTasks
import com.specificlanguages.mps.internal.make.registerWorkerConfiguration
import com.specificlanguages.mps.internal.mustRunAfterCleanTasks
import com.specificlanguages.mps.internal.registerCleanMpsGeneratedTask
import com.specificlanguages.mps.internal.registerMpsLibraries
import com.specificlanguages.mps.internal.registerMpsParallelismService
import com.specificlanguages.mpsplatformcache.MpsPlatformCachePlugin
import java.io.File
import java.util.concurrent.Callable
import javax.inject.Inject
import org.gradle.api.DomainObjectCollection
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.ConfigurationContainer
import org.gradle.api.component.SoftwareComponentFactory
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.plugins.BasePlugin
import org.gradle.api.provider.ProviderFactory
import org.gradle.api.tasks.TaskContainer
import org.gradle.api.tasks.TaskProvider
import org.gradle.jvm.toolchain.JavaToolchainService
import org.gradle.kotlin.dsl.getByType
import org.gradle.language.base.plugins.LifecycleBasePlugin

internal val MPS_HOME_BUILD_PROJECT_MACROS: Set<String> = setOf("mps_home", "mps.home")

@Suppress("unused")
open class MpsPlugin
@Inject
constructor(
    private val softwareComponentFactory: SoftwareComponentFactory,
    private val toolchains: JavaToolchainService,
    private val fileSystemOperations: FileSystemOperations,
) : Plugin<Project> {

    override fun apply(project: Project) {
        project.run {
            pluginManager.apply(BasePlugin::class.java)
            pluginManager.apply(MpsPlatformCachePlugin::class.java)
            pluginManager.apply(JbrToolchainPlugin::class.java)

            val mpsConfiguration = registerMpsConfiguration(configurations)
            val mpsPlatformCache = MpsPlatformCachePlugin.getMpsPlatformCache(project)
            val parallelismService = registerMpsParallelismService(project)
            val moduleDepsReader = ModuleDepsReader(gradleFileReader(providers, objects))
            val discoveredMpsProjects = linkedSetOf<File>()
            val mpsBuilds = createMpsBuildsContainer(objects, tasks, parallelismService)
            val bundledDependencies = createBundledDependenciesContainer(objects, tasks, configurations)
            val externalLibraryDirectories = objects.fileCollection()

            val libraries: MpsLibraries = registerMpsLibraries(externalLibraryDirectories, bundledDependencies)
            val cleanMpsGeneratedExtraOutputs = registerCleanMpsGeneratedTask(mpsBuilds, fileSystemOperations)
            val apiElements = configurePublication(mpsBuilds, libraries, softwareComponentFactory)

            val mps =
                extensions
                    .create(
                        MpsExtension::class.java,
                        "mps",
                        DefaultMpsExtension::class.java,
                        externalLibraryDirectories,
                        mpsBuilds,
                        bundledDependencies,
                        parallelismService,
                        project,
                        libraries,
                        apiElements,
                        cleanMpsGeneratedExtraOutputs,
                        moduleDepsReader,
                        discoveredMpsProjects,
                    )
                    .apply {
                        mpsHome.convention(layout.dir(mpsPlatformCache.getMpsRoot(mpsConfiguration)))
                        javaLauncher.convention(extensions.getByType<JbrToolchainExtension>().javaLauncher)
                        pathVariables.finalizeValueOnRead()
                        antClasspath.convention(
                            mpsHome.dir("lib/ant/lib").map {
                                it.asFileTree.matching {
                                    include("*.jar")
                                    exclude("ant-mps.jar")
                                }
                            }
                        )
                    } as DefaultMpsExtension

            val workerConfiguration = registerWorkerConfiguration()
            val executeGeneratorsConfiguration = registerExecuteGeneratorsConfiguration()

            configureTaskDefaults(tasks, providers, mps)
            configureMakeTaskDefaults(mps, libraries)
            val generateBuildScriptsTask =
                registerGenerateBuildScriptsTask(mps, libraries, executeGeneratorsConfiguration, moduleDepsReader)
            registerModuleDepsTasks(mps, libraries, workerConfiguration, discoveredMpsProjects)
            configureArtifactsDirectories(mpsBuilds, libraries, providers)
            configureMbeddrIntegration(project, mps)
            configureLifecycleTasks(tasks, mpsBuilds, generateBuildScriptsTask, moduleDepsReader)
        }
    }

    private fun registerMpsConfiguration(
        configurations: ConfigurationContainer
    ): NamedDomainObjectProvider<Configuration> =
        configurations.register(ConfigurationNames.MPS) {
            isCanBeResolved = true
            isCanBeConsumed = false
        }

    private fun configureLifecycleTasks(
        tasks: TaskContainer,
        mpsBuilds: DomainObjectCollection<MpsBuild>,
        generateBuildScriptsTask: TaskProvider<MakeBuildSolutions>,
        moduleDepsReader: ModuleDepsReader,
    ) {
        tasks.register("generate") {
            group = LifecycleBasePlugin.BUILD_GROUP
            description = "Generates the Ant build scripts and generates and compiles the modules of all MPS builds."

            dependsOn(generateBuildScriptsTask)
            dependsOn(Callable { mpsBuilds.map(MpsBuild::generateTask) })
        }

        tasks.named(LifecycleBasePlugin.ASSEMBLE_TASK_NAME) {
            dependsOn(
                Callable {
                    val assembleTasks = mpsBuilds.withType(MainBuild::class.java).map(MainBuild::assembleTask)
                    if (moduleDepsReader.missingDepsFiles.isNotEmpty()) {
                        assembleTasks + generateBuildScriptsTask
                    } else {
                        assembleTasks
                    }
                }
            )
        }

        val test =
            tasks.register("test") {
                group = LifecycleBasePlugin.VERIFICATION_GROUP
                description = "Runs 'check' tasks of all MPS test builds."

                dependsOn(
                    Callable {
                        val testTasks = mpsBuilds.withType(TestBuild::class.java).map(TestBuild::assembleAndCheckTask)
                        if (moduleDepsReader.missingDepsFiles.isNotEmpty()) {
                            testTasks + generateBuildScriptsTask
                        } else {
                            testTasks
                        }
                    }
                )
            }

        tasks.named(LifecycleBasePlugin.CHECK_TASK_NAME) { dependsOn(test) }
    }

    private fun configureTaskDefaults(
        tasks: TaskContainer,
        providers: ProviderFactory,
        mps: MpsExtension,
    ) {
        tasks.withType(RunAnt::class.java).configureEach {
            mustRunAfterCleanTasks()

            javaLauncher.convention(mps.javaLauncher)
            for (property in MPS_HOME_BUILD_PROJECT_MACROS) {
                pathProperties.put(property, mps.mpsHome.asFile)
            }
            pathProperties.put(
                "build.jna.library.path",
                mps.mpsHome.zip(providers.systemProperty("os.arch")) { home, osArch ->
                    val jnaArch =
                        when (osArch) {
                            "x86_64" -> "amd64"
                            else -> osArch
                        }

                    home.dir("lib/jna/$jnaArch").asFile
                },
            )
            pathProperties.put("build.mps.config.path", temporaryDir.resolve("config"))
            pathProperties.put("build.mps.system.path", temporaryDir.resolve("system"))
            pathProperties.put("mps.log.dir", temporaryDir.resolve("log"))

            pathProperties.putAll(mps.pathVariables)

            valueProperties.put("version", providers.provider { project.version.toString() })
            classpath.convention(mps.antClasspath)
        }
    }
}
