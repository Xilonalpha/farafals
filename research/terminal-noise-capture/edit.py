from pathlib import Path
p=Path(__file__).parent
s=(p/'HunterNoiseEstimator.kt.original').read_text()
s=s.replace('import kotlin.math.*','import kotlin.math.*\nimport java.nio.ByteBuffer\nimport java.security.MessageDigest')
anchor='    /** Null denotes missing/invalid photometric covariance inputs. */'
insert='''    /** Research-only ordered trial custody. Each trial is stage (1 byte),
     * amplitude, tau, jitter (raw binary64), status (1 byte), likelihood
     * (raw binary64, zero placeholder only for unavailable). No probabilities. */
    data class TrialReceipt(val status:String,val inputSha256:String?,val rows:Int,
        val visited:Int,val finite:Int,val unavailable:Int,val orderedSha256:String,
        val maximum:Double?,val whiteMaximum:Double?,val selected:Estimate?)
    class ResearchCapture(private val sink:((ByteArray)->Unit)?=null) {
        private val md=MessageDigest.getInstance("SHA-256")
        private var started=false
        private var final:TrialReceipt?=null
        private var inputHash:String?=null
        private var rows=0
        private var visited=0
        private var finite=0
        private var maximum:Double?=null
        private var whiteMaximum:Double?=null
        private fun ByteArray.hex()=joinToString(""){"%02x".format(it)}
        internal fun begin(){check(!started);started=true}
        internal fun bind(points:List<Point>){
            val input=MessageDigest.getInstance("SHA-256")
            val word=ByteBuffer.allocate(24)
            points.forEach {
                word.clear();word.putLong(it.time.toRawBits()).putLong(it.flux.toRawBits()).putLong(it.error.toRawBits())
                input.update(word.array())
            }
            rows=points.size;inputHash=input.digest().hex()
        }
        internal fun trial(stage:Int,amp:Double,tau:Double,jit:Double,ll:Double?){
            check(started&&final==null)
            val word=ByteBuffer.allocate(34).put(stage.toByte()).putLong(amp.toRawBits())
                .putLong(tau.toRawBits()).putLong(jit.toRawBits()).put((if(ll==null)0 else 1).toByte())
                .putLong(ll?.toRawBits()?:0L).array()
            visited++;if(ll!=null){
                check(ll.isFinite());finite++;if(maximum==null||ll>maximum!!)maximum=ll
                if(stage==0&&(whiteMaximum==null||ll>whiteMaximum!!))whiteMaximum=ll
            }
            md.update(word);sink?.invoke(word)
        }
        internal fun finish(result:Estimate?) {
            check(started&&final==null)
            if(result!=null)check(result.rows==rows&&result.trials==visited&&result.logLikelihood==maximum&&result.whiteLogLikelihood==whiteMaximum)
            final=TrialReceipt(if(result==null)"UNAVAILABLE_NO_ESTIMABLE_A_COVARIANCE" else "COMPLETED_A_ONLY_TRIALS",
                inputHash,rows,visited,finite,visited-finite,md.digest().hex(),maximum,whiteMaximum,result)
        }
        fun receipt():TrialReceipt=checkNotNull(final)
    }
    fun estimateCaptured(rows:List<RawFitsCadence>, period:Double, epoch:Double,
        durationDays:Double, exposureDays:Double, capture:ResearchCapture,
        checkCancelled:()->Unit={}):Estimate? {
        capture.begin()
        val points=outsidePrimary(rows,period,epoch,durationDays,exposureDays,checkCancelled)
        val result=points?.let{capture.bind(it);fitInternal(it,capture,checkCancelled)}
        capture.finish(result);return result
    }

'''
assert anchor in s;s=s.replace(anchor,insert+anchor)
old='''    fun fit(points: List<Point>, checkCancelled: () -> Unit = {}): Estimate? {
'''
new='''    fun fit(points: List<Point>, checkCancelled: () -> Unit = {}): Estimate? = fitInternal(points,null,checkCancelled)

    private fun fitInternal(points: List<Point>, capture:ResearchCapture?, checkCancelled: () -> Unit): Estimate? {
'''
assert old in s;s=s.replace(old,new)
s=s.replace('var trials=0','var trials=0\n        var stage=0')
s=s.replace('return profileLogLikelihood(points,n,checkCancelled)?.let{Candidate(amp,tau,jit,it)}','val ll=profileLogLikelihood(points,n,checkCancelled)\n            capture?.trial(stage,amp,tau,jit,ll)\n            return ll?.let{Candidate(amp,tau,jit,it)}')
s=s.replace('        var best=white','        stage=1\n        var best=white').replace('        var linearStep=ampMax/4','        stage=2\n        var linearStep=ampMax/4')
(p/'HunterNoiseEstimator.kt').write_text(s)
w=(p/'HunterSurveyRunner.kt.original').read_text()
anchor='            fun jointControlEvidence(period: Double, epoch: Double, duration: Double, aReferenceDepth: Double,'
helper='''            fun noiseTrialReceipt(capture:HunterNoiseEstimator.ResearchCapture,period:Double,epoch:Double,duration:Double):JSONObject {
                val r=capture.receipt()
                fun word(v:Double?):Any=v?.toRawBits()?.let{java.lang.Long.toUnsignedString(it,16).padStart(16,'0')}?:JSONObject.NULL
                fun noise(n:HunterCorrelatedTransitDiagnostic.Noise?) = n?.let {
                    JSONObject().put("amplitudeBits",word(it.amplitude)).put("tauDaysBits",word(it.correlationDays))
                        .put("jitterBits",word(it.jitter))
                }?:JSONObject.NULL
                return JSONObject().put("status",r.status).put("scope","DISCOVERY_A_ONLY_ORDERED_NOISE_TRIAL_CUSTODY")
                    .put("outsidePrimarySeriesSha256",r.inputSha256?:JSONObject.NULL).put("rows",r.rows)
                    .put("periodBits",word(period)).put("epochBits",word(epoch)).put("durationHoursBits",word(duration))
                    .put("visited",r.visited).put("finite",r.finite).put("unavailable",r.unavailable)
                    .put("orderedTrialsSha256",r.orderedSha256).put("maximumLikelihoodBits",word(r.maximum))
                    .put("whiteMaximumLikelihoodBits",word(r.whiteMaximum)).put("selected",noise(r.selected?.noise))
                    .put("whiteSelected",noise(r.selected?.whiteNoise)).put("calibrationEligible",false)
                    .put("nominationUsesHoldoutFlux",false)
            }
'''
assert w.count(anchor)==1;w=w.replace(anchor,helper+anchor)
w=w.replace('check: () -> Unit, estimate: HunterNoiseEstimator.Estimate? = null): JSONObject {','check: () -> Unit, estimate: HunterNoiseEstimator.Estimate? = null, noiseReceipt:JSONObject?=null): JSONObject {')
old='''                    val estimated = estimate ?: HunterNoiseEstimator.estimate(
                        residualA,period,epoch,duration/24,exposure,::checked)
                        ?: return receipt.put("status","UNAVAILABLE_NO_ESTIMABLE_A_COVARIANCE")'''
