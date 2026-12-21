#!/usr/bin/env python3
"""Replay the discovery-only orbital refiner on official MAST FITS."""
import argparse
from hashlib import sha256
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "residual_replay"))
from fap_method_pilot import ENGINE, engine_slice

import csv
with (HERE / "multisector-orbit-products.tsv").open() as manifest:
    ROWS = list(csv.DictReader(manifest, delimiter="\t"))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("data", type=Path)
    parser.add_argument("--kotlinc", default="kotlinc")
    parser.add_argument("--tic", action="append", help="Limit replay to selected exact TICs")
    parser.add_argument("--self-test", action="store_true", help="Run deterministic synthetic checks instead of fetching FITS")
    opts = parser.parse_args()
    if opts.self_test:
        source = ENGINE.read_text().split("data class RawFitsCadence(",1)[1].split("\ndata class BlsPeriodogramPoint",1)[0]
        with TemporaryDirectory() as dest:
            cadence = Path(dest) / "Cadence.kt"
            cadence.write_text("package com.synthesis.engine.xilon\n\ndata class RawFitsCadence(" + source)
            jar = Path(dest) / "self-test.jar"
            subprocess.run([opts.kotlinc,cadence,HERE / "DiscoveryOrbitRefinement.kt",
                            HERE / "MultisectorOrbitRefinement.kt",HERE / "MultisectorOrbitSelfTest.kt","-include-runtime","-d",jar],check=True)
            subprocess.run(["java","-jar",jar],check=True)
        return
    rows = [r for r in ROWS if (not opts.tic or r["tic"] in opts.tic)]
    if not rows:
        parser.error("No selected TIC is in the manifest")
    products = {r["file"]:r["sha256"] for r in rows}
    opts.data.mkdir(parents=True, exist_ok=True)
    inputs = {}
    for name, digest in products.items():
        path = opts.data / name
        if not path.exists():
            url = f"https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F{name}"
            temporary = path.with_suffix(".part")
            try:
                subprocess.run(["curl", "--proto", "=https", "--proto-redir", "=https", "--fail", "--silent",
                                "--show-error", "--location", "--max-redirs", "2", "--retry", "2",
                                "--max-time", "75", "--max-filesize", str(18 * 1024 * 1024),
                                url, "-o", temporary], check=True)
                if sha256(temporary.read_bytes()).hexdigest() != digest:
                    raise ValueError(f"Unverified MAST content: {name}")
                temporary.replace(path)
            finally:
                temporary.unlink(missing_ok=True)
        if sha256(path.read_bytes()).hexdigest() != digest:
            raise ValueError(f"Unverified local FITS: {name}")
        inputs[name] = path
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
        subprocess.run([opts.kotlinc, engine, HERE / "MultisectorOrbitReplay.kt", HERE / "DiscoveryOrbitRefinement.kt", HERE / "MultisectorOrbitRefinement.kt",
                        *(ENGINE.with_name(f) for f in dependencies), "-include-runtime", "-d", jar],
                       check=True)
        args = []
        for a,b,h in zip(rows[::3],rows[1::3],rows[2::3],strict=True):
            for key in ("tic","cadence","band"):
                if not a[key]==b[key]==h[key]:
                    raise ValueError(f"Unmatched discovery and holdout: {key}")
            if len({a["sector"],b["sector"],h["sector"]})!=3:
                raise ValueError("Non-independent sectors")
            if [r["role"] for r in (a,b,h)]!=["DISCOVERY_1","DISCOVERY_2","HOLDOUT"]:
                raise ValueError("Unexpected sector roles")
            args += [a["tic"],a["cadence"],a["band"],*[r["sector"] for r in (a,b,h)],
                     *[inputs[r["file"]] for r in (a,b,h)]]
        subprocess.run(["java", "-Xmx1g", "-jar", jar, *args], check=True)


if __name__ == "__main__":
    main()
