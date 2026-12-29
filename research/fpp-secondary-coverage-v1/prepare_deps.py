"""Prepare pinned archived requirements. No provider or target lookup."""
import hashlib
import pathlib
import sys
ROOT=pathlib.Path(__file__).resolve().parents[2]
src=ROOT/"repair_audit/planet_hunter/hunter-sensitivity-20261222/fpp-stability/dependencies.txt"
raw=src.read_bytes()
if hashlib.sha256(raw).hexdigest()!="d6007c3d9b2dd92cc6f00636ff745118c11522d6f8ae2d49e4fa2372701b5956":
    raise ValueError("ARCHIVED_REQUIREMENTS_SHA")
rows=raw.decode().splitlines()
wheel=[r for r in rows if r.startswith("triceratops @ ")]
if wheel!=["triceratops @ file:///tmp/sint-fpp-stability/triceratops-1.1.0-py3-none-any.whl#sha256=94c090b149fdc9b82d4f93f3f3c497ae4a77ebf638128d7458f2bdd170015b39"]:
    raise ValueError("ORIGINAL_WHEEL_PIN")
import re
req=[r for r in rows if r not in wheel]
if not all(re.fullmatch(r"[A-Za-z0-9_.-]+==[A-Za-z0-9_.+-]+",r) for r in req):
    raise ValueError("ARCHIVED_REQUIREMENT_FORMAT")
if len(set(r.lower().split("==")[0] for r in req))!=len(req):
    raise ValueError("ARCHIVED_REQUIREMENT_DUPLICATE")
pathlib.Path(sys.argv[1]).write_text("\n".join(req)+"\n")
