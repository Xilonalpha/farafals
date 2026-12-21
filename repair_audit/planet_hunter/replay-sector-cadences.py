#!/usr/bin/env python3
"""Identify two official S109 LC products with the production numeric FITS reader."""
from argparse import ArgumentParser
from hashlib import sha256
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "residual_replay"))
from fap_method_pilot import ENGINE, engine_slice

PRODUCTS = (
    ("tess2026277215959-s0109-0000000000590241-0311-s_lc.fits",
     "664f69890e86a6b23b5c543209289da05005c510bb15fcbe5739747e9f3413a9"),
    ("tess2026277215959-s0109-0000000000590241-0311-a_fast-lc.fits",
     "2fef4fa459f0d4f36b8a24b76e336aa1663c328e819fdd401f93c3a91acd88bc"),
)


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("data", type=Path)
    parser.add_argument("--kotlinc", default="kotlinc")
    opts = parser.parse_args()
    opts.data.mkdir(parents=True, exist_ok=True)
    inputs = []
    for name, digest in PRODUCTS:
        path = opts.data / name
        if not path.exists():
            temporary = path.with_suffix(".part")
            try:
                url = f"https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F{name}"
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
        inputs.append(path)
    source = ENGINE.read_text()
    i = source.index("data class SectorCheck")
    j = source.find("internal fun isolatedDipEpoch", i)
    with TemporaryDirectory() as work:
        work = Path(work)
        engine = work / "Engine.kt"
        engine.write_text(engine_slice(source) + source[i:len(source) if j == -1 else j] +
                          "\ntypealias TessFitsLightCurveEngine = Engine\n")
        jar = work / "replay.jar"
        dependencies = ("TransitShape.kt", "PlanetHunterPolicy.kt", "HunterTceMatch.kt", "HunterResiduals.kt")
        subprocess.run([opts.kotlinc, engine, HERE / "CadenceFitsReplay.kt",
                        *(ENGINE.with_name(f) for f in dependencies), "-include-runtime", "-d", jar],
                       check=True)
        subprocess.run(["java", "-Xmx384m", "-jar", jar, *inputs], check=True)


if __name__ == "__main__":
    main()
