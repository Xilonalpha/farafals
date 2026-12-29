"""Audit local product names and shard placement. No claim about current availability."""
import gzip
import json
from pathlib import Path
import re

base = Path(__file__).resolve().parents[2]
directory = base / "app/src/main/resources/tess120"
observed = base / "repair_audit/rc123_observed"
expected = {json.loads(line)["file"] for src in ("results.jsonl", "holdout/observed.jsonl")
            for line in (observed / src).read_text().splitlines() if line}
pattern = re.compile(r"tess[0-9]{13}-s([0-9]{4})-([0-9]{16})-[0-9]{4}-s_lc\.fits")
rows = set()
targets = set()
sectors = set()
count = 0
for shard in range(100):
    path = directory / f"{shard:02d}.gz"
    with gzip.open(path, "rt", encoding="ascii") as stream:
        rows.clear()
        for line in stream:
            name = line.rstrip("\r\n")
            match = pattern.fullmatch(name)
            if not match or name in rows:
                raise ValueError(f"{path} malformed or duplicate {name}")
            sector, tic = map(int, match.groups())
            if not sector or not tic or tic % 100 != shard:
                raise ValueError(f"{path} misplaced or zero ID {name}")
            rows.add(name)
            targets.add(tic)
            sectors.add(sector)
            expected.discard(name)
            count += 1
print(f"{count} products, {len(targets)} TICs, {len(sectors)} sectors, {len(expected)} replay files absent")
for name in sorted(expected):
    print(name)
