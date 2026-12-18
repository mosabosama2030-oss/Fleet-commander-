#!/usr/bin/env python3
"""Run the Android project's pure-Kotlin JUnit tests on a plain JVM (no Android SDK).

Compiles every .kt under android-native/app/src that does not depend on Android, using the
Kotlin compiler jars that ship inside any Gradle distribution, then runs JUnit 4.

Safety rules (so a green run is not a false green):
  * files that import android./androidx./com.uber./org.json. are excluded up front (reason: android);
  * a file that fails to compile is excluded ONLY if at least one of its errors is an "unresolved
    reference" to a name declared in an excluded file (reason: depends-on-excluded); every
    excluded file is printed under NOT RUN;
  * a compile error in a file with no such dependency (type mismatch, syntax, a typo'd name)
    FAILS the run (exit 2);
  * zero tests run, or any JUnit failure, fails the run.

Usage: run_jvm_tests.py [--repo DIR] [--out DIR] [--lenient] [TestClassSimpleName ...]
Exit: 0 = all tests passed, 1 = test failure / nothing ran / tooling missing, 2 = compile error.
"""
from __future__ import annotations

import argparse
import glob
import os
import re
import shutil
import subprocess
import sys
import tempfile

ANDROID_IMPORT = re.compile(r"^import (android\.|androidx\.|com\.uber\.|org\.json\.)", re.M)
ERROR_LINE = re.compile(r"^(\S+\.kt):(\d+):(\d+): error: (.*)$", re.M)
UNRESOLVED = re.compile(r"unresolved reference '([^']+)'", re.I)
DECLARATION = re.compile(r"\b(?:class|object|interface|typealias|fun|val|var)\s+(?:<[^>]*>\s*)?(?:[\w.]+\.)?(\w+)")


def find_gradle_lib() -> str:
    candidates = []
    if os.environ.get("GRADLE_LIB"):
        candidates.append(os.environ["GRADLE_LIB"])
    if os.environ.get("GRADLE_HOME"):
        candidates.append(os.path.join(os.environ["GRADLE_HOME"], "lib"))
    gradle = shutil.which("gradle")
    if gradle:
        candidates.append(os.path.join(os.path.dirname(os.path.dirname(os.path.realpath(gradle))), "lib"))
    candidates += sorted(glob.glob("/opt/gradle*/lib"), reverse=True)
    candidates += sorted(glob.glob(os.path.expanduser("~/.gradle/wrapper/dists/*/*/gradle-*/lib")), reverse=True)
    for lib in candidates:
        if glob.glob(os.path.join(lib, "kotlin-compiler-embeddable-*.jar")):
            return lib
    sys.exit("No Gradle lib dir with kotlin-compiler-embeddable found. Set GRADLE_LIB=/path/to/gradle/lib.")


def jar(lib: str, prefix: str) -> str:
    found = [j for j in glob.glob(os.path.join(lib, prefix + "-[0-9]*.jar"))
             if not j.endswith(("-sources.jar", "-javadoc.jar"))]
    if not found:
        sys.exit(f"Missing jar '{prefix}-<version>.jar' in {lib}")
    return sorted(found)[-1]


