# Share MPS and JBR distributions across builds

Configure [mps-platform-cache](../../subprojects/mps-platform-cache/README.md) so unrelated Gradle builds on your
machine reuse the same extracted MPS and JBR installations instead of unpacking a copy per Gradle build.

**Assumes:** [Caching MPS and JBR distributions](../learn/02-mps-and-jbr.md#caching-mps-and-jbr-distributions),
[Generating Ant build scripts](../learn/05-build-lifecycle.md#generating-ant-build-scripts).

## 1. Set `com.specificlanguages.mps-platform-cache.cacheRoot`

Add
[`com.specificlanguages.mps-platform-cache.cacheRoot`](../reference/configurations-and-properties.md#gradle-properties)
to your user `~/.gradle/gradle.properties` (leading `~` expands to your home directory):

```properties
# ~/.gradle/gradle.properties
com.specificlanguages.mps-platform-cache.cacheRoot=~/.mps-platform-cache
```

## 2. Verify with any Gradle build

Run any task that needs MPS or JBR (such as `./gradlew generateBuildScripts`). Subsequent Gradle builds using the same
MPS or JBR coordinates reuse the extracted directories under `~/.mps-platform-cache`.

Unused distributions are not cleaned up automatically; remove old directories under `~/.mps-platform-cache` when you no
longer need them.

## Complete result

```properties
# ~/.gradle/gradle.properties
com.specificlanguages.mps-platform-cache.cacheRoot=~/.mps-platform-cache
```
