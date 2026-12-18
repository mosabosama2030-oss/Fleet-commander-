---
name: fc-delivery-report
description: Produce the mandatory 10-item Fleet Commander delivery report (and the AGENTS.md section 5 Issue comment) from real git facts. Use at the end of every task, before telling the user it is done or opening a PR.
argument-hint: "[TASK-ID]"
---

# Fleet Commander delivery report

The project charter requires these 10 items at the end of every task. Git facts are collected for you;
the rest must come from what you actually did.

## Steps

1. `git fetch origin main`, make sure everything is committed (and pushed if a PR is expected).
2. Generate the skeleton: `python3 "${CLAUDE_SKILL_DIR}/delivery_report.py" --task $ARGUMENTS > /tmp/report.md`
3. Read the **warnings** at the bottom (not on a task branch, uncommitted files, base moved, missing commit trailers, unpushed).
4. Replace every `TODO(...)`:
   - Item 4: root cause with an evidence label (VERIFIED / INFERRED / PROPOSED / UNKNOWN).
   - Item 7: the exact command and its literal output. Anything not run is `NOT_RUN`; partial coverage is `PARTIAL`.
     Never write a result you did not see (for Android: see the `kotlin-unit-tests` skill and its NOT RUN list).
   - Items 8 and 10: be explicit about gaps (no Issue/CLAIM, no device test, UI not built, CI pending).
   - PR link: only a real URL. If creating the Issue/PR was refused (e.g. 403), write `BLOCKED` and the reason. Do not invent numbers.
5. Verify: `python3 "${CLAUDE_SKILL_DIR}/delivery_report.py" --lint /tmp/report.md` must print `REPORT OK`.
6. Post it as the PR body, and the AGENTS.md section 5 block as the Issue comment, when write access exists.

## Hard rules

- Do not merge; merging is MOSAAB's decision on a specific PR.
- Do not claim a file, test, or result you did not produce or run.