def declared_names(files: list[str]) -> set[str]:
    names: set[str] = set()
    for path in files:
        with open(path, encoding="utf-8") as handle:
            names.update(DECLARATION.findall(handle.read()))
    return names


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--repo", default=None)
    ap.add_argument("--out", default=None)
    ap.add_argument("--lenient", action="store_true", help="exclude files with any compile error (NOT recommended)")
    ap.add_argument("tests", nargs="*", help="simple class names to run (default: all)")
    args = ap.parse_args()

    repo = args.repo or subprocess.run(["git", "rev-parse", "--show-toplevel"], capture_output=True,
                                       text=True, check=True).stdout.strip()
    out = args.out or tempfile.mkdtemp(prefix="fc-jvm-tests-")
    app = os.path.join(repo, "android-native", "app")
    lib = find_gradle_lib()
    stdlib = jar(lib, "kotlin-stdlib")
    test_cp = [stdlib, jar(lib, "junit"), jar(lib, "hamcrest-core"), jar(lib, "kotlinx-coroutines-core-jvm")]
    compiler_cp = [jar(lib, "kotlin-compiler-embeddable"), stdlib, jar(lib, "trove4j"),
                   jar(lib, "kotlinx-coroutines-core-jvm"), jar(lib, "annotations"),
                   jar(lib, "kotlin-script-runtime"), jar(lib, "kotlin-reflect")]

    all_files = sorted(glob.glob(os.path.join(app, "src", "**", "*.kt"), recursive=True))
    reasons: dict[str, str] = {}
    use = []
    for path in all_files:
        with open(path, encoding="utf-8") as handle:
            if ANDROID_IMPORT.search(handle.read()):
                reasons[path] = "android"
            else:
                use.append(path)

    while True:
        shutil.rmtree(out, ignore_errors=True)
        proc = subprocess.run(["java", "-cp", ":".join(compiler_cp), "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler",
                               "-no-stdlib", "-no-reflect", "-classpath", ":".join(test_cp), "-d", out] + use,
                              capture_output=True, text=True)
        if proc.returncode == 0:
            break
        by_file: dict[str, list[str]] = {}
        for path, _line, _col, message in ERROR_LINE.findall(proc.stderr):
            by_file.setdefault(os.path.abspath(path), []).append(message)
        if not by_file:
            print(proc.stderr[-3000:])
            return 2
        excluded_names = declared_names([p for p in reasons])
        newly_bad, hard = [], []
        for path in use:
            messages = by_file.get(os.path.abspath(path))
            if not messages:
                continue
            symbols = [m.group(1) for msg in messages if (m := UNRESOLVED.search(msg))]
            # Explained = the file cannot compile on a JVM because it uses something declared in an
            # excluded file (other errors in it are cascades). Such files are listed under NOT RUN.
            explained = any(sym in excluded_names for sym in symbols)
            (newly_bad if explained or args.lenient else hard).append(path)
        if hard:
            print("COMPILE ERROR (not explained by excluded Android files) - failing the run:")
            for path in hard:
                for message in by_file[os.path.abspath(path)][:5]:
                    print(f"  {os.path.relpath(path, repo)}: {message}")
            return 2
        if not newly_bad:
            print(proc.stderr[-3000:])
            return 2
        for path in newly_bad:
            reasons[path] = "depends-on-excluded"
            use.remove(path)

    tests = []
    for path in use:
        if os.sep + "test" + os.sep not in path.replace(app, ""):
            continue
        with open(path, encoding="utf-8") as handle:
            text = handle.read()
        package = re.search(r"^package (\S+)", text, re.M).group(1)
        for name in re.findall(r"^(?:internal )?class (\w+Test)\b", text, re.M):
            if not args.tests or name in args.tests:
                tests.append(f"{package}.{name}")
    if not tests:
        print("No runnable test classes found" + (f" for {args.tests}" if args.tests else "") + ".")
        return 1

    run = subprocess.run(["java", "-cp", ":".join([out] + test_cp), "org.junit.runner.JUnitCore"] + sorted(tests),
                         capture_output=True, text=True, cwd=app)
    print(run.stdout[-2500:] if run.returncode else run.stdout[-300:])
    rel = lambda p: os.path.relpath(p, app)
    excl_tests = sorted(rel(p) for p in reasons if os.sep + "test" + os.sep in p.replace(app, ""))
    excl_main = [p for p in reasons if p not in [os.path.join(app, e) for e in excl_tests]]
    print(f"test classes run: {len(tests)} | main files compiled: {len([u for u in use if '/src/main/' in u])} "
          f"| main files excluded: {len(excl_main)}")
    print("NOT RUN (Android-dependent, needs Gradle/CI): " + (", ".join(
        f"{os.path.basename(p)}[{reasons[os.path.join(app, p)]}]" for p in excl_tests) or "none"))
    print("RESULT:", "PASS" if run.returncode == 0 else "FAIL")
    return 0 if run.returncode == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
