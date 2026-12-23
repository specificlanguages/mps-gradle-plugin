import org.gradle.plugin.compatibility.compatibility

plugins {
    `plugin-conventions`
}

description = "Cache of MPS and JBR, working around the deficiencies in Gradle artifact transforms"

dependencies {
    testImplementation(libs.junit.jupiter.api)
    testImplementation(libs.hamcrest)

    testRuntimeOnly(libs.junit.platform.launcher)
    testRuntimeOnly(libs.junit.jupiter.engine)
}

gradlePlugin {
    plugins {
        register("mpsPlatformCache") {
            id = "com.specificlanguages.mps-platform-cache"
            implementationClass = "com.specificlanguages.mpsplatformcache.MpsPlatformCachePlugin"
            displayName = "MPS Platform Cache"
            description = "Cache MPS and JBR distributions across multiple independent builds"
            tags = listOf("jetbrainsMps")
            compatibility {
                features {
                    configurationCache = true
                    isolatedProjects = true
                }
            }
        }
    }
}

// Existing code-organization findings are baselined to avoid bumping this module without user-visible changes.
detekt {
    baseline = rootProject.layout.projectDirectory.file("config/detekt/mps-platform-cache-baseline.xml")
}
