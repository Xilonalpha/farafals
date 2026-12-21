"""Materialize provenance-pinned Hunter FITS; replay the same checks as Android."""
import argparse
import hashlib
from pathlib import Path
import subprocess
import sys
import urllib.request
from tempfile import TemporaryDirectory
from concurrent.futures import ThreadPoolExecutor

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent.parent
sys.path.insert(0, str(HERE.parent / "residual_replay"))
from fap_method_pilot import ENGINE, engine_slice

PRODUCTS = {
    "tess2020186164531-s0027-0000000410153553-0189-s_lc.fits": "f9e90d1ae6fa725b8701ae4d40b8a686c7eb70ef44d6a4c68fa924b69f2622ce",
    "tess2020212050318-s0028-0000000410153553-0190-s_lc.fits": "b946f5c144ba27f2c9cab8a5132d6f77047b508d9a2b986a36d9895947f416f3",
    "tess2019112060037-s0011-0000000307210830-0143-s_lc.fits": "00e2770b10decdc5a58b6d091eae35ec4c07cf1b710c0f510de6de715ae03bfd",
    "tess2019140104343-s0012-0000000307210830-0144-s_lc.fits": "371f78fb988ed811c84dd5eefcb2a9efebab3a68aa2ff63f7c72393cac7b4edb",
    "tess2018263035959-s0003-0000000259377017-0123-s_lc.fits": "edaa0de029f6fde3d045352887ef1a2950bb9b38fc18075066c81d7638feb695",
    "tess2018292075959-s0004-0000000259377017-0124-s_lc.fits": "09f1e69d89dce001e447fbc509b9453f033b2428d183add334b43b93dbc8c93b",
    "tess2018319095959-s0005-0000000259377017-0125-s_lc.fits": "739250df0d1ccda4304e01213f1f0f53c24603e3e223ff646157b6721665a9d5",
    "tess2020266004630-s0030-0000000259377017-0195-s_lc.fits": "375c0a8330a7514bdf42bbbaa367820f2c06322e709fe62e7901b92838b04c81",

    "tess2018234235059-s0002-0000000307210830-0121-s_lc.fits": "516d3ee2210ba33214026ac1255d06e112723c6053f5a33872f457b0526ba8d4",
    "tess2025258001959-s0097-0000000231717326-0294-s_lc.fits": "61a13ceec87a798672226313b6d3cec7ac5ccde678fe853cc06d91db75eb1ad1",
    "tess2025312202959-s0098-0000000231717326-0298-s_lc.fits": "0c1ce476ab35198f76d8ca942db0062d24d03e47ea69fde45e12893440b01275",
    "tess2025258001959-s0097-0000000259377017-0294-s_lc.fits": "df9060a10df871b739cbe85e32664d163b809668199d91b81043fd802467e61a",
    "tess2025312202959-s0098-0000000259377017-0298-s_lc.fits": "c2409020fcc0f7b0f392be5223e1da6574a075dd1f3a224f669d1dc5d1883ace",
    "tess2019058134432-s0009-0000000307210830-0139-s_lc.fits": "efb5a40d583697a8c5cfaca858aa3030efbeaedd42f88eb8553c80aa72a96c38",
    "tess2019085135100-s0010-0000000307210830-0140-s_lc.fits": "3ec2289984679e73488674a76310e041b8c1e9108af062780236794801649418",
}
p = argparse.ArgumentParser(description=__doc__)
p.add_argument("out", type=Path)
p.add_argument("--kotlinc", default="kotlinc")
p.add_argument("--prepare-only", action="store_true")
a = p.parse_args()
out = a.out.resolve()
out.mkdir(parents=True, exist_ok=True)

def get(item):
    name, expected = item
    path = out / name
    if not path.exists():
        url = f"https://mast.stsci.edu/api/v0.1/Download/file?uri=mast:TESS/product/{name}"
        with urllib.request.urlopen(url, timeout=60) as response:
            data = response.read(10 * 1024 * 1024 + 1)
        if hashlib.sha256(data).hexdigest() != expected:
            raise ValueError(f"Unverified MAST content: {name}")
        path.write_bytes(data)
    if hashlib.sha256(path.read_bytes()).hexdigest() != expected:
        raise ValueError(f"Unexpected local FITS digest: {name}")

with ThreadPoolExecutor(max_workers=3) as pool:
    list(pool.map(get, PRODUCTS.items()))

if not a.prepare_only:
    raw = ENGINE.read_text()
    i = raw.index("data class SectorCheck")
    j = raw.find("internal fun isolatedDipEpoch", i)
    with TemporaryDirectory() as td:
        d = Path(td)
        (d / "Engine.kt").write_text(engine_slice(raw) + raw[i:len(raw) if j == -1 else j])
        (d / "Main.kt").write_text("""package com.synthesis.engine.xilon
import java.io.File
typealias TessFitsLightCurveEngine = Engine
fun main(args: Array<String>) {
    val engine = Engine()
    HunterResidualRegression.cases.forEach { f ->
        HunterResidualRegression.check(engine, f, { File(args.single(), it).readBytes() }, ::println)
    }
    HunterResidualRegression.positiveL9859(engine, { File(args.single(), it).readBytes() }, ::println)
    HunterResidualRegression.injectedControls(engine, ::println)
    HunterBlindWideRegression.positive(engine, { File(args.single(), it).readBytes() }, ::println)
    HunterBlindWideRegression.overEightChallenge(engine, { File(args.single(), it).readBytes() }, ::println)
    HunterBlindWideRegression.shortBandChallenge(engine, { File(args.single(), it).readBytes() }, ::println)
}
""")
        harness = ROOT / "app/src/androidTest/java/com/synthesis/engine/xilon/HunterResidualRegression.kt"
        jar = d / "replay.jar"
        subprocess.run([a.kotlinc, d / "Engine.kt", d / "Main.kt", harness, harness.with_name("HunterBlindWideRegression.kt"),
                        *(ENGINE.with_name(f) for f in ("TransitShape.kt", "PlanetHunterPolicy.kt", "HunterTceMatch.kt",
                                                       "HunterResiduals.kt")),
                        "-include-runtime", "-d", jar], cwd=ROOT, check=True)
        subprocess.run(["java", "-Xmx1400m", "-jar", jar, out], check=True)
