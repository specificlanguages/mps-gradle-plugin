plugins {
    `library-conventions`
}

description = "Reads JetBrains MPS models, module descriptors and build projects without MPS"

dependencies {
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}
