from pathlib import Path
source=Path('RealVettingEngine.kt').read_text();i=source.index('data class GaiaNeighborStar(');e=source.index('enum class VettingCheckStatus',i)
a=source.index('internal class GaiaRosterDigest');b=source.index('/** Legacy numeric proximity only.',a)
Path('GaiaExtract.kt').write_text('package com.synthesis.engine.xilon\nimport java.security.MessageDigest\nimport java.nio.ByteBuffer\nimport kotlin.math.*\n'+source[i:e]+source[a:b])
s=Path('HunterAutonomousVetting.kt').read_text();i=s.index('internal fun hunterGaiaFieldOperands(')
Path('OperandExtract.kt').write_text('package com.synthesis.service.worker\nimport org.json.JSONObject\nimport org.json.JSONArray\n'+s[i:])
