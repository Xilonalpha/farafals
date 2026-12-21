#!/usr/bin/env python3
"""Verify complete resource/argument parity for the SPOC archive card."""
from pathlib import Path
import re
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[2] / "app/src/main"
CARD = ROOT / "java/com/synthesis/ui/screens/xilon/OfficialSpocDvCard.kt"
PLACEHOLDERS = re.compile(r"%([1-9][0-9]*)\$s")
EXPECTED = {"probability": 1, "identity": 4, "timing": 2, "process": 1, "product": 3, "unavailable": 1}

card = CARD.read_text(encoding="utf-8")
keys = set(re.findall(r"R\.string\.spoc_dv_(\w+)", card))
if len(keys) != 19:
    raise ValueError(f"Unexpected card resource count: {len(keys)}")
for directory in ("values", "values-ro", "values-it", "values-de"):
    xml = ET.parse(ROOT / "res" / directory / "spoc_dv_strings.xml")
    nodes = xml.findall("./string")
    strings = {n.attrib["name"].removeprefix("spoc_dv_"): n.text for n in nodes}
    if set(strings) != keys or len(nodes) != len(strings):
        raise ValueError(f"Missing, surplus or duplicate resources: {directory}")
    for key, value in strings.items():
        expected = [str(x) for x in range(1, EXPECTED.get(key, 0) + 1)]
        if not value or sorted(PLACEHOLDERS.findall(value)) != expected:
            raise ValueError(f"Invalid argument parity: {directory}/{key}")
    if strings["product"].count(r"\n") != 2 or "SHA-256" not in strings["product"]:
        raise ValueError(f"Missing provenance formatting: {directory}")
if re.search(r'\b(?:Text|DvrMessage)\(\s*"', card):
    raise ValueError("Hardcoded text in the SPOC card")
print("Official SPOC DV localization: 19 complete keys across EN/RO/IT/DE, exact argument parity")
