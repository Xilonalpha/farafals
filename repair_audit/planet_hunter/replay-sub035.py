#!/usr/bin/env python3
"""Replay a blind sub-0.35-day BLS diagnostic on official MAST FITS."""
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
    "tess2024085201119-s0077-0000000372207328-0272-s_lc.fits":
        "cac95ebd8524a1af58a375b459d28d6dc67e8ad20e1faa174feaad8f0996225a",
    "tess2024114025118-s0078-0000000372207328-0273-s_lc.fits":
        "dbb786f3e9cbea74251dee9a7650b895ba77cc3689626c20dd4ab095cd978fdb",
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
        dependencies = ("TransitShape.kt", "PlanetHunterPolicy.kt", "HunterTceMatch.kt", "HunterResiduals.kt")
        subprocess.run([opts.kotlinc, engine, HERE / "Sub035Replay.kt",
                        *(ENGINE.with_name(f) for f in dependencies), "-include-runtime", "-d", jar],
                       check=True)
        subprocess.run(["java", "-Xmx1g", "-jar", jar, *inputs], check=True)


if __name__ == "__main__":
    main()
