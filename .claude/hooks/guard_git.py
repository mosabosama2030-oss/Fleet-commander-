#!/usr/bin/env python3
"""PreToolUse guard for the Fleet Commander charter.

Enforces, mechanically, rules that are already written in CLAUDE.md / AGENTS.md:
  * never write directly to main/master (commit, push, GitHub API file writes)
  * never force-push, mirror/prune-push, or delete remote branches
  * merging a PR is MOSAAB's decision -> always ask, never auto-run

Reads the hook JSON from stdin, prints a hookSpecificOutput decision on stdout
(permissionDecision = deny | ask) or prints nothing to allow. Standard library only.
"""
from __future__ import annotations

import json
import os
import re
import shlex
import subprocess
import sys

PROTECTED = {"main", "master"}
WRAPPERS = {"sudo", "command", "time", "nohup", "exec", "env", "nice", "builtin"}
SHELLS = {"bash", "sh", "zsh", "dash", "ksh"}
GIT_GLOBAL_WITH_VALUE = {"-C", "-c", "--git-dir", "--work-tree", "--namespace", "--exec-path", "--config-env"}
PUSH_FLAGS_WITH_VALUE = {"-o", "--push-option", "--receive-pack", "--exec", "--repo", "--signed"}
GITHUB_WRITE_TOOLS = ("push_files", "create_or_update_file", "delete_file")
SEPARATORS = set("();|&<>")

MSG_MAIN = "ممنوع الكتابة المباشرة في main/master (قاعدة الميثاق). اعمل فرع agent/<ACCOUNT>/<TASK> وافتح PR. / Direct writes to main/master are blocked; use a branch and a PR."
MSG_FORCE = "ممنوع Force Push أو mirror/prune أو حذف فروع بعيدة (قاعدة الميثاق). / Force-push, mirror/prune and remote branch deletion are blocked."
MSG_MERGE = "دمج الـ PR قرار MOSAAB وحده وبتفويض صريح على PR محدد. أكمل فقط إذا كان عندك هذا التفويض. / Merging requires MOSAAB's explicit authorization for this specific PR."


def decision(kind: str, reason: str) -> dict:
    return {"hookSpecificOutput": {"hookEventName": "PreToolUse",
                                   "permissionDecision": kind,
                                   "permissionDecisionReason": reason}}


def current_branch(cwd: str) -> str | None:
    try:
        out = subprocess.run(["git", "-C", cwd, "rev-parse", "--abbrev-ref", "HEAD"],
                             capture_output=True, text=True, timeout=10)
    except (OSError, subprocess.SubprocessError):
        return None
    name = out.stdout.strip()
    return name if out.returncode == 0 and name and name != "HEAD" else None


def strip_heredocs(command: str) -> list[str]:
    """Return the command's lines without heredoc bodies (they are data, not commands)."""
    lines, skipping = [], None
    for line in command.splitlines():
        if skipping is not None:
            if line.strip() == skipping:
                skipping = None
            continue
        lines.append(line)
        m = re.search(r"<<-?\s*(['\"]?)([A-Za-z_][A-Za-z0-9_]*)\1", line)
        if m:
            skipping = m.group(2)
    return lines


def split_segments(line: str) -> list[list[str]]:
    lex = shlex.shlex(line, posix=True, punctuation_chars=True)
    lex.whitespace_split = True
    lex.commenters = "#"
    segments, current = [], []
    for token in lex:
        if token and all(ch in SEPARATORS for ch in token):
            if current:
                segments.append(current)
            current = []
        else:
            current.append(token)
    if current:
        segments.append(current)
    return segments


def strip_prefix(tokens: list[str]) -> list[str]:
    tokens = list(tokens)
    while tokens:
        head = tokens[0]
        if re.fullmatch(r"[A-Za-z_][A-Za-z0-9_]*=.*", head) or head in WRAPPERS or head.startswith("-"):
            tokens.pop(0)
        else:
            break
    return tokens


def parse_git(tokens: list[str], cwd: str) -> tuple[str | None, list[str], str]:
    """tokens start after the word 'git'. Returns (subcommand, args, effective cwd)."""
    i, eff_cwd = 0, cwd
    while i < len(tokens) and tokens[i].startswith("-"):
        opt = tokens[i]
        if opt == "-C" and i + 1 < len(tokens):
            eff_cwd = tokens[i + 1] if os.path.isabs(tokens[i + 1]) else os.path.join(eff_cwd, tokens[i + 1])
            i += 2
        elif opt in GIT_GLOBAL_WITH_VALUE:
            i += 2
        else:
            i += 1
    if i >= len(tokens):
        return None, [], eff_cwd
    return tokens[i], tokens[i + 1:], eff_cwd


