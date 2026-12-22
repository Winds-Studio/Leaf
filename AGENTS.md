# AGENTS.md

## Project overview

Leaf is a high-performance Paper fork.

## Pull requests

Contributors must understand the code they submit. Open a PR only when the user
asks for one; that request includes committing the finished patch files in the
root repository and pushing them.

- Before `gh pr create`, read `.github/PULL_REQUEST_TEMPLATE.md` and use its
  headings as the body, with every section filled in. `--body` skips the
  template, so copy it yourself.
- Keep the description to a few plain sentences: the problem, what changes for
  users, and any risk. Leave out implementation details, file lists, and generic
  benefits; reviewers read the diff.
- Under Testing, write only what you ran or the user reported, or "Not tested".
- You are an AI, so never write `AI use: None`. Write `AI use: Description`, or
  `AI use: Both` if AI also wrote any of the code.

## Allowed scope

Unless the user explicitly expands the scope, only modify Java source files in
these areas:

- Minecraft sources under `leaf-server`
- Applied Paper API sources
- Applied Paper server sources
- Leaf-owned sources in `leaf-server/src/main/java` and `leaf-api/src/main/java`,
  including new files

Locate the actual applied source file in the working tree before editing; if the
applied sources are missing, see "Patch system". All other files are read-only
unless the user explicitly requests otherwise.

## Patch system

Leaf uses paperweight: edit applied sources, commit in the applied repository,
then run its rebuild task. Never edit `.patch` files or their numbering or
order. The Git operations below are allowed despite the Git safety rules.
Details, read only the page you need:
<https://www.leafmc.one/en/docs/contributing/patches/modify.md> (also
`check.md`, `add.md`, `recovery.md`). If they disagree with the repository,
trust the repository.

| Patches | Applied Git repository | Task target |
| --- | --- | --- |
| `leaf-server/minecraft-patches/` | `leaf-server/src/minecraft/java` | `Minecraft` |
| `leaf-server/paper-patches/` | `paper-server` | `PaperServer` |
| `leaf-api/paper-patches/` | `paper-api` | `PaperApi` |

Tasks are named `<apply|rebuild|fixup><target>[Feature|File]Patches`.
`leaf-server/src/main/java` and `leaf-api/src/main/java` are Leaf-owned files,
edited directly; `leaf-archived-patches/` is reference only.

- Before running Git in an applied directory, confirm it has its own `.git`.
- A fresh clone has no applied repositories yet: run `applyAllPatches` yourself,
  without asking. If only one is missing, run `apply<target>Patches` for it. If
  it exists, use it as is and do not apply again unless the user asks, because
  applying resets it.
- Before changing patches, check read-only: no rebase in progress, empty
  `git status --porcelain`, and `file..HEAD` matches `features/*.patch` (count
  and last subjects). Otherwise stop and report; do not apply or rebuild.
- Feature patches are the commits in `file..HEAD`. To change one, edit at
  `HEAD`, `git add` only your files, `git commit --fixup <hash>`, then
  `git -c sequence.editor=: rebase -i --autosquash file`; abort and report
  conflicts you cannot resolve confidently. A new patch is a new commit.
- Then run `rebuild<target>Patches` for that repository only (never
  `rebuildAllServer*`) and check that root `git diff HEAD --stat` shows only
  the intended patches; rebuilding stages them.
- Do not use the interactive `edit*`/`commit*`/`continueRebasing` tasks, or
  update upstream references such as `paperCommit` unless asked.

## Java conventions

- Mark every change to Minecraft or Paper code with `// Leaf - <patch name>`, or
  `// Leaf start - <patch name>` and `// Leaf end - <patch name>` around blocks.
- In files the patch did not create, use fully qualified names, not new imports.
- Make the smallest change needed; avoid unrelated formatting or cleanup.
- Avoid introducing new dependencies.
- Preserve comments that explain upstream behavior or non-obvious invariants.
- By default, add no explanatory comments. Add one only for a reason the code
  cannot show: thread safety, ordering, behavior differences, workarounds, or
  the source of a special number. Update it when the code changes.
- Never narrate code, describe the change history, or leave commented-out code,
  guesses, or vague TODOs. Write comments in English.
- Use `/** */` for Javadoc, not `///`. Public API in `leaf-api` requires it.

## Behavior, threading, and performance

- Unless a behavioral change is explicitly requested, preserve vanilla and Paper
  behavior, plugin compatibility, saved data formats, and configuration
  defaults. Performance alone is not a reason to change behavior.
- Do not move work to another thread, introduce concurrency, or weaken a thread
  check unless the user explicitly requests it.
- For API changes, update both the Paper API source and its server
  implementation.
- Describe the expected effect of an optimization separately from measured
  results.

## Git safety

Preserve all unrelated working-tree changes; do not assume existing changes
were produced by an agent.

Git operations required by the patch workflow are allowed in applied
repositories; never use `git commit -a`. Otherwise, do not run `git reset`,
`git checkout --`, `git restore`, `git clean`, `git rebase`, `git commit`, or
`git push`, or stage, discard, or revert user changes, unless the user
explicitly requests it. Never commit in the root repository unless asked.

## Reviews

For each potential defect, read the relevant Leaf patch diffs and compare the
Paper baseline with the current applied source. Account for earlier patches
affecting the same behavior. If that is not enough, inspect upstream at the
`paperCommit` in `gradle.properties`, not another Paper version.

Directly below each defect or risk title, add a bold attribution line before the
explanation: `**Attribution: <label>** — <brief reason>`. Use a self-explanatory
label in the report's language for:

- `Leaf-introduced` / `Leaf-worsened`: introduced or worsened by Leaf.
- `Leaf-exposed`: a pre-existing defect made reachable by Leaf.
- `Upstream`: inherited from Paper or vanilla.
- `Unsupported usage`: usage outside the supported contract; cite the evidence,
  otherwise mark it uncertain.
- `Unknown`: attribution not established; name the missing evidence.

List upstream issues and unsupported usage separately from Leaf regressions, but
do not omit a serious one because of its origin.
