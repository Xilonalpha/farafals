"""Observed trial summaries only. No null p-values are computed."""
import csv
import json
import math
import sys
from collections import defaultdict
from pathlib import Path

def summarize(path):
    groups = defaultdict(list)
    with Path(path).open() as f:
        for name, trial, status, sde, residue, significant in csv.reader(f, delimiter="\t"):
            if significant not in ("true", "false"):
                raise ValueError("Invalid flag")
            values = [None if x == "NA" else float(x) for x in (sde, residue)]
            if any(x is not None and (not math.isfinite(x) or x < 0) for x in values):
                raise ValueError("Invalid statistic")
            groups[name].append((int(trial), status, *values, significant == "true"))
    if not groups:
        raise ValueError("Empty trace")
    result = []
    for name, rows in sorted(groups.items()):
        rows.sort()
        if [r[0] for r in rows] != list(range(1, len(rows)+1)) or len(rows) > 3:
            raise ValueError("Invalid trial sequence")
        complete = all(r[2] is not None and r[3] is not None for r in rows)
        result.append(dict(product=name, trials=len(rows), complete=complete,
            max_sde=max(r[2] for r in rows) if complete else None,
            max_signal_residue=max(r[3] for r in rows) if complete else None,
            statuses=[r[1] for r in rows], calibrated_fap=False))
    return dict(products=len(result), trials=sum(r["trials"] for r in result),
        complete_products=sum(r["complete"] for r in result),
        calibrated_fap=False, observations=result)

if __name__ == "__main__":
    print(json.dumps(summarize(sys.argv[1]), indent=2, allow_nan=False))
