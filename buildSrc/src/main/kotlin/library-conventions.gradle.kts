// A Java library that is not published on its own. Plugins bundle it through the `bundled` configuration of the
// bundled-libraries convention, and it is versioned and released as part of them.

plugins {
    id("module-conventions")
    `java-library`
    id("null-checking-conventions")
}
