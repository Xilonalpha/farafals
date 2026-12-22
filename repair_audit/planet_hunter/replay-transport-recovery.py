"""Live STScI transport recovery with the production downloader and FITS engine slice."""
import argparse
import os
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "residual_replay"))
from fap_method_pilot import ENGINE, engine_slice

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--kotlinc", default="kotlinc")
    parser.add_argument("--classpath", required=True, help="Classpath with pinned OkHttp, Okio, Kotlin stdlib and coroutines jars")
    parser.add_argument("--jvm-option", action="append", default=[], help="Optional trusted system proxy, e.g. --jvm-option=-Dhttps.proxyHost=...")
    parser.add_argument("--file-only", action="store_true", help="Verify a pinned real FITS file; do not claim a live Range recovery")
    options = parser.parse_args()
    base = ENGINE.parents[2]
    worker = base / "service" / "worker"
    compiler_inputs = [
        ENGINE.with_name("PlanetHunterPolicy.kt"),
        ENGINE.with_name("TransitShape.kt"),
        worker / "HunterResumableTransport.kt",
        worker / "HunterMastIndexCache.kt",
        worker / "HunterMastArchiveRoute.kt",
    ]
    with TemporaryDirectory() as work:
        path = Path(work)
        harness = path / "HunterLiveRecovery.kt"
        harness.write_bytes((HERE / "HunterLiveRecovery.kt.in").read_bytes())
        engine = path / "Engine.kt"
        engine.write_text(engine_slice(ENGINE.read_text()))
        jar = path / "replay.jar"
        subprocess.run([options.kotlinc, "-jvm-target", "17", "-classpath", options.classpath, str(harness),
                        str(engine), *map(str, compiler_inputs), "-d", str(jar)], check=True)
        subprocess.run(["java", *options.jvm_option, "-classpath", str(jar) + os.pathsep + options.classpath,
                        "com.synthesis.engine.xilon.HunterLiveRecoveryKt",
                        *(["--file-only"] if options.file_only else [])], check=True)

if __name__ == "__main__":
    main()
