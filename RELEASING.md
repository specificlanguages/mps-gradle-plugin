# Releasing

Each module is released individually, in two steps, because `main` is protected and pull requests are rebase-merged (the
release commit gets a new hash when it lands on `main`, so the tag can only be created after the merge). The version and
changelog it releases are the ones prepared as [Versioning](CONTRIBUTING.md#versioning) describes.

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
