#!/usr/bin/env python3
"""Audit Android string resources for XML errors and format-argument drift.

Missing translations are reported but are not fatal by default because Android
intentionally falls back to the default values/ resource directory.
Pass --strict to make missing keys fatal for release localization sign-off.
"""
from __future__ import annotations

import argparse
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

RESOURCE_ROOT = Path("app/src/main/res")
DEFAULT_STRINGS = RESOURCE_ROOT / "values" / "strings.xml"
FORMAT_TOKEN = re.compile(r"%(?:[0-9]+[$])?[a-zA-Z]")


def read_strings(path: Path) -> dict[str, str]:
    root = ET.parse(path).getroot()
    strings: dict[str, str] = {}
    for node in root.findall("string"):
        name = node.attrib.get("name")
        if not name:
            raise ValueError(f"{path}: <string> without a name")
        if name in strings:
            raise ValueError(f"{path}: duplicate string resource {name!r}")
        strings[name] = "".join(node.itertext())
    return strings


def format_tokens(value: str) -> list[str]:
    # Sort tokens so argument ordering in the XML does not affect comparison.
    return sorted(FORMAT_TOKEN.findall(value.replace("%%", "")))


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--strict",
        action="store_true",
        help="fail when any locale is missing a default string resource",
    )
    args = parser.parse_args()

    try:
        default = read_strings(DEFAULT_STRINGS)
    except (OSError, ET.ParseError, ValueError) as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return 1

    locale_files = sorted(
        path / "strings.xml"
        for path in RESOURCE_ROOT.glob("values-*")
        if (path / "strings.xml").is_file()
    )
    if not locale_files:
        print("ERROR: no localized strings.xml files found", file=sys.stderr)
        return 1

    errors = 0
    total_missing = 0
    print(f"Default resources: {len(default)} strings")
    print(f"Locale files: {len(locale_files)}")

    for path in locale_files:
        try:
            translated = read_strings(path)
        except (OSError, ET.ParseError, ValueError) as exc:
            print(f"ERROR: {exc}", file=sys.stderr)
            errors += 1
            continue

        locale = path.parent.name.removeprefix("values-")
        missing = sorted(default.keys() - translated.keys())
        total_missing += len(missing)

        for key in sorted(default.keys() & translated.keys()):
            expected = format_tokens(default[key])
            actual = format_tokens(translated[key])
            if expected != actual:
                print(
                    f"ERROR: {locale}/{key}: format placeholders "
                    f"{actual!r}, expected {expected!r}"
                )
                errors += 1

        if missing:
            preview = ", ".join(missing[:8])
            suffix = f" (+{len(missing) - 8} more)" if len(missing) > 8 else ""
            print(
                f"INCOMPLETE: {locale}: {len(missing)} missing keys "
                f"(Android falls back to default English): {preview}{suffix}"
            )
        else:
            print(f"OK: {locale}: all {len(default)} keys present")

    print(
        f"Localization audit: {errors} errors; "
        f"{total_missing} missing locale entries across {len(locale_files)} locales."
    )
    if errors or (args.strict and total_missing):
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
