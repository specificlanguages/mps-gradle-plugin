# Direct transaction-script wiring instead of opt-in callbacks

Date: 2026-12-22

`MpsPlugin` sets up the default (non-opted-in) configurations, tasks, and variants in a single top-to-bottom flow, and
`mps.makeModulesSeparately()` performs the opt-in transition directly in one linear sequence: freezing `caching`
options, eagerly planning the make tasks, switching `generateBuildScripts` to the make worker, registering per-module
make tasks in place of the Ant generate step (and enabling incremental tracking on `assemble<Name>`/`check<Name>`),
wiring `cleanMpsGenerated` extra outputs, and updating `apiElements` variants. Snapshotted properties call
`finalizeValueOnRead()` and `mps.builds` rejects post-opt-in additions or removals, so mutating configuration after the
eager plan is computed fails fast instead of silently diverging.

This replaces the earlier `MakeModulesSeparatelyOptIn` observer registry (`whenRequested { ... }`) and lazy
`projectMakeTaskPlan` threaded through the plugin's internal subsystems. With callbacks, reconstructing what ran on
opt-in and in what order required tracing scattered `whenRequested` registrations alongside lazy `optIn.requested`
checks across make-task, cleaning, and publication wiring, and lazy planning obscured when `.deps.json` files were read
and which properties had been snapshotted. Passing internal collaborators directly into the `mps` extension
implementation couples it to a closed set of internal plugin subsystems, which is an intentional trade-off in favor of
readability, explicit ordering, and a clear eager snapshot boundary.
