"""Reproduce the pinned native-cadence FFI pilot using the Kotlin numerical slice.

From repository root: python3 repair_audit/planet_hunter/replay-ffi-cadence.py OUT
Production Android selection, promotion and FAP are unchanged.
"""
import argparse
import concurrent.futures
import csv
import hashlib
import json
from xml.etree import ElementTree as ET
from pathlib import Path
import runpy
import subprocess
from urllib.parse import urlparse

HERE = Path(__file__).resolve().parent
ENGINE = Path("app/src/main/java/com/synthesis/engine/xilon/TessFitsLightCurveEngine.kt")

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("out", type=Path)
    parser.add_argument("--kotlinc", default="kotlinc")
    parser.add_argument("--java", default="java")
    parser.add_argument("--kotlin-stdlib", type=Path)
    a = parser.parse_args()
    root = a.out.resolve()
    data = root / "data"
    data.mkdir(exist_ok=True, parents=True)
    manifest = HERE / "ffi-cadence-manifest.tsv"
    with manifest.open(newline="", encoding="utf-8") as f:
        rows = list(csv.DictReader(f, delimiter="\t"))
    assert len(rows) == 12 and len({(r["tic"], r["sector"]) for r in rows}) == 12
    listings = json.loads((HERE / "ffi-cadence-listings.json").read_text(encoding="utf-8"))
    ns = "{http://s3.amazonaws.com/doc/2006-03-01/}"
    for r in rows:
        snapshot = listings[r["tic"] + "/" + r["sector"]]
        assert hashlib.sha256(snapshot.encode("utf-8")).hexdigest() == r["listingSha256"]
        xml = ET.fromstring(snapshot)
        assert xml.findtext(ns + "Name") == "stpubdata" and xml.findtext(ns + "IsTruncated") == "false"
        prefix = xml.findtext(ns + "Prefix")
        from urllib.parse import parse_qs
        assert parse_qs(urlparse(r["listingUrl"]).query)["prefix"] == [prefix]
        filenames = [x.findtext(ns + "Key") for x in xml.findall(ns + "Contents")]
        science = [x for x in filenames if x and x.startswith(prefix) and x.endswith("_lc.fits")]
        if r["status"] == "FITS":
            assert len(science) == 1 and urlparse(r["source"]).path == "/" + science[0]
        else:
            assert r["status"] == "N_0" and not science

    def fetch(row):
        if row["status"] != "FITS":
            return  # Historical missing rows are not replaced post hoc.
        basename = row["file"]
        assert Path(basename).name == basename and basename.endswith("_lc.fits")
        url = urlparse(row["source"])
        assert url.scheme == "https" and url.netloc == "stpubdata.s3.amazonaws.com"
        assert url.path.startswith("/mast/hlsp/tess-spoc/") and url.path.endswith("/" + basename)
        p = data / basename
        if not p.is_file():
            tmp = p.with_suffix(".fits.download")
            subprocess.run(["curl", "-fLsS", "--max-time", "40", "--retry", "1",
                            "--proto", "=https", "--proto-redir", "=https", row["source"],
                            "-o", str(tmp)], check=True)
            assert tmp.stat().st_size == int(row["size"])
            assert hashlib.sha256(tmp.read_bytes()).hexdigest() == row["sha256"]
            tmp.replace(p)
        assert p.stat().st_size == int(row["size"])
        assert hashlib.sha256(p.read_bytes()).hexdigest() == row["sha256"]

    targeted = HERE / "ffi-targeted-match-manifest.tsv"
    with targeted.open(newline="", encoding="utf-8") as f:
        targeted_rows = list(csv.DictReader(f, delimiter="\t"))
    assert {(r["TIC"],r["sector"],r["cadenceS"]) for r in targeted_rows} == {
        ("261136679", sector, cadence) for sector in ("27","28") for cadence in ("20","120")
    } and len(targeted_rows) == 4
    def fetch_targeted(row):
        from urllib.parse import parse_qs
        name = row["file"]
        u = urlparse(row["source"])
        assert Path(name).name == name and name.endswith(".fits")
        assert u.scheme == "https" and u.netloc == "mast.stsci.edu"
        assert u.path == "/api/v0.1/Download/file" and parse_qs(u.query) == {"uri":["mast:TESS/product/" + name]}
        f = data / name
        if not f.is_file():
            tmp = f.with_suffix(".fits.download")
            subprocess.run(["curl", "-fLsS", "--max-time", "50", "--retry", "1",
                            "--proto", "=https", "--proto-redir", "=https", row["source"],
                            "-o", str(tmp)], check=True)
            assert tmp.stat().st_size == int(row["size"])
            assert hashlib.sha256(tmp.read_bytes()).hexdigest() == row["sha256"]
            tmp.replace(f)
        assert f.stat().st_size == int(row["size"])
        assert hashlib.sha256(f.read_bytes()).hexdigest() == row["sha256"]
    with concurrent.futures.ThreadPoolExecutor(max_workers=4) as executor:
        list(executor.map(fetch, rows))
        list(executor.map(fetch_targeted, targeted_rows))
    source = runpy.run_path(str(HERE / "replay-unpromoted.py"))["source"]
    sx = root / "Engine.kt"
    sx.write_text(source(), encoding="utf-8")
    jar = root / "ffi.jar"
    if a.kotlin_stdlib:
        from os import pathsep
        lib = str(a.kotlin_stdlib.resolve(strict=True))
        flags = ["-no-stdlib", "-no-reflect", "-classpath", lib]
        launch = ["-cp", pathsep.join([str(jar),lib]), "com.synthesis.engine.xilon.FfiCadenceReplayKt"]
    else:
        flags = ["-include-runtime"]
        launch = ["-jar", str(jar)]
    extras = [ENGINE.with_name(f"{s}.kt") for s in ("HunterResiduals", "HunterTceMatch", "PlanetHunterPolicy", "TransitShape")]
    subprocess.run([a.kotlinc, *flags, "-d", str(jar), str(sx), str(HERE / "FfiCadenceReplay.kt"),
                    *map(str, extras)], check=True)
    out = subprocess.check_output([a.java, "-Xmx720m", *launch, str(data), str(manifest), str(targeted)], text=True)
    (root / "ffi-cadence-results.tsv").write_text(out, encoding="utf-8")
    assert out == (HERE / "ffi-cadence-results.tsv").read_text(encoding="utf-8")
    print(out, end="")

if __name__ == "__main__":
    main()
