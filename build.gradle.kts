import com.specificlanguages.buildlogic.ApiCompatibilityCheckTask
import com.specificlanguages.buildlogic.CheckReleaseVersionsTask
import com.specificlanguages.buildlogic.SubprojectInfo
import com.specificlanguages.buildlogic.bundledLibraries
import org.gradle.api.artifacts.ProjectDependency

evaluationDependsOnChildren()

// Libraries are released as part of the plugins that bundle them, so only plugins are release subprojects.
val pluginProjects = subprojects.filter { it.plugins.hasPlugin(PluginConventionsPlugin::class) }

val subprojectInfos = pluginProjects.map { subproject ->
    val dependencies =
        listOf("api", "implementation", "runtimeOnly")
            .mapNotNull { subproject.configurations.findByName(it) }
            .flatMap { it.dependencies.withType<ProjectDependency>().map(ProjectDependency::getName) }
            .toSet()
    SubprojectInfo(
        name = subproject.name,
        version = subproject.version.toString(),
        path = rootDir.toPath().relativize(subproject.projectDir.toPath()).toString().replace('\\', '/'),
        dependencies = dependencies,
        bundledPaths =
            subproject.bundledLibraries.map {
                rootDir.toPath().relativize(it.projectDir.toPath()).toString().replace('\\', '/')
            },
    )
}

// Fails a release if a changed subproject or its dependents have not been bumped. Runs the per-subproject API
// compatibility checks too, so this single task covers version-policy validation. Not wired into `check`:
// it needs full git history and is meant for release preparation and CI.
tasks.register<CheckReleaseVersionsTask>("checkReleaseVersions") {
    group = "verification"
    description = "Checks that changed subprojects and their dependents are bumped, and that API changes are versioned."
    subprojects = subprojectInfos
    repositoryRoot = layout.projectDirectory
    dependsOn(pluginProjects.map { it.tasks.withType<ApiCompatibilityCheckTask>() })
}

// Everything CI checks through Gradle: compilation with warnings as errors, plugin validation, detekt and tests on
// every subproject, and the version policy. The build logic's own tests run whenever buildSrc changes.
tasks.register("verify") {
    group = "verification"
    description = "Runs every check that CI runs through Gradle."
    dependsOn(subprojects.map { it.tasks.named("build") })
    dependsOn(tasks.named("checkReleaseVersions"))
}
