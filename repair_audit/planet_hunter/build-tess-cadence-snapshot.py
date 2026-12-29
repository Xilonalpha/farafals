#!/usr/bin/env python3
"""Build a read-only SPOC cadence metadata supplement from downloaded official scripts.

Never execute the scripts. A missing/malformed source aborts the build. The baseline
1..100 catalogue remains separate so an unchanged index retains its original proof.
"""
import argparse
import gzip
import hashlib
import importlib.util
import json
from pathlib import Path
import re

spec = importlib.util.spec_from_file_location("sector_index", Path(__file__).with_name("audit-tess-sector-index.py"))
catalog = importlib.util.module_from_spec(spec)
spec.loader.exec_module(catalog)

COMMAND = re.compile(r"curl -C - -L -o (tess\d{13}-s(\d{4})-(\d{16})-\d{4}-(s_lc|a_fast-lc)\.fits) https://mast\.stsci\.edu/api/v0\.1/Download/file/\?uri=mast:TESS/product/\1")


def checksum(raw):
    return hashlib.sha256(raw).hexdigest()


def parse_script(raw, sector, cadence):
    lines = raw.decode("ascii").splitlines()
    if not lines or lines[0] != "#!/bin/sh":
        raise ValueError(f"{sector}/{cadence}: invalid script header")
    output = set()
    for line in lines[1:]:
        if not line.strip():
            continue
        row = COMMAND.fullmatch(line)
        if not row or int(row[2]) != sector or int(row[3]) == 0:
            raise ValueError(f"{sector}/{cadence}: unexpected script row")
        if (row[4] == "a_fast-lc") != (cadence == 20):
            raise ValueError(f"{sector}/{cadence}: wrong cadence filename")
        output.add(row[1])
    if not output:
        raise ValueError(f"{sector}/{cadence}: empty script")
    return output


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive_html", type=Path)
    parser.add_argument("scripts", type=Path)
    parser.add_argument("product_index", type=Path)
    parser.add_argument("manifest", type=Path)
    args = parser.parse_args()
    archive = catalog.inventory(args.archive_html.read_bytes())
    # Scripts are tagged by cadence; high numeric campaign identifiers are not
    # interpreted as chronological sectors by the production planner.
    plan = [r for r in archive["cadenceProducts"] if r["cadenceSeconds"] == 20 or r["sector"] > 100]
    output = set()
    receipt = []
    for row in plan:
        sector, cadence, source = row["sector"], row["cadenceSeconds"], row["script"]
        suffix = "fast-lc" if cadence == 20 else "lc"
        script = (args.scripts / f"{sector}-{suffix}.sh").read_bytes()
        names = parse_script(script, sector, cadence)
        output.update(names)
        receipt.append(dict(sector=sector, cadenceSeconds=cadence, script=source,
                            scriptBytes=len(script), scriptSha256=checksum(script),
                            uniqueFilenames=len(names),
                            filenamesSha256=checksum("\n".join(sorted(names)).encode())))
    raw = ("\n".join(sorted(output)) + "\n").encode()
    payload = gzip.compress(raw, compresslevel=9, mtime=0)
    args.product_index.parent.mkdir(parents=True, exist_ok=True)
    args.product_index.write_bytes(payload)
    args.manifest.write_text(json.dumps(dict(page=archive["source"], pageSha256=archive["sha256"],
                                             indexSha256=checksum(payload), uniqueFilenames=len(output),
                                             sources=receipt), indent=2) + "\n")


if __name__ == "__main__":
    main()
