plugins {
    `library-conventions`
}

description = "Reads how to launch the MPS runtime of an MPS installation from its product-info.json"

dependencies {
    implementation(libs.minimal.json)

    testImplementation(libs.junit.jupiter)
    testImplementation(libs.hamcrest)
    testRuntimeOnly(libs.junit.platform.launcher)
}
