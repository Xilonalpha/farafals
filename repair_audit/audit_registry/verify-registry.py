"""Verify the intake is complete without treating an intake row as an audited result."""
import csv
import pathlib
import re
from collections import Counter

root = pathlib.Path(__file__).parent
columns = (
    "id", "source_resolution", "intake_description", "verification_state",
    "current_source_and_lines", "cause", "correction_and_rationale", "test",
    "executed_result", "first_fix_commit", "remaining_limits",
)
with (root / "science-audit.tsv").open(encoding="utf-8", newline="") as stream:
    reader = csv.DictReader(stream, delimiter="\t")
    assert tuple(reader.fieldnames) == columns
    rows = list(reader)
assert [row["id"] for row in rows] == [f"SCI-{i:03d}" for i in range(1, 1277)]
groups = set(re.findall(r"^\- \*\*(SCI-\d{3,4}–\d{3,4}):\*\*", (root / "grouped-intake.md").read_text(), re.M))
statuses = {
    "PENDING_RECONCILIATION", "VERIFIED_CORRECTION", "VERIFIED_PROTECTION",
    "PARTIALLY_VERIFIED", "NEEDS_EXPERIMENT", "EXTERNAL_BLOCKER",
}
for row in rows:
    assert set(row) == set(columns) and None not in row.values(), row.get("id")
    assert row["source_resolution"] in {"GROUP_ONLY", "INDIVIDUAL"}, row["id"]
    assert row["intake_description"], row["id"]
    if row["source_resolution"] == "GROUP_ONLY":
        assert row["intake_description"] in groups, row["id"]
    assert row["verification_state"] in statuses, row["id"]
    if row["verification_state"] in {"VERIFIED_CORRECTION", "VERIFIED_PROTECTION"}:
        assert all(row[field] for field in columns[4:9]), row["id"]
        assert row["first_fix_commit"], row["id"]
        assert re.fullmatch(r"[a-f0-9]{40}|PATCH_IN_THIS_CHANGE", row["first_fix_commit"]), row["id"]
print(f"{len(rows)} unique audit identifiers; intake vs evidence states:")
print(dict(Counter(row["source_resolution"] for row in rows)))
print(dict(Counter(row["verification_state"] for row in rows)))
