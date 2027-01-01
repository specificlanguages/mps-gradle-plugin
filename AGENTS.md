# Agent instructions

Before discussing, planning, or changing anything, read [GLOSSARY.md](GLOSSARY.md) for the plugin's MPS and Gradle
domain terminology. Before making any change, read [CONTRIBUTING.md](CONTRIBUTING.md).

## Definition of done

A change is done when all of these hold:

1. When behavior changes, tests cover it, and each new test went red before the change and green after it.
2. Versions and changelogs are updated as [Versioning](CONTRIBUTING.md#versioning) describes.
3. The change is committed, `./gradlew verify` passes on the commit after `git fetch --tags` (once tags are fetched,
   skip re-fetching), and `prek run --all-files` passes when Markdown or Kotlin changed.
4. The change has been reviewed with the `code-review` skill against the base commit (e.g. `origin/main` or the commit
   before your changes), and every finding is fixed or answered for the user. Fold follow-up fixes into the commits they
   correct, then re-run checks proportional to what changed since the last green `verify`:
   - **Docs or comments only:** `prek run --all-files` only.
   - **Trivial compile-checked edits** (annotation/message text not asserted by tests, visibility, purely internal
     renames): `prek run --all-files`, per-commit `testClasses` from the first rewritten commit, and fast static checks
     (`detekt`, `apiCheck`).
   - **Any other code or test change** (or a rebase with conflict resolutions): re-run step 3 and the per-commit compile
     check in [Commits](CONTRIBUTING.md#commits). When fixes change code rather than comments or docs, tell the user
     because another review round may be needed.
5. The final report includes any disclosures required by [Design](CONTRIBUTING.md#design).

## Releasing

Releases are the maintainer's: leave `prepareRelease`, `tagRelease`, tag pushes, and publishing to them. Read
[RELEASING.md](RELEASING.md) only when editing release tasks or answering release questions.
