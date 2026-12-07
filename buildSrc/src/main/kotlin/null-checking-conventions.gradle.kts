import net.ltgt.gradle.errorprone.CheckSeverity
import net.ltgt.gradle.errorprone.errorprone

// Compile-time null checking of Java sources with NullAway, run as an Error Prone plugin. Code in packages annotated
// with JSpecify's `@NullMarked` is checked: types are non-null unless annotated `@Nullable`. Test sources are not
// checked. NullAway is the only Error Prone check that runs.

plugins {
    java
    id("net.ltgt.errorprone")
}

val libs = versionCatalogs.named("libs")

dependencies {
    errorprone(libs.findLibrary("errorprone-core").get())
    errorprone(libs.findLibrary("nullaway").get())
}

sourceSets.configureEach {
    if (name != SourceSet.TEST_SOURCE_SET_NAME) {
        // A library exposes the annotations to its consumers' compilation. The annotations are not needed at run time.
        val configuration =
            if (name == SourceSet.MAIN_SOURCE_SET_NAME && plugins.hasPlugin("java-library")) {
                JavaPlugin.COMPILE_ONLY_API_CONFIGURATION_NAME
            } else {
                compileOnlyConfigurationName
            }
        dependencies.add(configuration, libs.findLibrary("jspecify").get())
    }
}

val testCompileTaskName = SourceSet.TEST_SOURCE_SET_NAME.let { sourceSets.getByName(it).compileJavaTaskName }

tasks.withType<JavaCompile>().configureEach {
    // NullAway's JSpecify mode needs the compiler to run on Java 22 or newer (or on a recent Java 21 update), so Java
    // sources are compiled by a Java 25 compiler for the Java version of the toolchain. Error Prone is on the
    // annotation processor path of every source set, so this includes the unchecked test sources.
    javaCompiler = javaToolchains.compilerFor { languageVersion = JavaLanguageVersion.of(25) }
    options.release = java.toolchain.languageVersion.map { it.asInt() }
    if (name == testCompileTaskName) {
        options.errorprone.enabled = false
    } else {
        options.errorprone {
            disableAllChecks = true
            check("NullAway", CheckSeverity.ERROR)
            option("NullAway:OnlyNullMarked", true)
            option("NullAway:JSpecifyMode", true)
        }
    }
}
