---
name: code-review
description:
  'Review the changes since a fixed point (commit, branch, tag, or merge-base) along two axes: Standards (does the code
  follow this repo''s documented coding standards?) and Spec (does the code match what the originating issue/spec asked
  for?). Runs both reviews in parallel sub-agents and reports them side by side. Use when the user wants to review a
  branch, a PR, work-in-progress changes, or asks to "review since X".'
metadata:
  author: Matt Pocock
  source: https://github.com/mattpocock/skills
---

Two-axis review of the changes since a fixed point the user supplies:

- **Standards**: does the code conform to this repo's documented coding standards?
- **Spec**: does the code faithfully implement the originating issue / spec?

Both axes run as **parallel sub-agents** so they don't pollute each other's context, then this skill aggregates their
findings. Start every sub-agent with a fresh context window.

The issue tracker should have been provided to you. If not, tell the user to run `/setup-matt-pocock-skills`.

## Process

### 1. Pin the fixed point

Whatever the user said is the fixed point (a commit SHA, branch name, tag, `main`, `HEAD~5`, etc.). If they didn't
specify one, ask for it.

The diff is `git diff --merge-base <fixed-point>` plus the untracked files (`git ls-files --others --exclude-standard`).
List the commits with `git log <fixed-point>..HEAD --oneline`.

Before going further, confirm the fixed point resolves (`git rev-parse <fixed-point>`) and the diff is non-empty. A bad
ref or empty diff should fail here, not inside two parallel sub-agents.

### 2. Identify the spec source

Look for the originating spec, in this order:

1. Issue references in the commit messages (`#123`, `Closes #45`, GitLab `!67`, etc.), fetched via the workflow in the
   tracker doc.
2. A path the user passed as an argument.
3. A spec file under `docs/`, `specs/`, or `.scratch/` matching the branch name or feature.
4. If nothing is found, ask the user where the spec is. If they say there isn't one, the **Spec** sub-agent will skip
   and report "no spec available".

### 3. Identify the standards sources

Search the repo for every file that documents how code should be written. When `CODING_STANDARDS.md` or
`CONTRIBUTING.md` exists, it must be on the list.

On top of whatever the repo documents, the Standards axis always carries the **smell baseline** below: a fixed set of
Fowler code smells (_Refactoring_, ch.3) that applies even when a repo documents nothing. Two rules bind it:

- **The repo overrides.** A documented repo standard always wins; where it endorses something the baseline would flag,
  suppress the smell.
- **Always a judgement call.** Each smell is a labelled heuristic ("possible Feature Envy"), never a hard violation.
  Like any standard here, skip anything tooling already enforces.

Each smell reads _what it is_ → _how to fix_; match it against the diff:

- **Mysterious Name**: a function, variable, or type whose name doesn't reveal what it does or holds. → rename it; if no
  honest name comes, the design's murky.
- **Duplicated Code**: the same logic shape appears in more than one hunk or file in the change. → extract the shared
  shape, call it from both.
- **Feature Envy**: a method that reaches into another object's data more than its own. → move the method onto the data
  it envies.
- **Data Clumps**: the same few fields or params keep travelling together (a type wanting to be born). → bundle them
  into one type, pass that.
- **Primitive Obsession**: a primitive or string standing in for a domain concept that deserves its own type. → give the
  concept its own small type.
- **Repeated Switches**: the same `switch`/`if`-cascade on the same type recurs across the change. → replace with
  polymorphism, or one map both sites share.
- **Shotgun Surgery**: one logical change forces scattered edits across many files in the diff. → gather what changes
  together into one module.
- **Divergent Change**: one file or module is edited for several unrelated reasons. → split so each module changes for
  one reason.
- **Speculative Generality**: abstraction, parameters, or hooks added for needs the spec doesn't have. → delete it;
  inline back until a real need shows.
- **Message Chains**: long `a.b().c().d()` navigation the caller shouldn't depend on. → hide the walk behind one method
  on the first object.
- **Middle Man**: a class or function that mostly just delegates onward. → cut it, call the real target direct.
- **Refused Bequest**: a subclass or implementer that ignores or overrides most of what it inherits. → drop the
  inheritance, use composition.
- **Shallow Module**: a class or wrapper whose interface is nearly as complex as its implementation, or a multi-layer
  pass-through stack that forwards calls/state without hiding real complexity. → collapse it into its caller/callee, or
  deepen it so it owns a real invariant.
- **Leaky Seam**: internal plumbing, lifecycle latches, or framework types (e.g., Gradle task/container types) leaking
  into a public API or across a pure-logic seam, or an internal interface widened solely to serve one caller. → narrow
  the interface to what callers actually need and keep framework wiring on the outer side of the seam.
- **Temporal Decomposition / Split Invariant**: logic split by execution order rather than concept, forcing callers to
  memorize call order or repeating the same guard/state check (`frozen`, missing-input fallbacks) across several files.
  → give the invariant one owner or make the half-valid state unrepresentable (e.g., a sealed result type).
- **Lost Locality**: one domain rule or wire convention (e.g., variant attributes, macro expansion, ownership matching)
  re-implemented or reverse-engineered by string heuristics at multiple sites. → co-locate the rule in one module and
  pass structured data across the seam.

### 4. Spawn both sub-agents in parallel

Issue both sub-agent calls together, in the foreground, and aggregate the reports they return.

**Standards sub-agent prompt** should include:

- Both diff commands and the commit list.
- The list of standards-source files you found in step 3, **plus the smell baseline from step 3** pasted in full (the
  sub-agent has no other access to it).
- The brief: "Report, per file/hunk where relevant, (a) every place the diff violates a documented standard: cite the
  standard (file + the rule); and (b) any baseline smell you spot: name it and quote the hunk. Distinguish hard
  violations from judgement calls: documented-standard breaches can be hard, but baseline smells are always judgement
  calls, and a documented repo standard overrides the baseline. Skip anything tooling enforces."

**Spec sub-agent prompt** should include:

- Both diff commands and the commit list.
- The path or fetched contents of the spec.
- The brief: "Report: (a) requirements the spec asked for that are missing or partial; (b) behaviour in the diff that
  wasn't asked for (scope creep); (c) requirements that look implemented but where the implementation looks wrong. Quote
  the spec line for each finding."

If the spec is missing, skip the Spec sub-agent and note this in the final report.

### 5. Aggregate

Write the combined report to a Markdown file outside the repository working tree (in your session's scratch/artifact
directory if available, otherwise `$TMPDIR`, named `code-review-<short-head>-round-<n>.md` so later rounds don't
overwrite earlier ones). Put the two reports under `## Standards` and `## Spec` headings, verbatim or lightly cleaned.
Do **not** merge or rerank findings, because the two axes are deliberately separate (see _Why two axes_).

In your reply to the user:

1. Link the report file by its absolute path (e.g., `[code-review-a1b2c3d-round-1.md](/abs/path/...)`) so it can be
   opened directly in a Markdown viewer.
2. Give a brief summary: total findings per axis, the worst issue _within each axis_ (if any), and (when fixing findings
   in the same turn) the disposition of each finding (fixed vs. answered/declined). Don't pick a single winner across
   axes: that's the reranking the separation exists to prevent.

## Why two axes

A change can pass one axis and fail the other:

- Code that follows every standard but implements the wrong thing → **Standards pass, Spec fail.**
- Code that does exactly what the issue asked but breaks the project's conventions → **Spec pass, Standards fail.**

Reporting them separately stops one axis from masking the other.
