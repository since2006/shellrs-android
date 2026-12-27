#!/usr/bin/env python3
"""Writes app/src/main/assets/licenses.json: the open-source code the app
ships that Gradle does not know of, and the texts of its licenses, for
设置 › 开源许可. The Gradle dependencies' licenses come from the
AboutLibraries plugin, at build time; the page shows both.

  SHELLRS_DIR  the shell-rs checkout, ../shell-rs unless set

The Rust crates are those the core links on Android (arm64-v8a and x86_64),
from shell-rs's Cargo metadata: shellrs-mobile's normal dependencies,
without proc-macros (they run while compiling and ship nothing) and without
shell-rs's own crates. Termux's terminal is the copy in terminal/, its
version from terminal/UPSTREAM.md and its license terminal/LICENSE. Then the
system icons, from Simple Icons, and the design's font and icons, JetBrains
Mono and Lucide. scripts/build-core.sh runs this after building the core.

A crate under a choice of licenses ("MIT OR Apache-2.0") is listed with the
text of the one taken, MIT first; one under several at once gets every
license file it has. A crate that ships no license file gets its license's
standard text from app/src/main/assets/license-texts (which the app also
shows the Gradle dependencies' licenses from), and from a choice, the first
whose standard text says all of it: not MIT's, which leaves the copyright
holders blank (jni, say, ships none: its Apache-2.0).
"""
import hashlib
import json
import os
import re
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "app", "src", "main", "assets", "licenses.json")
STANDARD = os.path.join(ROOT, "app", "src", "main", "assets", "license-texts")
TERMINAL = os.path.join(ROOT, "terminal")
SHELLRS = os.path.abspath(os.environ.get("SHELLRS_DIR", os.path.join(ROOT, "..", "shell-rs")))

# The ABIs the app ships (abiFilters in app/build.gradle.kts).
PLATFORMS = ["aarch64-linux-android", "x86_64-linux-android"]

# The license taken from a choice, the first that is offered.
PREFERRED = ["MIT", "Apache-2.0", "BSD-3-Clause", "BSD-2-Clause", "ISC", "Zlib",
             "Unicode-3.0", "MPL-2.0", "MIT-0", "0BSD", "BSL-1.0", "CC0-1.0", "Unlicense"]

LICENSE_FILE = re.compile(r"(?i)^(licen[cs]e|copying|unlicense)")
NOTICE_FILE = re.compile(r"(?i)^notice")

# Words that tell a license file's license.
SIGNS = [
    ("Apache-2.0", r"Apache License\s+Version 2\.0"),
    ("MPL-2.0", r"Mozilla Public License,? [Vv]ersion 2\.0"),
    ("Unicode-3.0", r"UNICODE LICENSE V3|Unicode, Inc\."),
    ("BSL-1.0", r"Boost Software License"),
    ("Unlicense", r"This is free and unencumbered software"),
    ("CC0-1.0", r"CC0 1\.0 Universal"),
    ("Zlib", r"This software is provided 'as-is', without any express or implied"),
    ("ISC", r"Permission to use, copy, modify, and(/or)? distribute this software for any"),
    ("BSD-3-Clause", r"Neither the name of"),
    ("BSD-2-Clause", r"Redistribution and use in source and binary forms"),
    ("MIT-0", r"Permission is hereby granted, free of charge(?![\s\S]*The above copyright notice)"),
    ("MIT", r"Permission is hereby granted, free of charge"),
]


def license_of(path, text):
    """The license a file holds, by its name or else its words."""
    name = os.path.basename(path).upper()
    for spdx, hint in [("MIT", "MIT"), ("Apache-2.0", "APACHE"), ("Zlib", "ZLIB"),
                       ("BSL-1.0", "BOOST"), ("Unlicense", "UNLICENSE")]:
        if hint in name:
            return spdx
    for spdx, pattern in SIGNS:
        if re.search(pattern, text):
            return spdx
    return None


def choices(expression):
    """The licenses a plain "A OR B" lets one choose from; None when the
    expression takes several at once."""
    expression = expression.replace("/", " OR ")
    if " AND " in expression or "(" in expression or " WITH " in expression:
        return None
    return [part.strip() for part in expression.split(" OR ")]


def read(path):
    with open(path, encoding="utf-8", errors="replace") as file:
        return file.read().strip() + "\n"


def has_standard(spdx):
    return os.path.exists(os.path.join(STANDARD, spdx + ".txt"))


def fits_any_crate(spdx):
    """Whether the standard text says all of it: MIT's leaves the copyright
    holders to fill in (it is there for the Gradle dependencies)."""
    return has_standard(spdx) and "<copyright holders>" not in standard(spdx)


