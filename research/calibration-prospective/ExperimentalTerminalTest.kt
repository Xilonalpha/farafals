package experimental.hunter

import experimental.hunter.ExperimentalTerminal.BASE_SHA
import experimental.hunter.ExperimentalTerminal.PROTOCOL_SHA
import experimental.hunter.ExperimentalTerminal.DOMAIN
import experimental.hunter.ExperimentalTerminal.Kind
import experimental.hunter.ExperimentalTerminal.Status
import experimental.hunter.ExperimentalTerminal.Lane
import experimental.hunter.ExperimentalTerminal.Requirement
import experimental.hunter.ExperimentalTerminal.Manifest
import experimental.hunter.ExperimentalTerminal.Event
import experimental.hunter.ExperimentalTerminal.DevScore
import experimental.hunter.ExperimentalTerminal.sha
import experimental.hunter.ExperimentalTerminal.rank
import experimental.hunter.ExperimentalTerminal.createTailMap
import experimental.hunter.ExperimentalTerminal.projectGrid
import experimental.hunter.ExperimentalTerminal.gridStratum
import experimental.hunter.ExperimentalTerminal.projectAstropy
import experimental.hunter.ExperimentalTerminal.projectCoherent
import experimental.hunter.ConditionalSimulator.Sample
import experimental.hunter.ConditionalSimulator.Star
import experimental.hunter.ConditionalSimulator.Detector
import experimental.hunter.ConditionalSimulator.Design
import experimental.hunter.ConditionalSimulator.generate
import experimental.hunter.ConditionalSimulator.designDigest
import experimental.hunter.ConditionalSimulator.covariance
import kotlin.math.*

