# Zip-layout artifacts.* properties instead of Gradle Module Metadata

Date: 2026-12-03

Published external library zips place each published `MainBuild`'s artifacts directory at the archive root under its
directory name (which matches the MPS build project name). At build time, the plugin passes every immediate subdirectory
`X` of `mps.externalLibraryDirectories` (populated by `resolveMpsLibraries` by default) to
`RunAnt.artifactsDirectories`, which writes `artifacts.X`. Publishing MPS build project names as custom Gradle Module
Metadata was rejected because the zip layout already carries that mapping, works for external libraries published
without Gradle Module Metadata (for example from Maven or other tooling), and works identically with externally managed
`mps.externalLibraryDirectories`.
