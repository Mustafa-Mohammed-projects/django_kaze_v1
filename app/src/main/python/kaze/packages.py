"""pip inside the app: one shared target directory, wheels only, no virtualenv.

Native packages cannot be compiled on the phone. Packages shipped inside the APK
are exposed to pip's resolver as metadata-only "stub" wheels, so dependencies on
them resolve while the real code keeps loading from the APK.
"""
import base64
import hashlib
import importlib.metadata
import os
import re
import shutil
import sys
import zipfile

from pip._vendor.packaging.requirements import InvalidRequirement, Requirement
from pip._vendor.packaging.utils import canonicalize_name
from pip._vendor.packaging.version import InvalidVersion, Version

NATIVE = ("pillow", "cryptography", "cffi", "bcrypt", "markupsafe")
PURE = ("django", "asgiref", "sqlparse", "tzdata", "pycparser")
ALIASES = {}


def bundled_versions(user_site):
    """Versions that ship inside the APK (the pip target directory is ignored)."""
    target = os.path.realpath(user_site)
    paths = [p for p in sys.path if os.path.realpath(p or ".") != target]
    found = {}
    for name in NATIVE + PURE:
        for dist in importlib.metadata.distributions(name=name, path=paths):
            found[name] = dist.version
            break
        if name not in found:
            try:  # Fallback for importers that ignore an explicit path list.
                found[name] = importlib.metadata.version(name)
            except importlib.metadata.PackageNotFoundError:
                pass
    return found


def installed_version(name, user_site, bundled):
    for dist in importlib.metadata.distributions(path=[user_site]):
        if canonicalize_name(dist.metadata["Name"] or "") == name:
            return dist.version
    return bundled.get(name)


def _record_line(path, data):
    digest = base64.urlsafe_b64encode(hashlib.sha256(data).digest()).rstrip(b"=")
    return f"{path},sha256={digest.decode()},{len(data)}"


def make_stub_wheels(directory, bundled):
    shutil.rmtree(directory, ignore_errors=True)
    os.makedirs(directory)
    for name, version in bundled.items():
        safe = name.replace("-", "_")
        info = f"{safe}-{version}.dist-info"
        files = {
            f"{info}/METADATA": f"Metadata-Version: 2.1\nName: {name}\nVersion: {version}\n",
            f"{info}/WHEEL": "Wheel-Version: 1.0\nGenerator: django-kaze\n"
                             "Root-Is-Purelib: true\nTag: py3-none-any\n",
        }
        record = [_record_line(path, text.encode()) for path, text in files.items()]
        record.append(f"{info}/RECORD,,")
        files[f"{info}/RECORD"] = "\n".join(record) + "\n"
        wheel = os.path.join(directory, f"{safe}-{version}-py3-none-any.whl")
        with zipfile.ZipFile(wheel, "w") as archive:
            for path, text in files.items():
                archive.writestr(path, text)


def read_requirements(path, seen=None):
    """Returns (requirement lines, option lines), following nested -r files."""
    seen = set() if seen is None else seen
    path = os.path.realpath(path)
    if path in seen:
        return [], []
    seen.add(path)
    requirements, options = [], []
    with open(path, encoding="utf-8-sig", errors="replace") as handle:
        text = handle.read().replace("\\\n", " ")
    for raw in text.splitlines():
        line = re.sub(r"(^|\s)#.*$", "", raw).strip()
        if not line:
            continue
        nested = re.match(r"^(?:-r|--requirement)(?:\s+|=)?(.+)$", line)
        if nested:
            child = os.path.join(os.path.dirname(path), nested.group(1).strip())
            more_requirements, more_options = read_requirements(child, seen)
            requirements += more_requirements
            options += more_options
        elif line.startswith("-"):
            options.append(line)
        else:
            requirements.append(line)
    return requirements, options


def plan(lines, user_site, bundled):
    """Splits requirements into (still needed, explicit override of a bundled pure package)."""
    needed, overrides = [], False
    for line in lines:
        try:
            requirement = Requirement(line)
        except InvalidRequirement:
            needed.append(line)  # Let pip report it.
            continue
        if requirement.marker and not requirement.marker.evaluate():
            continue
        name = canonicalize_name(requirement.name)
        name = ALIASES.get(name, name)
        current = installed_version(name, user_site, bundled)
        if current and not requirement.url and not requirement.extras:
            try:
                satisfied = requirement.specifier.contains(Version(current), prereleases=True)
            except InvalidVersion:
                satisfied = False
            if satisfied:
                print(f"Already available: {name} {current}  ({line})")
                continue
        if name in PURE and name in bundled and not requirement.specifier.contains(bundled[name]):
            overrides = True
        if name in NATIVE and name in bundled and not requirement.specifier.contains(bundled[name]):
            print(
                f"WARNING: {name} is native code; only version {bundled[name]} "
                f"ships with the app ('{line}' cannot be satisfied).",
                file=sys.stderr,
            )
        needed.append(line)
    return needed, overrides


