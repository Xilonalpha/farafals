package experimental.hunter

import java.security.MessageDigest
import java.util.Random
import kotlin.math.*

/** Offline synthetic prototype, not Android production and not calibrated FAP. */
object ExperimentalTerminal {
    const val BASE_SHA="311c67846cc7959fdb3869a2c059cbdd2db94c6e"
    const val PROTOCOL_SHA="a7af942724a3284305d7d1593ecdea5f343616755e4d247a21682dfbab324220"
    const val DOMAIN="SYNTHETIC_MECHANICS_ONLY"
    private val hex=Regex("[a-f0-9]{64}")
    fun sha(raw:ByteArray)=MessageDigest.getInstance("SHA-256").digest(raw).joinToString(""){"%02x".format(it)}
    fun sha(s:String)=sha(s.toByteArray(Charsets.UTF_8))
    private fun pack(vararg fields:String)=fields.joinToString(""){"${it.length}:$it"}
    private fun finite(s:Double?)=s?.isFinite()==true
    enum class Kind { GRID_MAX_SR, ASTROPY_A_RANK_LOGL, COHERENT_A_IMPROVEMENT, ALTERNATE_GAIN_UNAVAILABLE, POLICY, PROVEN_ABSENT }
    enum class Status { FINITE, VERIFIED_POLICY, VERIFIED_ABSENCE, UNAVAILABLE, INCOMPLETE, UNSUPPORTED }
    data class Lane(val kind:Kind,val name:String,val pass:Int,val ordinal:Int,val stratum:String) {
        fun identity()=pack(kind.name,name,pass.toString(),ordinal.toString(),stratum)
        fun valid()=name.isNotBlank()&&pass>=0&&ordinal>=0&&stratum.isNotBlank()
    }
    data class Requirement(val id:String,val eventInputSha:String,val lane:Lane)
    data class Manifest(val unitId:String,val targetSha:String,val productSha:String,val sourceSha:String,
        val protocolSha:String,val domain:String,val closed:Boolean,val closureEvidenceSha:String,
        val requirements:List<Requirement>)
    data class Event(val id:String,val eventInputSha:String,val targetSha:String,val productSha:String,val sourceSha:String,
        val lane:Lane,val status:Status,val score:Double?,val evidenceSha:String)
    data class DevScore(val unitId:String,val lane:Lane,val role:String,val score:Double,val evidenceSha:String)
    data class TailMap(val lane:Lane,val scores:List<DevScore>,val fingerprint:String)
    data class Rank(val value:Double?,val winningEvent:String?,val tiedEvents:List<String>,val reasons:List<String>,
        val uniqueEvents:Int,val exactRetryCopies:Int,val contributingScores:Int) {
        val calibrationEligible=false
        val probability:Double?=null
    }
    fun createTailMap(lane:Lane,values:List<DevScore>):TailMap? {
        if(!lane.valid() || lane.kind !in setOf(Kind.GRID_MAX_SR,Kind.ASTROPY_A_RANK_LOGL,Kind.COHERENT_A_IMPROVEMENT) || values.isEmpty())return null
        if(values.any{it.lane!=lane||it.role!="SYNTHETIC_DEVELOPMENT"||it.unitId.isBlank()||!it.score.isFinite()||it.score<0.0||!hex.matches(it.evidenceSha)} ||
            values.map{it.unitId}.distinct().size!=values.size)return null
        val sorted=values.sortedBy{it.unitId}.toList()
        val id=sha(pack(PROTOCOL_SHA,lane.identity(),sorted.joinToString(""){pack(it.unitId,it.role,it.score.toBits().toString(),it.evidenceSha)}))
        return TailMap(lane,sorted,id)
    }
    fun rank(manifest:Manifest,observed:List<Event>,maps:List<TailMap>):Rank {
        val reasons=linkedSetOf<String>(); val expected=manifest.requirements.associateBy{it.id}
        val grouped=observed.groupBy{it.id}; val unique=grouped.values.map{it.first()}
        val retries=observed.size-unique.size
        if(manifest.domain!=DOMAIN||manifest.protocolSha!=PROTOCOL_SHA||manifest.sourceSha!=BASE_SHA||manifest.unitId.isBlank()||
            listOf(manifest.targetSha,manifest.productSha,manifest.closureEvidenceSha).any{!hex.matches(it)}||
            !manifest.closed||expected.size!=manifest.requirements.size||expected.isEmpty()||
            manifest.requirements.any{it.id.isBlank()||!hex.matches(it.eventInputSha)||!it.lane.valid()})reasons.add("MANIFEST_OR_CLOSURE_UNVERIFIED")
        if(grouped.keys!=expected.keys)reasons.add("MISSING_OR_UNEXPECTED_EVENT")
        if(grouped.values.any{it.distinct().size!=1})reasons.add("CONFLICTING_RETRY")
        val mapBy=maps.associateBy{it.lane}
        if(mapBy.size!=maps.size)reasons.add("DUPLICATE_TAIL_MAP")
        val transformed=mutableListOf<Pair<String,Double>>()
        for(e in unique){
            val q=expected[e.id]?:continue
            if(e.eventInputSha!=q.eventInputSha||e.targetSha!=manifest.targetSha||e.productSha!=manifest.productSha||
                e.sourceSha!=manifest.sourceSha||e.lane!=q.lane||!hex.matches(e.evidenceSha)){
                reasons.add("EVENT_IDENTITY_MISMATCH");continue
            }
            when(q.lane.kind){
                Kind.GRID_MAX_SR,Kind.ASTROPY_A_RANK_LOGL,Kind.COHERENT_A_IMPROVEMENT->{
                    val s=e.score
                    if(e.status!=Status.FINITE||s==null||!s.isFinite()||s<0){reasons.add("MISSING_OR_CENSORED_SCORE");continue}
                    val m=mapBy[q.lane]
                    if(m==null||createTailMap(m.lane,m.scores)!=m||m.scores.any{it.unitId==manifest.unitId}){
                        reasons.add("TAIL_MAP_MISSING_MISMATCH_OR_EVALUATION_LEAKAGE");continue
                    }
                    val u=(1.0+m.scores.count{it.score>=s})/(m.scores.size+1.0)
                    val t=-ln(u)
                    if(!t.isFinite()||t<0){reasons.add("INVALID_TRANSFORM");continue}
                    transformed.add(e.id to if(t==0.0)0.0 else t)
                }
                Kind.ALTERNATE_GAIN_UNAVAILABLE -> reasons.add("VISITED_ALTERNATE_RAW_GAIN_UNSUPPORTED")
                Kind.POLICY -> if(e.status!=Status.VERIFIED_POLICY||e.score!=null)reasons.add("POLICY_NOT_TERMINAL")
                Kind.PROVEN_ABSENT -> if(e.status!=Status.VERIFIED_ABSENCE||e.score!=null)reasons.add("ABSENCE_NOT_PROVEN")
            }
        }
        if(transformed.isEmpty())reasons.add("NO_FINITE_SCORE_IN_COMPLETE_FAMILY")
        if(reasons.isNotEmpty())return Rank(null,null,emptyList(),reasons.toList(),unique.size,retries,transformed.size)
        val t=transformed.maxOf{it.second};val ties=transformed.filter{it.second==t}.map{it.first}.sorted()
        return Rank(t,ties.first(),ties,emptyList(),unique.size,retries,transformed.size)
    }

