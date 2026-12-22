# Documentation

User documentation for the [`com.specificlanguages.mps`](reference/extension.md#comspecificlanguagesmps) plugin,
structured into Quick Start, Learn, Guides, and Reference.

- **New to the plugin?** Start with the [Quick start](../README.md#quick-start), then read **Learn** in order.
- **Upgrading from 2.x?** Jump straight to [Migrate from 2.x to 3.0](guides/migrate-from-2-to-3.md).
- **Vocabulary:** See [GLOSSARY.md](../GLOSSARY.md) for the exact definitions of terms used across these docs.

## Quick start

- [Quick start](../README.md#quick-start) – minimal working Gradle setup for building and packaging an MPS project.

## Learn

Read in order to build a complete mental model:

1. [Why mps-gradle-plugin](learn/01-why-mps-gradle-plugin.md) – problems solved, compatibility, and the three worlds of
   MPS.
2. [MPS and the JetBrains Runtime](learn/02-mps-and-jbr.md) – repositories, pinning MPS and JBR, and platform caching.
3. [MPS builds](learn/03-mps-builds.md) – declaring MPS builds, dependencies between builds, and avoiding repetition by
   deriving builds from build solutions (experimental).
4. [Dependencies](learn/04-dependencies.md) – modules in MPS, external libraries, bundled dependencies, Gradle project
   dependencies, and embedded dependencies.
5. [The build lifecycle](learn/05-build-lifecycle.md) – `setup`, `generateBuildScripts`, generate/assemble/check tasks,
   path variables, [`RunAnt`](reference/tasks.md#runant), and limiting parallel MPS tasks.
6. [Making modules separately (experimental)](learn/06-making-modules-separately.md) – speeding up incremental and CI
   builds with cacheable, parallel per-module make tasks, cross-project per-module variants, extra outputs, and falling
   back to an Ant generate step.
7. [Publishing](learn/07-publishing.md) – layout prerequisites, `zip`, `components["mps"]`, and non-plugin consumers.
8. [Integrating with the mbeddr Gradle plugin](learn/08-mbeddr-integration.md) – sharing MPS defaults with
   `de.itemis.mps.gradle.common` tasks.

## Guides

Task-focused recipes:

- [Migrate from 2.x to 3.0](guides/migrate-from-2-to-3.md)
- [Make modules separately (experimental)](guides/make-modules-separately.md)
- [Publish an MPS library](guides/publish-an-mps-library.md)
- [Bundle external JARs into stub solutions](guides/bundle-external-jars.md)
- [Run a custom Ant target](guides/run-custom-ant-targets.md)
- [Use alongside the mbeddr Gradle plugin](guides/use-with-mbeddr-plugin.md)
- [Share MPS and JBR distributions across builds](guides/share-mps-and-jbr-cache.md)

## Reference

Hand-written reference covering every public type, task, configuration, and Gradle property:

- [Extension and plugin](reference/extension.md) –
  [`com.specificlanguages.mps`](reference/extension.md#comspecificlanguagesmps),
  [`MpsExtension`](reference/extension.md#mpsextension),
  [`MakeModulesSeparatelyOptions`](reference/extension.md#makemodulesseparatelyoptions),
  [`ExtraOutputs`](reference/extension.md#extraoutputs),
  [`ExtraOutputDirectories`](reference/extension.md#extraoutputdirectories).
- [Builds and bundled dependencies](reference/builds.md) – [`MpsBuild`](reference/builds.md#mpsbuild),
  [`MainBuild`](reference/builds.md#mainbuild), [`TestBuild`](reference/builds.md#testbuild),
  [`BundledDependency`](reference/builds.md#bundleddependency).
- [Tasks](reference/tasks.md) – [`RunAnt`](reference/tasks.md#runant), [`MakeTask`](reference/tasks.md#maketask),
  [`MakeBuildSolutions`](reference/tasks.md#makebuildsolutions),
  [`MakeModuleCycle`](reference/tasks.md#makemodulecycle),
  [`MakeGeneratorOptions`](reference/tasks.md#makegeneratoroptions),
  [`ExtractModuleDeps`](reference/tasks.md#extractmoduledeps), registered tasks, and the task dependency graph.
- [Configurations, component, and Gradle properties](reference/configurations-and-properties.md) – configurations,
  `components["mps"]`, and Gradle properties.

## Other plugins and architecture

- [jbr-toolchain](../subprojects/jbr-toolchain/README.md) – standalone JetBrains Runtime JVM toolchain plugin.
- [mps-platform-cache](../subprojects/mps-platform-cache/README.md) – shared MPS and JBR extraction cache plugin.
- [Architecture decision records](adr/2026-12-17-unified-mps-extension.md) – design decisions recorded under
  `docs/adr/`.

## Sample projects

- [MPS-extensions](https://github.com/JetBrains/MPS-extensions)
