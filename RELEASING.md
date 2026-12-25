# Releasing

Each subproject is released individually, in two steps, because `main` is protected and pull requests are rebase-merged
(the release commit gets a new hash when it lands on `main`, so the tag can only be created after the merge). The
version and changelog it releases are the ones prepared as [Versioning](CONTRIBUTING.md#versioning) describes.

1. On a branch, run the subproject's `prepareRelease` task, e.g.:

   ```shell
   ./gradlew :jbr-toolchain:prepareRelease
   ```

   The task runs `checkReleaseVersions` and `checkSnapshotDependencies`, sets the release version in the subproject's
   `gradle.properties`, renames the `Unreleased` section of its changelog to the release version (for a stable release)
   and commits the changed files. Before the rename, it lists dependency changes since the subproject's last stable
   release under `### Dependency updates`: new versions of the subproject's `api`, `implementation` and `runtimeOnly`
   dependencies (project and external), and minor or major Gradle updates. A bullet that already names the dependency
   gets the new version and keeps the rest of its text, so you can add an explanation by hand. If the changelog has no
   `Unreleased` section, dependency changes alone create one. Open a pull request with the commit, check the changelog
   in it, and merge it. Release commits for several subprojects can share one pull request. If the subproject's files
   are already in their release state, the task says so and this step needs no pull request. `checkSnapshotDependencies`
   rejects snapshot project dependencies (while permitting the subproject's own snapshot version), and `prepareRelease`
   additionally rejects prerelease project dependencies when preparing a stable release. Prepare dependencies before
   their dependents, using separate Gradle invocations so each invocation reads the updated versions. Dependencies do
   not need to be published at this stage.

2. On `main`, updated to the merge, run the subproject's `tagRelease` task:

   ```shell
   ./gradlew :jbr-toolchain:tagRelease
   ```

   The task verifies the release state (including a matching changelog heading for stable releases) and creates the
   `<subproject>-<version>` tag, then prints the `git push` command that pushes it. Pushing the tag triggers the
   [publish workflow](.github/workflows/publish.yml), which builds and checks the subproject and publishes it to the
   Gradle Plugin Portal with credentials from the repository secrets `GRADLE_PUBLISH_KEY` and `GRADLE_PUBLISH_SECRET`.

Publishing is guarded by the subproject's `checkPublishedDependencies` task: because a project dependency lands in the
published POM with whatever version the dependency project has at build time, publishing fails if a dependency is at a
`-SNAPSHOT` version, at a prerelease version when publishing a stable release, or at a release version that is not yet
available on the Plugin Portal. The check runs before `tagRelease` as well, so an unpublishable state surfaces before
the tag exists rather than in the publish workflow after the tag has already been pushed. When releasing several
subprojects at once, release them in dependency order — a dependency's release must be published (not just tagged)
before its dependents pass the check.

## Prereleases

Prereleases (such as `3.0.0-pre.1` or `3.0.0-rc.1`) follow the same two-step flow through `main`. Any valid
[SemVer 2.0.0](https://semver.org/) prerelease identifier not ending in `SNAPSHOT` is accepted.

1. On a branch, pass `--prerelease=<id>` to `prepareRelease`:

   ```shell
   ./gradlew :mps-gradle-plugin:prepareRelease --prerelease=pre.1
   ```

   With `--prerelease`, `prepareRelease` sets `gradle.properties` to `<major>.<minor>.<patch>-<id>` (for example,
   `3.0.0-SNAPSHOT` becomes `3.0.0-pre.1`), leaves `CHANGELOG.md` untouched so changes remain under `Unreleased` until
   the stable release, and commits `gradle.properties`. The target `major.minor.patch` must be greater than the
   subproject's latest stable release.

2. Open a pull request, merge it to `main`, and run `tagRelease` on `main` as usual. For prereleases, `tagRelease` does
   not require a `## <version>` section in `CHANGELOG.md`. Pushing the `<subproject>-<version>` tag publishes the
   prerelease to the Gradle Plugin Portal.

Prereleases may depend on either stable or prerelease project dependencies (once published to the Plugin Portal),
whereas stable releases require stable project dependencies.

After a prerelease is tagged, `gradle.properties` rests at the prerelease version until the next change:

- On the first change after the prerelease, return `gradle.properties` to `<major>.<minor>.<patch>-SNAPSHOT` (e.g.
  `3.0.0-SNAPSHOT`, or a higher `-SNAPSHOT` bump if needed); `checkReleaseVersions` enforces this for the changed
  subproject and its resting dependents.
- To cut another prerelease after returning to `3.0.0-SNAPSHOT` (or directly from a resting `3.0.0-pre.1` if only
  excluded files such as build scripts or docs changed), run `prepareRelease --prerelease=pre.2`.
- To promote to the stable release (from `3.0.0-SNAPSHOT`, or directly from an unchanged resting `3.0.0-pre.1`), run
  `prepareRelease` without `--prerelease`: it sets `3.0.0` in `gradle.properties` and stamps `## 3.0.0` with all
  dependency updates since the previous stable release in `CHANGELOG.md`.
