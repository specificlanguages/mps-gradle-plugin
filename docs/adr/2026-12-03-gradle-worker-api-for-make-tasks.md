# Gradle Worker API for make tasks instead of Ant or replacing MPS build projects

Date: 2026-12-03

Make tasks (`MakeModuleCycle` per module or module cycle, and `MakeBuildSolutions` when opted into
`mps.makeModulesSeparately()`) run inside Gradle Worker API processes (`workerExecutor.processIsolation`) rather than
invoking Ant `<generate>` per module or replacing MPS build projects as `modelix.mps-build-tools` does. Forking Ant
`<generate>` per module would pay full MPS startup and JIT warm-up on every task instead of amortizing it across a
Gradle build, while replacing MPS build projects would break the Ant assemble step (`assemble<Name>`), `check<Name>`,
and standard external library layouts. Each make worker initializes `EnvironmentKind.MPS` once on a dedicated thread
and, for each make request, loads the target modules and their dependencies into a temporary MPS project, runs
`CoreMakeTask` on the targets' models only (which both generates and compiles), and closes the MPS project afterwards;
keeping modules loaded in the repository across requests was rejected because another worker or the Gradle build cache
can update dependency outputs between requests, which would risk stale classes or require explicit class-loader reloads.
MPS JARs (from `mpsHome`'s `product-info.json`) are loaded inside the worker by a dedicated class loader instead of
being placed on the Worker API classpath, because Gradle copies worker-classpath JARs into `~/.gradle/caches/`, breaking
`PathManager.getHomePath()` and dropping MPS's bundled plugins.

Since Gradle 8.0 (`gradle/gradle#21632`), `processIsolation` workers run with `KeepAliveMode.SESSION` and stop when the
Gradle build ends rather than persisting across separate Gradle invocations. This amortizes MPS startup and JIT warm-up
across modules within one Gradle build while avoiding stale external library or plugin state between Gradle builds
without custom daemon management. Encoding `mpsHome`, artifact roots, and path variables into the worker's fork options
and verifying that identity on each request isolates workers with different settings within a single Gradle build and
guards against cross-identity reuse if a future Gradle release lets workers outlive Gradle builds again.
