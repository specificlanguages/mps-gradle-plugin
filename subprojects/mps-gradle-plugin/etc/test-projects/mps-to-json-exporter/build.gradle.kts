import com.specificlanguages.mps.MainBuild

plugins {
    id("com.specificlanguages.mps")
}

repositories {
    maven("https://artifacts.itemis.cloud/repository/maven-mps/")
    mavenCentral()
}

dependencies {
    mps("com.jetbrains:mps:2025.1.6")
    jbr("com.jetbrains.mps:mps-jbr:2025.1.6")
    api(project(":mps-json"))
}

group = "com.specificlanguages.mps-json"
version = "1.0.0-test"

mps {
    builds {
        create<MainBuild>("main") {
            buildSolutionDescriptor =
                file("solutions/com.specificlanguages.mps-to-json-exporter.build/com.specificlanguages.mps-to-json-exporter.build.msd")
            antBuildScript = layout.projectDirectory.file("build.xml")
            artifactsDirectory = layout.buildDirectory.dir("artifacts/com.specificlanguages.mps-to-json-exporter")
        }
    }

    bundledDependencies {
        create("deps") {
            destinationDir = layout.projectDirectory.dir("solutions/com.specificlanguages.dependencies/lib")

            dependency("org.apache.commons:commons-lang3:3.12.0")
            dependency("com.fasterxml.jackson.core:jackson-databind:2.15.0")
        }
    }
}
