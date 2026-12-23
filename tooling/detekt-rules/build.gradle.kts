plugins {
    id("subproject-conventions")
    kotlin("jvm")
}

kotlin {
    compilerOptions {
        allWarningsAsErrors = true
    }
}

dependencies {
    compileOnly(libs.detekt.api)
}
