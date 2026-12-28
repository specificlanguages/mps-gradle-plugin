# 8. Integrating with the mbeddr Gradle plugin

## Integrating with the mbeddr Gradle plugin

Gradle projects that use the [mbeddr Gradle plugin](https://github.com/mbeddr/mps-gradle-plugin)
(`de.itemis.mps.gradle.common`) alongside
[`com.specificlanguages.mps`](../reference/extension.md#comspecificlanguagesmps) would otherwise repeat `mpsHome`,
`javaLauncher`, plugin roots, and `folderMacros` / `macros` on every mbeddr task.

When both plugins are applied to the same Gradle project,
[`com.specificlanguages.mps`](../reference/extension.md#comspecificlanguagesmps) automatically configures `MpsCheck`,
`MpsExecute`, `MpsGenerate`, `MpsMigrate`, and `Remigrate` tasks with:

- `mpsHome` and `javaLauncher` conventions from [`MpsExtension`](../reference/extension.md#mpsextension) (overridable
  per task);
- `$mpsHome/plugins` as a plugin root;
- [`MpsExtension.pathVariables`](../reference/extension.md#mpsextension) as `folderMacros` (or `macros` on
  `MpsExecute`);
- [`MpsExtension.parallelismService`](../reference/extension.md#mpsextension) so mbeddr tasks share the Gradle build's
  [parallel MPS task limit](05-build-lifecycle.md#limiting-parallel-mps-tasks).

See [Use alongside the mbeddr Gradle plugin](../guides/use-with-mbeddr-plugin.md) for a complete example.

---

You have reached the end of **Learn**. Browse [Guides](../README.md#guides) for task-oriented walkthroughs or
[Reference](../reference/extension.md) for exact API signatures and defaults.
