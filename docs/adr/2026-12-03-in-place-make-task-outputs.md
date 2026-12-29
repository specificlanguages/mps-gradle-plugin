# In-place make task outputs instead of redirecting to build/

Date: 2026-12-03

Make tasks write to each module's standard in-place output root (`source_gen` by default, `generator/source_gen` for
generators), its `.caches` sibling, `classes_gen`, `test_gen`, `test_gen.caches`, plain-text and documentation facet
outputs, and configured `extraOutputs`, declaring each directory individually so nested generator outputs do not
overlap. Redirecting outputs into `build/` was rejected because rewriting module descriptors in memory still does not
cover `test_gen` and would force rewriting or bypassing the Ant assemble step; requiring a custom unified layout such as
`gen/src` was rejected to avoid changing every existing module descriptor.

Because MPS decides Java compilation by timestamps, `MakeTask` deletes its declared `outputDirectories` before running
so stale classes never suppress recompilation and cache-restore timestamps do not matter; after MPS succeeds, the make
worker ensures every declared output directory exists so Ant's unconditional `<mkdir>` in downstream targets does not
invalidate Gradle's output snapshot.
