import org.gradle.kotlin.dsl.support.expectedKotlinDslPluginsVersion

plugins {
    `kotlin-dsl`
}

repositories {
    mavenCentral()
    gradlePluginPortal()
}

tasks.test {
    useJUnitPlatform()
}

// Test the build logic whenever it changes, so that a failing test fails the build.
tasks.jar {
    finalizedBy(tasks.test)
}

kotlin {
    compilerOptions {
        allWarningsAsErrors = true
    }
}

dependencies {
    testImplementation(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.platform.launcher)

    fun plugin(id: String, version: String) = "$id:$id.gradle.plugin:$version"

    implementation(plugin("org.jetbrains.kotlin.jvm", embeddedKotlinVersion))
    implementation(plugin("org.gradle.kotlin.kotlin-dsl", expectedKotlinDslPluginsVersion))
    implementation(libs.plugin.publish.gradle.plugin)
    implementation(libs.binary.compatibility.validator.gradle.plugin)
    implementation(libs.shadow.gradle.plugin)
    implementation(libs.errorprone.gradle.plugin)
    implementation(libs.detekt.gradle.plugin)
}