def analyze_push(args: list[str], cwd: str) -> dict | None:
    positional, force, delete, i = [], False, False, 0
    while i < len(args):
        arg = args[i]
        if arg in PUSH_FLAGS_WITH_VALUE:
            i += 2
            continue
        if arg.startswith("--"):
            name = arg.split("=", 1)[0]
            if name in ("--force", "--force-with-lease", "--force-if-includes", "--mirror", "--prune"):
                force = True
            elif name == "--delete":
                delete = True
            elif name == "--all":
                return decision("deny", MSG_MAIN)
        elif arg.startswith("-") and len(arg) > 1:
            cluster = arg[1:]
            force = force or "f" in cluster
            delete = delete or "d" in cluster
        else:
            positional.append(arg)
        i += 1
    if force or delete:
        return decision("deny", MSG_FORCE)
    refspecs = positional[1:]  # positional[0] is the remote
    for spec in refspecs:
        if spec.startswith("+"):
            return decision("deny", MSG_FORCE)
        if ":" in spec:
            src, dst = spec.rsplit(":", 1)
            if src == "":
                return decision("deny", MSG_FORCE)
        else:
            src, dst = spec, spec
        dst = re.sub(r"^refs/heads/", "", dst)
        if dst in PROTECTED:
            return decision("deny", MSG_MAIN)
        if dst == "HEAD":
            branch = current_branch(cwd)
            if branch in PROTECTED:
                return decision("deny", MSG_MAIN)
    if not refspecs:  # bare push / `git push origin`: pushes the current branch
        if current_branch(cwd) in PROTECTED:
            return decision("deny", MSG_MAIN)
    return None


def analyze_tokens(tokens: list[str], cwd: str, depth: int = 0) -> dict | None:
    tokens = strip_prefix(tokens)
    if not tokens:
        return None
    program = os.path.basename(tokens[0])
    if program in SHELLS and depth < 3 and "-c" in tokens:
        idx = tokens.index("-c")
        if idx + 1 < len(tokens):
            return analyze_command(tokens[idx + 1], cwd, depth + 1)
        return None
    if program == "eval" and depth < 3:
        return analyze_command(" ".join(tokens[1:]), cwd, depth + 1)
    if program == "gh":
        if tokens[1:3] == ["pr", "merge"]:
            return decision("ask", MSG_MERGE)
        if len(tokens) > 1 and tokens[1] == "api" and any(re.search(r"/merge($|\?)", t) for t in tokens):
            return decision("ask", MSG_MERGE)
        return None
    if program != "git":
        return None
    sub, args, eff_cwd = parse_git(tokens[1:], cwd)
    if sub == "push":
        return analyze_push(args, eff_cwd)
    if sub == "commit" and current_branch(eff_cwd) in PROTECTED:
        return decision("deny", MSG_MAIN)
    return None


def analyze_command(command: str, cwd: str, depth: int = 0) -> dict | None:
    for line in strip_heredocs(command):
        try:
            segments = split_segments(line)
        except ValueError:  # unbalanced quotes etc: fall back to a coarse check
            if re.search(r"\bgit\b.*\bpush\b.*(--force|--delete|--mirror|\s-[a-z]*f|\s\+|\s:)", line):
                return decision("deny", MSG_FORCE)
            continue
        for seg in segments:
            result = analyze_tokens(seg, cwd, depth)
            if result:
                return result
    return None


def decide(payload: dict) -> dict | None:
    tool = payload.get("tool_name", "")
    tool_input = payload.get("tool_input") or {}
    cwd = payload.get("cwd") or os.getcwd()
    if tool == "Bash":
        return analyze_command(tool_input.get("command", ""), cwd)
    if re.fullmatch(r"mcp__.*merge_pull_request", tool):
        return decision("ask", MSG_MERGE)
    if tool.startswith("mcp__") and tool.endswith(GITHUB_WRITE_TOOLS):
        if str(tool_input.get("branch", "")).removeprefix("refs/heads/") in PROTECTED:
            return decision("deny", MSG_MAIN)
    return None


def main() -> int:
    try:
        payload = json.load(sys.stdin)
    except (ValueError, OSError):
        return 0  # not a hook payload: never interfere
    try:
        result = decide(payload)
    except Exception as exc:  # a guard bug must be visible but must not freeze the session
        print(f"guard_git.py internal error (action NOT checked): {exc!r}", file=sys.stderr)
        return 1
    if result:
        print(json.dumps(result, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    sys.exit(main())
