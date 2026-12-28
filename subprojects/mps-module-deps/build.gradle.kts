plugins {
    `library-conventions`
}

description = "Model, JSON persistence, and MPS extractor for per-descriptor module dependency files"

repositories {
    maven { url = uri("https://artifacts.itemis.cloud/repository/maven-mps/") }
}

val mpsForExtractorCompilation: Configuration =
    configurations.create("mpsForExtractorCompilation") {
        isCanBeConsumed = false
    }

dependencies {
    implementation(libs.minimal.json)

    mpsForExtractorCompilation(libs.mps.worker.compilation) { artifact { type = "zip" } }
    compileOnly(
        files(
            provider {
                zipTree(mpsForExtractorCompilation.singleFile).matching { include("lib/*.jar") }
            }
        )
    )

    testImplementation(libs.junit.jupiter)
    testImplementation(libs.hamcrest)
    testRuntimeOnly(libs.junit.platform.launcher)
}
