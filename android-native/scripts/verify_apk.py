#!/usr/bin/env python3
"""Fleet Commander APK gate.

Runs after `:app:assembleDebug` and refuses an APK that would install but fail
on the phone: no dex, no arm64 native libs, unsigned, launcher activity missing
or not exported, minSdk drifting away from the project, or a resource the
packaged APK cannot resolve.

It never touches the app source and never rebuilds anything: it only reads the
APK that Gradle just produced, plus the manifest/resources that produced it.

Usage (from the android-native module directory, as the workflow does):

    python3 scripts/verify_apk.py

Options / environment:
    --apk PATH              default: app/build/outputs/apk/debug/app-debug.apk
                            (env FC_APK_PATH)
    --module-dir DIR        default: . (env FC_MODULE_DIR)
    --required-abi ABI      repeatable; default from env FC_REQUIRED_ABIS
                            (comma separated), else arm64-v8a
    --max-min-sdk N         the oldest-API phone that must be able to install
                            this APK; 0 disables (env FC_MAX_MIN_SDK)
    --build-tools-dir DIR   use this build-tools directory instead of the
                            newest one under $ANDROID_HOME / $ANDROID_SDK_ROOT
    --summary PATH          markdown summary file (env GITHUB_STEP_SUMMARY)

Exit code 0 = gate passed, 1 = at least one check failed.
"""

from __future__ import annotations

import argparse
import hashlib
import os
import re
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path
from xml.etree import ElementTree

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"
COMPONENT_TAGS = ("activity", "activity-alias", "service", "receiver", "provider")


class Gate:
    def __init__(self) -> None:
        self.results = []  # (status, code, message)

    def ok(self, code: str, message: str) -> None:
        self.results.append(("ok", code, message))

    def warn(self, code: str, message: str) -> None:
        self.results.append(("warn", code, message))

    def fail(self, code: str, message: str) -> None:
        self.results.append(("fail", code, message))

    @property
    def failures(self):
        return [r for r in self.results if r[0] == "fail"]

    @property
    def warnings(self):
        return [r for r in self.results if r[0] == "warn"]


def run(cmd, timeout=300):
    try:
        proc = subprocess.run(
            cmd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
            timeout=timeout, check=False,
        )
        return proc.returncode, proc.stdout.decode("utf-8", "replace")
    except FileNotFoundError as exc:
        return 127, f"command not found: {cmd[0]} ({exc})"
    except subprocess.TimeoutExpired:
        return 124, f"timed out after {timeout}s: {' '.join(map(str, cmd))}"


def version_key(name: str):
    parts = []
    for piece in name.split("."):
        parts.append((0, int(piece)) if piece.isdigit() else (1, 0))
    return parts


def find_build_tool(name: str, explicit_dir: str | None) -> Path | None:
    if explicit_dir:
        candidate = Path(explicit_dir) / name
        return candidate if candidate.is_file() else None

    on_path = shutil.which(name)
    if on_path:
        return Path(on_path)

    roots = [
        os.environ.get("ANDROID_HOME"),
        os.environ.get("ANDROID_SDK_ROOT"),
        os.path.expanduser("~/Android/Sdk"),
        "/usr/local/lib/android/sdk",
    ]
    found = []
    for root in roots:
        if not root:
            continue
        build_tools = Path(root) / "build-tools"
        if not build_tools.is_dir():
            continue
        for directory in build_tools.iterdir():
            exe = directory / name
            if exe.is_file():
                found.append((version_key(directory.name), exe))
    if not found:
        return None
    return max(found)[1]


def human_size(num: int) -> str:
    value = float(num)
    for unit in ("B", "KiB", "MiB", "GiB"):
        if value < 1024 or unit == "GiB":
            return f"{value:.1f} {unit}" if unit != "B" else f"{int(value)} B"
        value /= 1024
    return f"{num} B"


# --------------------------------------------------------------------------
# APK reading
# --------------------------------------------------------------------------

