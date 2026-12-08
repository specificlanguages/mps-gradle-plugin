plugins {
    `plugin-conventions`
}

gradlePlugin {
    plugins {
        register("artifactTransforms") {
            id = "com.specificlanguages.mps.artifact-transforms"
            implementationClass = "com.specificlanguages.mps.ArtifactTransforms"
            displayName = "MPS Artifact Transforms"
            description = "Artifact transforms that help share MPS distribution among multiple projects"
            tags = listOf("jetbrainsMps", "artifactTransform")
        }
    }
}

// Deprecated and frozen: its findings stay in a baseline instead of being fixed.
detekt {
    baseline = rootProject.layout.projectDirectory.file("config/detekt/artifact-transforms-baseline.xml")
}
