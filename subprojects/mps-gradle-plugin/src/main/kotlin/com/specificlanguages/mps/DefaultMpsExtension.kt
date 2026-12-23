package com.specificlanguages.mps

import com.specificlanguages.mps.internal.DefaultCachingOptions
import com.specificlanguages.mps.internal.DerivedBuildRegistry
import com.specificlanguages.mps.internal.MpsLibraries
import com.specificlanguages.mps.internal.enableMakingModulesSeparatelyInPublication
import com.specificlanguages.mps.internal.make.ModuleDepsReader
import com.specificlanguages.mps.internal.make.enableMakingModulesSeparatelyInMakeTasks
import com.specificlanguages.mps.internal.make.planMakeTasks
import com.specificlanguages.mps.internal.make.resolvedMpsBuilds
import com.specificlanguages.mps.internal.populateMpsBuildsFromBuildSolutions
import java.io.File
import javax.inject.Inject
import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.api.NamedDomainObjectContainer
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.PolymorphicDomainObjectContainer
import org.gradle.api.Project
import org.gradle.api.artifacts.ConsumableConfiguration
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Provider
import org.gradle.api.services.BuildService

/** Default implementation of [MpsExtension] backing the `mps` extension registered by [MpsPlugin]. */
internal abstract class DefaultMpsExtension
@Inject
constructor(
    override val externalLibraryDirectories: ConfigurableFileCollection,
    override val builds: PolymorphicDomainObjectContainer<MpsBuild>,
    override val bundledDependencies: NamedDomainObjectContainer<BundledDependency>,
    override val parallelismService: Provider<out BuildService<*>>,
    private val project: Project,
    private val libraries: MpsLibraries,
    @Suppress("UnstableApiUsage") private val apiElements: NamedDomainObjectProvider<ConsumableConfiguration>,
    private val cleanMpsGeneratedExtraOutputs: ListProperty<File>,
    private val moduleDepsReader: ModuleDepsReader,
) : MpsExtension {
    @get:Inject protected abstract val objects: ObjectFactory

    private val cachingOptions: DefaultCachingOptions by lazy {
        objects.newInstance(DefaultCachingOptions::class.java)
    }
    private val derivedBuildRegistry = DerivedBuildRegistry()

    internal val discoveredMpsProjects: MutableSet<File> = linkedSetOf()

    override val caching: CachingOptions
        get() = cachingOptions

    internal var makesModulesSeparately = false
        private set

    init {
        builds.whenObjectAdded {
            if (makesModulesSeparately) {
                throw GradleException("MPS build $name cannot be created after mps.makeModulesSeparately() was called.")
            }
        }
        builds.whenObjectRemoved {
            if (makesModulesSeparately) {
                throw GradleException("MPS build $name cannot be removed after mps.makeModulesSeparately() was called.")
            }
            derivedBuildRegistry.remove(this)
        }
    }

    override fun builds(action: Action<in PolymorphicDomainObjectContainer<MpsBuild>>) = action.execute(builds)

    override fun buildsFromBuildSolutions(vararg descriptors: Any) {
        if (makesModulesSeparately) {
            throw GradleException("mps.buildsFromBuildSolutions() must be called before mps.makeModulesSeparately().")
        }
        populateMpsBuildsFromBuildSolutions(
            builds,
            derivedBuildRegistry,
            descriptors,
            project.layout,
            moduleDepsReader,
            discoveredMpsProjects,
            project.logger,
        )
    }

    override fun bundledDependencies(action: Action<in NamedDomainObjectContainer<BundledDependency>>) =
        action.execute(bundledDependencies)

    override fun caching(action: Action<in CachingOptions>) = action.execute(caching)

    override fun makeModulesSeparately() {
        if (makesModulesSeparately) {
            throw GradleException("mps.makeModulesSeparately() was already called.")
        }
        makesModulesSeparately = true
        val cachingConfig = cachingOptions.snapshot()
        val plan =
            planMakeTasks(
                resolvedMpsBuilds(builds),
                pathVariables.get(),
                moduleDepsReader,
                cachingConfig.extraOutputRules,
            )
        project.enableMakingModulesSeparatelyInMakeTasks(plan, this, libraries, cachingConfig.ignoredBuildConcepts)
        cleanMpsGeneratedExtraOutputs.set(plan.extraOutputDirectories)
        project.enableMakingModulesSeparatelyInPublication(apiElements, plan, builds, libraries, bundledDependencies)
    }
}
