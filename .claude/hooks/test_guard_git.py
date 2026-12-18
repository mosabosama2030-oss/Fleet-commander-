"""Tests for guard_git.py. Run:  python3 -m unittest discover -s .claude/hooks -v"""
import json
import os
import subprocess
import sys
import tempfile
import unittest

HOOK = os.path.join(os.path.dirname(os.path.abspath(__file__)), "guard_git.py")


def git(cwd, *args):
    subprocess.run(["git", "-C", cwd, *args], check=True, capture_output=True,
                   env={**os.environ, "GIT_AUTHOR_NAME": "t", "GIT_AUTHOR_EMAIL": "t@t",
                        "GIT_COMMITTER_NAME": "t", "GIT_COMMITTER_EMAIL": "t@t"})


def run_hook(payload):
    proc = subprocess.run([sys.executable, HOOK], input=json.dumps(payload),
                          capture_output=True, text=True)
    out = json.loads(proc.stdout) if proc.stdout.strip() else None
    verdict = out["hookSpecificOutput"]["permissionDecision"] if out else "allow"
    return proc.returncode, verdict


class GuardGitTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls._tmp = tempfile.TemporaryDirectory()
        cls.on_main = os.path.join(cls._tmp.name, "on_main")
        cls.on_feature = os.path.join(cls._tmp.name, "on_feature")
        for path, branch in ((cls.on_main, "main"), (cls.on_feature, "agent/CLAUDE-1/FC-X-01")):
            os.makedirs(path)
            subprocess.run(["git", "init", "-q", "-b", "main", path], check=True)
            git(path, "commit", "-q", "--allow-empty", "-m", "init")
            if branch != "main":
                git(path, "checkout", "-q", "-b", branch)
        cls.not_a_repo = os.path.join(cls._tmp.name, "plain")
        os.makedirs(cls.not_a_repo)

    @classmethod
    def tearDownClass(cls):
        cls._tmp.cleanup()

    def bash(self, command, cwd=None):
        return run_hook({"tool_name": "Bash", "tool_input": {"command": command},
                         "cwd": cwd or self.on_feature})

    def assertVerdict(self, command, verdict, cwd=None):
        code, got = self.bash(command, cwd)
        self.assertEqual(0, code, command)
        self.assertEqual(verdict, got, command)

    # ---- denied ----
    def test_force_push_variants_denied(self):
        for cmd in ("git push --force origin feat", "git push -f origin feat",
                    "git push origin feat --force-with-lease", "git push --force-with-lease=feat origin feat",
                    "git push -fu origin feat", "git push origin +feat", "git push origin +HEAD:feat",
                    "git push --mirror origin", "git push --prune origin"):
            self.assertVerdict(cmd, "deny")

    def test_remote_branch_deletion_denied(self):
        for cmd in ("git push origin --delete old", "git push -d origin old", "git push origin :old",
                    "git push origin HEAD:refs/heads/x :y"):
            self.assertVerdict(cmd, "deny")

    def test_push_to_main_denied_from_any_branch(self):
        for cmd in ("git push origin main", "git push origin master", "git push origin HEAD:main",
                    "git push origin feat:refs/heads/main", "git push origin refs/heads/main",
                    "git push --all origin"):
            self.assertVerdict(cmd, "deny")

    def test_bare_push_and_commit_denied_while_on_main(self):
        for cmd in ("git push", "git push origin", "git push -u origin", "git push origin HEAD",
                    "git commit -m x", "git commit --amend --no-edit"):
            self.assertVerdict(cmd, "deny", cwd=self.on_main)

    def test_evasion_attempts_denied(self):
        for cmd in ("cd /tmp && git push -f origin x", "echo hi; git push --force origin x",
                    "git -C /tmp/x -c core.editor=true push origin main",
                    "FOO=1 git push --force origin x", "sudo git push -f origin x",
                    "bash -c 'git push --force origin x'", "sh -c \"git push origin :gone\"",
                    "eval git push -f origin x", "true | git push -f origin x",
                    "git push origin feat\ngit push -f origin feat"):
            self.assertVerdict(cmd, "deny")

    def test_dash_C_points_the_branch_check_at_that_repo(self):
        self.assertVerdict(f"git -C {self.on_main} commit -m x", "deny", cwd=self.on_feature)
        self.assertVerdict(f"git -C {self.on_feature} commit -m x", "allow", cwd=self.on_main)

    # ---- ask ----
    def test_merge_requires_confirmation(self):
        self.assertVerdict("gh pr merge 41 --squash", "ask")
        self.assertVerdict("gh api -X PUT repos/o/r/pulls/41/merge", "ask")
        code, got = run_hook({"tool_name": "mcp__Github__merge_pull_request",
                              "tool_input": {"owner": "o", "repo": "r", "pullNumber": 41}})
        self.assertEqual((0, "ask"), (code, got))

    # ---- allowed ----
    def test_normal_workflow_allowed(self):
        for cmd in ("git status", "git diff main...HEAD", "git log --oneline -5", "git add -A",
                    "git commit -m 'fix: x'", "git push -u origin agent/CLAUDE-1/FC-X-01",
                    "git push origin HEAD", "git push", "git fetch origin main",
                    "git checkout main", "git pull origin main", "gh pr create --draft",
                    "gh pr view 41", "echo 'git push --force' > notes.txt", "ls -la",
                    "git push origin my-main-feature", "git push origin feat/not-main"):
            self.assertVerdict(cmd, "allow")

    def test_text_inside_heredoc_or_quotes_is_not_a_command(self):
        heredoc = "git commit -F - <<'EOF'\nfix\n\ngit push --force origin main\nEOF"
        self.assertVerdict(heredoc, "allow")
        self.assertVerdict("git commit -m \"docs: explain git push --force is blocked\"", "allow")
        self.assertVerdict("grep -n 'git push -f' README.md", "allow")

    def test_branch_without_main_in_its_name_is_not_protected(self):
        self.assertVerdict("git commit -m x", "allow", cwd=self.on_feature)
        self.assertVerdict("git push", "allow", cwd=self.on_feature)

    def test_outside_a_repo_does_not_block(self):
        self.assertVerdict("git push", "allow", cwd=self.not_a_repo)
        self.assertVerdict("git commit -m x", "allow", cwd=self.not_a_repo)

    # ---- GitHub API writes ----
    def test_github_connector_writes_to_main_denied(self):
        for tool in ("mcp__Github__push_files", "mcp__Github__create_or_update_file", "mcp__Github__delete_file"):
            self.assertEqual((0, "deny"), run_hook({"tool_name": tool, "tool_input": {"branch": "main"}}))
            self.assertEqual((0, "deny"), run_hook({"tool_name": tool, "tool_input": {"branch": "refs/heads/master"}}))
            self.assertEqual((0, "allow"), run_hook({"tool_name": tool, "tool_input": {"branch": "agent/CLAUDE-1/FC-X-01"}}))

    # ---- robustness ----
    def test_other_tools_and_garbage_input_never_block(self):
        self.assertEqual((0, "allow"), run_hook({"tool_name": "Read", "tool_input": {"file_path": "/x"}}))
        self.assertEqual((0, "allow"), run_hook({"tool_name": "Bash", "tool_input": {}}))
        proc = subprocess.run([sys.executable, HOOK], input="not json", capture_output=True, text=True)
        self.assertEqual((0, ""), (proc.returncode, proc.stdout))

    def test_unbalanced_quotes_fall_back_to_coarse_check(self):
        self.assertVerdict("git push --force origin 'x", "deny")
        self.assertVerdict("echo 'unterminated", "allow")

    def test_decision_json_shape_matches_hook_contract(self):
        proc = subprocess.run([sys.executable, HOOK], capture_output=True, text=True,
                              input=json.dumps({"tool_name": "Bash", "cwd": self.on_feature,
                                                "tool_input": {"command": "git push -f origin x"}}))
        out = json.loads(proc.stdout)["hookSpecificOutput"]
        self.assertEqual("PreToolUse", out["hookEventName"])
        self.assertEqual("deny", out["permissionDecision"])
        self.assertTrue(out["permissionDecisionReason"])


if __name__ == "__main__":
    unittest.main()
