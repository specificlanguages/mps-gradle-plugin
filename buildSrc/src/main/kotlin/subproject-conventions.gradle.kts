import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.api.tasks.testing.logging.TestLogEvent

// Conventions shared by every subproject: Java 17, JUnit Platform tests, dependency locking and Maven Central.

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
}

dependencyLocking {
    lockAllConfigurations()
}

repositories {
    mavenCentral()
}
