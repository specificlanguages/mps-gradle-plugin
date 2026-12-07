# Contributing

## Commit messages

Commit messages must follow the [Conventional Commits](https://www.conventionalcommits.org/) format, e.g.
`fix(jbr-toolchain): cache JBR reached through a marker`. Allowed types are `feat`, `fix`, `docs`, `style`, `refactor`,
`perf`, `test`, `build`, `ci`, `chore`, and `revert`. The rules live in [`.gitlint`](.gitlint).

This is enforced by a `commit-msg` git hook managed by [prek](https://github.com/j178/prek) (a drop-in reimplementation
of [pre-commit](https://pre-commit.com/)) running [gitlint](https://jorisroovers.com/gitlint/). CI checks it too, so set
the hook up locally to catch problems before pushing:

1. Install prek — for example `brew install prek`, `uv tool install prek`, or the installer from the prek documentation.
2. From the repository root, run `prek install`.

`prek install` wires up both the `pre-commit` and `commit-msg` hooks (the config's `default_install_hook_types` covers
the latter, which is where the message check runs). prek provisions gitlint's environment on first run, so no separate
gitlint installation is needed.

Pull requests are rebase-merged, so each commit you push lands on `main` as-is — keep every commit message conventional,
not just the pull request title.

## Versioning

Each plugin under `subprojects/` is versioned independently in its own `gradle.properties` and released by tagging
`<module>-<version>`. Two checks guard the versioning, both run in CI and available locally:

- `./gradlew checkApiCompatibility` fails a module whose public API changed more than its version bump allows (a removed
  or changed declaration needs a major bump, a new one a minor bump), comparing the binary-compatibility-validator
  `.api` dump against the module's last release.
- `./gradlew checkReleaseVersions` additionally requires at least a patch bump for each changed module and every module
  that transitively depends on it through `api`, `implementation`, or `runtimeOnly` dependencies. It compares committed
  files against each module's last release tag. Test sources (`src/test/`), test fixtures (`etc/test-projects/`),
  Markdown documentation, and module build scripts are excluded. Lockfiles are compared using only their
  `runtimeClasspath` entries, so test and `compileOnly` dependency changes do not require bumps. Other build-script-only
  changes require a manually chosen version bump when appropriate.

When you change a module, bump its version accordingly and bump every module that depends on it by at least a patch.
Make the bump with the first change after a release, in the same pull request, and give it a `-SNAPSHOT` suffix (e.g.
`1.2.1-SNAPSHOT`): the suffix marks the version as in development, and both `tagRelease` and
`checkPublishedDependencies` refuse snapshot versions, so an unfinished module cannot be tagged or end up in a
dependent's published POM. Raise the bump later in the cycle if a further change requires it. The suffix is removed by
`prepareRelease` at release time and is never edited by hand; after a release the version rests at the released value
until the next change.

## Bundled libraries

Java libraries under `subprojects/` that apply `library-conventions` are not published. A plugin that applies the
`bundled-libraries` convention and declares a library in its `bundled` configuration compiles and tests against it, and
[Shadow](https://gradleup.com/shadow/) copies the library's classes, without relocating them, into the plugin jar it
publishes. The library's own dependencies become dependencies of the plugin in the published POM and Gradle module
metadata.

A library has no version, changelog or API dump of its own. `checkReleaseVersions` treats changes to its sources as
changes to every plugin that bundles it, and the plugin's runtime lock already contains the library's dependencies.

## Null checking

Java code is checked for null safety at compile time by [NullAway](https://github.com/uber/NullAway), which runs as an
[Error Prone](https://errorprone.info/) plugin. The `null-checking-conventions` convention sets it up;
`library-conventions` applies it, and so does `mps-gradle-plugin` for its `worker` and `protocol` source sets. NullAway
is the only Error Prone check that runs, and a violation fails the compilation. Test sources are not checked. NullAway
needs a newer Java compiler than the Java 17 toolchain, so Java sources are compiled by a Java 25 compiler for Java 17.

NullAway checks only code in packages annotated with [JSpecify](https://jspecify.dev/)'s `@NullMarked`. Give every new
package a `package-info.java` with `@NullMarked`. In such a package, types are non-null unless annotated `@Nullable`:
annotate fields, parameters and return values that can hold `null`. Values from libraries without nullness annotations
are taken as non-null. The JSpecify annotations are a compile-only dependency, so they are not packaged into the plugin
jar or added to the published POM. Kotlin reads them too: a `@Nullable` Java type is a nullable type in Kotlin.

## Dependency locking

Each module has a `gradle.lockfile` recording resolved dependencies for all configurations. After changing dependencies,
regenerate the locks and commit them alongside the dependency declarations:

```shell
./gradlew :artifact-transforms:dependencies :jbr-toolchain:dependencies :mps-gradle-plugin:dependencies :mps-platform-cache:dependencies :mps-model-parser:dependencies :mps-product-info-parser:dependencies --write-locks
```

Runtime lock changes require version bumps for the affected modules and their transitive dependents, including changes
to transitive external dependencies. Test and compile-only entries remain locked for reproducibility but do not trigger
the release guard. On Renovate's Gradle pull requests, the `renovate-locks` workflow regenerates the lockfiles and the
Gradle wrapper and pushes the result as an extra commit. For that commit to start the other CI workflows, add a
repository secret `RENOVATE_LOCKS` holding a token with `contents: write` access; with the default token the commit is
pushed but no further checks run on it.

## Releasing

Each module is released individually, in two steps, because `main` is protected and pull requests are rebase-merged (the
release commit gets a new hash when it lands on `main`, so the tag can only be created after the merge).

1. On a branch, run the module's `prepareRelease` task, e.g.:

   ```shell
   ./gradlew :jbr-toolchain:prepareRelease
   ```

   The task runs `checkReleaseVersions` and `checkSnapshotDependencies`, drops the `-SNAPSHOT` suffix from the version
   in the module's `gradle.properties`, renames the `Unreleased` section of its changelog to the release version and
   commits both files. Before the rename, it lists dependency changes since the module's last release under
   `### Dependency updates`: new versions of the module's `api`, `implementation` and `runtimeOnly` dependencies
   (project and external), and minor or major Gradle updates. A bullet that already names the dependency gets the new
   version and keeps the rest of its text, so you can add an explanation by hand. If the changelog has no `Unreleased`
   section, dependency changes alone create one. Open a pull request with the commit, check the changelog in it, and
   merge it. Release commits for several modules can share one pull request. If the module's files are already in their
   release state, the task says so and this step needs no pull request. `checkSnapshotDependencies` rejects snapshot
   project dependencies but permits the module's own snapshot version. Prepare dependencies before their dependents,
   using separate Gradle invocations so each invocation reads the updated versions. Dependencies do not need to be
   published at this stage.

2. On `main`, updated to the merge, run the module's `tagRelease` task:

   ```shell
   ./gradlew :jbr-toolchain:tagRelease
   ```

   The task verifies the release state and creates the `<module>-<version>` tag, then prints the `git push` command that
   pushes it. Pushing the tag triggers the [publish workflow](.github/workflows/publish.yml), which builds and checks
   the module and publishes it to the Gradle Plugin Portal with credentials from the repository secrets
   `GRADLE_PUBLISH_KEY` and `GRADLE_PUBLISH_SECRET`.

Publishing is guarded by the module's `checkPublishedDependencies` task: because a project dependency lands in the
published POM with whatever version the dependency project has at build time, publishing fails if a dependency is at a
`-SNAPSHOT` version or at a release version that is not yet available on the Plugin Portal. The check runs before
`tagRelease` as well, so an unpublishable state surfaces before the tag exists rather than in the publish workflow after
the tag has already been pushed. When releasing several modules at once, release them in dependency order — a
dependency's release must be published (not just tagged) before its dependents pass the check.

After a release, the version stays at the released value; bump it together with your next change to the module.
