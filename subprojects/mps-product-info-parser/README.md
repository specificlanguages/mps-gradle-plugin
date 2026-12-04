# MPS product info parser

A Java library that works out how to start the runtime of a JetBrains MPS installation: the class path and the JVM
arguments that extend the boot class path. It reads JSON with [minimal-json](https://github.com/ralfstx/minimal-json).

It is not published on its own: the plugins of this repository bundle it through the `bundled` configuration (see
[CONTRIBUTING](../../CONTRIBUTING.md#bundled-libraries)).

```java
MpsProductInfo info = MpsProductInfo.read(mpsHome);
List<Path> classPath = info.classPath();
List<String> jvmArguments = info.bootClassPathJvmArguments();
```

## How the launch information is determined

- The product descriptor is `product-info.json` in the MPS home, or `Resources/product-info.json` when the MPS home is
  the `Contents` directory of a macOS application bundle.
- The `launch` entry for the host OS and architecture is used. If there is none, the only entry is used: the generic MPS
  distribution declares only Linux on amd64. If there are several entries and they are the same apart from the platform,
  the first one is used. Otherwise, reading fails.
- The class path consists of the jars of the entry's `bootClassPathJarNames` that exist under `lib`, followed by
  `lib/mpsant/mps-tool.jar` if it exists and is not listed already.
- The boot class path arguments are the `-Xbootclasspath/a:` arguments of the entry's `additionalJvmArguments`, with
  `%IDE_HOME%` and `$IDE_HOME` replaced by the MPS home.
- Without a product descriptor, the class path consists of the jars in `lib` and `lib/modules`, followed by
  `lib/mpsant/mps-tool.jar`, and there are no boot class path arguments.

`MpsProductInfo.read(mpsHome, osName, osArch)` reads the information for another platform, given as values of the
`os.name` and `os.arch` system properties.
