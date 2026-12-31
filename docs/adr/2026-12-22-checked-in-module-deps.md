# Checked-in .deps.json files instead of static MPS XML parsing

Date: 2026-12-22

For `mps.makeModulesSeparately()` and `mps.buildsFromBuildSolutions(...)`, module, devkit, generation-plan, and MPS
build project metadata is extracted inside MPS into checked-in `<descriptor>.deps.json` files next to each `.mpl`,
`.msd`, and `.devkit` descriptor by a shared plain-Java `mps-module-deps` library, invoked via `updateModuleDeps` and
verified in CI by `checkModuleDeps` (`ExtractModuleDeps` in `EnvironmentKind.MPS`). Paths are stored portably (relative
to the module or build solution directory, or as `{ "macro", "path" }` entries resolved against `mps.pathVariables` and
build project macro defaults) and sorted deterministically so Gradle configuration reads plain JSON without downloading
or starting MPS and invalidates the Gradle configuration cache only when extracted facts actually change.

This replaces the earlier parallel static XML parser (`mps-model-parser`, now removed), which duplicated growing amounts
of MPS logic (module descriptors, model headers, facet outputs, and MPS build project AST traversal), could not handle
involved devkit `<generation-plan>` models (including included, forked, and contributed plans), and only supported XML
persistence v9 with default and built-in stub model roots (failing on `.mpb` binary models and unknown model root
types). Running MPS's own OpenAPI and core APIs (`AbstractModule.getModuleDescriptor()`, `SModelInternal`,
`GenPlanTranslator` + `DependencyCollectorPlanBuilder`, `GenerationTargetFacet`, and `SNode` traversal) avoids
reimplementing MPS's semantics while handling MPS-core persistence and model root descriptors directly. Two other
alternatives were rejected: running MPS during Gradle configuration (breaks fast configuration and the configuration
cache) and running the extractor through `mps-build-backends`'s `execute` backend (requires packaging the extractor as a
compiled MPS solution loaded into the MPS repository, whereas a plain-Java library locks the extractor version to
`mps-gradle-plugin` and can be shared verbatim by a future design-time MPS plugin for byte-identical output).

Gradle projects that do not opt into `makeModulesSeparately()` and declare `mps.builds` manually need no `.deps.json`
files (falling back to `execute-generators` and Ant's generate step), and missing `.deps.json` files defer failure to
task execution so `updateModuleDeps` can bootstrap them. Because headless `ExtractModuleDeps` runs in
`EnvironmentKind.MPS` (matching MPS's own Ant tasks), IDEA-only custom persistence extension points remain outside
headless extraction.

**Amended 2026-12-31:** See
[XML build-solution parsing and fail-fast module deps](2026-12-31-xml-build-solutions-and-fail-fast-deps.md)
(`mps-module-deps` was also renamed to `mps-project-model`). `buildsFromBuildSolutions(...)` now streams only the five
`BuildProject` properties it needs directly from XML (requiring no `.deps.json` files), and `makeModulesSeparately()`
now fails fast at configuration time on missing `.deps.json` files with `-Pmps.makeModulesSeparately=false` as the
bootstrap and Ant-fallback escape hatch.
