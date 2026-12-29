from pathlib import Path
import sys
new=Path(sys.argv[1]).read_text()
old=Path(sys.argv[2]).read_text()
worker=Path(sys.argv[3]).read_text()
for name,source in [('TessFitsLightCurveEngine',new),('OriginalMorphology',old)]:
 i=source.index('    internal data class OddEvenSecondaryStats(');e=source.index('    internal fun buildPhaseFoldedCurve(',i)
 Path(name+'Extract.kt').write_text('package com.synthesis.engine.xilon\nimport kotlin.math.*\nclass '+name+' {\n'+source[i:e]+'}\n')
i=worker.index('private fun rankNumber(');e=worker.index('\n',worker.index('\n',i)+1)
# rankCount included from its own actual definition.
n=worker[i:e];i=worker.index('private fun rankCount(');e=worker.index('\n\n',i);n+='\n'+worker[i:e]
i=worker.index('internal fun morphologyOperandsReceipt(');e=worker.index('/** Fixed-A Kotlin alternative review.',i)
Path('MorphologyReceiptExtract.kt').write_text('package com.synthesis.service.worker\nimport org.json.JSONObject\n'+n+'\n'+worker[i:e])
src=Path('../terminal-direct-gate-capture/GateExtract.kt').read_text();i=src.index('data class RawFitsCadence(');e=src.index('internal data class HunterGateWindowMeasurement(',i)
Path('RawExtract.kt').write_text('package com.synthesis.engine.xilon\n'+src[i:e])
