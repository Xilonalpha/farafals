"""Finite, frozen MAST positive-host demo of unpromoted winning-trial evidence.

Run from repo root: python3 repair_audit/planet_hunter/replay-unpromoted.py OUT_DIR
Uses pinned original FITS, Kotlin numerical source slices and no published
ephemeris input. B contributes the time-span bound only, not a held-out test.
"""
import argparse
import concurrent.futures
import csv
import hashlib
from pathlib import Path
import subprocess
import sys
from urllib.parse import quote

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "residual_replay"))
from fap_method_pilot import ENGINE, engine_slice

ROSTER = ("Kepler-1031 b", "Kepler-785 b", "HAT-P-68 b", "K2-183 b")

def source():
    s = ENGINE.read_text(encoding="utf-8")
    a = s.index("    internal class FitsMemoryBudgetExceeded")
    b = s.index("    private class RosterCoverage", a)
    x = engine_slice(s)
    x = x.replace("import java.nio.*", "import java.io.IOException\nimport java.nio.*")
    x = x.replace("class Engine {\n", "class Engine {\n" + s[a:b])
    return x + s[s.index("data class SectorCheck"):s.index("internal fun isolatedDipEpoch")]

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("out", type=Path)
    parser.add_argument("--kotlinc", default="kotlinc")
    parser.add_argument("--java", default="java")
    parser.add_argument("--kotlin-stdlib", type=Path,
                        help="External runtime jar for an embedded Kotlin compiler.")
    args = parser.parse_args()
    root = args.out.resolve()
    root.mkdir(exist_ok=True, parents=True)
    with (HERE / "population-manifest.tsv").open(newline="", encoding="utf-8") as f:
        rows = {r["planet"]: r for r in csv.DictReader(f, delimiter="\t")}

    def download(job):
        row, side = job
        name, digest = row["fits" + side], row["sha" + side]
        assert Path(name).name == name
        target = root / name
        if not target.is_file():
            url = "https://mast.stsci.edu/api/v0.1/Download/file?uri=" + quote("mast:TESS/product/" + name, safe="")
            temp = target.with_suffix(".fits.download")
            subprocess.run(["curl", "--fail", "--silent", "--show-error", "--location",
                            "--proto", "=https", "--proto-redir", "=https", "--max-time", "40",
                            "--retry", "1", url, "-o", str(temp)], check=True)
            assert hashlib.sha256(temp.read_bytes()).hexdigest() == digest, name
            temp.replace(target)
        assert hashlib.sha256(target.read_bytes()).hexdigest() == digest, name
        return (row["planet"], side, row["tic"], row["sector" + side], name, digest)

    with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
        results = list(pool.map(download, ((rows[p], side) for p in ROSTER for side in "AB")))
    (root / "tested-products.tsv").write_text("\n".join("\t".join(r) for r in results) + "\n")
    slice_path = root / "Engine.kt"
    slice_path.write_text(source())
    jar = root / "unpromoted.jar"
    extras = [ENGINE.with_name(f"{s}.kt") for s in ("HunterResiduals", "HunterTceMatch", "PlanetHunterPolicy", "TransitShape")]
    if args.kotlin_stdlib:
        from os import pathsep
        stdlib = str(args.kotlin_stdlib.resolve(strict=True))
        compile_options = ["-no-stdlib", "-no-reflect", "-classpath", stdlib]
        launch = ["-cp", pathsep.join([str(jar), stdlib]), "com.synthesis.engine.xilon.UnpromotedTrialReplayKt"]
    else:
        compile_options = ["-include-runtime"]
        launch = ["-jar", str(jar)]
    subprocess.run([args.kotlinc, str(slice_path), str(HERE / "UnpromotedTrialReplay.kt"),
                    *map(str, extras), *compile_options, "-d", str(jar)], check=True)
    report = subprocess.check_output([args.java, "-Xmx750m", *launch, str(root)], text=True)
    (root / "real-replay.tsv").write_text(report)
    print(report, end="")

if __name__ == "__main__":
    main()
