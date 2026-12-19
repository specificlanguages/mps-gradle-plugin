# 1. Why mps-gradle-plugin

## Why use mps-gradle-plugin

Building a JetBrains MPS project (whether a language library or an RCP) by hand does not scale across developers or CI.
Each machine needs the exact MPS version, the matching JetBrains Runtime (JBR), the right versions of upstream MPS
libraries, regenerated Ant build scripts, and packaged distributions (or a zip with Maven dependency metadata for
published libraries).

The [`com.specificlanguages.mps`](../reference/extension.md#comspecificlanguagesmps) plugin automates this pipeline in
Gradle. You declare your MPS version, JBR version, dependencies, and MPS builds under one `mps` extension
([`MpsExtension`](../reference/extension.md#mpsextension)). The plugin downloads MPS and JBR, resolves dependencies,
generates Ant build scripts, builds and tests your modules, and packages the result for distribution or Maven
publishing.

This plugin publishes MPS libraries to Maven repositories, not to the JetBrains Plugins Repository. See
[Two Kinds of MPS Plugins](https://specificlanguages.com/posts/2022-01/24-two-kinds-of-plugins/) for why most MPS
language libraries belong in Maven repositories.

### Compatibility

- **Gradle:** 9.x (built and tested with Gradle 9.9.4).
- **MPS:** Tested with MPS 2025.1.6 (the worker compiles against MPS 2025.1.5) and targeting MPS 2026.1 and later.
  Transitive MPS build project dependencies require MPS 2026.1 or later
  ([MPS-39543](https://youtrack.jetbrains.com/issue/MPS-39543/Build-language-allow-transitive-dependencies)).

## The three worlds of MPS

MPS runs in three settings that load modules and plugins differently. Knowing which world a Gradle task runs in explains
where MPS looks for modules and plugins:

- **Design time:** You open an MPS project in the MPS application. MPS reads `.mps/modules.xml` and project library
  entries (`.mps/libraries.xml`) and uses the plugins installed into that MPS instance.
- **Build time:** An Ant build script runs MPS in a mostly synthetic MPS project. The MPS build project declares which
  modules and plugins MPS loads and where their artifacts directories live.
- **Make worker:** A long-lived Gradle worker process that keeps MPS running for the duration of a Gradle build. It
  loads source modules from descriptors and pre-packaged modules recursively from configured directories without reading
  MPS build projects inside MPS.

## MPS projects and Gradle projects

A single Git repo often holds several MPS directories, or one MPS directory with several MPS build projects. These docs
never use bare "project":

- A Gradle build is the set of Gradle projects configured together by one Gradle invocation (`settings.gradle.kts`).
- A Gradle project is one project in that Gradle build (`build.gradle.kts`) that applies
  [`com.specificlanguages.mps`](../reference/extension.md#comspecificlanguagesmps). One Gradle project can contain one
  or more MPS projects and one or more MPS builds.
- An MPS project is a directory containing an `.mps` subdirectory whose modules MPS opens together.

See [GLOSSARY.md](../../GLOSSARY.md) for the full vocabulary used across these docs.

**Next:** [2. MPS and the JetBrains Runtime](02-mps-and-jbr.md) sets up repositories, MPS, and JBR.
