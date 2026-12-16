#!/usr/bin/env python3
"""Audit the supported Android string resources (English, Hindi, and Telugu)."""
from __future__ import annotations
import argparse
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

RESOURCE_ROOT = Path("app/src/main/res")
DEFAULT_STRINGS = RESOURCE_ROOT / "values" / "strings.xml"
SUPPORTED_LOCALES = ("hi", "te")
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
    return sorted(FORMAT_TOKEN.findall(value.replace("%%", "")))

def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--strict", action="store_true",
                        help="fail when Hindi or Telugu is missing a default string resource")
    args = parser.parse_args()
    try:
        default = read_strings(DEFAULT_STRINGS)
    except (OSError, ET.ParseError, ValueError) as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return 1

    errors = 0
    total_missing = 0
    print(f"Default English resources: {len(default)} strings")
    print(f"Supported translated locales: {', '.join(SUPPORTED_LOCALES)}")
    for locale in SUPPORTED_LOCALES:
        path = RESOURCE_ROOT / f"values-{locale}" / "strings.xml"
        try:
            translated = read_strings(path)
        except (OSError, ET.ParseError, ValueError) as exc:
            print(f"ERROR: {exc}", file=sys.stderr)
            errors += 1
            continue
        missing = sorted(default.keys() - translated.keys())
        total_missing += len(missing)
        for key in sorted(default.keys() & translated.keys()):
            expected, actual = format_tokens(default[key]), format_tokens(translated[key])
            if expected != actual:
                print(f"ERROR: {locale}/{key}: format placeholders {actual!r}, expected {expected!r}")
                errors += 1
        if missing:
            preview = ", ".join(missing[:8])
            suffix = f" (+{len(missing) - 8} more)" if len(missing) > 8 else ""
            print(f"INCOMPLETE: {locale}: {len(missing)} missing keys "
                  f"(Android falls back to default English): {preview}{suffix}")
        else:
            print(f"OK: {locale}: all {len(default)} keys present")
    print(f"Localization audit: {errors} errors; {total_missing} missing entries "
          f"across {len(SUPPORTED_LOCALES)} locales.")
    return 1 if errors or (args.strict and total_missing) else 0

if __name__ == "__main__":
    raise SystemExit(main())
