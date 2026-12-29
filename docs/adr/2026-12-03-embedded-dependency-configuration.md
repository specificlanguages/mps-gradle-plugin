# Embedded dependency configuration omitting its subgraph from published metadata

Date: 2026-12-03

All-in-one distributions that repackage another Gradle project or external library into their own zip declare it in the
`embedded` configuration (named `embedded` rather than `bundledApi` to avoid clashing with `bundledDependencies`). It
participates in `mpsLibraries`, `setup`, and build-time Ant tasks like `api`, but is excluded from `apiElements`. Two
alternatives were rejected: wiring `<dep>:setup` automatically for arbitrary user-defined configurations (too implicit
and fragile to guess which configurations hold external libraries or Gradle project dependencies), and omitting only the
direct embedded dependency while re-publishing its non-embedded transitive dependencies (would require resolving and
flattening `embedded`'s dependency graph into synthetic POM and Gradle Module Metadata entries, and Gradle cannot tell
whether the all-in-one MPS build project's layout repackaged those transitive dependencies too; requiring authors to
declare any dependency consumers still need in `api` keeps `apiElements` plain and published dependencies explicit).