new='''                    val estimated = if(estimate!=null) {
                        receipt.put("A_noiseTrialCustody",noiseReceipt?:JSONObject.NULL)
                        estimate
                    } else {
                        val capture=HunterNoiseEstimator.ResearchCapture()
                        val fitted=HunterNoiseEstimator.estimateCaptured(residualA,period,epoch,duration/24,exposure,capture,::checked)
                        receipt.put("A_noiseTrialCustody",noiseTrialReceipt(capture,period,epoch,duration))
                        fitted
                    } ?: return receipt.put("status","UNAVAILABLE_NO_ESTIMABLE_A_COVARIANCE")'''
assert w.count(old)==1;w=w.replace(old,new)
old='''                    val estimated = HunterNoiseEstimator.estimate(residualA,period,epoch,duration/24,exposure,check)'''
new='''                    val noiseCapture=HunterNoiseEstimator.ResearchCapture()
                    val estimated = HunterNoiseEstimator.estimateCaptured(residualA,period,epoch,duration/24,exposure,noiseCapture,check)
                    val noiseCustody=noiseTrialReceipt(noiseCapture,period,epoch,duration)'''
assert w.count(old)==1;w=w.replace(old,new)
w=w.replace('                    conditional.put("shapeAssumptions"','                    conditional.put("A_noiseTrialCustody",noiseCustody)\n                    conditional.put("shapeAssumptions"')
w=w.replace('jointControlEvidence(period,epoch,duration,depth,check,estimated)','jointControlEvidence(period,epoch,duration,depth,check,estimated,noiseCustody)')
(p/'HunterSurveyRunner.kt').write_text(w)
