import com.specificlanguages.buildlogic.BUNDLED_CONFIGURATION_NAME
import com.specificlanguages.buildlogic.bundledLibraries

// Libraries in the `bundled` configuration are compiled against and tested like `implementation` dependencies, but
// their classes are copied into the published plugin jar instead of being referenced from the POM. Their own
// dependencies are published as dependencies of the plugin. The classes are not relocated.

plugins {
    id("plugin-conventions")
    id("com.gradleup.shadow")
}

val bundled = configurations.dependencyScope(BUNDLED_CONFIGURATION_NAME)

val bundledClasses =
    configurations.resolvable("bundledClasses") {
        extendsFrom(bundled)
        isTransitive = false
    }

configurations {
    compileClasspath { extendsFrom(bundled) }
    runtimeClasspath { extendsFrom(bundled) }
    testImplementation { extendsFrom(bundled) }
    // Builds that include this build use the unshadowed jar of `runtimeElements`, which lacks the bundled classes.
    runtimeElements { extendsFrom(bundled) }
}

configurations.shadow {
    extendsFrom(configurations.api, configurations.implementation, configurations.runtimeOnly)
    withDependencies {
        bundledLibraries.forEach { library ->
            addAll(library.configurations.getByName(JavaPlugin.RUNTIME_ELEMENTS_CONFIGURATION_NAME).allDependencies)
        }
    }
}

tasks.shadowJar {
    archiveClassifier = ""
    configurations = bundledClasses.map { listOf(it) }
}