def parse_badging(text: str) -> dict:
    info = {}

    def grab(pattern, cast=str):
        match = re.search(pattern, text, re.MULTILINE)
        return cast(match.group(1)) if match else None

    info["package"] = grab(r"^package: name='([^']*)'")
    info["version_code"] = grab(r"^package: name='[^']*' versionCode='([^']*)'")
    info["version_name"] = grab(r"^package: name='[^']*' versionCode='[^']*' versionName='([^']*)'")
    info["min_sdk"] = grab(r"^(?:sdkVersion|minSdkVersion):'(\d+)'", int)
    info["target_sdk"] = grab(r"^targetSdkVersion:'(\d+)'", int)
    info["label"] = grab(r"^application-label:'([^']*)'")
    info["launchable"] = grab(r"^launchable-activity: name='([^']*)'")
    native = re.search(r"^native-code:(.*)$", text, re.MULTILINE)
    info["native_code"] = re.findall(r"'([^']+)'", native.group(1)) if native else []
    return info


class Node:
    __slots__ = ("tag", "attrs", "children", "parent")

    def __init__(self, tag, parent=None):
        self.tag = tag
        self.attrs = {}
        self.children = []
        self.parent = parent

    def walk(self):
        yield self
        for child in self.children:
            yield from child.walk()

    def find_all(self, tag):
        return [node for node in self.walk() if node.tag == tag]


ATTR_LINE = re.compile(r"^A: (?P<name>.+?)=(?P<value>.*)$")


def parse_xmltree(text: str) -> Node | None:
    """Turn `aapt2 dump xmltree` output into a node tree."""
    root = None
    stack = []
    for raw in text.splitlines():
        stripped = raw.lstrip()
        if not stripped or stripped.startswith("N: "):
            continue
        depth = (len(raw) - len(stripped)) // 2
        if stripped.startswith("E: "):
            tag = stripped[3:].split()[0]
            while stack and stack[-1][0] >= depth:
                stack.pop()
            parent = stack[-1][1] if stack else None
            node = Node(tag, parent)
            if parent is not None:
                parent.children.append(node)
            elif root is None:
                root = node
            stack.append((depth, node))
        elif stripped.startswith("A: "):
            match = ATTR_LINE.match(stripped)
            if not match or not stack:
                continue
            name = re.sub(r"\(0x[0-9a-fA-F]+\)$", "", match.group("name"))
            name = name.split(":")[-1].strip()
            value = match.group("value").strip()
            raw_match = re.match(r'^(.*?) \(Raw: ".*"\)$', value)
            if raw_match:
                value = raw_match.group(1)
            if len(value) >= 2 and value[0] == '"' and value[-1] == '"':
                value = value[1:-1]
            stack[-1][1].attrs[name] = value
    return root


RES_LINE = re.compile(r"^\s+(?:spec )?resource 0x[0-9a-fA-F]+ (?:\S+?:)?([A-Za-z0-9_]+)/(\S+)\s*$")
RES_FILE_LINE = re.compile(r"\(file\) (res/\S+)")
RES_TYPE_LINE = re.compile(r"^\s+type \w+ id=")


def parse_resources(text: str) -> dict:
    """Map 'type/name' -> set of packaged res/ file paths."""
    entries: dict[str, set] = {}
    current = None
    for line in text.splitlines():
        match = RES_LINE.match(line)
        if match:
            current = f"{match.group(1)}/{match.group(2)}"
            entries.setdefault(current, set())
            continue
        if line.startswith("Package ") or RES_TYPE_LINE.match(line):
            current = None
            continue
        if current is not None:
            file_match = RES_FILE_LINE.search(line)
            if file_match:
                entries[current].add(file_match.group(1))
    return entries


# --------------------------------------------------------------------------
# Source references
# --------------------------------------------------------------------------

R_REF = re.compile(r"(?<![\w.])((?:[A-Za-z_]\w*\.)*R)\.([a-z][a-z0-9_]*)\.([A-Za-z_]\w*)")
XML_REF = re.compile(r"@(\+)?([A-Za-z][A-Za-z0-9_]*)/([A-Za-z0-9_.]+)")
GRADLE_MIN_SDK = re.compile(r"\bminSdk\s*[=:]\s*(\d+)")
GRADLE_NAMESPACE = re.compile(r'\bnamespace\s*=\s*"([^"]+)"')
GRADLE_MINIFY = re.compile(r"\bisMinifyEnabled\s*=\s*(true|false)")


