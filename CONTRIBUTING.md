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

For the same reason, fold each review fix into the commit it corrects before pushing: `git commit --fixup=<commit>`,
then `GIT_SEQUENCE_EDITOR=: git rebase -i --autosquash origin/main`. After rewriting history, check that every commit
compiles (including tests, without running them): `git rebase -x "./gradlew testClasses" origin/main`.

Split a change into small commits that are each easy to review. Put useful refactorings (renames, moves, extracted types
or functions) first, each in a commit of its own that does not change behaviour. Put the commits that change behaviour
after them.

## Checks

`./gradlew verify` runs every check that CI runs through Gradle: the build and tests of every module, the version policy
described under [Versioning](#versioning), and these static checks, which run as part of `build`:

- Java and Kotlin compiler warnings are errors.
- `validatePlugins` runs in stricter mode and fails on warnings.
- NullAway checks the null safety of Java code, as [Null checking](#null-checking) describes.
- [detekt](https://detekt.dev/) analyses the Kotlin sources of the plugins with its default rules, adjusted in
  [`config/detekt/detekt.yml`](config/detekt/detekt.yml). It runs without type resolution, so the rules that need it are
  skipped; the type-resolving `detektMain` and `detektTest` tasks do not work with `kotlin-dsl` sources. Only the
  deprecated artifact-transforms, which gets no more changes, has a baseline,
  `config/detekt/artifact-transforms-baseline.xml`; the other modules have none and fix their findings.

Commit your change and run `git fetch --tags` before `verify`: the version policy sees only committed files, and without
the tags it passes without checking anything.

The tests and `validatePlugins` (default mode) of the build logic in `buildSrc` run whenever it changes, and a failure
fails the build.

Plugin tests run nested Gradle builds through TestKit, and some of them download MPS and the JetBrains Runtime, so the
full suite is slow. While working on a change, run the affected test class with
`./gradlew :<module>:test --tests '<TestClass>'`, and run `verify` before pushing.

The prek hooks also format Kotlin with [ktfmt](https://facebook.github.io/ktfmt/) (which needs Java 17 or newer) and
format and lint Markdown; `prek run --all-files` runs those checks on demand.

## Code organization

Put each `internal` class in its own file named after the class, and give every `internal` class (including classes
promoted from `private` to `internal`) a brief KDoc comment explaining its responsibility.

## Versioning

Each plugin under `subprojects/` is versioned independently in its own `gradle.properties` and released by tagging
`<module>-<version>` as [RELEASING.md](RELEASING.md) describes. Two checks guard the versioning, both run in CI and
available locally:

- `./gradlew checkApiCompatibility` fails a module whose public API changed more than its version bump allows (a removed
  or changed declaration needs a major bump, a new one a minor bump), comparing the binary-compatibility-validator
  `.api` dump against the module's last stable release.
- `./gradlew checkReleaseVersions` additionally requires at least a patch bump for each changed module and every module
  that transitively depends on it through `api`, `implementation`, or `runtimeOnly` dependencies. It compares committed
  files against each module's last stable release tag, and also rejects changes since an already-tagged prerelease until
  the module returns to `-SNAPSHOT` (or bumps to a higher `-SNAPSHOT`). Test sources (`src/test/`), test fixtures
  (`etc/test-projects/`), Markdown documentation, and module build scripts are excluded. Lockfiles are compared using
  only their `runtimeClasspath` entries, so test and `compileOnly` dependency changes do not require bumps. Other
  build-script-only changes require a manually chosen version bump when appropriate.

Each module moves between three version kinds: **snapshot** (`3.0.0-SNAPSHOT`), **prerelease** (`3.0.0-pre.1`), and
**stable release** (`3.0.0`). Bump each changed module by the level its change needs and every module that depends on it
by at least a patch; `checkApiCompatibility` and `checkReleaseVersions` enforce the minimum. Make the bump with the
first change after a stable release, in the same pull request, and give it a `-SNAPSHOT` suffix (e.g. `1.2.1-SNAPSHOT`):
the suffix marks the version as in development, and both `tagRelease` and `checkPublishedDependencies` refuse snapshot
versions, so an unfinished module cannot be tagged or end up in a dependent's published POM. Raise the bump later in the
cycle if a further change requires it. Never combine a prerelease suffix with `-SNAPSHOT` (such as
`3.0.0-pre.1-SNAPSHOT`); keep `<major>.<minor>.<patch>-SNAPSHOT` during development and pass `--prerelease=<id>` to
`prepareRelease` when cutting a prerelease. After a stable release or prerelease, the version rests at the released
value until the next change — on the first change after a prerelease, return it to `<major>.<minor>.<patch>-SNAPSHOT`
(or a higher `-SNAPSHOT` bump). `prepareRelease` sets the published version (dropping `-SNAPSHOT` or applying
`--prerelease=<id>`); the only manual edits to `gradle.properties` are bumps to `<major>.<minor>.<patch>-SNAPSHOT`.
Describe user-visible changes in the module's `CHANGELOG.md` under `Unreleased`; a change to a bundled library goes into
the changelog of each plugin that bundles it. `prepareRelease` lists dependency updates itself when preparing a stable
release.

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
./gradlew :artifact-transforms:dependencies :jbr-toolchain:dependencies :mps-gradle-plugin:dependencies :mps-platform-cache:dependencies :mps-module-deps:dependencies :mps-product-info-parser:dependencies --write-locks
```

A changed runtime entry, including a transitive external dependency, needs the bumps described under
[Versioning](#versioning); test and compile-only entries are locked for reproducibility only. On Renovate's Gradle pull
requests, the `renovate-locks` workflow regenerates the lockfiles and the Gradle wrapper and pushes the result as an
extra commit.
