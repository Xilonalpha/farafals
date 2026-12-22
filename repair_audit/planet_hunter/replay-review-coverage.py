"""Reproduce the fixed Hunter numerical before/after panel; never promotes a candidate."""
import argparse
import concurrent.futures
import csv
import hashlib
import math
from pathlib import Path
import runpy
import subprocess
from urllib.parse import parse_qs, urlparse

HERE = Path(__file__).resolve().parent
ENGINE = Path("app/src/main/java/com/synthesis/engine/xilon/TessFitsLightCurveEngine.kt")

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("out", type=Path)
    parser.add_argument("--kotlinc", default="kotlinc")
    parser.add_argument("--java", default="java")
    parser.add_argument("--kotlin-stdlib", type=Path)
    parser.add_argument("--ultra", action="store_true")
    a = parser.parse_args()
    root = a.out.resolve()
    data = root / "data"
    data.mkdir(exist_ok=True, parents=True)
    inputs = [HERE / "review-coverage-products.tsv",HERE / "short-review-products.tsv"]
    if a.ultra: inputs.append(HERE / "ultra-products.tsv")
    roster = []
    for path in inputs:
        with path.open(newline="", encoding="utf-8") as f:
            roster += list(csv.DictReader(f, delimiter="\t"))
    assert len(roster) == (14 if a.ultra else 10) and len({(r["TIC"],r["sector"]) for r in roster}) == len(roster)
    def fetch(row):
        if row["status"] != "FITS":
            return
        name = row["file"]
        u = urlparse(row["product_url"])
        assert Path(name).name == name and name.endswith(".fits") and u.scheme == "https"
        assert u.netloc == "mast.stsci.edu" and u.path == "/api/v0.1/Download/file"
        assert parse_qs(u.query) == {"uri":["mast:TESS/product/" + name]}
        f = data / name
        if not f.is_file():
            tmp = f.with_suffix(".fits.download")
            subprocess.run(["curl","-fLsS","--max-time","60","--retry","1","--proto","=https",
                            "--proto-redir","=https",row["product_url"],"-o",str(tmp)],check=True)
            assert hashlib.sha256(tmp.read_bytes()).hexdigest() == row["sha256"]
            tmp.replace(f)
        assert hashlib.sha256(f.read_bytes()).hexdigest() == row["sha256"]

    with concurrent.futures.ThreadPoolExecutor(max_workers=4) as executor:
        list(executor.map(fetch, roster))
    source = runpy.run_path(str(HERE / "replay-unpromoted.py"))["source"]
    sx = root / "Engine.kt"
    sx.write_text(source(), encoding="utf-8")
    jar = root / "shadow.jar"
    if a.kotlin_stdlib:
        from os import pathsep
        lib = str(a.kotlin_stdlib.resolve(strict=True))
        flags = ["-no-stdlib", "-no-reflect", "-classpath", lib]
        launch = ["-cp", pathsep.join([str(jar),lib]), "com.synthesis.engine.xilon.ShadowRegionReplayKt"]
    else:
        flags = ["-include-runtime"]
        launch = ["-jar", str(jar)]
    extras = [ENGINE.with_name(f"{s}.kt") for s in ("HunterResiduals", "HunterTceMatch", "PlanetHunterPolicy", "TransitShape")]
    subprocess.run([a.kotlinc, *flags, "-d", str(jar), str(sx), str(HERE / "ShadowRegionReplay.kt"),*map(str, extras)],check=True)
    if a.ultra:
        result = subprocess.check_output([a.java,"-Xmx600m",*launch,str(data),str(inputs[-1]),"ULTRA"],text=True)
        (root/"ultra-results.tsv").write_text(result,encoding="utf-8")
        print(result,flush=True)
        adaptive = subprocess.check_output([a.java,"-Xmx600m",*launch,str(data),str(inputs[0]),"ADAPTIVE"],text=True)
        (root/"adaptive-results.tsv").write_text(adaptive,encoding="utf-8")
        for filename in ("ultra-results.tsv","adaptive-results.tsv"):
            oracle = HERE/filename
            if oracle.exists():
                assert (root/filename).read_bytes() == oracle.read_bytes(), filename
    for (input_, path, mode) in zip(inputs, ("review-coverage-results.tsv","short-review-results.tsv"), ([],["SHORT"])):
        out = subprocess.check_output([a.java,"-Xmx600m",*launch,str(data),str(input_),*mode],text=True)
        (root/path).write_text(out,encoding="utf-8")
        expected = (HERE/path).read_text(encoding="utf-8")
        if out != expected:
            # Oracle across supported JVMs: categorical decisions and coverage
            # counts must be exact; allow only floating-point roundoff.
            got, old = [list(csv.reader(q.splitlines(), delimiter="\t")) for q in (out,expected)]
            assert len(got) == len(old), path
            for r, e in zip(got,old):
                assert len(r) == len(e), (r,e)
                for j,(x,y) in enumerate(zip(r,e)):
                    if x == y:
                        continue
                    assert r[0] == e[0] == "TRIAL" and j in range(5,10) and x != "NA" and y != "NA", (r,e)
                    assert math.isclose(float(x),float(y),rel_tol=1e-10,abs_tol=1e-11), (r,e)
        print(path,"exact" if out == expected else "numerically equivalent",hashlib.sha256(out.encode()).hexdigest())
if __name__ == "__main__":
    main()