// Standalone deterministic tests, no Android/JUnit dependency. Execute only after prereg pin.
fun main(){
    var passed=0
    fun test(name:String,block:()->Unit){block();passed++;println("PASS $name")}
    fun close(a:Double,b:Double)=check(abs(a-b)<=1e-12){"$a != $b"}
    val src=BASE_SHA;val protocol=PROTOCOL_SHA;val target=sha("synthetic target");val products=sha("synthetic products")
    val g=Lane(Kind.GRID_MAX_SR,"STANDARD",1,0,gridStratum("KOTLIN_WEIGHTED_SIGNAL_RESIDUE_V1","REV",256,25,4,"SYNTHETIC_DESIGN"))
    val a=Lane(Kind.ASTROPY_A_RANK_LOGL,"ASTROPY_REFIT",1,1,"SYNTHETIC_RANK_1_OF_1")
    val c=Lane(Kind.COHERENT_A_IMPROVEMENT,"COHERENT_A_ONLY_NOMINATION",1,0,"SYNTHETIC_DESIGN")
    val p=Lane(Kind.POLICY,"STANDARD_FIXED_B_AND_MORPHOLOGY",1,0,"FIXED_A_B")
    val absent=Lane(Kind.PROVEN_ABSENT,"ULTRA_REVIEW_ONLY",1,0,"NON_NATIVE_POLICY")
    fun requirement(id:String,l:Lane)=Requirement(id,sha("input:$id"),l)
    val rq=listOf(requirement("g",g),requirement("a",a),requirement("c",c),requirement("p",p),requirement("u",absent))
    val m=Manifest("EVALUATION",target,products,src,protocol,DOMAIN,true,sha("synthetic declared closure"),rq)
    fun event(q:Requirement,score:Double?,status:Status=Status.FINITE)=Event(q.id,q.eventInputSha,target,products,src,q.lane,status,score,sha("receipt:${q.id}"))
    val rows=listOf(event(rq[0],3.0),event(rq[1],5.0),event(rq[2],0.0),event(rq[3],null,Status.VERIFIED_POLICY),event(rq[4],null,Status.VERIFIED_ABSENCE))
    fun map(l:Lane,values:List<Double>)=checkNotNull(createTailMap(l,values.mapIndexed{i,s->DevScore("dev-$i",l,"SYNTHETIC_DEVELOPMENT",s,sha("dev:$i:${l.name}"))}))
    val maps=listOf(map(g,listOf(1.0,2.0,3.0)),map(a,listOf(1.0,4.0,5.0)),map(c,listOf(1.0,2.0,3.0)))
    test("tail arithmetic and deterministic ties") {val r=rank(m,rows,maps);close(checkNotNull(r.value),ln(2.0));check(r.winningEvent=="a"&&r.tiedEvents==listOf("a","g")&&r.contributingScores==3&&!r.calibrationEligible&&r.probability==null)}
    test("order invariant and exact retry dedup") {val r=rank(m,rows.reversed()+rows[0],maps.reversed());close(checkNotNull(r.value),ln(2.0));check(r.exactRetryCopies==1&&r.uniqueEvents==5)}
    test("conflicting retry") {check(rank(m,rows+rows[0].copy(score=4.0),maps).value==null)}
    test("missing/extra") {check(rank(m,rows.dropLast(1),maps).value==null);check(rank(m,rows+rows[0].copy(id="other"),maps).value==null)}
    test("target/product/closure mismatch") {check(rank(m,rows.map{if(it.id=="g")it.copy(productSha=sha("wrong"))else it},maps).value==null);check(rank(m.copy(closed=false),rows,maps).value==null);check(rank(m.copy(domain="FLIGHT"),rows,maps).value==null)}
    test("missing or censored numeric score") {check(rank(m,rows.map{if(it.id=="g")it.copy(score=null,status=Status.UNAVAILABLE)else it},maps).value==null)}
    test("unproved absence and policy") {check(rank(m,rows.map{if(it.id=="u")it.copy(status=Status.UNSUPPORTED)else it},maps).value==null);check(rank(m,rows.map{if(it.id=="p")it.copy(score=0.0)else it},maps).value==null)}
    test("absent-only not zero") {check(rank(m.copy(requirements=listOf(rq[4])),listOf(rows[4]),emptyList()).value==null)}
    test("visited alternate unsupported") {val q=requirement("alt",Lane(Kind.ALTERNATE_GAIN_UNAVAILABLE,"ALTERNATE_REFIT",2,1,"synthetic"));check(rank(m.copy(requirements=rq+q),rows+event(q,null,Status.UNSUPPORTED),maps).value==null)}
    test("map missing or leakage") {check(rank(m,rows,maps.dropLast(1)).value==null);val leak=checkNotNull(createTailMap(g,listOf(DevScore("EVALUATION",g,"SYNTHETIC_DEVELOPMENT",3.0,sha("leak")))));check(rank(m,rows,maps.drop(1)+leak).value==null);check(createTailMap(g,listOf(DevScore("x",g,"VALIDATION",3.0,sha("bad"))))==null)}
    val grid=mapOf<String,Any?>("band" to "STANDARD","pass" to 1,"requestedGridPoints" to 4,"completedGridPoints" to 4,"remainingGridPoints" to 0,"executed" to true,"phaseBins" to 256,"maxWidthBins" to 25,"scoreEvidenceStatus" to "FINITE_UNCENSORED_GRID_STATISTICS","statisticId" to "KOTLIN_WEIGHTED_SIGNAL_RESIDUE_V1","weightingMode" to "WEIGHTED_FLUX_ERR","algorithmRevision" to "REV","spectrumIdentitySha256" to sha("spectrum"),"maximumBlsSignalResidue" to 3.0,"uncensoredBlsSde" to 5.0)
    test("actual field projection not SDE") {check(projectGrid(grid,g,"SYNTHETIC_DESIGN")==3.0);check(projectGrid(grid+mapOf("maximumBlsSignalResidue" to 0.0),g,"SYNTHETIC_DESIGN")==0.0);check(projectGrid(grid+mapOf("remainingGridPoints" to 1),g,"SYNTHETIC_DESIGN")==null);check(projectGrid(grid+mapOf("maximumBlsSignalResidue" to null),g,"SYNTHETIC_DESIGN")==null);check(projectGrid(grid,g,"different") == null)}
    test("actual Astropy/coherent source projection") {check(projectAstropy(mapOf("outcome" to "BOX_TESTED","box" to mapOf("logLikelihood" to 5.0)))==5.0);check(projectAstropy(mapOf("outcome" to "NO_BOX","box" to mapOf("logLikelihood" to 5.0)))==null);val nomination=mapOf("scope" to "SHADOW_ONLY_NO_PROMOTION","nominationUsesHoldoutFlux" to false,"method" to "A_ONLY_TWO_TEMPORAL_HALVES_COMMON_DEPTH_V2","status" to "SHADOW_LOCAL_ONLY","trialPeriods" to 4,"conditionalWhiteImprovementNotSde" to 3.0);check(projectCoherent(nomination)==3.0);check(projectCoherent(nomination+mapOf("status" to "UNSEARCHED_BUDGET"))==null)}

    // Fixed one synthetic design, 3 x 8 epochs, long A/B gap, nonstationary scales and explicit masks.
    val times=listOf(0.0,0.1,0.2,0.3,2.0,2.1,2.2,2.3)
    fun star(id:String,det:String,loading:Double,tau:Double,masked:Int)=Star(id,det,tau,times.mapIndexed{i,t->
        Sample(t,if(i<4)"A" else "B",if(i==masked)1 else 0,i!=masked,0.2+0.01*i,1.0,loading,
            if(i<4)1.0 else 1.4,if(i<4)0.3 else 0.6)})
    val d=Design(ConditionalSimulator.DOMAIN,"SYNTHETIC_DEVELOPMENT_FIXED",listOf(Detector("D",0.8),Detector("E",0.5)),
        listOf(star("A","D",1.0,0.4,2),star("B","D",-0.7,0.3,5),star("C","E",0.8,0.6,6)))
    // Exactly 12 preregistered generated fixtures, plus one same-seed reproducibility repeat.
    val generated=(2026122501L..2026122512L).map{checkNotNull(generate(d,it))}
    test("immutable time/masks/errors and synchronized shared detector") {for(x in generated){check(x.designDigest==designDigest(d)&&x.rows.size==24);for(star in d.stars){val rr=x.rows.filter{it.star==star.id};check(rr.map{it.metadata}==star.samples);check(rr.all{(it.generatedFlux!=null)==it.metadata.admitted});for(v in rr){val expected=v.metadata.mean+v.metadata.loading*v.metadata.detectorScale*v.detectorLatent.value+v.metadata.starScale*v.starLatent.value+v.metadata.error*v.white;if(v.metadata.admitted)close(checkNotNull(v.generatedFlux),expected)}};for(t in times){val aRow=x.rows.single{it.star=="A"&&it.metadata.t==t};val bRow=x.rows.single{it.star=="B"&&it.metadata.t==t};val cRow=x.rows.single{it.star=="C"&&it.metadata.t==t};check(aRow.detectorLatent==bRow.detectorLatent&&aRow.detector!=cRow.detector)}}}
    test("actual elapsed A/B transition and deterministic repeat") {for(x in generated){val g=x.rows.filter{it.star=="A"};val before=g[3].detectorLatent;val after=g[4].detectorLatent;val phi=exp(-(2.0-0.3)/0.8);close(checkNotNull(after.phi),phi);close(after.value,phi*before.value+sqrt(1-phi*phi)*after.innovation)};check(generate(d,2026122501L)==generated.first())}
    test("analytic conditional covariance") {close(checkNotNull(covariance(d,"A",0.0,"B",0.0)),-0.7);close(checkNotNull(covariance(d,"A",0.3,"B",2.0)),-0.7*1.4*exp(-(2.0-0.3)/0.8));close(checkNotNull(covariance(d,"A",0.0,"A",0.0)),1.0+0.3*0.3+0.2*0.2);close(checkNotNull(covariance(d,"A",0.0,"C",0.0)),0.0);check(covariance(d,"A",0.2,"B",0.2)==null)}
    test("invalid design fail closed") {check(generate(d.copy(domain="FLIGHT"),2026122501L)==null);check(generate(d.copy(stars=listOf(d.stars[0].copy(samples=d.stars[0].samples.reversed()))+d.stars.drop(1)),2026122501L)==null);check(generate(d.copy(detectors=listOf(Detector("D",0.0),d.detectors[1])),2026122501L)==null);check(generate(d,1L)==null)}
    // Descriptive empirical cross-star covariance only, not a pass/fail criterion.
    val pairs=generated.map{x->x.rows.single{it.star=="A"&&it.metadata.t==0.0}.generatedFlux!! to x.rows.single{it.star=="B"&&it.metadata.t==0.0}.generatedFlux!!}
    val av=pairs.map{it.first}.average();val bv=pairs.map{it.second}.average()
    println("SYNTHETIC_DESCRIPTIVE_COV_N12="+pairs.sumOf{(it.first-av)*(it.second-bv)}/(pairs.size-1))
    println("SYNTHETIC_CONDITIONAL_COV_EXPECTED="+covariance(d,"A",0.0,"B",0.0))
    println("PASS_COUNT=$passed; GENERATED=12; SAME_SEED_REPEAT=1; NO_FLIGHT_OR_CALIBRATION")
}
