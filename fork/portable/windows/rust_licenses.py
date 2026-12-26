#!/usr/bin/env python3
#
# DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
# Copyright (C) 2026 the DUMusic authors
#
# Licensed under the GNU General Public License v3.0 with the additional terms in
# SimpMusic's LICENSE. See LICENSE and NOTICES.md.
#
"""Writes licenses/Rust-libraries.txt: the Rust libraries inside the Windows app and their licences.

Run it after a change of desktopRust/Cargo.lock: python fork/portable/windows/rust_licenses.py
"""

import json
import re
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
OUT = ROOT / "licenses/Rust-libraries.txt"
LICENCE_FILE = re.compile(r"(licen[cs]e|copying|copyright|notice|unlicense)", re.IGNORECASE)
CODE = {".rs", ".c", ".h", ".py", ".go", ".html"}
TARGET = "x86_64-pc-windows-msvc"
RULE = "=" * 80


def cargo(*arguments):
    command = ["cargo", *arguments, "--locked"]
    return subprocess.run(command, cwd=ROOT / "desktopRust", check=True, capture_output=True, encoding="utf-8").stdout


def built_in():
    """What ends up in the program: not what only builds or tests it, and no macros, which run while it is built.

    `cargo tree` knows which those are. `cargo metadata` counts the tests' dependencies in, but knows the licences.
    """
    tree = cargo("tree", "--target", TARGET, "--edges", "normal,no-proc-macro", "--prefix", "none", "--no-dedupe")
    names = {tuple(line.split()[:2]) for line in tree.splitlines()}
    metadata = json.loads(cargo("metadata", "--format-version", "1", "--filter-platform", TARGET))
    packages = [
        package for package in metadata["packages"]
        if (package["name"], f"v{package['version']}") in names and package["id"] != metadata["resolve"]["root"]
    ]
    assert len(packages) == len(names) - 1, "cargo tree and cargo metadata name different libraries"
    return sorted(packages, key=lambda it: (it["name"], it["version"]))


def texts(package):
    """Its licence files, and those of the code of others it has copied in. What is in its tests isn't built in."""
    folder = Path(package["manifest_path"]).parent
    files = [
        file for file in sorted(folder.rglob("*"))
        if LICENCE_FILE.match(file.name) and file.suffix not in CODE and file.is_file()
        and not any("test" in part for part in file.relative_to(folder).parts)
    ]
    named = package["license_file"] and (folder / package["license_file"]).resolve()
    if named and named.is_file() and named not in files:
        files.append(named)
    for file in files:
        text = file.read_text(encoding="utf-8", errors="replace").strip("\ufeff\n")
        if text.strip():
            yield "\n".join(line.rstrip() for line in text.split("\n"))


def main():
    libraries = built_in()
    lines, users = [], {}
    for package in libraries:
        name = f"{package['name']} {package['version']}"
        source = package["repository"] or package["homepage"] or f"https://crates.io/crates/{package['name']}"
        lines.append(f"{name}: {package['license'] or 'see its text below'}, {source}")
        own = {" ".join(text.split()): text for text in texts(package)}
        if not own:
            authors = ", ".join(author.split(" <")[0] for author in package["authors"])
            by = f", by {authors}" if authors else ""
            lines.append(f"    without a licence file of its own{by}; the text is below, with other libraries")
        for key, text in own.items():
            users.setdefault(key, (text, []))[1].append(name)
    parts = ["The Rust libraries in DUMusic for Windows, and their licences.\n"
             "Made by fork/portable/windows/rust_licenses.py from desktopRust/Cargo.lock.\n\n" + "\n".join(lines)]
    parts += [f"{RULE}\n{', '.join(names)}\n{RULE}\n\n{text}" for text, names in users.values()]
    OUT.write_text("\n\n".join(parts) + "\n", encoding="utf-8", newline="\n")
    print(f"{OUT}: {len(libraries)} libraries, {len(users)} texts")


if __name__ == "__main__":
    main()
