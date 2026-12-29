#!/usr/bin/env python3
"""Replay a frozen, exploratory independent-sector Hunter cohort on real SPOC FITS."""
import argparse
import csv
from concurrent.futures import ThreadPoolExecutor
from hashlib import sha256
from pathlib import Path
import re
import subprocess
import sys
import urllib.request
from tempfile import TemporaryDirectory

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "residual_replay"))
from fap_method_pilot import ENGINE, engine_slice


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("data", type=Path)
    parser.add_argument("--kotlinc", default="kotlinc")
    opts = parser.parse_args()
    opts.data.mkdir(parents=True, exist_ok=True)
    manifest = HERE / "population-manifest.tsv"
    rows = list(csv.DictReader(manifest.read_text().splitlines(), delimiter="\t"))
    products = {row["fits" + side]: row["sha" + side] for row in rows for side in ("A", "B")}

    def materialize(item):
        filename, digest = item
        if digest == "BLOCKED":
            return
        assert re.fullmatch(r"tess\d+-s\d+-\d+-\d+-s_lc\.fits", filename)
        file = opts.data / filename
        if not file.exists():
            url = f"https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F{filename}"
            with urllib.request.urlopen(url, timeout=60) as response:
                raw = response.read(12 * 1024 * 1024 + 1)
            if sha256(raw).hexdigest() != digest:
                raise ValueError(f"Unverified MAST content: {filename}")
            file.write_bytes(raw)
        if sha256(file.read_bytes()).hexdigest() != digest:
            raise ValueError(f"Unverified local FITS: {filename}")

    with ThreadPoolExecutor(4) as pool:
        list(pool.map(materialize, products.items()))
    source = ENGINE.read_text()
    i = source.index("data class SectorCheck")
    j = source.find("internal fun isolatedDipEpoch", i)
    with TemporaryDirectory() as dest:
        dest = Path(dest)
        engine = dest / "Engine.kt"
        engine.write_text(engine_slice(source) + source[i:len(source) if j == -1 else j] +
                          "\ntypealias TessFitsLightCurveEngine = Engine\n")
        jar = dest / "replay.jar"
        dependencies = ("TransitShape.kt", "PlanetHunterPolicy.kt", "HunterTceMatch.kt", "HunterResiduals.kt")
        subprocess.run([opts.kotlinc, engine, HERE / "PopulationReplay.kt",
                        *(ENGINE.with_name(f) for f in dependencies), "-include-runtime", "-d", jar],
                       check=True)
        subprocess.run(["java", "-Xmx1g", "-jar", jar, opts.data, manifest], check=True)


if __name__ == "__main__":
    main()