def remove_stale_metadata(user_site):
    """'pip --target --upgrade' can leave the old dist-info next to the new one."""
    newest = {}
    if not os.path.isdir(user_site):
        return
    for entry in os.listdir(user_site):
        if not entry.endswith(".dist-info"):
            continue
        name = canonicalize_name(entry[: -len(".dist-info")].rsplit("-", 1)[0])
        path = os.path.join(user_site, entry)
        previous = newest.get(name)
        if previous is None:
            newest[name] = path
            continue
        older, newer = sorted((previous, path), key=os.path.getmtime)
        shutil.rmtree(older, ignore_errors=True)
        newest[name] = newer


def build_arguments(needed, options, user_site, work_dir, overrides, bundled):
    stubs = os.path.join(work_dir, "stubs")
    make_stub_wheels(stubs, bundled)
    requirements_file = os.path.join(work_dir, "requirements.txt")
    with open(requirements_file, "w", encoding="utf-8") as handle:
        handle.write("\n".join(options + needed) + "\n")
    arguments = [
        "install",
        "--target", user_site,
        "--upgrade",
        # Pure-Python wheels only: anything else cannot load on the device.
        "--only-binary=:all:",
        "--implementation", "py",
        "--platform", "any",
        "--find-links", stubs,
        "--disable-pip-version-check",
        "--no-warn-script-location",
        "--progress-bar", "off",
        "--no-color",
        "-r", requirements_file,
    ]
    if not overrides and bundled:
        constraints = os.path.join(work_dir, "constraints.txt")
        asked = set()
        for line in needed:
            match = re.match(r"^[A-Za-z0-9._-]+", line)
            if match:
                asked.add(canonicalize_name(match.group(0)))
        with open(constraints, "w", encoding="utf-8") as handle:
            for name, version in bundled.items():
                if name not in asked:
                    handle.write(f"{name}=={version}\n")
        arguments += ["-c", constraints]
    return arguments


def _run_pip(arguments):
    from pip._internal.cli.main import main

    if sys.platform == "android" or hasattr(sys, "getandroidapilevel"):
        # Android has no system certificate store that OpenSSL can read.
        arguments = ["--use-deprecated=legacy-certs"] + arguments
    return main(arguments)


def install(lines, options, user_site, work_dir):
    bundled = bundled_versions(user_site)
    needed, overrides = plan(lines, user_site, bundled)
    if not needed:
        print("All requirements are already satisfied. Nothing to download.")
        return 0
    os.makedirs(work_dir, exist_ok=True)
    arguments = build_arguments(needed, options, user_site, work_dir, overrides, bundled)
    code = _run_pip(arguments)
    remove_stale_metadata(user_site)
    return code


def run(args, project_dir, user_site, work_dir):
    """Handles a 'pip ...' command typed by the user."""
    if not args:
        return _run_pip(["--help"])
    command, rest = args[0], args[1:]
    if command == "install":
        lines, options = [], []
        index = 0
        while index < len(rest):
            item = rest[index]
            if item in ("-r", "--requirement") and index + 1 < len(rest):
                path = os.path.join(project_dir or ".", rest[index + 1])
                more_lines, more_options = read_requirements(path)
                lines += more_lines
                options += more_options
                index += 2
                continue
            if item in ("-U", "--upgrade"):
                pass  # Always on.
            elif item.startswith("-"):
                print(f"Unsupported pip option: {item}", file=sys.stderr)
                return 2
            else:
                lines.append(item)
            index += 1
        return install(lines, options, user_site, work_dir)
    if command in ("list", "freeze"):
        return _run_pip([command, "--path", user_site, "--disable-pip-version-check"]
                        if command == "list" else [command, "--path", user_site])
    if command == "uninstall":
        names = [canonicalize_name(a) for a in rest if not a.startswith("-")]
        return uninstall(names, user_site)
    return _run_pip([command] + rest)


def uninstall(names, user_site):
    """pip cannot uninstall from a --target directory, so use the RECORD file."""
    status = 0
    root = os.path.realpath(user_site)
    for name in names:
        matches = [
            d for d in importlib.metadata.distributions(path=[user_site])
            if canonicalize_name(d.metadata["Name"] or "") == name
        ]
        if not matches:
            print(f"Not installed with pip: {name}", file=sys.stderr)
            status = 1
            continue
        for dist in matches:
            version = dist.version  # Read before the metadata files are removed.
            parents = set()
            for item in dist.files or []:
                path = os.path.realpath(str(dist.locate_file(item)))
                if not path.startswith(root + os.sep):
                    continue
                if os.path.isfile(path):
                    os.remove(path)
                parents.add(os.path.dirname(path))
            for parent in sorted(parents, key=len, reverse=True):
                while parent != root and os.path.isdir(parent):
                    shutil.rmtree(os.path.join(parent, "__pycache__"), ignore_errors=True)
                    if os.listdir(parent):
                        break
                    os.rmdir(parent)
                    parent = os.path.dirname(parent)
            print(f"Uninstalled {name} {version}")
    return status
