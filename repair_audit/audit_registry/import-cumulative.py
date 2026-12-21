"""Reconcile intake rows with a user-supplied report while retaining audit verdicts."""
import argparse
import csv
import hashlib
import pathlib
import re
import subprocess

root = pathlib.Path(__file__).parent
repo = root.parents[1]
header = [
    "id", "source_resolution", "intake_description", "verification_state", "current_source_and_lines",
    "cause", "correction_and_rationale", "test", "executed_result", "first_fix_commit", "remaining_limits",
]
pattern = re.compile(r"^SCI-(\d{3,4})(?:[–-](?:SCI-)?(\d{3,4}))?(?=[:\s]|$)")

def read_intake(path, expected_count):
    data = path.read_bytes()
    rows, groups = {}, {}
    for lineno, line in enumerate(data.decode("utf-8").splitlines(), 1):
        m = pattern.match(line)
        if not m:
            continue
        first = int(m[1])
        last = int(m[2] or first)
        assert 1 <= first <= last <= expected_count, (lineno, first, last)
        label = f"SCI-{first:03d}–{last:03d}" if m[2] else None
        description = " ".join(line[m.end():].lstrip(": ").split())
        if label:
            groups[label] = description
        for n in range(first, last + 1):
            ident = f"SCI-{n:03d}"
            assert ident not in rows, f"duplicate identifier: {ident}"
            rows[ident] = (lineno, label, description)
    expected = [f"SCI-{n:03d}" for n in range(1, expected_count + 1)]
    assert sorted(rows, key=lambda x: int(x[4:])) == expected
    return rows, groups, hashlib.sha256(data).hexdigest()

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("attachment", type=pathlib.Path)
    parser.add_argument("--count", type=int, default=1276)
    args = parser.parse_args()
    intake, groups, digest = read_intake(args.attachment, args.count)
    ledger = root / "science-audit.tsv"
    with ledger.open(encoding="utf-8", newline="") as old:
        reader = csv.DictReader(old, delimiter="\t")
        assert reader.fieldnames == header
        existing = {row["id"]: row for row in reader}
    assert set(existing) <= set(intake)
    with ledger.open("w", encoding="utf-8", newline="") as result:
        writer = csv.DictWriter(result, header, delimiter="\t", lineterminator="\n", quoting=csv.QUOTE_NONE)
        writer.writeheader()
        for ident, (line, group, desc) in intake.items():
            if ident in existing:
                writer.writerow(existing[ident])
                continue
            row = dict.fromkeys(header, "")
            row.update(
                id=ident, source_resolution="GROUP_ONLY" if group else "INDIVIDUAL",
                intake_description=group or desc, verification_state="PENDING_RECONCILIATION",
                remaining_limits=f"Imported intake line {line}; no current source or execution verdict yet.",
            )
            writer.writerow(row)
    path = root / "grouped-intake.md"
    existing_groups = path.read_text(encoding="utf-8")
    new = [(key, desc) for key, desc in groups.items() if f"**{key}:**" not in existing_groups]
    if new:
        with path.open("a", encoding="utf-8") as file:
            file.write("\n## Supplemental ranges\n\n")
            for key, desc in new:
                file.write(f"- **{key}:** {desc}\n")
    head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=repo, text=True).strip()
    print(f"{len(intake)} IDs; {len(existing)} prior rows preserved; attachment sha256={digest}; basis {head}")

if __name__ == "__main__":
    main()
