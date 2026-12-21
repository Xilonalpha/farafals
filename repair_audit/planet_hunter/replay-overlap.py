#!/usr/bin/env python3
"""Replay known-phase overlapping injections on authentic held-out observations."""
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
    "tess2025071122000-s0090-0000000335590096-0287-s_lc.fits":
        "c03dab546f5662be9af0ce1eac7a519ca6c80695286af6da0e28b942ee499de2",
    "tess2025099153000-s0091-0000000335590096-0288-s_lc.fits":
        "c116e2aa5d49fff5b4ce8a53b9070751d47e6f5fc669d5dcf34396062f12a672",
    "tess2026221103959-s0107-0000000046432937-0309-s_lc.fits":
        "1211f6dd7d699905438739308ad3b02e66fd7bbfabb819316ca9ab34343d2c82",
    "tess2026250081459-s0108-0000000046432937-0310-s_lc.fits":
        "3612b1d212768418294fd167b08a5fc35ea3e165f0c24425e49a52003dcd6aec",
}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("data", type=Path)
    parser.add_argument("--kotlinc", default="kotlinc")
    parser.add_argument("--correlated", action="store_true", help="pre-detrending fixed-template GLS diagnostic")
    parser.add_argument("--calibrated", action="store_true", help="learn an OU kernel on discovery-only observations")
    opts = parser.parse_args()
    if opts.calibrated and opts.correlated:
        parser.error("Choose either --calibrated or --correlated")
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
        dependencies = ("TransitShape.kt", "PlanetHunterPolicy.kt", "HunterTceMatch.kt", "HunterResiduals.kt", "HunterJointTransitDiagnostic.kt", "HunterCorrelatedTransitDiagnostic.kt")
        runner = ("CalibratedCorrelatedNoiseReplay.kt" if opts.calibrated else
                  "CorrelatedNoiseReplay.kt" if opts.correlated else "OverlapReplay.kt")
        study_files = [HERE / "DiscoveryOuCalibration.kt"] if opts.calibrated else []
        subprocess.run([opts.kotlinc, engine, HERE / runner, *study_files,
                        *(ENGINE.with_name(f) for f in dependencies), "-include-runtime", "-d", jar],
                       check=True)
        subprocess.run(["java", "-Xmx1g", "-jar", jar, *inputs], check=True)


if __name__ == "__main__":
    main()