def standard(spdx):
    if not has_standard(spdx):
        sys.exit(f"no license file and no standard text for {spdx}")
    return read(os.path.join(STANDARD, spdx + ".txt"))


def crate_texts(package):
    folder = os.path.dirname(package["manifest_path"])
    expression = package["license"] or ""
    files = sorted(
        os.path.join(folder, name) for name in os.listdir(folder)
        if LICENSE_FILE.match(name) and os.path.isfile(os.path.join(folder, name)))
    if package["license_file"]:
        files.append(os.path.join(folder, package["license_file"]))
    files = list(dict.fromkeys(files))
    notices = [read(os.path.join(folder, name)) for name in sorted(os.listdir(folder))
               if NOTICE_FILE.match(name) and os.path.isfile(os.path.join(folder, name))]
    found = [(license_of(path, read(path)), read(path)) for path in files]

    offered = choices(expression) if expression else None
    if offered:
        if not found:
            # Without a license file, one whose standard text says all of it.
            taken = next((spdx for spdx in PREFERRED if spdx in offered and fits_any_crate(spdx)),
                         offered[0])
            return taken, [standard(taken)] + notices
        taken = next((spdx for spdx in PREFERRED if spdx in offered), offered[0])
        texts = [text for spdx, text in found if spdx == taken] or [text for _, text in found]
        return taken, texts + notices
    if not found:
        sys.exit(f"{package['name']} {package['version']}: no license file for {expression}")
    return expression, [text for _, text in found] + notices


def rust_packages():
    platforms = [flag for platform in PLATFORMS for flag in ("--filter-platform", platform)]
    metadata = json.loads(subprocess.check_output(
        ["cargo", "metadata", "--format-version", "1", "--locked", *platforms],
        cwd=SHELLRS))
    packages = {package["id"]: package for package in metadata["packages"]}
    nodes = {node["id"]: node for node in metadata["resolve"]["nodes"]}
    own = set(metadata["workspace_members"])
    root = next(id for id, package in packages.items() if package["name"] == "shellrs-mobile")
    shipped, stack, seen = [], [root], set()
    while stack:
        id = stack.pop()
        if id in seen:
            continue
        seen.add(id)
        package = packages[id]
        if any("proc-macro" in target["kind"] for target in package["targets"]):
            continue
        if id not in own:
            shipped.append(package)
        for dependency in nodes[id]["deps"]:
            if any(kind["kind"] is None for kind in dependency["dep_kinds"]):
                stack.append(dependency["pkg"])
    return shipped


def termux():
    with open(os.path.join(TERMINAL, "UPSTREAM.md"), encoding="utf-8") as file:
        version = re.search(r"tag `v([^`]+)`", file.read()).group(1)
    return {"name": "Termux", "version": version, "license": "Apache-2.0",
            "url": "https://github.com/termux/termux-app",
            "texts": [read(os.path.join(TERMINAL, "LICENSE"))]}


def main():
    entries = [termux()]
    for package in rust_packages():
        license, texts = crate_texts(package)
        entries.append({
            "name": package["name"], "version": package["version"], "license": license,
            "url": package["repository"] or f"https://crates.io/crates/{package['name']}",
            "texts": texts,
        })
    entries.append({
        "name": "Simple Icons", "version": "", "license": "CC0-1.0",
        "url": "https://simpleicons.org",
        "texts": ["The system icons of the hosts come from Simple Icons "
                  "(https://github.com/simple-icons/simple-icons), dedicated to the public "
                  "domain under CC0 1.0 Universal: "
                  "https://creativecommons.org/publicdomain/zero/1.0/\n"],
    })
    # What the pages are drawn with: shell-rs's design/mobile has both texts.
    design = os.path.join(SHELLRS, "design", "mobile")
    entries.append({
        "name": "JetBrains Mono", "version": "2.304", "license": "OFL-1.1",
        "url": "https://www.jetbrains.com/lp/mono/",
        "texts": [read(os.path.join(design, "JetBrainsMono-OFL.txt"))],
    })
    entries.append({
        "name": "Lucide", "version": "1.43.0", "license": "ISC",
        "url": "https://lucide.dev",
        "texts": [read(os.path.join(design, "icons", "LICENSE"))],
    })

    # Each text once: most crates share the standard Apache text.
    texts = {}
    for entry in entries:
        keys = []
        for text in entry["texts"]:
            key = hashlib.sha256(text.encode()).hexdigest()[:16]
            texts[key] = text
            keys.append(key)
        entry["texts"] = keys
    entries.sort(key=lambda entry: (entry["name"].lower(), entry["version"]))
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w") as file:
        json.dump({"packages": entries, "texts": texts}, file, ensure_ascii=False, indent=1,
                  sort_keys=True)
        file.write("\n")
    print(f"{len(entries)} packages, {len(texts)} license texts in {OUT}")


main()
