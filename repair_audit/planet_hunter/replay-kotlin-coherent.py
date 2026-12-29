#!/usr/bin/env python3
"""Replay the Kotlin coherent shadow search on official MAST FITS."""
import argparse
from hashlib import sha256
from pathlib import Path
import subprocess
import re
import sys
from tempfile import TemporaryDirectory

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "residual_replay"))
from fap_method_pilot import ENGINE, engine_slice

import csv
def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("data", type=Path)
    parser.add_argument("--kotlinc", default="kotlinc")
    parser.add_argument("--manifest", type=Path, default=HERE / "kotlin-coherent-products.tsv")
    parser.add_argument("--tic", action="append", help="Limit replay to selected exact TICs")
    parser.add_argument("--self-test", action="store_true", help="Run deterministic synthetic checks instead of fetching FITS")
    parser.add_argument("--header", action="store_true")
    opts = parser.parse_args()
    if opts.self_test:
        source = ENGINE.read_text().split("data class RawFitsCadence(",1)[1].split("\ndata class BlsPeriodogramPoint",1)[0]
        with TemporaryDirectory() as dest:
            cadence = Path(dest) / "Cadence.kt"
            cadence.write_text("package com.synthesis.engine.xilon\n\ndata class RawFitsCadence(" + source)
            jar = Path(dest) / "self-test.jar"
            subprocess.run([opts.kotlinc,cadence,ENGINE.with_name("HunterCoherentShadow.kt"), HERE / "KotlinCoherentShadowSelfTest.kt","-include-runtime","-d",jar],check=True)
            subprocess.run(["java","-jar",jar],check=True)
        return
    with opts.manifest.open(newline="") as manifest:
        rows = [r for r in csv.DictReader(manifest, delimiter="\t") if not opts.tic or r["tic"] in opts.tic]
    if not rows:
        parser.error("No selected TIC is in the manifest")
    if len(rows) % 3:
        parser.error("Incomplete discovery/holdout triplet")
    triples = list(zip(rows[::3], rows[1::3], rows[2::3], strict=True))
    for group in triples:
        a, b, h = group
        if [r["role"] for r in group] != ["DISCOVERY_1", "DISCOVERY_2", "HOLDOUT"]:
            parser.error("Unexpected sector roles")
        if any(len({r[key] for r in group}) != 1 for key in ("tic", "cadence", "band", "durations")):
            parser.error("Mismatched discovery/holdout fields")
        if len({r["sector"] for r in group}) != 3:
            parser.error("Non-independent sectors")
    for row in rows:
        if not re.fullmatch(r"tess[0-9A-Za-z._-]+\.fits", row["file"]):
            parser.error("Unexpected archive filename")
        if not re.fullmatch(r"[a-f0-9]{64}", row["sha256"]):
            parser.error("Unexpected SHA-256 digest")
    if len({r["file"] for r in rows}) != len(rows):
        parser.error("Repeated FITS product")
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
        subprocess.run([opts.kotlinc, engine, HERE / "KotlinCoherentShadowReplay.kt", ENGINE.with_name("HunterCoherentShadow.kt"),
                        *(ENGINE.with_name(f) for f in dependencies), "-include-runtime", "-d", jar],
                       check=True)
        args = []
        for a, b, h in triples:
            args += [a["tic"],a["cadence"],a["band"],a["durations"],*[r["sector"] for r in (a,b,h)],
                     *[inputs[r["file"]] for r in (a,b,h)]]
        if opts.header:
            header = (HERE / "kotlin-coherent-results.tsv").read_text().splitlines()[0]
            print(header, flush=True)
        subprocess.run(["java", "-Xmx1g", "-jar", jar, *args], check=True)


if __name__ == "__main__":
    main()
