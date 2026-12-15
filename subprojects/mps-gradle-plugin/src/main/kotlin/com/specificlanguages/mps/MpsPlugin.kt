package com.specificlanguages.mps

import com.specificlanguages.jbrtoolchain.JbrToolchainExtension
import com.specificlanguages.jbrtoolchain.JbrToolchainPlugin
import com.specificlanguages.mps.internal.ConfigurationNames
import com.specificlanguages.mps.internal.configureArtifactsDirectories
import com.specificlanguages.mps.internal.configureMbeddrIntegration
import com.specificlanguages.mps.internal.configurePublication
import com.specificlanguages.mps.internal.createBundledDependenciesContainer
import com.specificlanguages.mps.internal.createMpsBuildsContainer
import com.specificlanguages.mps.internal.make.configureMakeTasks
import com.specificlanguages.mps.internal.make.projectMakeTaskPlan
import com.specificlanguages.mps.internal.mustRunAfterCleanTasks
import com.specificlanguages.mps.internal.registerCleanMpsGeneratedTask
import com.specificlanguages.mps.internal.registerMpsLibraries
import com.specificlanguages.mpsplatformcache.MpsPlatformCache
import com.specificlanguages.mpsplatformcache.MpsPlatformCachePlugin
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
import org.gradle.api.file.ProjectLayout
import org.gradle.api.plugins.BasePlugin
import org.gradle.api.plugins.ExtensionContainer
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory
import org.gradle.api.tasks.TaskContainer
import org.gradle.api.tasks.TaskProvider
import org.gradle.jvm.toolchain.JavaToolchainService
import org.gradle.kotlin.dsl.*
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

            val makeModulesSeparatelyOptIn = MakeModulesSeparatelyOptIn()
            val mpsDefaults =
                registerMpsDefaultsExtension(
                    extensions,
                    layout,
                    mpsConfiguration,
                    mpsPlatformCache,
                    makeModulesSeparatelyOptIn,
                )

            val bundledDependencies = createBundledDependenciesContainer(objects, tasks, configurations)
            extensions.add(
                typeOf<NamedDomainObjectContainer<BundledDependency>>(),
                "bundledDependencies",
                bundledDependencies,
            )

            val libraries = registerMpsLibraries(mpsDefaults, bundledDependencies)

            configureTaskDefaults(tasks, providers, mpsDefaults)

            val mpsBuilds = createMpsBuildsContainer(objects, tasks)
            extensions.add(typeOf<PolymorphicDomainObjectContainer<MpsBuild>>(), "mpsBuilds", mpsBuilds)
            configureArtifactsDirectories(mpsBuilds, libraries, providers)
            val makeTaskPlan = projectMakeTaskPlan(mpsBuilds, mpsDefaults.pathVariables, providers, objects)

            configureMbeddrIntegration(project, mpsDefaults)

            val generateBuildScriptsTask =
                configureMakeTasks(
                    mpsBuilds,
                    makeTaskPlan,
                    mpsDefaults,
                    makeModulesSeparatelyOptIn,
                    libraries,
                    bundledDependencies,
                    mpsDistribution(mpsDefaults, mpsConfiguration, mpsPlatformCache),
                )
            registerCleanMpsGeneratedTask(mpsBuilds, fileSystemOperations)
            configurePublication(
                mpsBuilds,
                libraries,
                makeModulesSeparatelyOptIn,
                makeTaskPlan,
                bundledDependencies,
                softwareComponentFactory,
            )
            configureLifecycleTasks(tasks, mpsBuilds, generateBuildScriptsTask)
        }
    }

    private fun configureLifecycleTasks(
        tasks: TaskContainer,
        mpsBuilds: DomainObjectCollection<MpsBuild>,
        generateBuildScriptsTask: TaskProvider<MakeBuildSolutions>,
    ) {
        tasks.register("generate") {
            group = LifecycleBasePlugin.BUILD_GROUP
            description = "Generates the Ant build scripts and generates and compiles the modules of all MPS builds."

            dependsOn(generateBuildScriptsTask)
            dependsOn(Callable { mpsBuilds.map(MpsBuild::generateTask) })
        }

        tasks.named(LifecycleBasePlugin.ASSEMBLE_TASK_NAME) {
            dependsOn(Callable { mpsBuilds.withType(MainBuild::class.java).map(MainBuild::assembleTask) })
        }

        val test =
            tasks.register("test") {
                group = LifecycleBasePlugin.VERIFICATION_GROUP
                description = "Runs 'check' tasks of all MPS test builds."

                dependsOn(Callable { mpsBuilds.withType(TestBuild::class.java).map(TestBuild::assembleAndCheckTask) })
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

    /**
     * The files that identify the MPS distribution in `mpsDefaults.mpsHome`: the archive that the platform cache
     * extracted it from, or the `lib`, `plugins` and `languages` directories of an MPS home that the build sets.
     */
    private fun Project.mpsDistribution(
        mpsDefaults: MpsDefaultsExtension,
        mpsConfiguration: Provider<out Configuration>,
        mpsPlatformCache: MpsPlatformCache,
    ): FileCollection =
        files(
            mpsDefaults.mpsHome.map { home ->
                val directory = home.asFile
                val extractedByPlatformCache =
                    directory.startsWith(mpsPlatformCache.cacheRoot.get().asFile) &&
                        directory == mpsPlatformCache.getMpsRoot(mpsConfiguration).get()
                if (extractedByPlatformCache) mpsPlatformCache.getMpsDistribution(mpsConfiguration).get()
                else home.asFileTree.matching { include("lib/**", "plugins/**", "languages/**") }
            }
        )

    private fun registerMpsDefaultsExtension(
        extensions: ExtensionContainer,
        layout: ProjectLayout,
        mpsConfiguration: Provider<out Configuration>,
        mpsPlatformCache: MpsPlatformCache,
        makeModulesSeparatelyOptIn: MakeModulesSeparatelyOptIn,
    ): MpsDefaultsExtension =
        (extensions.create(
                MpsDefaultsExtension::class.java,
                "mpsDefaults",
                DefaultMpsDefaultsExtension::class.java,
                makeModulesSeparatelyOptIn,
            ) as MpsDefaultsExtension)
            .apply {
                mpsHome.convention(layout.dir(mpsPlatformCache.getMpsRoot(mpsConfiguration)))
                mpsLibrariesDirectory.convention(layout.buildDirectory.dir("dependencies"))
                javaLauncher.convention(extensions.getByType<JbrToolchainExtension>().javaLauncher)
                antClasspath.convention(
                    mpsHome.dir("lib/ant/lib").map {
                        it.asFileTree.matching {
                            include("*.jar")
                            // ant-mps.jar contains MpsLoadTask which depends on JDOM which is not found among the Ant
                            // libraries. If the jar is left on the classpath, Ant loads MpsLoadTask from its own
                            // classloader
                            // and does not use the classpath specified in the <taskdef> in the build script, leading to
                            // a NoClassDefFoundError.
                            exclude("ant-mps.jar")
                        }
                    }
                )
            }

    private fun configureTaskDefaults(
        tasks: TaskContainer,
        providers: ProviderFactory,
        mpsDefaults: MpsDefaultsExtension,
    ) {
        tasks.withType(RunAnt::class.java).configureEach {
            mustRunAfterCleanTasks()

            javaLauncher.convention(mpsDefaults.javaLauncher)
            pathProperties.put("mps_home", mpsDefaults.mpsHome.asFile)
            pathProperties.put("mps.home", mpsDefaults.mpsHome.asFile)
            pathProperties.put(
                "build.jna.library.path",
                mpsDefaults.mpsHome.zip(providers.systemProperty("os.arch")) { mpsHome, osArch ->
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

            pathProperties.putAll(mpsDefaults.pathVariables)

            valueProperties.put("version", providers.provider { project.version.toString() })
            classpath.convention(mpsDefaults.antClasspath)
        }
    }
}
