# Unified mps extension instead of a custom builds container

Date: 2026-12-17

Unifying plugin-wide settings, `builds` (`PolymorphicDomainObjectContainer<MpsBuild>`), `bundledDependencies`
(`NamedDomainObjectContainer<BundledDependency>`), and plugin-wide operations (`makeModulesSeparately()`, future
`buildsFromBuildSolutions(...)`) under one `mps` (`MpsExtension`) extension keeps `builds` a plain
`PolymorphicDomainObjectContainer<MpsBuild>` with native Kotlin and Groovy DSL support (via Gradle's generated `Closure`
overload for `Action` methods). This avoids a custom `MpsBuildContainer` subtype that would require a fragile Groovy
`ConfigureDelegate` wrapper depending on Gradle internal `ConfigureUtil.configureSelf` and
`PolymorphicDomainObjectContainerConfigureDelegate`, and avoids multiple top-level extensions (`mpsDefaults`,
`mpsBuilds`, `bundledDependencies`).
