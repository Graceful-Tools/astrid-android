# Automation — the scheduled /fixall loop

**The Windows PC works the Astrid Android To-do board**, through its scheduled loop's spill
(astrid-windows `c33957a`, since 2026-12-06; ADEV-674, PR #11). Assigning a task to Claude Agent
starts nothing by itself (Astrid's polling mode calls out to no one); the PC's loop takes Android
Ready work when its own board is idle and the task's needs fit the PC. That loop's docs live in
astrid-windows.

**The Mac no longer runs Android `/fixall`.** Jon decided on 2026-10-24 (AATD-79) that the Mac is for
astrid-ios only, and on 2026-12-06 chose the Windows PC over the cloud plan below. The Mac's
LaunchAgent `cc.astrid.fixall-android` was unloaded on 2026-12-09 (ADEV-729) and its plist moved to
`~/Library/LaunchAgents/disabled/`, kept so it can be restored. The rest of this file describes
`scripts/fixall-loop.sh`, which still works for a one-off pass by hand on any Mac. Do not reinstall
the LaunchAgent: two pollers on one board is what ADEV-729 removed.

| | |
|---|---|
| Label (retired) | `cc.astrid.fixall-android` |
| When it ran | `:10` and `:40` (iOS runs `:00`/`:30`, web `:20`/`:50`) |
| What | `scripts/run-fixall-loop.mjs` (node shim, for TCC) → `scripts/fixall-loop.sh` → `claude -p /fixall` |
| Log | `~/Library/Logs/astrid-fixall-android.log` — every tick ends in one `RESULT: OK/SKIPPED/FAILED` line |
| Runs on | the Claude Code CLI subscription; no API key anywhere in the path |

## The cloud plan (AATD-80): dropped

Not pursued: on 2026-12-06 Jon chose the Windows PC instead. The pieces below are still in the repo
but nothing schedules them:

| | |
|---|---|
| Workflow | `.github/workflows/agent-run.yml`: dispatch-only until proven, then `:10`/`:40` |
| Prompt | `.github/agent-run-prompt.md` |
| Toolchain | `.github/actions/android-setup`, shared with `ci.yml`, so CI-green and agent-green mean the same |
| Device tests | `ci.yml` → `instrumented`: API 35 x86_64 emulator under KVM, on every PR and push |
| Secrets | the `agent` environment here, holding no production keys |

The run clones astrid-web and astrid-core beside the checkout, so `../astrid-web` paths work as
they do on the Mac. It ends at a PR, never a merge. The task waits in `Waiting` with
`BLOCKED-ON: <PR> merged to main` until it lands. It cannot push to astrid-core, so a core fix is
handed back.

**What a person would have had to do, in order** (kept for reference; step 3's retirement happened
without the cloud switch):

1. In this checkout, write `.env.cloud` (git-ignored) with `CLAUDE_CODE_OAUTH_TOKEN` (from
   `claude setup-token`), `ASTRID_OAUTH_CLIENT_ID` / `ASTRID_OAUTH_CLIENT_SECRET` (the pair in
   astrid-web's `.env.local`), and `AGENT_GH_TOKEN`: a fine-grained token for **astrid-android
   only**, with Contents + Pull requests read/write and **no** Actions write. Upload it with
   `../astrid-web/scripts/push-agent-env.sh`, which targets the repo of the cwd.
2. Dry run: `gh workflow run agent-run.yml -f dry_run=true`, then one real run that ends in a PR.
3. Add `schedule: - cron: '10,40 * * * *'` to `agent-run.yml`, then retire this LaunchAgent with
   the uninstall lines below, and stop the idle Gradle daemon (`./gradlew --stop`).

## Install, inspect, uninstall

Retired on the Mac (see the top of this file); the commands stay for a by-hand pass and for the
record. Always from the **main checkout** (`~/mycode/astrid-android`), never a worktree: the loop works the
checkout it is installed from.

```bash
./scripts/launchd/install.sh cc.astrid.fixall-android      # render the template, bootstrap it
launchctl list | grep fixall-android                        # loaded? (pid, last exit, label)
launchctl print gui/$(id -u)/cc.astrid.fixall-android | head -30
tail -50 ~/Library/Logs/astrid-fixall-android.log
grep RESULT ~/Library/Logs/astrid-fixall-android.log | tail

FIXALL_DRY_RUN=1 npm run fixall:loop    # every guard, then stop before claude
npm run fixall:loop                     # one real pass by hand (prompts: no bypass mode)
npm run test:scripts                    # the loop's guard tests (also in predeploy on macOS)

launchctl bootout gui/$(id -u)/cc.astrid.fixall-android    # stop it
rm ~/Library/LaunchAgents/cc.astrid.fixall-android.plist   # and remove it
```

The installed plist sets `FIXALL_PERMISSION_MODE=bypassPermissions` (an unattended run cannot
answer a prompt); by hand the loop uses `acceptEdits`. Re-run `install.sh` after moving the checkout.

## What a tick does

1. **Guards, cheapest first** — each skip exits 0:
   the working-tree lock (astrid-web `scripts/fixall-session.ts`, keyed to this checkout);
   stand down while anyone works this Mac (`fixall-pause.ts yield` — an interactive session's lock
   in any repo, or `npm run fixall:pause` in astrid-web); dirty tree, unmerged branch, or unpushed
   commits on `main` (commits on `main` that a pushed branch already holds are not: `main` is reset to
   `origin/main`); a dirty `../astrid-core`; a 5-minute load average over cores × 4.
   Three skips in a row are reported **once**, as a comment on the top Ready task.
2. Fast-forward `main`; restart if the loop itself changed.
3. Release Doing claims idle for 3 hours (`release-stuck-doing.ts --list <board>`).
4. **Is there work?** The shared preflight, astrid-web `agent-queue-status.ts --agent claude
   --list <board> --board android --include-unassigned --no-write-seen` (AATD-81). It checks Ready
   tasks **and** `attention`, the task replies and list chat nobody has answered, so a reply on a
   handed-back task starts a run even when Ready is empty. Exit 3 means idle → `SKIPPED`. Any other
   failure means "could not tell", and the run still happens. It never writes the seen-file. It
   hands back its `KEYS:` and writes a version-1 artifact.
   **The board is pinned by id** (`FIXALL_LIST_ID`, default `85eef4ce-…`), because two lists are
   named "Astrid Android To-do". Every board call in the tick uses that one id.
5. Source `~/dev-tools/android-env.sh` (JDK, SDK, NDK, cargo — launchd's PATH has none of them).
6. `claude -p "/fixall …"` with `--add-dir ../astrid-web --add-dir ../astrid-core`: one task,
   a 75-minute watchdog, a `$10` CLI budget bound and `caffeinate -w` on the run. The prompt also
   tells the run to answer `attention` even when Ready is empty.
7. Afterwards: unfinished work on a task branch is committed as `UNFINISHED, UNVERIFIED` and
   pushed; leftovers on `main` or in astrid-core are only *copied* to a pushed `wip/` branch and
   left in place. PRs are opened for finished task branches, abandoned claims released, and a
   died run says why on the task it claimed.
8. **Acknowledge what woke it**, using exactly the preflight's keys and never a re-read, so a
   comment that arrives during the run wakes the next tick. A finished run sends `--mark-seen`. A
   failed or killed run sends `--mark-seen --failed`, a strike, so one comment cannot wake a dying
   run forever. A dry run, or a tick that never started claude, acknowledges nothing. If the
   acknowledgement fails, the tick is `FAILED` and the preflight artifact is kept, with its path
   in the log. The seen-file is `~/Library/Caches/astrid-fixall/seen-claude-<board>.json`
   (`FIXALL_SEEN_FILE`).

The loop still does not post to list chat. What it has to say goes on a task.

**Finished work goes to Testing, never to Done** (Jon, 2026-12-10; the rule is astrid-web's
`docs/FIXALL_WORKFLOW.md` → *Work on `main` moves to Testing; only a person moves it to Done*, web
ADEV-783, here ADEV-789). Nothing in this repo moves a task out of Doing. The run hands off with
`AWAITING-MERGE: Graceful-Tools/astrid-android#<n> <sha>`; astrid-web's ship bot
(`land-and-deploy.ts --merge-repo`) merges the PR, reports it once and moves the task to Testing,
which also wakes the tasks waiting on it. A person moves it to Done. The after-run release in step 7
touches Doing only, so it leaves a Testing task alone. `scripts/test-land-to-testing.sh` (in
predeploy) fails if a script or adapter here starts completing tasks.

No astrid MCP server is registered for this repo in `~/.claude.json`, so unattended runs read the
board through astrid-web's OAuth scripts (the documented fallback). Registering the server for
`~/mycode/astrid-android` would give runs the `mcp__astrid__*` tools.

## Working here by hand

A long interactive session should take the working-tree lock **from this checkout** — the lock
keys on the cwd's git directory, so running it from astrid-web locks the wrong tree:

```bash
../astrid-web/node_modules/.bin/tsx ../astrid-web/scripts/fixall-session.ts acquire --pid <claude pid> --harness claude-code
../astrid-web/node_modules/.bin/tsx ../astrid-web/scripts/fixall-session.ts status   # must say "live"
```

Use the long-lived `claude` process's pid (`ps -p $PPID -o pid,comm`), never `$$`: a one-shot
shell's pid is dead the moment the command returns and the lock reads as abandoned. Holding it also
stands the iOS and web loops down for as long as the session lives.
