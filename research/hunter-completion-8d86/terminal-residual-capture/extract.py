from pathlib import Path
eng=Path('HunterResiduals.kt').read_text()
a=eng.index('    fun residualGate(');b=eng.index('    fun usable(',a)
Path('ResidualExtract.kt').write_text('package com.synthesis.engine.xilon\nimport kotlin.math.*\ninternal object HunterResiduals {\n'+eng[eng.index('    private const val MIN_RETAINED ='):a]+eng[a:b]+'}\n')
p=Path('../terminal-split-alias-capture/HunterTceMatch.kt').read_text();i=p.index('internal data class HunterEphemeris');e=p.index('internal data class HunterTceMatch(',i)
Path('EphemerisExtract.kt').write_text('package com.synthesis.engine.xilon\n'+p[i:e])
p=Path('../terminal-direct-gate-capture/GateExtract.kt').read_text();i=p.index('data class RawFitsCadence(');e=p.index('internal data class HunterGateWindowMeasurement(',i)
Path('RawExtract.kt').write_text('package com.synthesis.engine.xilon\n'+p[i:e])
s=Path('HunterAlternativeCheckpoint.kt').read_text();i=s.index('private fun rankNumber(');e=s.index('\n',s.index('\n',i)+1);n=s[i:e];i=s.index('private fun rankCount(');e=s.index('\n\n',i);n+='\n'+s[i:e]
i=s.index('internal class HunterResidualMaskCapture(')
Path('CaptureExtract.kt').write_text('package com.synthesis.service.worker\nimport com.synthesis.engine.xilon.*\nimport java.security.MessageDigest\nimport java.nio.ByteBuffer\nimport org.json.JSONObject\n'+n+'\n'+s[i:])
# The exact target receipt helper can be extracted directly from an authenticated checkout.
# Argument 1 is the original HunterTargetOutcomeReceipt.kt used to build this snapshot.
import sys
if len(sys.argv)>1:
 s=Path(sys.argv[1]).read_text()
 a=s.index('    private fun cadenceDigest');b=s.index('    private fun validOrderScope',a)
 c=s.index('    fun canonicalEvidenceSha256');d=s.index('    private data class VettingBinding',c)
 Path('TargetExtract.kt').write_text('package com.synthesis.service.worker\nimport java.security.MessageDigest\nimport org.json.JSONObject\nimport org.json.JSONArray\ninternal object HunterTargetOutcomeReceipt {\n'+s[a:b]+s[c:d]+'}\n')
