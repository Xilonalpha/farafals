from pathlib import Path
import json,hashlib
P=Path(__file__).parent.resolve()
p=P/'TessFitsLightCurveEngine.kt';b=p.read_bytes()
sha=hashlib.sha256(b).hexdigest();git=hashlib.sha1(b'blob '+str(len(b)).encode()+b'\0'+b).hexdigest()
assert sha=='5560b4481f4deaeea840a14c433e62306c6093e281dab2cc29ca51f496c46701' and git=='43eb0af55c906f971b8fb54661d3759a6c3fb89a'
ls=b.decode().splitlines();tests={
 'reject_unverified_quality_before_detrending':('if (table.qualityFlagStatus != "FILTERED_QUALITY_ZERO") throw RejectedCurve("UNVERIFIED_QUALITY")',203),
 'reject_any_nonzero_quality':('if (q != 0L) continue',1091),
 'unknown_quality_decode_fails_closed':('} ?: return null',1090),
 'missing_quality_column_not_certified':('val qStatus = if (qualCol != null) "FILTERED_QUALITY_ZERO" else "UNKNOWN_NO_QUALITY_COLUMN"',1131),
 'unsigned_32_bit':("'J' -> buf.getInt(pos).toLong() and 0xFFFFFFFFL",1268),
 'unsigned_16_bit':("'I' -> buf.getShort(pos).toLong() and 0xFFFFL",1269),
 'full_64_bit':("'K' -> buf.getLong(pos)",1270),
 'unsigned_8_bit':("'B' -> (buf.get(pos).toInt() and 0xFF).toLong()",1271),
 'unknown_quality_type_null':('else -> null',1272)}
for k,(expected,n) in tests.items():assert ls[n-1].strip()==expected,(k,n)
o={'source_commit':'1ff83c6cd95fed94b37b4f5ef0b2f4d026e01dbe','source_path':'app/src/main/java/com/synthesis/engine/xilon/TessFitsLightCurveEngine.kt','git_blob_sha1':git,'sha256':sha,'lines':{k:n for k,(_,n)in tests.items()},'manifested_manual_exclusion_bit_one_indexed':8,'manual_exclusion_value':1<<7,'conclusion':'Any nonzero quality, including bit 8, is rejected before detrending. Missing/unknown QUALITY does not form an admissible Hunter observation. Source proof only; actual sector 106/107 per-cadence masks have not been opened and prior Kotlin tests were not repeated. No code change.'}
print(json.dumps(o,sort_keys=True,indent=2))
