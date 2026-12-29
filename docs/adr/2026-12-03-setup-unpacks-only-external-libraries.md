# Unpack only external libraries in setup

Date: 2026-12-03

`resolveMpsLibraries` filters out `ProjectComponentIdentifier` entries and unpacks only external libraries; `setup`
delegates to `<dep>:setup` so upstream external libraries and bundled dependencies are prepared, while design time
expects project library entries in `.mps/libraries.xml` to point directly at upstream Gradle projects' source modules.
At build time, Ant tasks consume upstream artifacts directories directly through `apiElements`'s unpublished
`artifactDirectories` secondary variant (backed by a lazy `PublishArtifact`). Building and unpacking upstream Gradle
project zips in `setup` (the 2.x behavior) was rejected because it slowed local iteration and forced developers to open
packaged modules instead of editable source modules across Gradle projects in the same Gradle build.
