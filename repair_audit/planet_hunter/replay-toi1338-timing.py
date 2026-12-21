#!/usr/bin/env python3
"""Replay the TOI-1338 b frozen circumbinary timing benchmark on official MAST FITS."""
import argparse
import json
from hashlib import sha256
from pathlib import Path
import subprocess
import sys
import urllib.request
from tempfile import TemporaryDirectory

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "residual_replay"))
from fap_method_pilot import ENGINE, engine_slice
from toi1338_cartesian import benchmark

PRODUCTS = {
    "tess2018349182500-s0006-0000000260128333-0126-s_lc.fits":
        "38fdf794ba34525b51247925636dfe3e40478b07f2408b9423bf5587296f6755",
    "tess2019085135100-s0010-0000000260128333-0140-s_lc.fits":
        "0ac714eddbfc79c7cdeea1ca3944a86ddfc9b3157faafba60c1b1f4eedf0241f",
    "tess2020186164531-s0027-0000000260128333-0189-s_lc.fits":
        "167b2a9386d7c17a3698b4ae73010d5cb872b4d10285b3aed86065f712fdbf68",
}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("data", type=Path)
    parser.add_argument("--kotlinc", default="kotlinc")
    parser.add_argument("--ias15-report", type=Path, help="Reuse computed centers from the separate frozen IAS15 solver check")
    opts = parser.parse_args()
    if opts.ias15_report is None:
        timings = benchmark()
    else:
        report = json.loads(opts.ias15_report.read_text())
        if report["engine"] != "REBOUND 4.4.11" or report["commit"] != "1509463f3e5802807e69dfd7db23ff4309c56909":
            raise ValueError("Unexpected upstream IAS15 version")
        section = report["toi1338"]
        all_centers = section["btjd"]
        if len(all_centers) != 8 or section["max_dop853_difference_seconds"] > 1:
            raise ValueError("Unverified IAS15 center inventory")
        timings = [all_centers[i] for i in (1, 2, 7)]
        for t, (a, b) in zip(timings, ((1483,1485),(1578,1580),(2048,2051)), strict=True):
            if not a <= t <= b:
                raise ValueError("Unexpected frozen TOI-1338 observation epoch")
        print("IAS15 frozen centers; post-hoc check remains separate:", *timings, flush=True)
    opts.data.mkdir(parents=True, exist_ok=True)
    inputs = []
    for name, digest in PRODUCTS.items():
        path = opts.data / name
        if not path.exists():
            url = f"https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F{name}"
            with urllib.request.urlopen(url, timeout=60) as response:
                data = response.read(10 * 1024 * 1024 + 1)
            if sha256(data).hexdigest() != digest:
                raise ValueError(f"Unverified MAST content: {name}")
            path.write_bytes(data)
        if sha256(path.read_bytes()).hexdigest() != digest:
            raise ValueError(f"Unverified local FITS: {name}")
        inputs.append(path)
    source = ENGINE.read_text()
    i = source.index("data class SectorCheck")
    j = source.find("internal fun isolatedDipEpoch", i)
    with TemporaryDirectory() as dest:
        dest = Path(dest)
        engine = dest / "Engine.kt"
        engine.write_text(engine_slice(source) + source[i:len(source) if j == -1 else j] +
                          "\ntypealias TessFitsLightCurveEngine = Engine\n")
        jar = dest / "replay.jar"
        dependencies = ("TransitShape.kt",)
        subprocess.run([opts.kotlinc, engine, HERE / "Toi1338TimingReplay.kt",
                        *(ENGINE.with_name(f) for f in dependencies), "-include-runtime", "-d", jar],
                       check=True)
        subprocess.run(["java", "-Xmx1g", "-jar", jar, *inputs, *map(str, timings)], check=True)


if __name__ == "__main__":
    main()
