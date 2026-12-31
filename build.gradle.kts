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
        path = subproject.projectDir.relativeTo(rootDir).invariantSeparatorsPath,
        dependencies = dependencies,
        bundledPaths = subproject.bundledLibraries.map { it.projectDir.relativeTo(rootDir).invariantSeparatorsPath },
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

// Runs Qodana's Docker-based inspections non-interactively against the committed baseline. Not wired into `verify`:
// it requires Docker and the `qodana` CLI and takes minutes to import and analyze the build, whereas `verify` is run
// frequently during development and mirrors the Gradle-based CI checks.
tasks.register<Exec>("qodana") {
    group = "verification"
    description = "Runs Qodana inspections non-interactively against the baseline (requires qodana CLI and Docker)."
    val projectDir = layout.projectDirectory.asFile
    val resultsDir = layout.buildDirectory.dir("reports/qodana").get().asFile
    val reportDir = resultsDir.resolve("report")
    workingDir = projectDir
    commandLine(
        "qodana",
        "scan",
        "--disable-update-checks",
        "--project-dir",
        projectDir.absolutePath,
        "--results-dir",
        resultsDir.absolutePath,
        "--report-dir",
        reportDir.absolutePath,
        "--baseline",
        "qodana.sarif.json",
        "--print-problems",
        "--fail-threshold",
        "0",
    )
    // Set at execution time so the configuration cache does not snapshot the entire host environment.
    doFirst { (this as Exec).environment("NONINTERACTIVE", "1") }
}
