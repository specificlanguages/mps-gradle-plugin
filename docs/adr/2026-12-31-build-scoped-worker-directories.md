# Build-scoped internal worker directories under .gradle

Date: 2026-12-31

Amends
[Gradle Worker API for make tasks instead of Ant or replacing MPS build projects](2026-12-03-gradle-worker-api-for-make-tasks.md).

Worker slot base directories are internal (removed from the public API) and placed at
`layout.settingsDirectory.dir(".gradle/mps-make-worker")` for make tasks and
`layout.settingsDirectory.dir(".gradle/mps-module-deps-worker")` for `updateModuleDeps` / `checkModuleDeps`.

Previously, `workerDirectory` was exposed on `MakeTask` and `ExtractModuleDeps` and defaulted to each Gradle project's
own `layout.buildDirectory.dir("tmp/mpsMakeWorker")` or `tmp/mpsModuleDepsWorker`. Because `workerDirectory` is passed
to `MpsBackendLauncher.withTemporaryDirectory(...)` inside Gradle Worker API fork options, per-subproject build
directories prevented subprojects of a multi-project Gradle build from sharing make workers even when their
`externalLibraryDirectories`, `pathVariables`, and `environment` matched. Putting the shared base directories under the
root project's `build/` directory was rejected because `rootProject.layout.buildDirectory` violates Gradle Isolated
Projects and races with `:clean`. Using `layout.settingsDirectory.dir(".gradle/...")` stays Isolated-Projects safe,
avoids `:clean` races, keeps make workers and module-deps workers in separate pools, and enables automatic cross-project
make worker reuse; each worker JVM claims an exclusive `worker-<n>` slot via `WorkerSlotDirectory.acquire`, which
recursively deletes any leftover `config/` and `system/` subdirectories before initializing MPS so stale caches or logs
cannot leak across Gradle builds.