    /** Strict projection of the ACTUAL 311c678 completed-grid receipt fields.
     * Map projection must be supplied by a trusted byte verifier in a later
     * integration. This prototype accepts only synthetic fixture identity;
     * it is not a trusted JSON/source-custody parser for production. */
    fun projectGrid(fields:Map<String,Any?>,lane:Lane,selectionStratum:String):Double? {
        if(selectionStratum.isBlank())return null
        if(lane.kind!=Kind.GRID_MAX_SR||lane.name !in setOf("STANDARD","SHORT_REVIEW_ONLY","ULTRA_REVIEW_ONLY","DENSE_PHASE_REVIEW_ONLY"))return null
        fun int(k:String):Int? {val v=(fields[k] as? Number)?.toDouble()?:return null;return v.takeIf{it.isFinite()&&it>=0&&it<=Int.MAX_VALUE&&it==it.toInt().toDouble()}?.toInt()}
        val n=int("requestedGridPoints")?:return null; val phase=int("phaseBins")?:return null;val width=int("maxWidthBins")?:return null
        val weighting=fields["weightingMode"] as? String?:return null
        val id=when(weighting){"WEIGHTED_FLUX_ERR"->"KOTLIN_WEIGHTED_SIGNAL_RESIDUE_V1";"UNWEIGHTED_NO_FLUX_ERR"->"KOTLIN_UNWEIGHTED_SIGNAL_RESIDUE_V1";else->return null}
        val rev=fields["algorithmRevision"] as? String?:return null
        val stratum=pack(id,rev,phase.toString(),width.toString(),n.toString(),selectionStratum)
        val s=(fields["maximumBlsSignalResidue"] as? Number)?.toDouble();val sde=(fields["uncensoredBlsSde"] as? Number)?.toDouble()
        if(fields["band"]!=lane.name||int("pass")!=lane.pass||lane.ordinal!=0||lane.stratum!=stratum||n<2||phase<2||width !in 1 until phase||
            fields["executed"]!=true||int("completedGridPoints")!=n||int("remainingGridPoints")!=0||fields["scoreEvidenceStatus"]!="FINITE_UNCENSORED_GRID_STATISTICS"||
            fields["statisticId"]!=id||rev.isBlank()||!(fields["spectrumIdentitySha256"] as? String).let{it!=null&&hex.matches(it)}||
            !finite(s)||s!!<0||!finite(sde)||sde!!<0)return null
        return s
    }
    fun gridStratum(statisticId:String,revision:String,phaseBins:Int,maxWidthBins:Int,points:Int,selectionStratum:String)=
        pack(statisticId,revision,phaseBins.toString(),maxWidthBins.toString(),points.toString(),selectionStratum)
    fun projectAstropy(outcome:Map<String,Any?>):Double? {
        if(outcome["outcome"]!="BOX_TESTED")return null
        val b=outcome["box"] as? Map<*,*>?:return null
        return (b["logLikelihood"] as? Number)?.toDouble()?.takeIf{it.isFinite()&&it>=0}
    }
    fun projectCoherent(nomination:Map<String,Any?>):Double? {
        if(nomination["scope"]!="SHADOW_ONLY_NO_PROMOTION"||nomination["nominationUsesHoldoutFlux"]!=false||
            nomination["method"]!="A_ONLY_TWO_TEMPORAL_HALVES_COMMON_DEPTH_V2"||nomination["status"]!="SHADOW_LOCAL_ONLY"||
            (nomination["trialPeriods"] as? Number)?.toDouble()?.let{it.isFinite()&&it>=2&&it==floor(it)}!=true)return null
        return (nomination["conditionalWhiteImprovementNotSde"] as? Number)?.toDouble()?.takeIf{it.isFinite()&&it>=0}
    }
}

