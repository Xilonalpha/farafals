"""Require a SIGKILL and a fresh JVM for the pinned real OGLE PSPL replay."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import struct
import subprocess
import time

if not __debug__:
    raise RuntimeError("Run this verification with Python assertions enabled")
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("jar", type=Path)
parser.add_argument("photometry", type=Path)
parser.add_argument("output", type=Path)
a = parser.parse_args()
root = a.output.resolve()
sample = a.photometry.resolve()
root.mkdir(parents=True, exist_ok=True)
if any(root.iterdir()):
    raise ValueError("use a new empty evidence directory")
expected = "f9c6e1ca91e0f16b2e00240d01410916f93f8b13e549dad4a111a6c3b5ee9186"
with sample.open("rb") as source:
    assert hashlib.file_digest(source, "sha256").hexdigest() == expected
assert len(sample.read_bytes().strip().splitlines()) == 5025
journal = root / "terminated-process.state"
clean_env = dict(os.environ)
clean_env.pop("ROMAN_PSPL_CHECKPOINT", None)
env = dict(clean_env, ROMAN_PSPL_CHECKPOINT=str(journal))
command = ["java", "-Xmx96m", "-jar", str(a.jar.resolve()), str(sample)]
with (root / "terminated-process.log").open("wb") as out:
    p = subprocess.Popen([*command, str(root / "terminated-evidence")],
                         env=env, stdout=out, stderr=subprocess.STDOUT)
    end = time.monotonic() + 20
    try:
        while not journal.is_file():
            assert p.poll() is None and time.monotonic() < end, "no partial checkpoint"
            time.sleep(.005)
        p.kill()
    finally:
        if p.poll() is None:
            p.kill()
        p.wait()
    assert p.returncode == -9
checkpoint = journal.read_bytes()
coarse, refinement = struct.unpack_from(">ii", checkpoint, 32)
assert coarse > 0 and refinement < 32, "process finished instead of checkpointing"
for run, environment in (("resumed", env), ("uninterrupted", clean_env)):
    with (root / f"{run}-process.log").open("wb") as out:
        subprocess.run([*command, str(root / f"{run}-evidence")], env=environment,
                       stdout=out, stderr=subprocess.STDOUT, check=True, timeout=100)

def scientific(run):
    path = root / f"{run}-evidence"
    fit = json.loads((path / "ogle-fit.json").read_text())
    fit.pop("analysis_utc")
    return fit, (path / "ogle-residuals.csv").read_bytes()
result, residuals = scientific("resumed")
assert (result, residuals) == scientific("uninterrupted")
assert len(residuals.strip().splitlines()) == 5026
record = dict(observation_id="OGLE-2015-BLG-0001", samples=5025, source_sha256=expected,
              killed_after_coarse_candidates=coarse, killed_after_refinement_sweeps=refinement,
              process_signal="SIGKILL", fresh_jvm_resume_exact_fields=True,
              exact_residual_csv_sha256=hashlib.sha256(residuals).hexdigest(),
              completed_fit=result)
(root / "ogle-process-restart.json").write_text(json.dumps(record, indent=2) + "\n")
print(json.dumps(record))
