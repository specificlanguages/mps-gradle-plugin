// A Java library that is not published on its own. Plugins bundle it through the `bundled` configuration of the
// bundled-libraries convention, and it is versioned and released as part of them.

plugins {
    id("subproject-conventions")
    `java-library`
    id("null-checking-conventions")
}

// A library exposes the annotations to its consumers' compilation. The annotations are not needed at run time.
dependencies {
    val libs = versionCatalogs.named("libs")
    compileOnlyApi(libs.findLibrary("jspecify").get())
}
