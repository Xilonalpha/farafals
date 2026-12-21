"""Write the tracked Kotlin inventory, separately from any semantic verdict."""
import argparse
import csv
import pathlib
import subprocess
from collections import Counter

root = pathlib.Path(__file__).parent
repo = root.parents[1]

def git(*args):
    return subprocess.check_output(["git", *args], cwd=repo, text=True, encoding="utf-8")

def inventory(index=False):
    base = git("rev-parse", "HEAD").strip()
    initial = {}
    for entry in filter(None, git("ls-tree", "-r", "-z", base).split("\0")):
        meta, name = entry.split("\t", 1)
        if name.endswith(".kt"):
            initial[name] = meta.split()[2]
    items = initial.copy()
    if index:
        items = {}
        for entry in filter(None, git("ls-files", "--stage", "-z").split("\0")):
            meta, name = entry.split("\t", 1)
            _, blob, stage = meta.split()
            assert stage == "0", f"unmerged git entry: {name}"
            if name.endswith(".kt"):
                items[name] = blob
    rows = []
    for name, blob in sorted(items.items()):
        scope = next((part for part in ("main", "test", "androidTest") if name.startswith(f"app/src/{part}/")), "other")
        status = "INVENTORY_ONLY" if initial.get(name) == blob else (
            "ADDED_IN_LOT_NOT_FULLY_AUDITED" if name not in initial else "CHANGED_IN_LOT_NOT_FULLY_AUDITED")
        rows.append((base, scope, name, blob, status))
    return rows

if __name__ == "__main__":
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--staged", action="store_true", help="inventory staged inputs, relative to their parent HEAD")
    args = p.parse_args()
    rows = inventory(args.staged)
    with (root / "kotlin-inventory.tsv").open("w", encoding="utf-8", newline="") as file:
        w = csv.writer(file, delimiter="\t", lineterminator="\n")
        w.writerow(("baseline", "scope", "path", "blob", "assessment"))
        w.writerows(rows)
    print(f"{len(rows)} tracked Kotlin paths: {dict(Counter(row[1] for row in rows))}")