def collect_source_refs(module_dir: Path, namespace: str | None):
    """Every resource the app asks for by name, with where it was asked for."""
    refs: dict[tuple, list] = {}
    external = 0

    source_roots = [
        module_dir / "app" / "src" / "main" / "java",
        module_dir / "app" / "src" / "main" / "kotlin",
    ]
    accepted_r = {"R"}
    if namespace:
        accepted_r.add(f"{namespace}.R")

    for root in source_roots:
        if not root.is_dir():
            continue
        for path in sorted(root.rglob("*")):
            if path.suffix not in (".kt", ".java"):
                continue
            try:
                text = path.read_text(encoding="utf-8", errors="replace")
            except OSError:
                continue
            for lineno, line in enumerate(text.splitlines(), 1):
                for match in R_REF.finditer(line):
                    qualifier = match.group(1)
                    if qualifier not in accepted_r:
                        external += 1
                        continue
                    key = (match.group(2), match.group(3))
                    refs.setdefault(key, []).append(f"{path}:{lineno}")

    xml_files = [module_dir / "app" / "src" / "main" / "AndroidManifest.xml"]
    res_dir = module_dir / "app" / "src" / "main" / "res"
    if res_dir.is_dir():
        xml_files.extend(sorted(res_dir.rglob("*.xml")))

    for path in xml_files:
        if not path.is_file():
            continue
        try:
            text = path.read_text(encoding="utf-8", errors="replace")
        except OSError:
            continue
        for lineno, line in enumerate(text.splitlines(), 1):
            for match in XML_REF.finditer(line):
                if match.group(1):  # @+id/... defines, does not reference
                    continue
                rtype = match.group(2)
                if rtype in ("android", "id"):
                    continue
                key = (rtype, match.group(3))
                refs.setdefault(key, []).append(f"{path}:{lineno}")

    return refs, external


def read_gradle_contract(module_dir: Path):
    """minSdk, namespace and minify flag as declared in app/build.gradle(.kts)."""
    gradle_file = module_dir / "app" / "build.gradle.kts"
    if not gradle_file.is_file():
        gradle_file = module_dir / "app" / "build.gradle"
    if not gradle_file.is_file():
        return None, None, False
    text = gradle_file.read_text(encoding="utf-8", errors="replace")
    min_sdk = GRADLE_MIN_SDK.search(text)
    namespace = GRADLE_NAMESPACE.search(text)
    minify = GRADLE_MINIFY.search(text)
    return (
        int(min_sdk.group(1)) if min_sdk else None,
        namespace.group(1) if namespace else None,
        bool(minify and minify.group(1) == "true"),
    )


def merged_manifest_min_sdk(module_dir: Path):
    intermediates = module_dir / "app" / "build" / "intermediates"
    if not intermediates.is_dir():
        return None, None
    candidates = sorted(
        intermediates.rglob("AndroidManifest.xml"),
        key=lambda p: len(p.parts),
    )
    for path in candidates:
        text = str(path)
        if not ("merged_manifest" in text or "packaged_manifest" in text):
            continue
        try:
            tree = ElementTree.parse(path)
        except ElementTree.ParseError:
            continue
        uses_sdk = tree.getroot().find("uses-sdk")
        if uses_sdk is None:
            continue
        value = uses_sdk.get(f"{ANDROID_NS}minSdkVersion")
        if value and value.isdigit():
            return int(value), str(path)
    return None, None


def empty_string_resources(module_dir: Path) -> list:
    res_dir = module_dir / "app" / "src" / "main" / "res"
    empty = []
    if not res_dir.is_dir():
        return empty
    for path in sorted(res_dir.glob("values*/*.xml")):
        try:
            tree = ElementTree.parse(path)
        except ElementTree.ParseError:
            continue
        for element in tree.getroot().iter("string"):
            name = element.get("name")
            if not name:
                continue
            text = "".join(element.itertext())
            if not text.strip():
                empty.append((name, str(path)))
    return empty


# --------------------------------------------------------------------------
# Main
# --------------------------------------------------------------------------

