# mps-gradle-plugin

Gradle plugins for building [JetBrains MPS](https://www.jetbrains.com/mps/) projects.

## Modules

| Module                                                         | Description                                                                                                        |
| -------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------ |
| [mps-gradle-plugin](subprojects/mps-gradle-plugin)             | Package and publish MPS language/plugin libraries.                                                                 |
| [jbr-toolchain](subprojects/jbr-toolchain)                     | Download a specific JetBrains Runtime (JBR) version and expose it as a JVM toolchain.                              |
| [mps-platform-cache](subprojects/mps-platform-cache)           | Extract MPS and JBR distributions into a shared cache directory. Used internally by the other plugins.             |
| [artifact-transforms](subprojects/artifact-transforms)         | **Deprecated**, superseded by mps-platform-cache.                                                                  |
| [mps-product-info-parser](subprojects/mps-product-info-parser) | Determine the class path and boot class path JVM arguments of an MPS installation. Bundled into mps-gradle-plugin. |
| [mps-model-parser](subprojects/mps-model-parser)               | Read MPS models, module descriptors and build projects without MPS. Bundled into mps-gradle-plugin.                |

Each plugin is versioned and released independently; see its own README for usage and its changelog for release history.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md) for commit message conventions and versioning, and [RELEASING.md](RELEASING.md)
for the release process.

## License

[Apache License 2.0](LICENSE)
