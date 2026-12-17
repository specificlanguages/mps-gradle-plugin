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
}

group = "com.specificlanguages.mps-json"
version = "1.0.0-test"

mps {
    builds {
        create<MainBuild>("main") {
            buildSolutionDescriptor =
                file("solutions/com.specificlanguages.json.build/com.specificlanguages.json.build.msd")
            antBuildScript = layout.projectDirectory.file("build.xml")
            artifactsDirectory = layout.buildDirectory.dir("artifacts/com.specificlanguages.json")
        }
    }
}
