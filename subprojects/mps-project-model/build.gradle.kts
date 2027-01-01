import com.specificlanguages.buildlogic.ExtractMpsLibJarsTask

plugins {
    `library-conventions`
}

description =
    "MPS project inspection, build-solution XML parsing, and per-descriptor .deps.json extraction and persistence"

repositories {
    maven { url = uri("https://artifacts.itemis.cloud/repository/maven-mps/") }
}

val mpsForExtractorCompilation =
    configurations.register("mpsForExtractorCompilation") {
        isCanBeConsumed = false
    }

val extractMpsLibJars =
    tasks.register<ExtractMpsLibJarsTask>("extractMpsLibJars") {
        mpsArchive.from(mpsForExtractorCompilation)
        outputDirectory.set(layout.buildDirectory.dir("mps-lib-jars"))
    }

dependencies {
    implementation(libs.minimal.json)

    mpsForExtractorCompilation(libs.mps.worker.compilation) { artifact { type = "zip" } }
    compileOnly(files(extractMpsLibJars.map { it.outputDirectory.asFileTree.matching { include("*.jar") } }))

    testImplementation(libs.junit.jupiter)
    testImplementation(libs.hamcrest)
    testRuntimeOnly(libs.junit.platform.launcher)
}
