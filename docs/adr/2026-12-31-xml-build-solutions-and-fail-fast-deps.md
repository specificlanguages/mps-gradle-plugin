# XML build-solution parsing and fail-fast module deps

Date: 2026-12-31

Amends [Checked-in .deps.json files instead of static MPS XML parsing](2026-12-22-checked-in-module-deps.md).

`mps.buildsFromBuildSolutions(...)` reads build solutions directly from XML (`.msd` descriptors and XML persistence v9
`.mps` or file-per-root `.model`/`*.mpsr` models) using a minimal StAX streaming parser in `mps-project-model`
(`com.specificlanguages.mps.deps.xml`), and `mps.makeModulesSeparately()` fails fast at configuration time when required
`<descriptor>.deps.json` files are missing, with `-Pmps.makeModulesSeparately=false` as the clean bootstrap and
Ant-fallback escape hatch.

We made these two coupled changes to simplify the plugin and remove the separate degraded-configuration bootstrapping
code path (`MissingDepsGuard`, `requireModuleDeps`, `discoveredMpsProjects`, and `MakeTaskPlan.missingDepsFiles`) that
had to conditionally disable task wiring, artifact roots, and lifecycle dependencies across the plugin just to let
`updateModuleDeps` run on a fresh checkout or first-time opt-in.

- **Narrow XML exception for `buildsFromBuildSolutions(...)`:** Reading `.deps.json` in `buildsFromBuildSolutions(...)`
  created a chicken-and-egg problem—derived entries did not exist on a fresh checkout before `updateModuleDeps` ran, so
  `mps.builds.named(...)` failed during configuration and `buildsFromBuildSolutions(...)` had to track
  `discoveredMpsProjects` on the side. Streaming only the five `BuildProject` properties needed to register `MpsBuild`
  entries (`reference`, `name`, `antBuildScript`, `testBuild`, and `dependencies`) lets `buildsFromBuildSolutions(...)`
  and `builds.named(...)` work with zero `.deps.json` files. Using StAX (`XMLStreamReader`) over `FileContents.asBytes`
  skips `macros`, `parts`, `layout`, `aspects`, and non-`BuildProject` roots without building a DOM or AST, keeping the
  parser physically narrow and leaving Gradle's configuration cache hits free of XML parsing (a `ValueSource`-based
  reader can be layered later if ignoring unrelated build-model edits proves useful). The XML-only fields (`reference`,
  `testBuild`, and `dependencies`) are omitted from `.deps.json` (`BuildProjectDeps`) so there is no dead duplication,
  while all other metadata needed by `makeModulesSeparately()`—module dependencies, model language/devkit imports,
  devkit generation plans, facet outputs, listed modules, build inputs, and test reports—remains exclusively in
  checked-in `.deps.json` files.
- **Fail-fast `makeModulesSeparately()` with `-Pmps.makeModulesSeparately=false`:** Once `buildsFromBuildSolutions(...)`
  no longer depends on `.deps.json` files, disabling `makeModulesSeparately()` cleanly returns the Gradle project to
  normal Ant mode where `mps.builds` is fully populated and `updateModuleDeps` can discover every MPS project and
  generate `.deps.json` files. Making missing `.deps.json` files an immediate configuration error in
  `makeModulesSeparately()` removes all degraded-mode branching and runtime guards while giving users an actionable
  command (`./gradlew updateModuleDeps -Pmps.makeModulesSeparately=false`). The property name
  `mps.makeModulesSeparately` is intentionally short and CLI-oriented (distinct from long-term
  `com.specificlanguages.mps.*` settings meant for `gradle.properties`).
