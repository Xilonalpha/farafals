#!/usr/bin/env python3
"""Replay the TOI-6255 b separated-sector diagnostic on official MAST FITS."""
import argparse
from hashlib import sha256
from pathlib import Path
import subprocess
import sys
import urllib.request
from tempfile import TemporaryDirectory

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "residual_replay"))
from fap_method_pilot import ENGINE, engine_slice

PRODUCTS = {
    "tess2019253231442-s0016-0000000261135533-0152-s_lc.fits":
        "42716287e6aa0e8f25e444184eaf12dc5f43b996c1ebaff17c6fbda53d5142d9",
    "tess2022244194134-s0056-0000000261135533-0243-s_lc.fits":
        "9df3f7223b431b53fb453c6d9021180576b512fc7978c1b3ad087203e11edfa3",
}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("data", type=Path)
    parser.add_argument("--kotlinc", default="kotlinc")
    opts = parser.parse_args()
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
        subprocess.run([opts.kotlinc, engine, HERE / "Toi6255BlindReplay.kt",
                        *(ENGINE.with_name(f) for f in dependencies), "-include-runtime", "-d", jar],
                       check=True)
        subprocess.run(["java", "-Xmx1g", "-jar", jar, *inputs, "0.23818244"], check=True)


if __name__ == "__main__":
    main()
