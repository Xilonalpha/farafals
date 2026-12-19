"""Freeze a reproducible TESS engineering cohort before opening any selected FITS.

No catalog-based labels; none of these TICs enters a production FAP reference.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re

SPLITS = {"development": (20, 22, 24, 40, 42, 44),
          "evaluation": (21, 23, 25, 41, 43, 45)}
SALT = "SINTESYS-FAP-PILOT-2026-12-19-v1"
PRODUCT = re.compile(rb"tess\d{13}-s(\d{4})-(\d{16})-\d{4}-s_lc\.fits")
INDEX = "https://archive.stsci.edu/missions/tess/download_scripts/sector/tesscurl_sector_{}_lc.sh"

def sha(blob):
    return hashlib.sha256(blob).hexdigest()

def select(directory, excluded):
    used = set(excluded)
    chosen = []
    for split, sectors in SPLITS.items():
        for sector in sectors:
            blob = (directory / f"sector-{sector}.sh").read_bytes()
            names = {}
            for m in PRODUCT.finditer(blob):
                sid, tic = map(int,m.groups())
                if sid == sector and tic not in used:
                    name = m[0].decode("ascii")
                    names[tic] = min(names.get(tic, name), name)
            if not names:
                raise ValueError(f"No eligible pinned files for sector {sector}")
            # Rank unique unreviewed astronomical sources, not the filenames' row ordering.
            tic = min(names, key=lambda tic: sha(f"{SALT}:{sector}:{tic}".encode("ascii")))
            used.add(tic)
            chosen.append(dict(split=split, sector=sector, tic_id=tic, file=names[tic],
                               label="UNADJUDICATED", index_url=INDEX.format(sector), index_sha256=sha(blob),
                               eligible_unique_tics=len(names)))
    return dict(purpose="paired_engineering_probe_not_null_calibration", salt=SALT, observations=chosen)

if __name__ == "__main__":
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("indices", type=Path)
    args = ap.parse_args()
    from fap_cohort_bundle import prior_tics
    print(json.dumps(select(args.indices, prior_tics(include_method_pilot=False)), indent=2, sort_keys=True))
