"""Download and replay the four original MAST SPOC FITS on the production Kotlin kernel."""
import argparse
import hashlib
from pathlib import Path
import subprocess
import sys
import urllib.request
from tempfile import TemporaryDirectory

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "residual_replay"))
from fap_method_pilot import ENGINE, engine_slice

PRODUCTS = {
    "tess2023096110322-s0064-0000000231717326-0257-s_lc.fits": "9e5eba7e50056c0e90f403b9bd017777f34f46f3ccc419fe91193abc76a4be68",
    "tess2023181235917-s0067-0000000231717326-0261-s_lc.fits": "c093ee90ca388d95c1ce8f062f36e3e3a321aa215e65278b2f5bc00b3ff67ff7",
    "tess2025258001959-s0097-0000000231717326-0294-s_lc.fits": "61a13ceec87a798672226313b6d3cec7ac5ccde678fe853cc06d91db75eb1ad1",
    "tess2025312202959-s0098-0000000231717326-0298-s_lc.fits": "0c1ce476ab35198f76d8ca942db0062d24d03e47ea69fde45e12893440b01275",
}
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("out", type=Path)
parser.add_argument("--kotlinc", default="kotlinc")
args = parser.parse_args()
out = args.out.resolve()
out.mkdir(parents=True, exist_ok=True)
fits = []
for name, expected in PRODUCTS.items():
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
    fits.append(path)

raw = ENGINE.read_text()
i = raw.index("data class SectorCheck")
j = raw.find("internal fun isolatedDipEpoch", i)
with TemporaryDirectory() as td:
    path = Path(td)
    (path / "Engine.kt").write_text(engine_slice(raw) + raw[i:len(raw) if j == -1 else j])
    (path / "Replay.kt").write_text((HERE / "HunterTceReplay.kt.in").read_text())
    jar = path / "replay.jar"
    subprocess.run([args.kotlinc, path / "Engine.kt", path / "Replay.kt",
                    *(ENGINE.with_name(f) for f in ("TransitShape.kt", "PlanetHunterPolicy.kt", "HunterTceMatch.kt")),
                    "-include-runtime", "-d", jar], check=True)
    subprocess.run(["java", "-Xmx1400m", "-jar", jar, *fits], check=True)
