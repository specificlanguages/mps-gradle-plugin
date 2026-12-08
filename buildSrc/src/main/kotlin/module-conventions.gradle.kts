import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.api.tasks.testing.logging.TestLogEvent

// Conventions shared by every module: Java 17, JUnit Platform tests, dependency locking and Maven Central.

plugins {
    java
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(17)
}

tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    testLogging {
        events(TestLogEvent.FAILED)
        // Plugin tests run nested Gradle builds through TestKit, which report their failures in the exception
        // message. Without the full format, the reason a nested build failed is lost.
        exceptionFormat = TestExceptionFormat.FULL
        showCauses = true
        showStackTraces = true
    }
    // TestKit builds use their own Gradle User Home, by default in the system temp directory. CI sets TESTKIT_DIR to
    // a fixed directory so that it can cache the dependencies these builds download.
    providers.environmentVariable("TESTKIT_DIR").orNull?.let { systemProperty("org.gradle.testkit.dir", it) }
}

dependencyLocking {
    lockAllConfigurations()
}

repositories {
    mavenCentral()
}
