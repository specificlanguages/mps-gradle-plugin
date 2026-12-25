import com.specificlanguages.buildlogic.ApiCompatibilityCheckTask
import com.specificlanguages.buildlogic.CheckPublishedDependenciesTask
import com.specificlanguages.buildlogic.CheckSnapshotDependenciesTask
import com.specificlanguages.buildlogic.PrepareReleaseTask
import com.specificlanguages.buildlogic.TagReleaseTask
import com.specificlanguages.buildlogic.stripSnapshotSuffix

plugins {
    id("subproject-conventions")
    id("com.gradle.plugin-publish")
    id("org.gradle.kotlin.kotlin-dsl")
    id("org.jetbrains.kotlinx.binary-compatibility-validator")
    id("dev.detekt")
}

java {
    withSourcesJar()
}

gradlePlugin {
    website = "https://specificlanguages.com"
    vcsUrl = "https://github.com/specificlanguages/mps-gradle-plugin"
}

kotlin {
    compilerOptions {
        allWarningsAsErrors = true
    }
}

// Only the plain `detekt` task, which `check` runs, is reliable here. The type-resolving `detektMain` and
// `detektTest` tasks do not apply the compiler plugins of `kotlin-dsl` (SAM-with-receiver, assignment), so lambdas
// passed as `Action<T>` fail to resolve and the analysis reports compiler errors.
detekt {
    config.setFrom(rootProject.layout.projectDirectory.file("config/detekt/detekt.yml"))
    buildUponDefaultConfig = true
}

tasks.validatePlugins {
    enableStricterValidation = true
    failOnWarning = true
}

group = "com.specificlanguages"

val subprojectVersionProvider = provider { project.version.toString() }

// Fails if the version bump in gradle.properties is smaller than the change to the subproject's public API
// requires (a removed or changed declaration needs a major bump, a newly added one a minor bump). The public
// API is taken from the binary-compatibility-validator `.api` dump, compared against its last released version.
tasks.register<ApiCompatibilityCheckTask>("checkApiCompatibility") {
    subprojectName = project.name
    targetVersion = subprojectVersionProvider.map(::stripSnapshotSuffix)
    currentApiFile.from(layout.projectDirectory.file("api/${project.name}.api"))
    apiFilePath = "subprojects/${project.name}/api/${project.name}.api"
    repositoryRoot = rootProject.layout.projectDirectory
}

// The version of a project dependency lands in the published POM as-is, so publishing must not proceed while
// a dependency is at a snapshot version, at a prerelease version for a stable release, or not published yet.
val projectDependencyCoordinates = provider {
    listOf("api", "implementation")
        .mapNotNull { configurations.findByName(it) }
        .flatMap { it.dependencies.withType<ProjectDependency>() }
        .map { "${it.group}:${it.name}:${it.version}" }
}

val checkSnapshotDependencies =
    tasks.register<CheckSnapshotDependenciesTask>("checkSnapshotDependencies") {
        group = "verification"
        description = "Checks that project dependencies have no snapshot versions."
        dependencyCoordinates = projectDependencyCoordinates
    }

val checkPublishedDependencies =
    tasks.register<CheckPublishedDependenciesTask>("checkPublishedDependencies") {
        group = "verification"
        description =
            "Checks that the published POM will not reference snapshot, incompatible prerelease, or unpublished dependencies."
        subprojectVersion = subprojectVersionProvider
        dependencyCoordinates = projectDependencyCoordinates
        repositoryUrl = "https://plugins.gradle.org/m2"
        dependsOn(checkSnapshotDependencies)
    }

tasks.named("publishPlugins") {
    dependsOn(checkPublishedDependencies)
}

tasks.register<PrepareReleaseTask>("prepareRelease") {
    group = "publishing"
    description =
        "Sets the release or prerelease version, patches the changelog for stable releases, and creates the release commit."
    subprojectName = project.name
    currentVersion = subprojectVersionProvider
    dependencyCoordinates = projectDependencyCoordinates
    changelogFile = layout.projectDirectory.file("CHANGELOG.md")
    propertiesFile = layout.projectDirectory.file("gradle.properties")
    repositoryRoot = rootProject.layout.projectDirectory
    subprojectPath = relativeToRoot(projectDir)
    directDependencies = provider {
        declaredDependencyConfigurations()
            .flatMap { it.dependencies.withType<ExternalModuleDependency>() }
            .mapNotNull { dependency -> dependency.group?.let { "$it:${dependency.name}" } }
            .toSet()
    }
    projectDependencyPaths = provider {
        declaredDependencyConfigurations()
            .flatMap { it.dependencies.withType<ProjectDependency>() }
            .associate { it.name to relativeToRoot(project(it.path).projectDir) }
    }
    dependsOn(":checkReleaseVersions")
    dependsOn(checkSnapshotDependencies)
}

fun declaredDependencyConfigurations() =
    listOf("api", "implementation", "runtimeOnly").mapNotNull { configurations.findByName(it) }

fun relativeToRoot(dir: File) = rootDir.toPath().relativize(dir.toPath()).toString().replace('\\', '/')

tasks.register<TagReleaseTask>("tagRelease") {
    group = "publishing"
    description = "Creates the release tag on main after the release commit has been merged."
    subprojectName = project.name
    currentVersion = subprojectVersionProvider
    changelogFile = layout.projectDirectory.file("CHANGELOG.md")
    repositoryRoot = rootProject.layout.projectDirectory
    dependsOn(":checkReleaseVersions")
    // Pushing the tag triggers publishing, so an unpublishable state must surface before the tag exists,
    // not in the publish workflow after the tag has already been pushed.
    dependsOn(checkPublishedDependencies)
}
