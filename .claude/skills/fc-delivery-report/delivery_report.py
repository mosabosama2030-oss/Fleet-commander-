#!/usr/bin/env python3
"""Fleet Commander delivery report helper.

  delivery_report.py [--base origin/main] [--task FC-XXX-01]   -> prints the 10-item report with
                                                                 git facts filled in, TODO(...) for the rest
  delivery_report.py --lint report.md                          -> exit 1 if any of the 10 items is missing
                                                                 or a TODO(...) placeholder is left

Facts come only from git. It never invents tests, results, issue numbers or PR links.
"""
from __future__ import annotations

import argparse
import re
import subprocess
import sys

TRAILERS = ("Co-Authored-By:", "Claude-Session:")
ITEMS = ["Task ID", "الحالة قبل التنفيذ", "الفرع", "المشكلة والسبب الجذري", "الملفات المعدلة",
         "وصف التغييرات", "أوامر الاختبار", "المخاطر والفجوات", "Commit SHA", "ما لم أنجزه"]


def git(*args: str) -> str:
    proc = subprocess.run(["git", *args], capture_output=True, text=True)
    return proc.stdout.strip() if proc.returncode == 0 else ""


def remote_sha(branch: str) -> str | None:
    """SHA of origin/<branch> as the remote reports it; '' if absent; None if unreachable."""
    try:
        proc = subprocess.run(["git", "ls-remote", "--heads", "origin", branch], capture_output=True,
                              text=True, timeout=30)
    except (OSError, subprocess.SubprocessError):
        return None
    if proc.returncode != 0:
        return None
    return proc.stdout.split()[0] if proc.stdout.strip() else ""


def collect(base: str, task: str) -> str:
    branch = git("rev-parse", "--abbrev-ref", "HEAD")
    head = git("rev-parse", "HEAD")
    merge_base = git("merge-base", "HEAD", base)
    if not head or not merge_base:
        sys.exit(f"Cannot compute base: is '{base}' fetched? (git fetch origin main)")
    commits = git("log", "--reverse", "--format=%h %s", f"{merge_base}..HEAD").splitlines()
    names = git("diff", "--name-status", f"{merge_base}..HEAD").splitlines()
    stat = git("diff", "--shortstat", f"{merge_base}..HEAD")
    dirty = git("status", "--porcelain").splitlines()
    pushed = remote_sha(branch)
    base_tip = git("rev-parse", base)
    warnings = []
    if not re.fullmatch(r"agent/[A-Za-z0-9-]+/[A-Za-z0-9._-]+", branch):
        warnings.append(f"branch '{branch}' does not match agent/<ROLE>/<TASK>")
    if branch in ("main", "master"):
        warnings.append("you are ON main: work must be on a task branch")
    if dirty:
        warnings.append(f"{len(dirty)} uncommitted change(s): HEAD SHA below does not include them")
    if pushed is None:
        warnings.append("could not reach origin to verify the branch was pushed")
    elif pushed == "":
        warnings.append(f"origin has no branch '{branch}': not pushed")
    elif pushed != head:
        warnings.append("origin branch differs from HEAD: unpushed or diverged commits")
    if base_tip and base_tip != merge_base:
        warnings.append(f"{base} moved since you branched ({merge_base[:7]} -> {base_tip[:7]}): consider rebasing")
    for sha in git("log", "--format=%h", f"{merge_base}..HEAD").splitlines():
        body = git("log", "-1", "--format=%B", sha)
        missing = [t for t in TRAILERS if t not in body]
        if missing:
            warnings.append(f"commit {sha} lacks trailer(s): {', '.join(missing)}")
    files = "\n".join(f"  - `{line.split(chr(9), 1)[1]}` ({line[0]})" for line in names if chr(9) in line) or "  - (none)"
    lines = "\n".join(f"  - `{c}`" for c in commits) or "  - (no commits)"
    out = [
        f"## 1. Task ID\n{task or 'TODO(FC task id + GitHub Issue number, or BLOCKED + reason)'}",
        f"## 2. الحالة قبل التنفيذ و Base SHA\nBase: `{merge_base[:12]}` ({base})\nTODO(الحالة قبل التنفيذ: ماذا كان يعمل/لا يعمل؟)",
        f"## 3. الفرع\n`{branch}`",
        "## 4. المشكلة والسبب الجذري\nTODO(ما المشكلة؟ ما السبب الجذري؟ صنّف: VERIFIED/INFERRED/PROPOSED/UNKNOWN)",
        f"## 5. الملفات المعدلة\n{files}\n  {stat}",
        f"## 6. وصف التغييرات\nالـ commits:\n{lines}\nTODO(ماذا تغيّر ولماذا، بسطور قليلة)",
        "## 7. أوامر الاختبار والنتائج الفعلية\nTODO(الأمر + النتيجة الحرفية لكل اختبار شغّلته؛ ما لم يُشغَّل = NOT_RUN؛ الحالة: FIXED_AND_TESTED/PARTIAL/NOT_RUN/NOT_REQUIRED)",
        "## 8. المخاطر والفجوات\nTODO(كل ما لم يُتحقق منه أو قد يتأثر، بصدق)",
        f"## 9. Commit SHA ورابط PR\nHEAD: `{head[:12]}`\nPR: TODO(رابط PR، أو BLOCKED + السبب)",
        "## 10. ما لم أنجزه\nTODO(اذكرها صراحة، مثل Issue/CLAIM أو بناء Gradle أو اختبار جهاز)",
        "",
        "---\n### تعليق Issue (AGENTS.md §5)",
        f"STATUS: TODO(READY_FOR_REVIEW|BLOCKED|PARTIAL)\nBASE SHA: {merge_base}\nHEAD SHA: {head}\n"
        "FILES: (انظر البند 5)\nTESTS + ACTUAL RESULTS: TODO\nRISKS/UNKNOWN: TODO\nPR LINK: TODO\nNEXT AGENT ROLE: TODO",
    ]
    if warnings:
        out += ["", "### تحذيرات (عالجها قبل التسليم)"] + [f"- {w}" for w in warnings]
    return "\n\n".join(out)


def lint(path: str) -> int:
    text = open(path, encoding="utf-8").read()
    problems = [f"item {i} missing" for i in range(1, 11) if not re.search(rf"^#+\s*{i}\.", text, re.M)]
    problems += [f"placeholder left: {m}" for m in re.findall(r"TODO\([^)]*\)", text)[:10]]
    if problems:
        print("REPORT INCOMPLETE:\n  " + "\n  ".join(problems))
        return 1
    print("REPORT OK: 10 items present, no TODO placeholders.")
    return 0


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--base", default="origin/main")
    ap.add_argument("--task", default="")
    ap.add_argument("--lint")
    args = ap.parse_args()
    if args.lint:
        return lint(args.lint)
    print(collect(args.base, args.task))
    return 0


if __name__ == "__main__":
    sys.exit(main())
