"""Research-only secondary scan receipt; preserve original A selection and one fixed-B call."""
from pathlib import Path
import hashlib
P=Path(__file__).parent
def pinned(name,sha):
 b=(P/(name+'.original')).read_bytes();assert hashlib.sha1(f'blob {len(b)}\0'.encode()+b).hexdigest()==sha;return b.decode()
def once(s,a,b):
 assert s.count(a)==1,(a,s.count(a));return s.replace(a,b)
s=pinned('HunterSecondaryModelShift.kt','415fc8be138277b5ba41d9fddf5fd106524c8397')
needle='    private data class Point(val phase: Double,val flux: Double,val weight: Double)'
capture='''    /** Optional research-only digest of every actual A center, in visit order.
     * Each 41-byte big-endian record: center raw bits, status (0 unavailable,
     * 1 finite signed contrast, 2 nonrepresentable contrast), depth/error/
     * contrast raw bits, inside/outside Int. Null uses zero placeholder words,
     * not a measured zero. The B measurement remains a single A-fixed call.
     * No additional fit, probability, or decision is introduced. */
    data class ResearchEvidence(
        val status: String, val visitedCenters: Long, val unavailableCenters: Long,
        val finiteCenters: Long, val nonrepresentableCenters: Long, val positiveDepthCenters: Long,
        val maximumFiniteSignedContrast: Double?, val minimumFiniteSignedContrast: Double?,
        val orderedAOperandsSha256: String, val selectedA: Measurement?, val fixedB: Measurement?,
        val bEvaluated: Boolean
    )
    class ResearchCapture(private val retainWord: ((ByteArray)->Unit)? = null) {
        private val digest=java.security.MessageDigest.getInstance("SHA-256")
        private val word=java.nio.ByteBuffer.allocate(41).order(java.nio.ByteOrder.BIG_ENDIAN)
        private var visited=0L
        private var unavailable=0L
        private var finite=0L
        private var nonrepresentable=0L
        private var positive=0L
        private var maximum:Double?=null
        private var minimum:Double?=null
        private var ended:ResearchEvidence?=null
        private var started=false
        internal fun begin(){ require(!started);started=true }
        internal fun visit(center:Double,x:Measurement?) {
            require(started&&ended==null)
            val ratio=x?.rankingContrast
            val status=when { x==null -> {unavailable++;0};ratio?.isFinite()==true -> {
                finite++; val v=ratio
                maximum=maximum?.let{maxOf(it,v)}?:v
                minimum=minimum?.let{minOf(it,v)}?:v
                1
            };else -> {nonrepresentable++;2} }
            if(x!=null&&x.depth>0)positive++
            visited++
            word.clear()
            word.putLong(center.toRawBits()).put(status.toByte())
                .putLong(x?.depth?.toRawBits()?:0L).putLong(x?.conditionalError?.toRawBits()?:0L)
                .putLong(ratio?.toRawBits()?:0L).putInt(x?.inside?:0).putInt(x?.outside?:0)
            require(word.position()==41)
            digest.update(word.array())
            retainWord?.invoke(word.array().copyOf())
        }
        internal fun finish(status:String,a:Measurement?=null,b:Measurement?=null,bEvaluated:Boolean=false) {
            require(started&&ended==null&&visited==unavailable+finite+nonrepresentable&&positive<=finite+nonrepresentable)
            ended=ResearchEvidence(status,visited,unavailable,finite,nonrepresentable,positive,maximum,minimum,
                digest.digest().joinToString(""){"%02x".format(it)},a,b,bEvaluated)
        }
        fun receipt():ResearchEvidence=checkNotNull(ended){"Incomplete secondary research capture"}
    }
'''
s=once(s,needle,capture+'\n'+needle)
old='''    fun evaluate(a:List<RawFitsCadence>,b:List<RawFitsCadence>,epoch:Double,period:Double,
                 durationHours:Double,check:()->Unit={}):Evidence? {
        if(a.isEmpty()||b.isEmpty()||a.last().btjd>=b.first().btjd)return null
        val width=durationHours/24/period
        val ar=points(a,epoch,period,width,check)?:return null
        val br=points(b,epoch,period,width,check)?:return null'''
new='''    fun evaluate(a:List<RawFitsCadence>,b:List<RawFitsCadence>,epoch:Double,period:Double,
                 durationHours:Double,check:()->Unit={}):Evidence? =
        evaluateInternal(a,b,epoch,period,durationHours,null,check)

    fun evaluateCaptured(a:List<RawFitsCadence>,b:List<RawFitsCadence>,epoch:Double,period:Double,
                         durationHours:Double,capture:ResearchCapture,check:()->Unit={}):Evidence? =
        evaluateInternal(a,b,epoch,period,durationHours,capture,check)

    private fun evaluateInternal(a:List<RawFitsCadence>,b:List<RawFitsCadence>,epoch:Double,period:Double,
                 durationHours:Double,capture:ResearchCapture?,check:()->Unit):Evidence? {
        capture?.begin()
        if(a.isEmpty()||b.isEmpty()||a.last().btjd>=b.first().btjd){
            capture?.finish("UNAVAILABLE_EMPTY_OR_OVERLAPPING_INPUT");return null
        }
        val width=durationHours/24/period
        val ar=points(a,epoch,period,width,check)?:run {capture?.finish("UNAVAILABLE_A_INPUT");return null}
        val br=points(b,epoch,period,width,check)?:run {capture?.finish("UNAVAILABLE_B_INPUT");return null}'''
