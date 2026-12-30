from pathlib import Path
import hashlib
E=Path('TessFitsLightCurveEngine.kt.original'); W=Path('HunterSurveyRunner.kt.original')
def blob(p):b=p.read_bytes();return hashlib.sha1(f'blob {len(b)}\0'.encode()+b).hexdigest()
assert blob(E)=='6c46d3b3ccb8facf51242b8394d99a842deb64a1' and blob(W)=='76fe84332cbfd1b2f2a46982ade4112247517ef6'
e=E.read_text();i=e.index('internal fun measureIsolatedDip(\n'); orig=e[i:]; assert orig.endswith('}\n')
s=orig.replace('): IsolatedDipMeasurement? {\n    fun reject', '''): IsolatedDipMeasurement? = measureIsolatedDipWithEvidence(input, null, report)

/** Capture only in an explicitly authorized research run. Original threshold decisions are unchanged. */
internal data class IsolatedDipOperands(
    val inputRows: Int, val usableRows: Int, val preparedSeriesSha256: String,
    val baselineBits: Long?, val scatterBits: Long?, val cadenceDaysBits: Long?,
    val testedCadences: Int, val belowThresholdCadences: Int, val allGroups: Int?,
    val qualifyingGroups: Int?, val longestGroup: Int?, val groupRosterSha256: String?,
    val peakFiniteStandardizedDeficitBits: Long?, val nonfiniteStandardizedDeficits: Int,
    val outcome: IsolatedDipScreenOutcome,
)

internal fun measureIsolatedDipWithEvidence(
    input: List<RawFitsCadence>,
    capture: ((IsolatedDipOperands) -> Unit)?,
    report: (IsolatedDipScreenOutcome, Int?) -> Unit = { _, _ -> },
): IsolatedDipMeasurement? {
    var baseBits: Long? = null
    var scatterBits: Long? = null
    var cadenceBits: Long? = null
    var tested = 0
    var below = 0
    var allGroups: Int? = null
    var longest: Int? = null
    var groupDigest: String? = null
    var maxDeficit: Double? = null
    var nonfiniteDeficits = 0
    val rows = input.filter { it.btjd.isFinite() && it.detrendedFlux.isFinite() }
        .distinctBy { it.btjd }.sortedBy { it.btjd }
    fun digest(domain: String, words: (java.security.MessageDigest, java.nio.ByteBuffer) -> Unit): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        md.update(domain.toByteArray(Charsets.US_ASCII))
        words(md, java.nio.ByteBuffer.allocate(8))
        return md.digest().joinToString("") { "%02x".format(java.util.Locale.ROOT, it.toInt() and 255) }
    }
    fun word(md: java.security.MessageDigest, buf: java.nio.ByteBuffer, v: Long) {
        buf.clear(); buf.putLong(v); md.update(buf.array())
    }
    val seriesDigest = if (capture != null) digest("HUNTER_MONO_PREPARED_V1\\u0000") { md,buf ->
        word(md,buf,rows.size.toLong())
        for (r in rows) {
            word(md,buf,r.btjd.toRawBits()); word(md,buf,r.detrendedFlux.toRawBits())
            val err = r.fluxError
            word(md,buf,if(err==null) 0L else 1L)
            if(err!=null) word(md,buf,err.toRawBits())
        }
    } else null
    fun emit(outcome: IsolatedDipScreenOutcome, groups: Int?) {
        capture?.invoke(IsolatedDipOperands(input.size, rows.size, checkNotNull(seriesDigest),
            baseBits, scatterBits, cadenceBits, tested, below, allGroups, groups, longest,
            groupDigest, maxDeficit?.toRawBits(), nonfiniteDeficits, outcome))
        report(outcome,groups)
    }
    fun reject''',1)
s=s.replace('        report(outcome, groups)\n        return null','        emit(outcome, groups)\n        return null',1)
# Remove old duplicated rows definition and capture exact original computed quantities.
old='''    val rows = input.filter { it.btjd.isFinite() && it.detrendedFlux.isFinite() }
        .distinctBy { it.btjd }.sortedBy { it.btjd }
    if (rows.size < 40)'''
