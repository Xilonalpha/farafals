from pathlib import Path
p=Path(__file__).parent
s=(p/'HunterCoherentShadow.kt.original').read_text()
s=s.replace('import kotlin.math.*','import kotlin.math.*\nimport java.security.MessageDigest\nimport java.nio.ByteBuffer')
s=s.replace('val finiteInformationCounts: LongArray, val nonrepresentableInformationCounts: LongArray\n)','val finiteInformationCounts: LongArray, val nonrepresentableInformationCounts: LongArray,\n    val templateEvidence: HunterCoherentTemplateEvidence? = null\n)\n\ninternal data class HunterCoherentTemplateEvidence(val visited:Long,val structurallyUnavailable:Long,\n    val finite:Long,val nonrepresentable:Long,val positive:Long,val orderedSha256:String,\n    val minSigned:Double?,val maxSigned:Double?)')
# Preserve existing entry points with an optional sink passed from one extra research entry point.
a='''        checkCancelled()
        if (discovery.size < 60)'''
b='''        return searchSingleDiscoveryCaptured(discovery,seedDays,minimumDays,maximumDays,durationDays,captureGrid,null,checkCancelled)
    }

    /** Optional raw sink for exact research readback; existing grid capture remains unchanged. */
    fun searchSingleDiscoveryCaptured(discovery:List<RawFitsCadence>,seedDays:Double,
        minimumDays:Double,maximumDays:Double,durationDays:Double,
        captureGrid:((HunterCoherentGridEvidence)->Unit)?,templateSink:((ByteArray)->Unit)?,
        checkCancelled:()->Unit):HunterShadowSearch {
        checkCancelled()
        if (discovery.size < 60)'''
assert s.count(a)==1;s=s.replace(a,b)
s=s.replace('doubleArrayOf(durationDays), captureGrid, checkCancelled)','doubleArrayOf(durationDays), captureGrid, checkCancelled,templateSink)')
a='''               checkCancelled: () -> Unit): HunterShadowSearch {
        checkCancelled()
        if (!seedDays'''
b='''               checkCancelled: () -> Unit, templateSink:((ByteArray)->Unit)?=null): HunterShadowSearch {
        checkCancelled()
        if (!seedDays'''
assert s.count(a)==1;s=s.replace(a,b)
a='''        var nonrepresentableTemplates=0L
        for (i in 0 until n)'''
b='''        var nonrepresentableTemplates=0L
        val templateHash=if(captureGrid!=null||templateSink!=null)MessageDigest.getInstance("SHA-256") else null
        val buffer=if(templateHash!=null)ByteBuffer.allocate(37) else null
        var visited=0L;var unavailable=0L;var positive=0L
        var minSigned:Double?=null;var maxSigned:Double?=null
        fun retain(i:Int,l:Int,j:Int,status:Int,info:Double,rhs:Double,signed:Double) {
            val md=templateHash?:return;val b=checkNotNull(buffer)
            visited++;if(status==0)unavailable++
            if(status==1) {
                if(signed>0)positive++
                if(minSigned==null||signed<minSigned!!)minSigned=signed
                if(maxSigned==null||signed>maxSigned!!)maxSigned=signed
            }
            b.clear();b.putInt(i).putInt(l).putInt(j).put(status.toByte())
                .putLong(info.toRawBits()).putLong(rhs.toRawBits()).putLong(signed.toRawBits())
            md.update(b.array());templateSink?.invoke(b.array().copyOf())
        }
        for (i in 0 until n)'''
assert a in s;s=s.replace(a,b)
a='''                if (!valid) continue
                if (!info.isFinite() || !rhs.isFinite()) return HunterShadowSearch("NUMERICAL_FAILURE")
                if (info>0) {
                    val rawContrast=rhs/sqrt(info)
                    val rawGain=rawContrast*rawContrast
                    if(rawGain.isFinite()) estimableTemplates++ else nonrepresentableTemplates++
                }'''
b='''                if (!valid) { retain(i,l,j,0,0.0,0.0,0.0);continue }
                if (!info.isFinite() || !rhs.isFinite()) return HunterShadowSearch("NUMERICAL_FAILURE")
                if (info>0) {
                    val rawContrast=rhs/sqrt(info)
                    val rawGain=rawContrast*rawContrast
                    if(rawGain.isFinite()) { estimableTemplates++;retain(i,l,j,1,info,rhs,rawContrast) }
                    else { nonrepresentableTemplates++;retain(i,l,j,2,info,rhs,rawContrast) }
                } else retain(i,l,j,0,info,rhs,0.0)'''
assert a in s;s=s.replace(a,b)
a='''            scoreByF,checkNotNull(finiteByF),checkNotNull(nonrepresentableByF)))'''
b='''            scoreByF,checkNotNull(finiteByF),checkNotNull(nonrepresentableByF),
            templateHash?.let { md ->
                check(visited==unavailable+estimableTemplates+nonrepresentableTemplates)
                HunterCoherentTemplateEvidence(visited,unavailable,estimableTemplates,nonrepresentableTemplates,positive,
                    md.digest().joinToString(""){"%02x".format(it)},minSigned,maxSigned)
            }))'''
assert a in s;s=s.replace(a,b)
(p/'HunterCoherentShadow.kt').write_text(s)
w=(p/'HunterSurveyRunner.kt.original').read_text()
a='''                    val box = shadow.best'''
b='''                    researchGrid?.templateEvidence?.let { ev ->
                        nomination.put("orderedTemplateResearchEvidence",JSONObject()
                            .put("scope","COHERENT_A_ONLY_SIGNED_TEMPLATE_CUSTODY_NOT_CALIBRATION")
                            .put("visited",ev.visited).put("structurallyUnavailable",ev.structurallyUnavailable)
                            .put("finite",ev.finite).put("nonrepresentable",ev.nonrepresentable)
                            .put("positive",ev.positive).put("orderedSha256",ev.orderedSha256)
                            .put("minSigned",ev.minSigned?:JSONObject.NULL).put("maxSigned",ev.maxSigned?:JSONObject.NULL)
                            .put("recordBytes",37).put("calibrationEligible",false))
                    }
                    val box = shadow.best'''
assert w.count(a)==1;w=w.replace(a,b);(p/'HunterSurveyRunner.kt').write_text(w)
