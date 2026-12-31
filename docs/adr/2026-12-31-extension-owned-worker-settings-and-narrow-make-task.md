# Extension-owned worker settings and narrow MakeTask

Date: 2026-12-31

Amends
[Gradle Worker API for make tasks instead of Ant or replacing MPS build projects](2026-12-03-gradle-worker-api-for-make-tasks.md)
and [Unified mps extension](2026-12-17-unified-mps-extension.md).

MPS worker settings (`maxHeapSize` and `mpsProjectDirectories`, alongside `javaLauncher` and `environment`) live on
`MpsExtension` rather than on per-task interfaces, `MakeBuildSolutions`, `MakeModuleCycle`, and `ExtractModuleDeps` are
removed from the public API, and `MakeTask` is narrowed to a zero-property `Task` selector interface.

- **Uniform worker settings on `MpsExtension`:** Previously, `javaLauncher`, `maxHeapSize`, and `workerDirectory` were
  duplicated across `MakeTask` and `ExtractModuleDeps`, while KDoc warned callers to keep them uniform across make tasks
  so Gradle reuses the same make worker processes rather than forking extra 2+ GiB MPS JVMs. Moving `maxHeapSize`
  (default `"2g"`, shared across `makeBuildSolutionsUsingWorker`, `make_*`, `makeBuildSolutionsUsingBackend`,
  `updateModuleDeps`, and `checkModuleDeps`, excluding `RunAnt`) and `mpsProjectDirectories`
  (`ConfigurableFileCollection`, supporting `from(...)` and `setFrom(...)` once for both `updateModuleDeps` and
  `checkModuleDeps`) onto `MpsExtension` enforces worker-pool uniformity by construction and removes the
  non-user-instantiable `MakeBuildSolutions`, `MakeModuleCycle`, and `ExtractModuleDeps` interfaces.
- **Zero-property `MakeTask` selector:** Keeping `interface MakeTask : Task` (implemented by
  `makeBuildSolutionsUsingWorker` and all `make_*` tasks) preserves a typed Gradle selector
  (`tasks.withType<MakeTask>()`) for Gradle-level hooks such as `outputs.cacheIf { false }` or ordering without exposing
  mutable worker knobs that could silently diverge fork options.
