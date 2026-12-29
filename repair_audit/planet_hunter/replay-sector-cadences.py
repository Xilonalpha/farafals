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

PI_MEN = (
    ("tess2020186164531-s0027-0000000261136679-0189-a_fast-lc.fits",
     "fdf46524be35944ca2537b38f2f676e75300e9f8c0bed6bf0f6bcef84e7139ae"),
    ("tess2020212050318-s0028-0000000261136679-0190-a_fast-lc.fits",
     "62b9c1d25b3c308e5d1789cd034561f1537cb6e3db38a934af69fc5d948391b9"),
    ("tess2020186164531-s0027-0000000261136679-0189-s_lc.fits",
     "af73b86bf85138b9875ef7f410edd1cc96458b0924e0f480ff24958925679e60"),
    ("tess2020212050318-s0028-0000000261136679-0190-s_lc.fits",
     "7578fb9b3211b6152943982f66c0588a70b160db238e836f1513e2ef59fa1033"),
)

LHS3844 = (
    ("tess2026060005000-s0101-0000000410153553-0303-a_fast-lc.fits",
     "f008c8dbc722162306617c1db44a2961ac73fa701c112349fa78f4a7c5c3e8a9"),
    ("tess2026086090000-s0102-0000000410153553-0304-a_fast-lc.fits",
     "443d298c37c63abec5f7b50e534e3addd21c0ce474ac4b885ccc723822e62d50"),
    ("tess2026060005000-s0101-0000000410153553-0303-s_lc.fits",
     "cf1966f87776d3f955ed2f27bd9697c4775903dfffe900974d956d078c83a9fc"),
    ("tess2026086090000-s0102-0000000410153553-0304-s_lc.fits",
     "23245ef9e5bbf1e56dbd9b1139b3c290da3ecad114597c27a6b3576af1f57650"),
)


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("data", type=Path)
    parser.add_argument("--kotlinc", default="kotlinc")
    profile = parser.add_mutually_exclusive_group()
    profile.add_argument("--pi-mensae", action="store_true", help="native-cadence research replay on two sectors")
    profile.add_argument("--lhs3844", action="store_true", help="short-period native-cadence research replay on two sectors")
    opts = parser.parse_args()
    opts.data.mkdir(parents=True, exist_ok=True)
    inputs = []
    mode = "pi-mensae" if opts.pi_mensae else "lhs3844" if opts.lhs3844 else None
    for name, digest in (PI_MEN if opts.pi_mensae else LHS3844 if opts.lhs3844 else PRODUCTS):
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
        masked = work / "HunterMaskedHoldout.kt"
        masked.write_text(ENGINE.with_name("HunterMaskedHoldout.kt").read_text().replace(
            "TessFitsLightCurveEngine.CenteredMedianWindow", "Engine.CenteredMedianWindow"))
        subprocess.run([opts.kotlinc, engine, HERE / ("NativeCadenceTransitReplay.kt" if mode else "CadenceFitsReplay.kt"),
                        *(ENGINE.with_name(f) for f in dependencies), masked, "-include-runtime", "-d", jar],
                       check=True)
        subprocess.run(["java", "-Xmx384m", "-jar", jar, *([mode] if mode else []), *inputs], check=True)


if __name__ == "__main__":
    main()