s=once(s,old,new)
s=once(s,'            val x=fa.measure(center,width)?:return','            val measured=fa.measure(center,width)\n            capture?.visit(center,measured)\n            val x=measured?:return')
s=once(s,'''        val discovered=best?:return null
        return Evidence(discovered,fb.measure(discovered.phase,width))''','''        val discovered=best?:run { capture?.finish("COMPLETED_NO_POSITIVE_A_NOMINATION");return null }
        val validation=fb.measure(discovered.phase,width)
        capture?.finish(if(validation==null)"COMPLETED_FIXED_B_UNAVAILABLE" else "COMPLETED_FIXED_B_MEASURED",
            discovered,validation,true)
        return Evidence(discovered,validation)''')
(P/'HunterSecondaryModelShift.kt').write_text(s)
w=pinned('HunterSurveyRunner.kt','f004d22b870647e26b293c4d4a6896a797ae915e')
old='''                val shift = HunterSecondaryModelShift.evaluate(residualA,availableB,epoch,period,duration,check)
                receipt.put("secondaryModelShift",shift?.let {
                    JSONObject().put("scope","A_ONLY_SECONDARY_PHASE_RANKED_BOX_NOT_DAVE_FAP")
                        .put("A",measure(it.discovery)).put("B_fixedASecondaryPhase",measure(it.validation))
                } ?: JSONObject.NULL)'''
new='''                val secondaryCapture=if(state.researchCapture!=null)HunterSecondaryModelShift.ResearchCapture() else null
                val shift = if(secondaryCapture==null)
                    HunterSecondaryModelShift.evaluate(residualA,availableB,epoch,period,duration,check)
                    else HunterSecondaryModelShift.evaluateCaptured(residualA,availableB,epoch,period,duration,secondaryCapture,check)
                receipt.put("secondaryModelShift",shift?.let {
                    JSONObject().put("scope","A_ONLY_SECONDARY_PHASE_RANKED_BOX_NOT_DAVE_FAP")
                        .put("A",measure(it.discovery)).put("B_fixedASecondaryPhase",measure(it.validation))
                } ?: JSONObject.NULL)
                secondaryCapture?.receipt()?.let { evidence ->
                    fun sourceDigest(rows:List<RawFitsCadence>,side:String):String =
                        HunterBlsCheckpoint.identity("HUNTER_SECONDARY_RESEARCH_V1:$side:${epoch.toRawBits()}:${duration.toRawBits()}",
                            pass,period,period,1,rows,checkActive=check).joinToString(""){"%02x".format(it)}
                    receipt.put("secondaryResearchOperands",JSONObject()
                        .put("scope","ACTUAL_A_SECONDARY_CENTER_VISITS_NOT_CALIBRATED_FAP")
                        .put("status",evidence.status).put("visitedCenters",evidence.visitedCenters)
                        .put("unavailableCenters",evidence.unavailableCenters)
                        .put("finiteCenters",evidence.finiteCenters)
                        .put("nonrepresentableCenters",evidence.nonrepresentableCenters)
                        .put("positiveDepthCenters",evidence.positiveDepthCenters)
                        .put("maximumFiniteSignedContrast",evidence.maximumFiniteSignedContrast?:JSONObject.NULL)
                        .put("minimumFiniteSignedContrast",evidence.minimumFiniteSignedContrast?:JSONObject.NULL)
                        .put("orderedAOperandsSha256",evidence.orderedAOperandsSha256)
                        .put("recordBytes",41).put("periodBits",period.toRawBits().toString())
                        .put("epochBits",epoch.toRawBits().toString()).put("durationHoursBits",duration.toRawBits().toString())
                        .put("A_inputRows",residualA.size).put("B_inputRows",availableB.size)
                        .put("A_inputSeriesSha256",sourceDigest(residualA,"A"))
                        .put("B_inputSeriesSha256",sourceDigest(availableB,"B"))
                        .put("A_selected",measure(evidence.selectedA)).put("B_fixedASelectedPhase",measure(evidence.fixedB))
                        .put("B_evaluated",evidence.bEvaluated).put("nominationUsesHoldoutFlux",false)
                        .put("calibrationEligible",false))
                }'''
w=once(w,old,new);(P/'HunterSurveyRunner.kt').write_text(w)
