"""Freeze all six original public development products, no protected data or new search."""
import hashlib,json
from pathlib import Path
H=lambda b:hashlib.sha256(b).hexdigest()
here=Path(__file__).resolve().parent
base=here.parent.parent
source=base/'public-regression-toi270/nuisance/TessFitsLightCurveEngine.kt'
assert H(source.read_bytes())=='53b26fec27528a20370b86dc8141771f5e0aeec217c3792c4473f1f1af9f0f3b'
roots=['public-terminal-audit/actual-52339825259','public-regression-231717326/actual-52347294161','public-regression-toi270/actual-52355857752']
records=[]
for root in roots:
 p=base/root/'terminal-output/custody'
 raw=(p/'terminal-receipt.json').read_bytes(); r=json.loads(raw)
 assert json.loads((p/'manifest.json').read_bytes())['terminalReceiptSha256']==H(raw)
 for q in sorted(r['verifiedProducts'],key=lambda x:x['sector']):
  assert q['photometricProvenance']['excludedErrorRows']==0
  records.append(dict(tic=r['tic'],sector=q['sector'],digest=q['sha256'],rawCadences=q['rawCadences'],root=root,receipt_sha256=H(raw)))
assert len(records)==6 and len({r['digest'] for r in records})==6
plan=dict(scope='EXISTING_PUBLIC_DEVELOPMENT_PRODUCTS_NATIVE_MONO_SCREEN_PARITY_NOT_TERMINAL_FAP',
 original_source_commit='295737a2d269415838cda64dd3005bfb4aaacc9b',original_engine_sha256=H(source.read_bytes()),records=records,
 policy='Native exact median, not grouped trend; original measureIsolatedDip, unchanged. No ephemeris, no A/B fit, no promoted candidate. Compare exact output and all independently reconstructed threshold groups. No new targets or protected data.',
 max_products=6,calibrationEligible=False,protectedAccess=False,fap=None)
out=here/'PLAN.json';assert not out.exists();out.write_text(json.dumps(plan,sort_keys=True,indent=2)+'\n');print(H(out.read_bytes()))
