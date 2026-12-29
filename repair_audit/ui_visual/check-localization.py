#!/usr/bin/env python3
"""Source inventory only. A candidate is not proof of missing runtime translation."""
import json
import re
from collections import Counter
from pathlib import Path
from xml.etree import ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
UI = ROOT / "app/src/main/java/com/synthesis/ui"
RES = ROOT / "app/src/main/res"
QUOTED = r'"((?:\\.|[^"\\])*)"'
QUAD = re.compile(r"QuadText\(\s*" + r"\s*,\s*".join([QUOTED] * 4) + r"\s*\)", re.M)
STATIC = re.compile(r'\b(?:(?:Text|tr|trNow)\(\s*(?:text\s*=\s*)?|contentDescription\s*=\s*)' + QUOTED)
PLACEHOLDER = re.compile(r'%(\d+)\\?\$([sdif])')

def keys(d):
    return {(e.tag, e.attrib["name"]) for f in d.glob("*.xml")
            for e in ET.parse(f).getroot()
            if e.tag in {"string", "string-array", "plurals"}
            and "name" in e.attrib and e.get("translatable") != "false"}

def rows():
    return [m.groups() for f in sorted((UI / "i18n").glob("Translations*.kt"))
            for m in QUAD.finditer(f.read_text(encoding="utf-8"))]

def main():
    xml = keys(RES / "values")
    resource_gaps = {lc: sorted(xml - keys(RES / ("values-" + lc)))
                     for lc in ("ro", "it", "de")}
    terms = rows()
    exact_aliases = {word.strip().lower() for row in terms for word in row}
    seen, collisions = {}, set()
    for row in terms:
        for word in row:
            key = word.strip().lower()
            if key and key in seen and seen[key] != row:
                collisions.add(key)
            elif key:
                seen[key] = row
    format_gaps = [r[0] for r in terms if any(
        Counter(PLACEHOLDER.findall(v)) != Counter(PLACEHOLDER.findall(r[0])) for v in r[1:]
    )]
    inventory = {}
    for folder in ("screens", "components"):
        for f in sorted((UI / folder).rglob("*.kt")):
            text = f.read_text(encoding="utf-8")
            candidates = {}
            for m in STATIC.finditer(text):
                v = m.group(1).strip()
                if not v or "$" in v or v.startswith(("https://", "http://")) or len(v.split()) < 2:
                    continue
                if v.lower() not in exact_aliases:
                    candidates.setdefault(v, text.count("\n", 0, m.start()) + 1)
            inventory[str(f.relative_to(UI))] = candidates
    print(json.dumps({
        "method": "Literal source scan only; no assessment of dynamic rules, glossaries, XML layouts, WebViews, text legibility, scientific nomenclature or actual untranslated labels.",
        "android_xml_base_keys": len(xml),
        "android_xml_keys_missing_per_locale": resource_gaps,
        "quadtext_rows": len(terms),
        "normalised_alias_collision_candidates": sorted(collisions),
        "indexed_placeholder_mismatch_candidates": format_gaps,
        "literal_sites_review_candidates": sum(map(len, inventory.values())),
        "files": inventory
    }, ensure_ascii=False, indent=2))

if __name__ == "__main__":
    main()
