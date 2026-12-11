---
name: no-comments
description: "Spawn Comment Sicko to delete needless code comments in the current diff (or given files), fix the accepted findings, and offer to encode claimed constraints in code instead of prose. Also the no-comments stage of the feature pipeline, after cleaner and before qa."
disable-model-invocation: true
argument-hint: "[files or base branch]"
---

<!-- Adapted from poteto's pstack (https://github.com/cursor/plugins/tree/main/harness/pstack), MIT License, Copyright (c) 2026 Lauren Tan. Made standalone: no dependency on poteto-mode, /architect, /why or the pstack adapter, and everything it needs lives in this repo. -->

# No comments

Spawn Comment Sicko. Act on accepted findings.

Defer to Comment Sicko's fresh perspective.

## Scope

Use the files or diff given in `$ARGUMENTS`. Otherwise use the current diff against the base branch (default `main`, or the repo's default branch), including the working tree and untracked files.

In a pipeline run, the scope is the files `coder` created or edited for the current `docs/specs/<slug>/`, never `docs/specs/` itself.

## Unattended runs

The feature pipeline runs this skill unattended, and CLAUDE.md pre-approves encoding constraints there: in step 5, encode without asking. Anything that can't be encoded in scope is reported open, never left behind as a comment.

## Steps

1. Spawn the Agent tool with `subagent_type: "comment-sicko"` (defined in this repo at `.claude/agents/comment-sicko.md`). Pass the scope. Do not restate its rules. (If that agent type is unavailable, spawn `general-purpose` with the contents of `.claude/agents/comment-sicko.md` as its prompt plus the scope.)
2. Inspect its report and diff. Reject application-code edits, scope escapes, exception-protected deletions, misstated `MUST KILL` reasons, and flags that treat kept intentional code as guilty. Reshape flags on our-code surprises stay actionable. Do not restore those comments. A keep survives only with proof it is about something we cannot change. Audit missed scoped lint and type-checker suppressions. Correctness or safety suppressions stay actionable `MUST KILL`s. Restore deletions only with exact exceptions and scoped proof. Before accepting thin `IMPORTANT` or `do not remove` kills or keeps, trace their symbol and its `git blame` / `git log -L` history to learn why it exists. If a kill is ambiguous, do not restore. If a keep is refuted or still ambiguous, delete it. Revert and rerun one rejected report with the failure named. Reject a second, report it open, and fail `/no-comments`.
3. Fix trivial accepted flags directly by deleting a dead path, dropping a parameter, or using the real API. If any fix needs a new shape (rename, extract, new type, restructure), sketch one design for the whole accepted set and the surrounding code first. Stop at the sketch. Step 4 implements.
4. Implement the smallest root-cause fix in scope. Remove every named workaround. If the root cause is out of scope, land the smallest in-scope fix and report the rest open. Fix root causes, not symptoms, but never widen the scope or fix instances outside it. Never bolt on symptom guards. Follow this repo's conventions (CLAUDE.md) in every fix.
5. Constraint comments say `do not remove`, `do not change wording`, or `talk to X before changing`. Leave keeps about things we cannot change. For the rest, offer the cheapest in-scope type, runtime check, test, or CI lint that enforces the constraint. Wait for the user's approval (AskUserQuestion, or a question in the thread where that tool is missing). In unattended runs, encode only if the caller pre-approved it; the feature pipeline does, so there you encode without asking. If approved, encode then delete the comment. Otherwise delete, report the constraint open, and sketch the out-of-scope work.
6. Run `./mvnw -q compile test-compile`, then `./mvnw -q test -Dtest=<test classes covering the files you changed>,ArchitectureTest,ApiContractTest,RequestBodyContractTest`. Fix anything you broke.
7. Report the deletion count, restored comments, reruns, design sketch, fixes, encoding offers, encodings, unenforced constraints, and other open work. In a pipeline run, also write it to `docs/specs/<slug>/no-comments-report.md`; standalone, report inline only.
