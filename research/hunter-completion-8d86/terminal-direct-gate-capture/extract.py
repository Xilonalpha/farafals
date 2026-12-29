"""Reproduce the exact host extraction from checkout; no artificial substitute gate."""
from pathlib import Path
import sys
repo=Path(sys.argv[1]);out=Path(sys.argv[2]);out.mkdir(parents=True,exist_ok=True)
engine=repo/'app/src/main/java/com/synthesis/engine/xilon';worker=repo/'app/src/main/java/com/synthesis/service/worker'
s=(engine/'TessFitsLightCurveEngine.kt').read_text();raw=s[s.index('data class RawFitsCadence('):s.index('data class BlsPeriodogramPoint(')]
sup=s[s.index('internal data class HunterGateWindowMeasurement('):s.index('// FITS 32-bit',s.index('internal data class HunterGateWindowMeasurement('))]
sc=s[s.index('data class SectorCheck('):s.index('// Require a single contiguous',s.index('data class SectorCheck('))]
t=(engine/'TransitShape.kt').read_text();phase=t[t.index('data class PhaseControl('):t.index('internal fun compareTransitShape(')]
(out/'GateExtract.kt').write_text('package com.synthesis.engine.xilon\nimport kotlin.math.*\n'+raw+sup+sc+phase)
i=s.index('    internal class CenteredMedianWindow {');start=s.index('{',i);level=1;end=start+1
while level:
 if s[end]=='{':level+=1
 if s[end]=='}':level-=1
 end+=1
(out/'MedianExtract.kt').write_text('package com.synthesis.engine.xilon\nclass TessFitsLightCurveEngine {\n'+s[i:end]+'\n}\n')
a=(worker/'HunterAlternativeCheckpoint.kt').read_text();i=a.index('internal class HunterFixedBGateCapture');e=a.index('/** Fixed-A Kotlin alternative review.',i)
(out/'CaptureExtract.kt').write_text('package com.synthesis.service.worker\nimport com.synthesis.engine.xilon.*\nimport java.security.MessageDigest\nimport java.nio.ByteBuffer\nimport org.json.JSONObject\n'+a[i:e])