def main() -> int:
    for stream in (sys.stdout, sys.stderr):
        if hasattr(stream, "reconfigure"):
            stream.reconfigure(encoding="utf-8", errors="replace")

    parser = argparse.ArgumentParser(description="Reject an unhealthy debug APK.")
    parser.add_argument("--apk", default=os.environ.get(
        "FC_APK_PATH", "app/build/outputs/apk/debug/app-debug.apk"))
    parser.add_argument("--module-dir", default=os.environ.get("FC_MODULE_DIR", "."))
    parser.add_argument("--required-abi", action="append", default=None)
    parser.add_argument("--max-min-sdk", type=int,
                        default=int(os.environ.get("FC_MAX_MIN_SDK", "0") or 0))
    parser.add_argument("--build-tools-dir", default=os.environ.get("FC_BUILD_TOOLS_DIR"))
    parser.add_argument("--summary", default=os.environ.get("GITHUB_STEP_SUMMARY"))
    args = parser.parse_args()

    required_abis = args.required_abi
    if not required_abis:
        env_abis = os.environ.get("FC_REQUIRED_ABIS", "")
        required_abis = [a.strip() for a in env_abis.split(",") if a.strip()] or ["arm64-v8a"]

    module_dir = Path(args.module_dir).resolve()
    apk = Path(args.apk)
    if not apk.is_absolute():
        apk = (module_dir / apk).resolve()

    gate = Gate()
    summary: dict = {"apk": str(apk), "abis": [], "libs": [], "dex": [], "resources": {}}

    print("=" * 64)
    print("Fleet Commander APK gate")
    print("=" * 64)
    print(f"module dir : {module_dir}")
    print(f"apk        : {apk}")
    print(f"required   : abis={required_abis} max-min-sdk={args.max_min_sdk or 'off'}")
    print("-" * 64)

    if not apk.is_file():
        gate.fail("apk.missing", f"APK not found at {apk} - the build did not produce it")
        return finish(gate, summary, args.summary)

    size = apk.stat().st_size
    if size == 0:
        gate.fail("apk.empty", "APK file is 0 bytes")
        return finish(gate, summary, args.summary)
    gate.ok("apk.exists", f"APK present, {size} bytes ({human_size(size)})")
    summary["size"] = size
    summary["sha256"] = hashlib.sha256(apk.read_bytes()).hexdigest()

    try:
        archive = zipfile.ZipFile(apk)
        names = archive.namelist()
    except zipfile.BadZipFile as exc:
        gate.fail("apk.zip", f"APK is not a readable zip: {exc}")
        return finish(gate, summary, args.summary)

    # 1a. zip essentials + dex -------------------------------------------------
    if "AndroidManifest.xml" not in names:
        gate.fail("apk.manifest", "AndroidManifest.xml is missing from the APK")
    else:
        gate.ok("apk.manifest", "AndroidManifest.xml is packaged")

    if "resources.arsc" not in names:
        gate.fail("apk.arsc", "resources.arsc is missing - the APK has no resource table")
    else:
        gate.ok("apk.arsc", "resources.arsc is packaged")

    dex_files = sorted(n for n in names if re.fullmatch(r"classes\d*\.dex", n))
    dex_total = sum(archive.getinfo(n).file_size for n in dex_files)
    summary["dex"] = dex_files
    if "classes.dex" not in names:
        gate.fail("apk.dex", "classes.dex is missing from the APK - nothing will run")
    else:
        gate.ok("apk.dex", f"{len(dex_files)} dex file(s), {human_size(dex_total)} of bytecode: "
                            f"{', '.join(dex_files)}")

    dex_bytes: dict = {}

    def dex_contains(class_name: str) -> bool:
        """Is this class really inside the packaged bytecode?"""
        needle = ("L" + class_name.replace(".", "/") + ";").encode()
        for dex_name in dex_files:
            if dex_name not in dex_bytes:
                dex_bytes[dex_name] = archive.read(dex_name)
            if needle in dex_bytes[dex_name]:
                return True
        return False

    # 1b. native libraries ----------------------------------------------------
    libs = {}
    for name in names:
        match = re.fullmatch(r"lib/([^/]+)/(.+\.so)", name)
        if match:
            libs.setdefault(match.group(1), []).append((match.group(2), archive.getinfo(name).file_size))
    summary["abis"] = sorted(libs)
    summary["libs"] = [(abi, soname, size) for abi in sorted(libs) for soname, size in libs[abi]]

    if not libs:
        gate.fail("apk.abis", "APK contains no lib/<abi>/*.so at all - expected at least "
                              f"{', '.join(required_abis)}")
    else:
        missing = [abi for abi in required_abis if abi not in libs]
        if missing:
            gate.fail("apk.abis", "APK is missing required ABI(s) "
                                  f"{', '.join(missing)}; it only has {', '.join(sorted(libs))}. "
                                  "A phone on a missing ABI cannot install this APK.")
        else:
            gate.ok("apk.abis", "required ABI(s) present: " + ", ".join(
                f"{abi} ({len(libs[abi])} lib)" for abi in required_abis))
        unexpected = sorted(set(libs) - set(required_abis))
        if unexpected:
            gate.warn("apk.abis.extra", f"extra ABI(s) packaged: {', '.join(unexpected)} "
                                        "(harmless, just bigger)")

    # 1c. signing -------------------------------------------------------------
    apksigner = find_build_tool("apksigner", args.build_tools_dir)
    if apksigner is None:
        gate.fail("apk.signing.tool", "apksigner not found - install Android build-tools "
                                      "(the gate cannot verify signing without it)")
    else:
        code, output = run([str(apksigner), "verify", "--print-certs", "--verbose", str(apk)])
        schemes = {}
        for scheme in ("v1", "v2", "v3", "v3.1"):
            match = re.search(rf"Verified using {re.escape(scheme)} scheme[^:]*: (true|false)", output)
            schemes[scheme] = (match.group(1) == "true") if match else False
        dn = re.search(r"Signer #1 certificate DN: (.+)", output)
        summary["signing"] = {
            "schemes": [s for s, present in schemes.items() if present],
            "dn": dn.group(1).strip() if dn else "",
        }
        if code != 0 or "Verifies" not in output:
            gate.fail("apk.signing", "APK is not correctly signed: " +
                      (output.strip().splitlines()[0] if output.strip() else f"apksigner exit {code}"))
        elif not (schemes.get("v2") or schemes.get("v3")):
            gate.fail("apk.signing.scheme",
                      "APK only carries old signature schemes - Android 11+ refuses to install it")
        else:
            gate.ok("apk.signing", "signature verifies (" + ", ".join(
                s for s, present in schemes.items() if present) + "); cert: " +
                (dn.group(1).strip() if dn else "unknown"))
        if dn and "Android Debug" not in dn.group(1):
            gate.warn("apk.signing.cert",
                      f"debug APK is not signed with the Android debug key: {dn.group(1).strip()}")

    # 2. manifest: launcher, exported, minSdk ---------------------------------
    gradle_min, namespace, minified = read_gradle_contract(module_dir)
    aapt2 = find_build_tool("aapt2", args.build_tools_dir)
    if aapt2 is None:
        gate.fail("apk.aapt2", "aapt2 not found - install Android build-tools")
        return finish(gate, summary, args.summary)

    code, badging_text = run([str(aapt2), "dump", "badging", str(apk)])
    if code != 0:
        gate.fail("apk.badging", f"aapt2 dump badging failed (exit {code}): {badging_text.strip()[:400]}")
        return finish(gate, summary, args.summary)
    badging = parse_badging(badging_text)
    summary["package"] = badging.get("package")
    summary["version"] = f"{badging.get('version_name')} ({badging.get('version_code')})"
    summary["min_sdk"] = badging.get("min_sdk")
    summary["target_sdk"] = badging.get("target_sdk")

    code, xmltree_text = run([str(aapt2), "dump", "xmltree", "--file", "AndroidManifest.xml", str(apk)])
    root = parse_xmltree(xmltree_text) if code == 0 else None
    if root is None:
        gate.fail("apk.xmltree", "could not read the packaged AndroidManifest.xml "
                                 f"(aapt2 exit {code})")
    else:
        package = badging.get("package") or ""

        def full_name(node):
            name = node.attrs.get("name", "")
            if name.startswith("."):
                return package + name
            if "." not in name:
                return f"{package}.{name}"
            return name

        launchers = []
        for component in [n for n in root.walk() if n.tag in ("activity", "activity-alias")]:
            for intent in component.find_all("intent-filter"):
                actions = {a.attrs.get("name") for a in intent.find_all("action")}
                categories = {c.attrs.get("name") for c in intent.find_all("category")}
                if ("android.intent.action.MAIN" in actions
                        and "android.intent.category.LAUNCHER" in categories):
                    launchers.append(component)
                    break

        if not launchers:
            gate.fail("manifest.launcher",
                      "no activity with an ACTION_MAIN / CATEGORY_LAUNCHER intent filter - "
                      "the app cannot be started from the launcher")
            summary["launcher"] = None
        else:
            launcher_names = [full_name(node) for node in launchers]
            primary = 0
            if badging.get("launchable") in launcher_names:
                primary = launcher_names.index(badging["launchable"])
            summary["launcher"] = launcher_names[primary]
            if len(launcher_names) > 1:
                gate.warn("manifest.launcher.multiple",
                          f"{len(launcher_names)} launcher entries (the phone shows an icon for each): "
                          + ", ".join(launcher_names))
            gate.ok("manifest.launcher", f"launcher activity: {launcher_names[primary]}")

            not_exported = []
            for node, name in zip(launchers, launcher_names):
                exported = node.attrs.get("exported")
                if exported is None:
                    not_exported.append(f"{name} (no android:exported)")
                elif exported != "true":
                    not_exported.append(f"{name} (exported=\"{exported}\")")
            if not_exported:
                gate.fail("manifest.launcher.exported",
                          "launcher entry not exported=true, so tapping the icon does nothing "
                          "or the install is refused on Android 12+: " + "; ".join(not_exported))
            else:
                gate.ok("manifest.launcher.exported",
                        "every launcher entry is exported=true")

            # the class behind each launcher entry must really be in the dex
            # (an activity-alias points at its target activity instead)
            missing = []
            for node, name in zip(launchers, launcher_names):
                target = name
                if node.tag == "activity-alias":
                    declared = node.attrs.get("targetActivity")
                    if not declared:
                        missing.append(f"{name} (activity-alias with no targetActivity)")
                        continue
                    target = declared if not declared.startswith(".") else package + declared
                if not dex_contains(target):
                    missing.append(target if target == name else f"{target} (via {name})")
            if missing and minified:
                gate.warn("manifest.launcher.class",
                          "minified build, so the launcher class cannot be found by name; "
                          "check by hand: " + "; ".join(missing))
            elif missing:
                gate.fail("manifest.launcher.class",
                          "launcher class is not in any dex file, so tapping the icon crashes "
                          "before anything is drawn: " + "; ".join(missing))
            elif dex_files:
                gate.ok("manifest.launcher.class",
                        "launcher class found in " + ", ".join(dex_files))

            if badging.get("launchable") and badging["launchable"] not in launcher_names:
                gate.warn("manifest.launcher.mismatch",
                          f"aapt2 reports launchable-activity {badging['launchable']} but the "
                          f"manifest declares {', '.join(launcher_names)}")

        # every class the packaged manifest names must really be in the bytecode
        named_classes = []
        application_node = next(iter(root.find_all("application")), None)
        if application_node is not None and application_node.attrs.get("name"):
            named_classes.append(("application", full_name(application_node)))
        for component in [n for n in root.walk()
                          if n.tag in ("activity", "service", "receiver", "provider")]:
            if component.attrs.get("name"):
                named_classes.append((component.tag, full_name(component)))
        absent = [(tag, name) for tag, name in named_classes
                  if re.match(r"^[A-Za-z_][\w$]*(\.[A-Za-z_][\w$]*)+$", name)
                  and not dex_contains(name)]
        if absent and minified:
            gate.warn("manifest.classes", "minified build, so manifest classes cannot be found by "
                                          "name; check by hand: " +
                      "; ".join(f"{tag} {name}" for tag, name in absent))
        elif absent:
            gate.fail("manifest.classes",
                      "the manifest names class(es) that are not in the dex - the component dies "
                      "when it is used (or the app crashes at boot): " +
                      "; ".join(f"{tag} {name}" for tag, name in absent))
        elif named_classes:
            gate.ok("manifest.classes",
                    f"all {len(named_classes)} class(es) named in the manifest exist in the dex")

        # components with intent filters must declare exported explicitly
        silent = []
        for component in [n for n in root.walk() if n.tag in COMPONENT_TAGS]:
            if component.find_all("intent-filter") and "exported" not in component.attrs:
                silent.append(f"{component.tag} {full_name(component)}")
        if silent:
            gate.warn("manifest.exported", "component(s) with intent filters and no explicit "
                                           "android:exported (install fails on Android 12+): " +
                      "; ".join(silent))

        application = next(iter(root.find_all("application")), None)
        if application is None:
            gate.fail("manifest.application", "no <application> element in the packaged manifest")
        else:
            label = application.attrs.get("label")
            if not label:
                gate.warn("manifest.label", "application has no android:label - the launcher shows "
                                            "the package name")
            elif label.startswith("@") and not re.match(r"@0x[0-9a-fA-F]+$", label):
                gate.warn("manifest.label.ref",
                          f"application label is the resource reference {label} - it resolves at "
                          "runtime, the gate only checks that the resource exists")

    # 2b. minSdk agreement ----------------------------------------------------
    merged_min, merged_path = merged_manifest_min_sdk(module_dir)
    apk_min = badging.get("min_sdk")
    summary["gradle_min_sdk"] = gradle_min
    summary["merged_min_sdk"] = merged_min

    if apk_min is None:
        gate.fail("minsdk.missing", "APK declares no minSdkVersion")
    else:
        if merged_min is None:
            gate.warn("minsdk.merged", "could not find the merged manifest to compare against")
        elif merged_min != apk_min:
            gate.fail("minsdk.merged",
                      f"APK says minSdk {apk_min} but the merged manifest says {merged_min} ({merged_path})")
        if gradle_min is None:
            gate.warn("minsdk.gradle", "could not read minSdk from app/build.gradle.kts")
        elif gradle_min != apk_min:
            gate.fail("minsdk.gradle",
                      f"APK says minSdk {apk_min} but app/build.gradle.kts declares {gradle_min}")
        if merged_min == apk_min and gradle_min == apk_min:
            gate.ok("minsdk", f"minSdk {apk_min} agrees across gradle, merged manifest and APK")
        target_sdk = badging.get("target_sdk")
        if target_sdk is not None and target_sdk < 31:
            gate.warn("targetsdk.legacy",
                      f"targetSdk {target_sdk} is below 31: Android 12 runs this app in legacy "
                      "compatibility mode, the android:exported install rule is not enforced, and "
                      "the Android 12 splash screen behaves differently (a white flash at start is "
                      "typical). This gate still requires exported=true.")
        if args.max_min_sdk and apk_min > args.max_min_sdk:
            gate.fail("minsdk.device",
                      f"minSdk {apk_min} is above the API level this build must install on "
                      f"({args.max_min_sdk}) - the phone would refuse the APK")

    # 3. resources ------------------------------------------------------------
    code, res_text = run([str(aapt2), "dump", "resources", str(apk)], timeout=300)
    entries = parse_resources(res_text) if code == 0 else {}
    refs, external = collect_source_refs(module_dir, namespace)
    summary["refs_checked"] = len(refs)
    summary["refs_external"] = external
    if not entries:
        gate.fail("res.table", "could not read the APK resource table "
                               f"(aapt2 exit {code}, {len(res_text.splitlines())} lines) - "
                               "the resource check cannot run, so the gate fails closed")
    else:
        by_type = {}
        for key in entries:
            by_type[key.split("/")[0]] = by_type.get(key.split("/")[0], 0) + 1
        summary["resources"] = by_type
        gate.ok("res.table", f"resource table read: {len(entries)} entries (" + ", ".join(
            f"{t} {c}" for t, c in sorted(by_type.items())) + ")")

        # 3b. every packaged resource file must exist inside the zip
        dangling = []
        for key, files in entries.items():
            for path in files:
                if path not in names:
                    dangling.append(f"{key} -> {path}")
        if dangling:
            gate.fail("res.files", "resource table points at files that are not in the APK "
                                   "(Resources$NotFoundException at runtime): " +
                      "; ".join(sorted(dangling)[:10]))
        elif summary["resources"]:
            gate.ok("res.files", "every packaged resource file exists inside the APK")

        # 3a. every resource the app asks for must exist in the packaged table
        if not refs:
            gate.warn("res.refs", "found no resource references in app sources - nothing to cross-check")
        else:
            missing = {key: where for key, where in refs.items() if f"{key[0]}/{key[1]}" not in entries}
            if missing:
                lines = []
                for (rtype, rname), where in sorted(missing.items()):
                    lines.append(f"{rtype}/{rname} <- {', '.join(where[:3])}")
                gate.fail("res.refs", f"{len(missing)} resource reference(s) used by the app are not "
                                      f"in the packaged APK: " + " | ".join(lines[:12]))
            else:
                gate.ok("res.refs", f"all {len(refs)} resource reference(s) from app sources resolve "
                                    f"in the packaged APK" +
                        (f" ({external} library R references skipped)" if external else ""))

        # 3c. referenced strings that are empty in source
        empty = empty_string_resources(module_dir)
        referenced = {key[1] for key in refs if key[0] == "string"}
        empty_referenced = [name for name, _ in empty if name in referenced]
        if empty_referenced:
            gate.warn("res.strings.empty", "referenced string resource(s) are empty: " +
                      ", ".join(empty_referenced))
        elif empty:
            gate.warn("res.strings.empty", "empty string resource(s) (not referenced): " +
                      ", ".join(name for name, _ in empty))
        elif (module_dir / "app" / "src" / "main" / "res").is_dir():
            gate.ok("res.strings", "no empty string resources")
        else:
            gate.warn("res.strings", "no app/src/main/res directory to check")

    return finish(gate, summary, args.summary)