/** Conditional simulated noise on a fixed synthetic design. No subtraction,
 * no physical-null certificate, no flight fit or calibrated probability. */
object ConditionalSimulator {
    const val DOMAIN=ExperimentalTerminal.DOMAIN
    data class Sample(val t:Double,val group:String,val quality:Int,val admitted:Boolean,val error:Double,
        val mean:Double,val loading:Double,val detectorScale:Double,val starScale:Double)
    data class Star(val id:String,val detector:String,val tau:Double,val samples:List<Sample>)
    data class Detector(val id:String,val tau:Double)
    data class Design(val domain:String,val modelRole:String,val detectors:List<Detector>,val stars:List<Star>)
    data class Latent(val time:Double,val value:Double,val phi:Double?,val innovation:Double)
    data class Row(val star:String,val detector:String,val metadata:Sample,val generatedFlux:Double?,val detectorLatent:Latent,val starLatent:Latent,val white:Double)
    data class Generated(val seed:Long,val designDigest:String,val rows:List<Row>)
    private fun positive(v:Double)=v.isFinite()&&v>0
    private fun nonnegative(v:Double)=v.isFinite()&&v>=0
    private fun valid(d:Design):Boolean {
        val det=d.detectors.associateBy{it.id}
        return d.domain==DOMAIN&&d.modelRole=="SYNTHETIC_DEVELOPMENT_FIXED"&&det.isNotEmpty()&&det.size==d.detectors.size&&
            det.values.all{it.id.isNotBlank()&&positive(it.tau)}&&d.stars.isNotEmpty()&&d.stars.size<=3&&d.stars.map{it.id}.distinct().size==d.stars.size&&
            d.stars.all{s->s.id.isNotBlank()&&s.detector in det&&positive(s.tau)&&s.samples.isNotEmpty()&&s.samples.size<=8&&
                s.samples.zipWithNext().all{(a,b)->a.t<b.t&&!(a.group=="B"&&b.group=="A")}&&s.samples.map{it.group}.toSet()==setOf("A","B")&&
                s.samples.all{r->r.t.isFinite()&&r.group in setOf("A","B")&&r.quality>=0&&(!r.admitted||r.quality==0)&&nonnegative(r.error)&&(!r.admitted||r.error>0)&&
                    r.mean.isFinite()&&r.loading.isFinite()&&nonnegative(r.detectorScale)&&nonnegative(r.starScale)}}&&
            // At a detector/time a single observation phase group is declared.
            d.stars.groupBy{it.detector}.values.all{ss->ss.flatMap{it.samples}.groupBy{it.t}.values.all{rows->rows.map{it.group}.distinct().size==1}}
    }
    fun designDigest(d:Design):String {
        fun pack(vararg f:String)=f.joinToString(""){"${it.length}:$it"}
        fun Double.bits()=toBits().toString()
        return ExperimentalTerminal.sha(pack(d.domain,d.modelRole,d.detectors.sortedBy{it.id}.joinToString(""){pack(it.id,it.tau.bits())},
            d.stars.sortedBy{it.id}.joinToString(""){s->pack(s.id,s.detector,s.tau.bits(),s.samples.joinToString(""){r->pack(r.t.bits(),r.group,r.quality.toString(),r.admitted.toString(),r.error.bits(),r.mean.bits(),r.loading.bits(),r.detectorScale.bits(),r.starScale.bits())})}))
    }
    fun generate(d:Design,seed:Long):Generated? {
        if(!valid(d)||seed !in 2026122501L..2026122512L)return null
        val rng=Random(seed)
        fun latent(times:List<Double>,tau:Double):Map<Double,Latent> {
            var prior:Latent?=null;val result=linkedMapOf<Double,Latent>()
            for(t in times.distinct().sorted()){
                val innovation=rng.nextGaussian();val old=prior
                val phi=old?.let{exp(-(t-it.time)/tau)}
                val value=if(phi==null)innovation else phi*checkNotNull(old).value+sqrt(max(0.0,1.0-phi*phi))*innovation
                if(!value.isFinite())error("NONFINITE_LATENT")
                val x=Latent(t,value,phi,innovation);result[t]=x;prior=x
            }
            return result
        }
        return try {
            val detectorLatent=d.detectors.sortedBy{it.id}.associate{det->det.id to latent(d.stars.filter{it.detector==det.id}.flatMap{it.samples.map{r->r.t}},det.tau)}
            val starLatent=d.stars.sortedBy{it.id}.associate{s->s.id to latent(s.samples.map{it.t},s.tau)}
            val rows=d.stars.sortedBy{it.id}.flatMap{s->s.samples.map{r->
                val shared=detectorLatent.getValue(s.detector).getValue(r.t);val local=starLatent.getValue(s.id).getValue(r.t);val white=rng.nextGaussian()
                val x=r.mean+r.loading*r.detectorScale*shared.value+r.starScale*local.value+r.error*white
                if(!x.isFinite())error("NONFINITE_FLUX")
                Row(s.id,s.detector,r,x.takeIf{r.admitted},shared,local,white)
            }}
            Generated(seed,designDigest(d),rows)
        }catch(_:IllegalStateException){null}
    }
    /** Analytic conditional covariance of the frozen synthetic model; null
     * for absent/unadmitted measurement, not an estimated flight covariance. */
    fun covariance(d:Design,starA:String,timeA:Double,starB:String,timeB:Double):Double? {
        if(!valid(d))return null
        val a=d.stars.singleOrNull{it.id==starA}?:return null;val b=d.stars.singleOrNull{it.id==starB}?:return null
        val x=a.samples.singleOrNull{it.t==timeA}?:return null;val y=b.samples.singleOrNull{it.t==timeB}?:return null
        if(!x.admitted||!y.admitted)return null
        val dt=abs(timeB-timeA)
        val det=if(a.detector==b.detector)x.loading*x.detectorScale*y.loading*y.detectorScale*exp(-dt/d.detectors.single{it.id==a.detector}.tau) else 0.0
        val residual=if(a.id==b.id)x.starScale*y.starScale*exp(-dt/a.tau) else 0.0
        val white=if(a.id==b.id&&timeA==timeB)x.error*x.error else 0.0
        return (det+residual+white).takeIf{it.isFinite()}
    }
}
