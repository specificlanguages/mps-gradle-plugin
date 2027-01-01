# Contributing

## Design

These rules apply to test code as well as production code:

- **Glossary terms:** Name things in plugin and library code, comments, and user documentation with the terms of
  [GLOSSARY.md](GLOSSARY.md).
- **One concept, one home:** Before adding a type or function, look for one that already models the concept (by glossary
  term and behavior) and extend it. Add a new one only when nothing fits, and justify it in your final report.
- **Deduplicate within a subproject:** When code you edit copies logic elsewhere in the same subproject, merge the
  copies in the same change and list the merge in your final report. When the copy is in another subproject, report it
  instead of merging: sharing code between plugins changes their dependencies and versions.

## Code organization

Put each `internal` class in its own file named after the class, and give every `internal` class (including classes
promoted from `private` to `internal`) a brief KDoc comment explaining its responsibility.

## Commits

Pull requests are rebase-merged, so every commit lands on `main` as-is. Split changes into small, reviewable commits:

- Put preparatory refactoring commits (renames, moves, extracted types or functions) first, each in its own commit,
  followed by behavior-changing commits.
- Use [Conventional Commits](https://www.conventionalcommits.org/) format for every commit, not just the pull request
  title, e.g. `fix(jbr-toolchain): cache JBR reached through a marker` (enforced by CI, and locally via the `commit-msg`
  hook when installed with `prek install`; see [`.gitlint`](.gitlint) for allowed types and rules).
- Fold each review fix into the commit it corrects: `git commit --fixup=<commit>`, then
  `GIT_SEQUENCE_EDITOR=: git rebase -i --autosquash <base>` (e.g. `origin/main`). After rewriting commits that touch
  code, check that every rewritten commit compiles (including tests, without running them):
  `git rebase -x "./gradlew testClasses" <parent-of-first-rewritten-commit>` (skip for docs- or comment-only rewrites).

## Checks

`./gradlew verify` runs every Gradle CI check across all subprojects (build, tests, static checks, and version policy).

- Commit your changes and run `git fetch --tags` before `verify`: `checkReleaseVersions` inspects committed files
  against git tags and passes silently without the tags.
- Plugin tests run nested TestKit Gradle builds that may download MPS and the JetBrains Runtime, so the full suite is
  slow. While iterating, run the affected test class with `./gradlew :<subproject>:test --tests '<TestClass>'`, and run
  `verify` when ready.
- Fix [detekt](https://detekt.dev/) findings rather than adding baselines (see
  [`plugin-conventions.gradle.kts`](buildSrc/src/main/kotlin/plugin-conventions.gradle.kts) and `tooling/detekt-rules`
  for detekt configuration and the custom [Code organization](#code-organization) rules).
- `prek run --all-files` formats Kotlin with [ktfmt](https://facebook.github.io/ktfmt/) (needs Java 17 or newer) and
  formats and lints Markdown (see [`.pre-commit-config.yaml`](.pre-commit-config.yaml)).
- [Qodana](https://www.jetbrains.com/qodana/) (`qodana-jvm-community`, configured in [`qodana.yaml`](qodana.yaml) with
  baseline [`qodana.sarif.json`](qodana.sarif.json)) runs IntelliJ's Kotlin and Java inspections in CI as a non-blocking
  check on pull requests and `main`. Locally, run `./gradlew qodana` to fail on any new problems beyond the baseline
  (requires the `qodana` CLI and Docker; not part of `verify`).

## Versioning

Each plugin under `subprojects/` is versioned independently in its own `gradle.properties` (for releasing and tagging,
see [RELEASING.md](RELEASING.md)).

- **When to bump:** On the first change after a stable release, bump each changed plugin—and every plugin that
  transitively depends on it through `api`, `implementation`, or `runtimeOnly`—to `<major>.<minor>.<patch>-SNAPSHOT` in
  the same pull request (raise the bump later if a subsequent change needs a higher SemVer level). On the first change
  after a prerelease, return the resting version to `<major>.<minor>.<patch>-SNAPSHOT` (or a higher `-SNAPSHOT` bump).
  Changes to a [bundled library](#bundled-libraries) require bumps and changelog entries in every plugin that bundles
  it.
- **Exclusions:** Test sources (`src/test/`), test fixtures (`etc/test-projects/`), Markdown documentation, subproject
  build scripts, and non-runtime lockfile entries (`test` and `compileOnly`) are excluded from automatic bump checks;
  bump manually for build-script-only changes when appropriate.
- **Format:** Use `<major>.<minor>.<patch>-SNAPSHOT` during development (never combine a prerelease suffix with
  `-SNAPSHOT`, e.g. `3.0.0-pre.1-SNAPSHOT`). Only `-SNAPSHOT` bumps are edited by hand in `gradle.properties`;
  `prepareRelease` handles release and prerelease versions.
- **Changelogs:** Describe user-visible changes under `Unreleased` in the subproject's `CHANGELOG.md`. Omit dependency
  updates; `prepareRelease` generates them automatically.
- **Checks:** `./gradlew checkApiCompatibility` enforces SemVer bumps against the `.api` dump of the last stable release
  (major for removals or changes, minor for additions); `./gradlew checkReleaseVersions` enforces the bump,
  prerelease-return, and dependent/bundled-library rules above. Both run as part of `verify`.

## Bundled libraries

Applies when working on non-published Java libraries under `subprojects/` (see
[`bundled-libraries.gradle.kts`](buildSrc/src/main/kotlin/bundled-libraries.gradle.kts) and
[`library-conventions.gradle.kts`](buildSrc/src/main/kotlin/library-conventions.gradle.kts)). A bundled library has no
version, changelog, or API dump of its own; its runtime dependencies are also locked in each bundling plugin's
`gradle.lockfile`.

## Null checking

Applies when working on Java sources (configured by
[`errorprone-conventions.gradle.kts`](buildSrc/src/main/kotlin/errorprone-conventions.gradle.kts) with
[NullAway](https://github.com/uber/NullAway) and [JSpecify](https://jspecify.dev/)):

- Give every new Java package a `package-info.java` with `@NullMarked`, and annotate nullable fields, parameters, and
  return values with `@Nullable`.
- Inside `@NullMarked` packages, rely on NullAway instead of `Objects.requireNonNull` (use it only at public library
  entry points that unchecked callers may invoke).
- NullAway treats values from libraries without nullness annotations as non-null.

## Dependency locking

Applies when adding or changing dependencies:

- Regenerate lockfiles with `./gradlew :<subproject>:dependencies --write-locks` for each affected subproject under
  `subprojects/` or `tooling/` (or all subprojects for version-catalog changes), and commit the updated
  `gradle.lockfile` files alongside the dependency declarations.
- Runtime dependency changes (including transitive dependencies) require version bumps as [Versioning](#versioning)
  describes.
