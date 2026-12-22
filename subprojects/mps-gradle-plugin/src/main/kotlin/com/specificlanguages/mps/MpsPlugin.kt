package com.specificlanguages.mps

import com.specificlanguages.jbrtoolchain.JbrToolchainExtension
import com.specificlanguages.jbrtoolchain.JbrToolchainPlugin
import com.specificlanguages.mps.internal.ConfigurationNames
import com.specificlanguages.mps.internal.configureArtifactsDirectories
import com.specificlanguages.mps.internal.configureMbeddrIntegration
import com.specificlanguages.mps.internal.configurePublication
import com.specificlanguages.mps.internal.createBundledDependenciesContainer
import com.specificlanguages.mps.internal.createMpsBuildsContainer
import com.specificlanguages.mps.internal.make.ModuleDepsReader
import com.specificlanguages.mps.internal.make.configureMakeTasks
import com.specificlanguages.mps.internal.make.gradleFileReader
import com.specificlanguages.mps.internal.make.projectMakeTaskPlan
import com.specificlanguages.mps.internal.mustRunAfterCleanTasks
import com.specificlanguages.mps.internal.registerCleanMpsGeneratedTask
import com.specificlanguages.mps.internal.registerMpsLibraries
import com.specificlanguages.mps.internal.registerMpsParallelismService
import com.specificlanguages.mpsplatformcache.MpsPlatformCache
import com.specificlanguages.mpsplatformcache.MpsPlatformCachePlugin
import java.io.File
import java.util.concurrent.Callable
import javax.inject.Inject
import org.gradle.api.DomainObjectCollection
import org.gradle.api.NamedDomainObjectContainer
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.Plugin
import org.gradle.api.PolymorphicDomainObjectContainer
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.ConfigurationContainer
import org.gradle.api.component.SoftwareComponentFactory
import org.gradle.api.file.FileCollection
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.plugins.BasePlugin
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory
import org.gradle.api.services.BuildService
import org.gradle.api.tasks.TaskContainer
import org.gradle.api.tasks.TaskProvider
import org.gradle.jvm.toolchain.JavaToolchainService
import org.gradle.kotlin.dsl.getByType
import org.gradle.language.base.plugins.LifecycleBasePlugin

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
            val makeModulesSeparatelyOptIn = MakeModulesSeparatelyOptIn()
            val moduleDepsReader = ModuleDepsReader(gradleFileReader(providers, objects))
            val discoveredMpsProjects = linkedSetOf<File>()
            val mpsBuilds = createMpsBuildsContainer(objects, tasks, parallelismService)
            val bundledDependencies = createBundledDependenciesContainer(objects, tasks, configurations)
            val mps =
                registerMpsExtension(
                    mpsConfiguration,
                    mpsPlatformCache,
                    mpsBuilds,
                    bundledDependencies,
                    parallelismService,
                    makeModulesSeparatelyOptIn,
                    moduleDepsReader,
                    discoveredMpsProjects,
                )

            val libraries = registerMpsLibraries(mps)
            configureTaskDefaults(tasks, providers, mps)
            configureArtifactsDirectories(mpsBuilds, libraries, providers)
            val makeTaskPlan =
                projectMakeTaskPlan(
                    mpsBuilds,
                    mps.pathVariables,
                    providers,
                    moduleDepsReader,
                    makeModulesSeparatelyOptIn,
                )
            configureMbeddrIntegration(project, mps)

            val generateBuildScriptsTask =
                configureMakeTasks(
                    makeTaskPlan,
                    mps,
                    makeModulesSeparatelyOptIn,
                    libraries,
                    mpsDistribution(mps, mpsConfiguration, mpsPlatformCache),
                    moduleDepsReader,
                    discoveredMpsProjects,
                )
            registerCleanMpsGeneratedTask(mpsBuilds, makeModulesSeparatelyOptIn, makeTaskPlan, fileSystemOperations)
            configurePublication(
                mpsBuilds,
                libraries,
                makeModulesSeparatelyOptIn,
                makeTaskPlan,
                bundledDependencies,
                softwareComponentFactory,
            )
            configureLifecycleTasks(tasks, mpsBuilds, generateBuildScriptsTask, moduleDepsReader)
        }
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

    private fun registerMpsConfiguration(
        configurations: ConfigurationContainer
    ): NamedDomainObjectProvider<Configuration> =
        configurations.register(ConfigurationNames.MPS) {
            isCanBeResolved = true
            isCanBeConsumed = false
        }

    private fun Project.mpsDistribution(
        mps: MpsExtension,
        mpsConfiguration: Provider<out Configuration>,
        mpsPlatformCache: MpsPlatformCache,
    ): FileCollection =
        files(
            mps.mpsHome.map { home ->
                val directory = home.asFile
                val extractedByPlatformCache =
                    directory.startsWith(mpsPlatformCache.cacheRoot.get().asFile) &&
                        directory == mpsPlatformCache.getMpsRoot(mpsConfiguration).get()
                if (extractedByPlatformCache) mpsPlatformCache.getMpsDistribution(mpsConfiguration).get()
                else home.asFileTree.matching { include("lib/**", "plugins/**", "languages/**") }
            }
        )

    private fun Project.registerMpsExtension(
        mpsConfiguration: Provider<out Configuration>,
        mpsPlatformCache: MpsPlatformCache,
        mpsBuilds: PolymorphicDomainObjectContainer<MpsBuild>,
        bundledDependencies: NamedDomainObjectContainer<BundledDependency>,
        parallelismService: Provider<out BuildService<*>>,
        makeModulesSeparatelyOptIn: MakeModulesSeparatelyOptIn,
        moduleDepsReader: ModuleDepsReader,
        discoveredMpsProjects: MutableSet<File>,
    ): MpsExtension =
        extensions
            .create(
                MpsExtension::class.java,
                "mps",
                DefaultMpsExtension::class.java,
                mpsBuilds,
                bundledDependencies,
                parallelismService,
                makeModulesSeparatelyOptIn,
                layout,
                moduleDepsReader,
                discoveredMpsProjects,
                logger,
            )
            .apply {
                mpsHome.convention(layout.dir(mpsPlatformCache.getMpsRoot(mpsConfiguration)))
                javaLauncher.convention(extensions.getByType<JbrToolchainExtension>().javaLauncher)
                antClasspath.convention(
                    mpsHome.dir("lib/ant/lib").map {
                        it.asFileTree.matching {
                            include("*.jar")
                            exclude("ant-mps.jar")
                        }
                    }
                )
            }

    private fun configureTaskDefaults(
        tasks: TaskContainer,
        providers: ProviderFactory,
        mps: MpsExtension,
    ) {
        tasks.withType(RunAnt::class.java).configureEach {
            mustRunAfterCleanTasks()

            javaLauncher.convention(mps.javaLauncher)
            pathProperties.put("mps_home", mps.mpsHome.asFile)
            pathProperties.put("mps.home", mps.mpsHome.asFile)
            pathProperties.put(
                "build.jna.library.path",
                mps.mpsHome.zip(providers.systemProperty("os.arch")) { mpsHome, osArch ->
                    val jnaArch =
                        when (osArch) {
                            "x86_64" -> "amd64"
                            else -> osArch
                        }

                    mpsHome.dir("lib/jna/$jnaArch").asFile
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
