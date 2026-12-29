"""Select development and validation targets from independently reviewed real observations.
Input JSONL must provide tic_id, file, sha256, sector, review_status, review_reference.
Catalog absence alone is not a review. This tool does not acquire or certify labels.
"""
import hashlib
import json
import re
import sys
from pathlib import Path

def tic_number(raw):
    match = re.fullmatch(r"(?:TIC\s*)?([0-9]+)",str(raw).strip(),re.I)
    if not match:
        raise ValueError("Invalid TIC")
    return int(match[1])


def select(rows, excluded):
    groups = {}
    files = set()
    for row in rows:
        tic = str(tic_number(row["tic_id"]))
        if int(tic) <= 0 or tic in excluded:
            continue
        if row["review_status"] != "NO_KNOWN_TRANSIT_OR_ECLIPSE_AFTER_REVIEW":
            continue
        if not str(row["review_reference"]).strip():
            raise ValueError("Missing review provenance")
        if not re.fullmatch(r"[a-zA-Z0-9_-]+\.fits", row["file"]) or not re.fullmatch(r"[0-9a-f]{64}", row["sha256"]):
            raise ValueError("Invalid product identity")
        if row["file"] in files or int(row["sector"]) <= 0:
            raise ValueError("Duplicate or invalid product")
        files.add(row["file"])
        groups.setdefault(tic, []).append(row)
    result = {"development": [], "validation": [], "calibrated_fap": False}
    for tic, observations in sorted(groups.items()):
        bucket = int(hashlib.sha256(("FAP-v1:"+tic).encode()).hexdigest(),16)%2
        result[("development","validation")[bucket]].extend(sorted(observations,key=lambda r:r["file"]))
    if not result["development"] or not result["validation"]:
        raise ValueError("Both disjoint target populations required")
    return result

if __name__ == "__main__":
    base = Path(__file__).resolve().parent.parent / "rc123_observed"
    excluded = {str(tic_number(json.loads(line)["tic_id"])) for name in ("results.jsonl","holdout/observed.jsonl") for line in (base/name).read_text().splitlines() if line}
    rows = [json.loads(line) for line in Path(sys.argv[1]).read_text().splitlines() if line]
    print(json.dumps(select(rows,excluded),indent=2))
