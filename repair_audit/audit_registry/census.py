"""Recompute the evidence ledger as a partition; never promote grouped IDs by inference."""
from collections import Counter
import csv
import json
from pathlib import Path
import re
import sys

repo = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(Path(__file__).parent))
# Run the stricter row/evidence format gate as a separate check in CI or locally.
ledger = repo / "repair_audit/audit_registry/science-audit.tsv"
groups = repo / "repair_audit/audit_registry/grouped-intake.md"
with ledger.open(encoding="utf-8", newline="") as stream:
    rows = list(csv.DictReader(stream, delimiter="\t"))
expected = [f"SCI-{i:03d}" for i in range(1, 1277)]
assert [r["id"] for r in rows] == expected, "Unexpected IDs, duplicates or omissions"
ranges = {
    f"SCI-{int(a):03d}–{int(b):03d}": set(range(int(a), int(b) + 1))
    for a, b in re.findall(r"^\- \*\*SCI-(\d+)–(\d+):\*\*", groups.read_text(), re.M)
}
seen_group_ids = set()
for row in rows:
    if row["source_resolution"] == "GROUP_ONLY":
        number = int(row["id"].removeprefix("SCI-"))
        assert row["intake_description"] in ranges
        assert number in ranges[row["intake_description"]], "Grouped ID outside recorded range"
        seen_group_ids.add(number)
assert seen_group_ids == set.union(*ranges.values())

known = ("VERIFIED_CORRECTION", "VERIFIED_PROTECTION", "PARTIALLY_VERIFIED",
         "PENDING_RECONCILIATION", "NEEDS_EXPERIMENT", "EXTERNAL_BLOCKER")
for row in rows:
    assert row["source_resolution"] in ("GROUP_ONLY", "INDIVIDUAL")
    assert row["verification_state"] in known
counts = Counter(r["verification_state"] for r in rows)
print(json.dumps({
    "identifier_count": len(expected),
    "counts": {state: counts[state] for state in known},
    "source_scope": {
        scope: {state: sum(r["source_resolution"] == scope and r["verification_state"] == state for r in rows)
                for state in known}
        for scope in ("INDIVIDUAL", "GROUP_ONLY")
    },
    "unadjudicated_group_ranges": [
        {"range": name, "pending_ids": sum(
            rows[i - 1]["verification_state"] == "PENDING_RECONCILIATION" for i in ids)}
        for name, ids in ranges.items()
    ],
    "experiments": [r["id"] for r in rows if r["verification_state"] == "NEEDS_EXPERIMENT"],
}, ensure_ascii=False, indent=2))
