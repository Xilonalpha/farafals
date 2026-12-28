"""Verify extracted exact Kotlin fixed-B screens against independent replay."""
from pathlib import Path
import hashlib,json
d=Path(__file__).parent
H=lambda b:hashlib.sha256(b).hexdigest()
r=json.loads((d/"RESULT.json").read_bytes());k=json.loads((d/"KOTLIN_B_FIXED.json").read_bytes())
assert len(k)==4 and len(r["models"])==3
expected=[r["original_B_counts"]]+[m["B_phase_counts"] for m in r["models"]]
for i,(a,b) in enumerate(zip(k,expected,strict=True)):
    assert [[a["covered"],a["supported"]]]+[h[1:] for h in a["controls"]]==b
    assert a["status"]==("CONTROL_ALERT" if i==0 else "REPEATED")
    assert a["control"]==max(x[2] for x in a["controls"])
out={"scope":"EXACT_ORIGINAL_KOTLIN_FUNCTION_SLICE_NOT_WHOLE_WORKER_NOT_PROMOTION","source_commit":"295737a2d269415838cda64dd3005bfb4aaacc9b","ExactFixedSector_sha256":H((d/"ExactFixedSector.kt").read_bytes()),"original_TransitShape_sha256":H((d/"TransitShape.kt").read_bytes()),"Kotlin_B_sha256":H((d/"KOTLIN_B_FIXED.json").read_bytes()),"independent_result_sha256":H((d/"RESULT.json").read_bytes()),"four_screen_statuses":[x["status"] for x in k],"exact_phase_count_matches":16,"production_decision":"B_CONTROL_ALERT_UNCHANGED","FAP":None}
# The original source SHA is verified by extract_fixed_sector.py; never trust a literal typo.
out["original_TessFitsLightCurveEngine_sha256"]=H((d.parent/"nuisance/TessFitsLightCurveEngine.kt").read_bytes())
assert out["original_TessFitsLightCurveEngine_sha256"]=="53b26fec27528a20370b86dc8141771f5e0aeec217c3792c4473f1f1af9f0f3b"
(d/"KOTLIN_B_PARITY.json").write_text(json.dumps(out,indent=2,sort_keys=True)+"\n")
print(out)
