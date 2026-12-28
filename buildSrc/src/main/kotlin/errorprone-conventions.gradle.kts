import net.ltgt.gradle.errorprone.errorprone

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
    dependencies.add(compileOnlyConfigurationName, libs.findLibrary("jspecify").get())
}

tasks.withType<JavaCompile>().configureEach {
    // NullAway's JSpecify mode needs the compiler to run on Java 22 or newer (or on a recent Java 21 update), so Java
    // sources are compiled by a Java 25 compiler for the Java version of the toolchain. Error Prone is on the
    // annotation processor path of every source set, so this includes the test sources.
    javaCompiler = javaToolchains.compilerFor { languageVersion = JavaLanguageVersion.of(25) }
    options.release = java.toolchain.languageVersion.map { it.asInt() }
    options.errorprone {
        error(
            "DefaultLocale",
            "EqualsBrokenForNull",
            "InterruptedExceptionSwallowed",
            "MissingDefault",
            "RedundantNullCheck",
            "ReturnsNullCollection",
            "UnnecessaryBoxedAssignment",
            "UnnecessaryBoxedVariable",
            "UnnecessaryDefaultInEnumSwitch",
            "UnusedException",
        )
        error(
            "FieldCanBeFinal",
            "FieldCanBeLocal",
            "MethodCanBeStatic",
            "PrivateConstructorForUtilityClass",
            "RedundantOverride",
            "RedundantThrows",
            "RemoveUnusedImports",
            "SuppressWarningsWithoutExplanation",
            "UnnecessaryAnonymousClass",
            "WildcardImport",
        )

        error("NullAway", "RequireExplicitNullMarking", "JSpecifyUnrecognizedAnnotationLocation")
        option("NullAway:OnlyNullMarked", true)
        option("NullAway:JSpecifyMode", true)
        option("NullAway:AcknowledgeRestrictiveAnnotations", true)
        option("NullAway:JSpecifyExperimental", true)
        option("NullAway:CheckOptionalEmptiness", true)
        option("NullAway:HandleTestAssertionLibraries", true)
    }
}
