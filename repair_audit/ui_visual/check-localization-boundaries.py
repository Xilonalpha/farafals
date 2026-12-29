#!/usr/bin/env python3
"""Inventory source localization boundaries and gate resource key/format parity.

Inventory hits are review points, not failures or evidence of translated runtime output.
Technical identifiers, API payloads, and findings of the scientific engines are data.
"""
import argparse
from collections import Counter
import json
from pathlib import Path
import re
from xml.etree import ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
MAIN = ROOT / "app/src/main"
LOCALES = ("en", "ro", "it", "de")
# Android Formatter indexed arguments, including precision (%2$.1f). %% is literal.
ARG = re.compile(r"(?<!%)%(?:(\d+)\$)?[-#+ 0,(<]*\d*(?:\.\d+)?([bBhHsScCdoxXeEfgGaAtT])")
LEX = re.compile(r'(?P<raw>"""[\s\S]*?""")|(?P<string>"(?:\\.|[^"\\])*")|(?P<char>\'(?:\\.|[^\'\\])\')|(?P<comment>/\*[\s\S]*?\*/|//[^\n]*)')
SINK = re.compile(
    r"(?P<name>\b(?:Text|tr|trNow|Snackbar|showSnackbar|setContentTitle|setContentText|"
    r"setSubText|bigText|NotificationChannel|Toast\.makeText|stringResource|getString|"
    r"appendLine|append)\s*\(|\b(?:contentDescription|supportingText|label|title|message|"
    r"description|errorMessage|statusMessage)\s*=)"
)
STATE = re.compile(
    r"\bputString\s*\(\s*([A-Za-z0-9_]*(?:STATUS|REASON|RESULT|ERROR)[A-Za-z0-9_]*)\s*,"
)


def format_signature(text):
    positional = Counter()
    seq = 0
    for explicit, kind in ARG.findall(text.replace("%%", "")):
        if not explicit:
            seq += 1
        positional[(int(explicit) if explicit else seq, kind.lower())] += 1
    return positional


def resources(qualifier):
    out = {}
    duplicates = []
    for path in sorted((MAIN / "res" / qualifier).glob("*.xml")):
        for element in ET.parse(path).getroot():
            key = (element.tag, element.get("name"))
            if element.tag not in {"string", "string-array", "plurals"} or not key[1]:
                continue
            if key in out:
                duplicates.append([*key, str(path.relative_to(ROOT))])
            if element.tag == "string":
                signature = format_signature("".join(element.itertext())) if element.get("formatted") != "false" else Counter()
            else:
                signature = {
                    child.get("quantity", str(i)): format_signature("".join(child.itertext()))
                    for i, child in enumerate(element.findall("item"))
                }
            out[key] = (element.get("translatable") != "false", signature)
    return out, duplicates


def compare_format(kind, base, localized):
    if kind == "plurals":
        # Natural languages may use different CLDR quantities. Compare a new quantity
        # to the default 'other', rather than inventing a required XML key.
        return all(v == base.get(q, base.get("other")) for q, v in localized.items()) and "other" in localized
    return base == localized


def audit_resources():
    baseline, duplicates = resources("values")
    keys = {k for k, v in baseline.items() if v[0]}
    missing, format_errors, duplicate_errors = {}, {}, {"en": duplicates}
    for locale in LOCALES[1:]:
        data, dup = resources(f"values-{locale}")
        duplicate_errors[locale] = dup
        missing[locale] = sorted(keys - data.keys())
        format_errors[locale] = sorted(
            k for k in keys & data.keys()
            if not compare_format(k[0], baseline[k][1], data[k][1])
        )
    return {"base_translatable_keys": len(keys), "missing": missing,
            "placeholder_mismatches": format_errors, "duplicate_resource_names": duplicate_errors}


def kotlin_inventory():
    files = []
    for path in sorted((MAIN / "java").rglob("*.kt")):
        source = path.read_text(encoding="utf-8")
        # Strip comments and quoted content without changing offsets/line breaks.
        literal_spans = []
        masked = list(source)
        for token in LEX.finditer(source):
            a, b = token.span()
            if token.lastgroup in {"raw", "string"}:
                literal_spans.append((a, b, token.group()))
            masked[a:b] = ["\n" if c == "\n" else " " for c in source[a:b]]
        code = "".join(masked)
        sites = []
        for match in SINK.finditer(code):
            # Candidate only: find direct Kotlin string (incl. interpolation) near sink.
            literals = [(a, v) for a, _b, v in literal_spans if match.end() <= a < match.end() + 180]
            first = (literals or [None])[0]
            direct = False
            if first:
                before = source[match.end():first[0]].strip()
                direct = before in {"", "text =", "title =", "message ="}
            sites.append({"line": source.count("\n", 0, match.start()) + 1,
                          "sink": match.group("name").strip(),
                          "kind": ("interpolated literal" if "$" in first[1] else "literal")
                          if direct else "resource, expression, or runtime value"})
        writes = [{"line": source.count("\n", 0, m.start()) + 1, "key": m.group(1)}
                  for m in STATE.finditer(code)]
        files.append({"file": str(path.relative_to(ROOT)), "sinks": sites, "status_writes": writes})
    return files


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", type=Path)
    args = parser.parse_args()
    resource_audit = audit_resources()
    files = kotlin_inventory()
    kinds = Counter(site["kind"] for row in files for site in row["sinks"])
    report = {
        "scope": "Source inventory of Kotlin sinks and Android resources, not exhaustive runtime verification.",
        "kotlin_files": len(files), "sink_kinds": dict(sorted(kinds.items())),
        "persisted_status_sites": sum(len(row["status_writes"]) for row in files),
        "resources": resource_audit, "files": files,
    }
    if args.out:
        args.out.parent.mkdir(parents=True, exist_ok=True)
        args.out.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({k: v for k, v in report.items() if k != "files"}, ensure_ascii=False, indent=2))
    if any(v for key, group in resource_audit.items() if key != "base_translatable_keys" for v in group.values()):
        raise SystemExit(1)


if __name__ == "__main__":
    main()