assert s.count(old)==1;s=s.replace(old,'    if (rows.size < 40)',1)
s=s.replace('    val noise = 1.4826 * rows.map { abs(it.detrendedFlux - base) }.sorted()[rows.size / 2]\n','    val noise = 1.4826 * rows.map { abs(it.detrendedFlux - base) }.sorted()[rows.size / 2]\n    if(capture!=null) { baseBits=base.toRawBits(); scatterBits=noise.toRawBits() }\n',1)
s=s.replace('    val cadence = steps[steps.size / 2]\n','    val cadence = steps[steps.size / 2]\n    if(capture!=null) cadenceBits=cadence.toRawBits()\n',1)
s=s.replace('        if (base - r.detrendedFlux < 3.0 * sigma) continue','''        if(capture!=null) {
            tested++
            val score=(base-r.detrendedFlux)/sigma
            if(score.isFinite()) maxDeficit=maxDeficit?.let{maxOf(it,score)} ?: score else nonfiniteDeficits++
        }
        if (base - r.detrendedFlux < 3.0 * sigma) continue
        if(capture!=null) below++''',1)
s=s.replace('    val qualified = groups.filter { it.size >= 3 }','''    val qualified = groups.filter { it.size >= 3 }
    if(capture!=null) {
        allGroups=groups.size
        longest=groups.maxOfOrNull{it.size} ?: 0
        groupDigest=digest("HUNTER_MONO_GROUPS_V1\\u0000") { md,buf ->
            word(md,buf,groups.size.toLong())
            for(g in groups) {
                word(md,buf,g.size.toLong())
                for(index in g) word(md,buf,index.toLong())
            }
        }
    }''',1)
s=s.replace('    report(IsolatedDipScreenOutcome.SCREEN_DIP, 1)','    emit(IsolatedDipScreenOutcome.SCREEN_DIP, 1)',1)
assert s!=orig and s.count('base - r.detrendedFlux < 3.0 * sigma')==1
Path('TessFitsLightCurveEngine.kt').write_text(e[:i]+s)
w=W.read_text();w=w.replace('import com.synthesis.engine.xilon.measureIsolatedDip\n','import com.synthesis.engine.xilon.measureIsolatedDipWithEvidence\n',1)
a='''            measureIsolatedDip(one.data) { outcome, groups ->'''
b='''            measureIsolatedDipWithEvidence(one.data, if(state.researchCapture!=null) { operands ->
                fun bits(value: Long?): Any = value?.toString() ?: JSONObject.NULL
                productReceipt.put("researchMonoOperands", JSONObject()
                    .put("schema","HUNTER_MONO_OPERANDS_V1").put("inputRows",operands.inputRows)
                    .put("usableRows",operands.usableRows).put("preparedSeriesSha256",operands.preparedSeriesSha256)
                    .put("baselineBits",bits(operands.baselineBits)).put("scatterBits",bits(operands.scatterBits))
                    .put("cadenceDaysBits",bits(operands.cadenceDaysBits)).put("testedCadences",operands.testedCadences)
                    .put("belowThresholdCadences",operands.belowThresholdCadences)
                    .put("allGroups",operands.allGroups ?: JSONObject.NULL).put("qualifyingGroups",operands.qualifyingGroups ?: JSONObject.NULL)
                    .put("longestGroup",operands.longestGroup ?: JSONObject.NULL).put("groupRosterSha256",operands.groupRosterSha256 ?: JSONObject.NULL)
                    .put("peakFiniteStandardizedDeficitBits",bits(operands.peakFiniteStandardizedDeficitBits))
                    .put("nonfiniteStandardizedDeficits",operands.nonfiniteStandardizedDeficits).put("outcome",operands.outcome.name))
            } else null) { outcome, groups ->'''
assert w.count(a)==1;w=w.replace(a,b);Path('HunterSurveyRunner.kt').write_text(w)
