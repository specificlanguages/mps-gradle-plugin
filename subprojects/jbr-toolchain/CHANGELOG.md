# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/), and this project adheres to
[Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## 1.4.0

### Changed

- The plugin requires Gradle 8.13 or later.
- The extracted JBR is cached by default in `build/mps-platform-cache` under the settings directory, which no longer
  follows a root project whose `buildDirectory` is changed.

### Dependency updates

- mps-platform-cache 1.1.0
- Gradle 9.9.4. The plugin is built with this Gradle version and may not work with older ones.

## 1.3.0

### Added

- `jbrToolchain.selectPlatform(configuration, platform)` to resolve the JBR for a platform other than the current one,
  e.g. when packaging an RCP for several platforms. It works for direct JBR dependencies and for marker artifacts such
  as `com.jetbrains.mps:mps-jbr`. Platforms are given as `JbrPlatform` constants, e.g. `JbrPlatform.WINDOWS_X64`.

## 1.2.2

### Dependency updates

- mps-platform-cache 1.0.4, enabling configuration-cache reuse with native JBR extraction.

## 1.2.1

### Dependency updates

- mps-platform-cache 1.0.3

## 1.2.0

### Added

- Support for depending on the JBR through a marker artifact (e.g. `com.jetbrains.mps:mps-jbr`) that declares a
  dependency on the matching version of `com.jetbrains.jdk:jbr_jcef`. The platform classifier is now added only to
  `com.jetbrains.jdk` artifacts, and the JBR is cached under its own coordinates even when reached through a marker.

## 1.1.0

### Changed

- The plugin now extracts the JBR using [mps-platform-cache](../mps-platform-cache/README.md) instead of an artifact
  transform.

## 1.0.2

### Added

- Support for Gradle 8.13.

### Fixed

- Exception when running on Gradle 8.13:

  ```text
  java.lang.NoSuchMethodError: 'org.gradle.jvm.toolchain.internal.SpecificInstallationToolchainSpec org.gradle.jvm.toolchain.internal.SpecificInstallationToolchainSpec.fromJavaHome(org.gradle.api.model.ObjectFactory, java.io.File)'
  ```

## 1.0.1

### Changed

- Improved the error message when the `jbr` configuration does not resolve to exactly one file.

## 1.0.0

- Initial version