def finish(gate: Gate, summary: dict, summary_path) -> int:
    print("-" * 64)
    for status, code, message in gate.results:
        prefix = {"ok": "[ ok ]", "warn": "[warn]", "fail": "[FAIL]"}[status]
        print(f"{prefix} {code}: {message}")

    print("-" * 64)
    print("APK SUMMARY")
    print(f"  apk        : {summary.get('apk', '?')}")
    if summary.get("size") is not None:
        print(f"  size       : {summary['size']} bytes ({human_size(summary['size'])})")
    if summary.get("sha256"):
        print(f"  sha256     : {summary['sha256']}")
    if summary.get("package"):
        print(f"  package    : {summary['package']}  version {summary.get('version', '?')}")
    if summary.get("min_sdk") is not None:
        print(f"  minSdk     : {summary['min_sdk']}  (targetSdk {summary.get('target_sdk')})")
    if summary.get("launcher"):
        print(f"  launcher   : {summary['launcher']}")
    if summary.get("dex"):
        print(f"  dex        : {len(summary['dex'])} file(s): {', '.join(summary['dex'])}")
    if summary.get("abis"):
        print(f"  abis       : {', '.join(summary['abis'])}")
    for abi, soname, libsize in summary.get("libs", []):
        print(f"    lib      : {abi}/{soname} ({human_size(libsize)})")
    if summary.get("signing"):
        signing = summary["signing"]
        print(f"  signing    : {', '.join(signing['schemes']) or 'none'}  {signing['dn']}")
    if summary.get("resources"):
        print("  resources  : " + ", ".join(f"{t} {c}" for t, c in sorted(summary["resources"].items())))
    if summary.get("refs_checked") is not None:
        print(f"  refs       : {summary['refs_checked']} checked from app sources")
    failed = len(gate.failures)
    print(f"  checks     : {len(gate.results) - failed - len(gate.warnings)} passed, "
          f"{len(gate.warnings)} warning(s), {failed} failed")

    verdict = "PASS" if not gate.failures else "FAIL"
    print("=" * 64)
    print(f"APK GATE: {verdict}")
    print("=" * 64)

    if summary_path:
        try:
            lines = ["## APK gate: " + verdict, ""]
            if gate.failures:
                lines.append("### Blocking problems")
                lines += [f"- **{code}**: {message}" for _, code, message in gate.failures]
                lines.append("")
            if gate.warnings:
                lines.append("### Warnings")
                lines += [f"- {code}: {message}" for _, code, message in gate.warnings]
                lines.append("")
            lines += [
                "| item | value |",
                "| --- | --- |",
                f"| APK | `{summary.get('apk', '?')}` |",
                f"| Size | {human_size(summary['size']) if summary.get('size') else '?'} |",
                f"| Package | {summary.get('package', '?')} {summary.get('version', '')} |",
                f"| minSdk / targetSdk | {summary.get('min_sdk')} / {summary.get('target_sdk')} |",
                f"| Launcher | {summary.get('launcher') or 'none'} |",
                f"| ABIs | {', '.join(summary.get('abis', [])) or 'none'} |",
                f"| DEX | {', '.join(summary.get('dex', [])) or 'none'} |",
                f"| Signing | {', '.join(summary.get('signing', {}).get('schemes', [])) or 'none'} |",
                f"| Resources | {len(summary.get('resources', {}))} types |",
                f"| SHA-256 | `{summary.get('sha256', '')}` |",
            ]
            with open(summary_path, "a", encoding="utf-8") as handle:
                handle.write("\n".join(lines) + "\n")
        except OSError as exc:
            print(f"[warn] could not write the job summary: {exc}")

    return 0 if not gate.failures else 1


if __name__ == "__main__":
    sys.exit(main())
