# Agent instructions

Before changing code, read [CONTRIBUTING.md](CONTRIBUTING.md): it defines the checks, commit message rules, version
bumps, bundled libraries, null checking and lockfiles that every change has to satisfy.

## Design

- Name things in code, comments and documentation with the terms of [GLOSSARY.md](GLOSSARY.md).
- Before adding a type or non-private function, look for the one that already models the concept, by its glossary term
  and by what it does, and extend it: code for one concept lives in one place. Add a new one only when nothing fits, and
  say why in your final report.
- When code you edit copies logic that exists elsewhere in the same module, merge the copies in the same change and list
  the merge in your final report. When the copy is in another module, name it in the report instead of merging: sharing
  code between plugins changes their dependencies and versions.

## Definition of done

A change is done when all of these hold:

1. Tests cover the new or changed behaviour, and each new test went red before the change and green after it.
2. The change is committed, and `./gradlew verify` passes on the commit after `git fetch --tags`. `prek run --all-files`
   passes too when Markdown or Kotlin changed.
3. Versions and changelogs are updated as [Versioning](CONTRIBUTING.md#versioning) describes.
4. A fresh subagent has reviewed the change, and every finding is fixed or answered (see below).

## Review

Use the `code-review` skill for code review. Fix each finding, or tell the user why it does not apply. When the fixes
change behaviour rather than wording, report this to the user because the change may need another round of reviews.

## Releasing

Releases, described in [RELEASING.md](RELEASING.md), are the maintainer's: leave `prepareRelease`, `tagRelease`, tag
pushes and publishing to them.
