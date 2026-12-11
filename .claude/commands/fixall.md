Check the **Ready** list on the Astrid Android To-do and autonomously work every task on it to
completion. Safe to re-run.

Follow [`../astrid-web/docs/FIXALL_WORKFLOW.md`](../../../astrid-web/docs/FIXALL_WORKFLOW.md) exactly —
the queue, board etiquette (Doing / Waiting / handing back), the per-task loop, and re-checking after
each task. Everything in [fixstuff.md](./fixstuff.md) → *What is different here* applies.

- Queue: `get_agent_queue { agent: "claude", listId: "85eef4ce-3d4d-4072-9ca7-bd631ca815b1",
  includeUnassigned: true }`. Two lists share the name "Astrid Android To-do", so use the id.
  `get_lists` should still list it. Claim with `cd ../astrid-web && npx tsx scripts/claim-fixall-task.ts
  <taskId> ready --agent claude --list <that id>`. The server has allowed this board since AATD-22.
- **The inbox is part of the run** (AATD-81). Answer `attention.tasks` and `attention.messages`
  even when `queue` is empty. The scheduled loop now starts a run for a reply alone. A reply that
  resumes a handback (`attention.tasks[].resume`) is claimed with `claim-fixall-task.ts <taskId>
  resume <commentWatermark> --agent claude --list <id> --resume-context '<resume JSON>'`
  (FIXALL_WORKFLOW.md → *A human reply resumes an explicit handback*).
- **Finished = merged to `main` with `npm run predeploy` green on the merged tree, and that moves the
  task to Testing, not Done.** The ship bot moves it when it merges the PR; only a
  person moves it to Done (FIXALL_WORKFLOW.md → *Work on `main` moves to Testing*). Say "on main",
  never "shipped".
- **`main` takes no direct push** since 2026-11-27 (ruleset `socket_gate`: its required check runs on
  pull requests only, so `git push origin main` fails with GH013). Work each task on a branch,
  `agent/claude-code/<TASK-ID>-<slug>`, and never commit to or fast-forward local `main`. Push the
  branch once, at the end of the run, and leave the task in Doing with
  `AWAITING-MERGE: Graceful-Tools/astrid-android#<n> <full head sha>`: the loop opens the PR
  (`open-fixall-prs.ts`), and the ship bot's merge loop acts only on that marker. Someone else merges
  it; never merge your own PR.
- **Always ask before:** a Play upload, signing with the real key, deleting files.
- If every Ready task is blocked and the inbox is empty, say so and stop.
