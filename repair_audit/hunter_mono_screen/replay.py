#!/usr/bin/env python3
"""Replay source-sliced production FITS parsing, native detrending, mono screen and receipt."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess
import sys
import tempfile
from urllib.parse import quote

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "residual_replay"))
from fap_method_pilot import ENGINE, engine_slice

PRODUCTS = [
    (141488193, 53, "tess2022164095748-s0053-0000000141488193-0226-s_lc.fits",
        "27a09b8db4852d427f16c86205bc6c07a959feff6f54b822014154c76cfd6844"),
    (298663873, 19, "tess2019331140908-s0019-0000000298663873-0164-s_lc.fits",
        "c104ba8140e502711f6cce35a4832045609283d88498fe137e89f0ea5786b8ad"),
    (110996418, 46, "tess2021336043614-s0046-0000000110996418-0217-s_lc.fits",
        "939adcf57af0bd9b8ca1a1e4adbf5f467e871138d4bf19e74142c8d0e32072f0"),
    (53847727, 17, "tess2019279210107-s0017-0000000053847727-0161-s_lc.fits",
        "cda56b7c4eb238ba3b052749d4bad557f5965bd288955d299a0406410e21bf14"),
]
APP = Path("app/src/main/java/com/synthesis")
TESTS = Path("app/src/test/java/com/synthesis/service/worker")
ML = "internal fun isolatedDipEpoch"

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("data", type=Path)
    parser.add_argument("--kotlinc", default="kotlinc")
    parser.add_argument("--classpath", required=True, help="JUnit, Hamcrest, Gson, org.json jars")
    args = parser.parse_args()
    args.data.mkdir(parents=True, exist_ok=True)
    records = []
    for tic, sector, filename, sha in PRODUCTS:
        path = args.data / filename
        url = "https://mast.stsci.edu/api/v0.1/Download/file/?uri=" + quote("mast:TESS/product/" + filename, safe="")
        if not path.exists():
            subprocess.run(["curl", "--proto", "=https", "-fsSL", "--max-time", "75", url, "-o", str(path)], check=True)
        if hashlib.sha256(path.read_bytes()).hexdigest() != sha:
            raise ValueError(f"{filename}: digest mismatch")
        records.append([str(tic), str(sector), filename, url, sha, str(path.absolute())])
    source = ENGINE.read_text()
    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)
        unit = tmp / "Engine.kt"
        unit.write_text(engine_slice(source) + source[source.index(ML):])
        receipt = APP / "service/worker/HunterMonoReceipt.kt"
        export = APP / "service/worker/PlanetHunterEvidenceExport.kt"
        entry = HERE / "RealMonoReplay.kt"
        jar = tmp / "mono.jar"
        subprocess.run([args.kotlinc, "-cp", args.classpath, "-include-runtime", "-d", str(jar),
                        *map(str, (unit, ENGINE.with_name("TransitShape.kt"), receipt, export, APP / "service/worker/HunterTargetOutcomeReceipt.kt", APP / "AppBuildIdentity.kt", HERE.parent / "StandaloneUnknownBuildConfig.kt", entry,
                                  TESTS / "HunterMonoScienceTest.kt", TESTS / "HunterMonoEvidenceTest.kt"))], check=True)
        cp = str(jar) + ":" + args.classpath
        subprocess.run(["java", "-cp", cp, "org.junit.runner.JUnitCore",
                        "com.synthesis.service.worker.HunterMonoScienceTest",
                        "com.synthesis.service.worker.HunterMonoEvidenceTest"], check=True)
        replay = subprocess.run(["java", "-Xmx850m", "-cp", cp, "com.synthesis.engine.xilon.RealMonoReplayKt"],
                                check=True, text=True, capture_output=True,
                                input="".join("\t".join(r) + "\n" for r in records))
    result = {"scope": "Native-cadence Kotlin production source slices and exact mono receipt factory; no Android runtime or FAP",
              "sourceSha256": hashlib.sha256(source.encode()).hexdigest(),
              "products": [json.loads(line) for line in replay.stdout.splitlines()]}
    print(json.dumps(result, indent=2))
    (args.data / "mono-replay.json").write_text(json.dumps(result, indent=2)+"\n")

if __name__ == "__main__":
    main()
