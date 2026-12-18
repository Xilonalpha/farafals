"""Run the production Kotlin queries in the isolated live job."""
import os
import shutil
import subprocess
from pathlib import Path

root = Path(__file__).resolve().parents[1]
os.environ.setdefault("GITHUB_WORKSPACE", str(root))
target = root / "app/src/test/java/com/synthesis/engine/xilon/InternationalLiveTest.kt"
target.parent.mkdir(exist_ok=True, parents=True)
with target.open("xb") as out:
    out.write(Path(__file__).with_name(target.name).read_bytes())
try:
    subprocess.run(["bash","gradlew",":app:testDebugUnitTest","--tests",
        "com.synthesis.engine.xilon.InternationalLiveTest","--info"], cwd=root,check=True)
finally:
    target.unlink()
