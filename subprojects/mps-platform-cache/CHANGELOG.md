# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/), and this project adheres to
[Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## 1.1.0

### Added

- `MpsPlatformCache.getMpsDistribution`: the MPS distribution archive that `getMpsRoot` extracts.
- The plugin declares on the Gradle Plugin Portal that it supports the configuration cache and Isolated Projects.

### Changed

- The plugin is compatible with Gradle Isolated Projects and can be applied to subprojects of a build that enables them.
- The plugin requires Gradle 8.13 or later.
- The default cache root is `build/mps-platform-cache` under the settings directory. It no longer follows a root project
  whose `buildDirectory` is changed; set the `cacheRoot` property or the
  `com.specificlanguages.mps-platform-cache.cacheRoot` Gradle property to keep another location.

### Dependency updates

- Gradle 9.9.4. The plugin is built with this Gradle version and may not work with older ones.

## 1.0.4

### Fixed

- JBR extraction supports Gradle configuration-cache storage and reuse on Unix and Windows, and restores missing
  extracted distributions when reusing the configuration cache.

## 1.0.3

### Changed

- (Internal refactoring)

## 1.0.2

### Fixed

- `OverlappingFileLockException` no longer occurs when two projects within the same build extract a distribution
  concurrently.

## 1.0.1

### Changed

- The plugin now works with Gradle 9.6.1 where an internal `unzipTo` method was removed.
- `getMpsRoot` and `getJbrRoot` now require the configuration to resolve to a single artifact (rather than to contain a
  single declared dependency) and derive the cache location from that resolved artifact's coordinates. As a result the
  distribution is cached under its own coordinates even when reached transitively, e.g. through a marker artifact such
  as `com.jetbrains.mps:mps-jbr`.

## 1.0.0

- Initial version
