package com.synthesis.engine.xilon

import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

/** Exact actual spectrum callback, finite synthetic fixture only. No scientific threshold. */
private class SmallSpectrum:Engine.BlsSpectrum {
    val scores=mutableListOf<Double>()
    override var count=0;private set
    override var peak=Engine.BlsPeak(-1,0.0,0,1,0.0);private set
    override fun append(score:Double){require(score.isFinite()&&score>=0);scores.add(score)}
    override fun commit(count:Int,peak:Engine.BlsPeak){check(count==scores.size);this.count=count;this.peak=peak}
    override fun replay(accept:(Double)->Unit){check(scores.size==count);scores.forEach(accept)}
}
fun main(){
    val temp=Files.createTempDirectory("synthetic-v3-checkpoint")
    try{
        val shape=listOf(0.0,.25,65.0/256,.5,.75,.875)
        val rows=List(4){it}.flatMap{k->shape.map {ph->
            val f=if(ph==.25||ph==65.0/256)-.02 else 0.0
            RawFitsCadence(k+ph,1.0+f,f,.01,.01)
        }}
        val digest=AlternateScoreEvidence.inputDigest(rows)
        val spectrum=SmallSpectrum()
        val out=checkNotNull(Engine().scanBoxLeastSquares(rows,.25,1.0,exactGridPoints=17,spectrum=spectrum,
            collectShadowRegions=true,adaptiveRegions=true))
        check(spectrum.count==17&&spectrum.scores.size==17&&out.maximumSignalResidue==spectrum.scores.max())
        check(out.shadowRegionTrials.isNotEmpty())
        fun hash(x:String)=ResearchAlternateCheckpoint.digest(x.toByteArray(Charsets.UTF_8))
        val grid=hash("EXACT_SYNTHETIC_311_SOURCE|.25|1.0|17|$digest|"+spectrum.scores.joinToString(","){it.toBits().toString()})
        fun plan(pass:Int=1,periods:List<Double> = out.shadowRegionTrials,input:String=digest,gridId:String=grid)=
            ResearchAlternateCheckpoint.Plan(hash("SYNTHETIC_ADAPTIVE_V3"),gridId,input,pass,"ADAPTIVE_A_ONLY",periods)
        fun path(c:ResearchAlternateCheckpoint,rank:Int)=c.directory.resolve("rank-$rank.bin")
        fun board(p:ResearchAlternateCheckpoint.Plan=plan())=ResearchAlternateCheckpoint(temp,p)
        val c=board()
        check(!c.progress().allRequestedRowsVerified&&!c.progress().allRequestedScoresFinite)
        val first=c.runRank(1,rows);check(first.state==ResearchAlternateCheckpoint.ReadState.VALID)
        val oldBytes=Files.readAllBytes(path(c,1))
        check(c.runRank(1,rows)==first&&Files.readAllBytes(path(c,1)).contentEquals(oldBytes))
        // Recreate exactly the same plan from the on-disk checkpoint; no reevaluation of stored rank.
        val restarted=board()
        check(restarted.read(1)==first)
        for(rank in 2..out.shadowRegionTrials.size)check(restarted.runRank(rank,rows).state==ResearchAlternateCheckpoint.ReadState.VALID)
        val terminal=restarted.progress()
        check(terminal.states.size==out.shadowRegionTrials.size&&terminal.allRequestedRowsVerified)
        for((i,read) in terminal.states.withIndex()){
            val e=checkNotNull(read.evidence)
            val actual=AlternateScoreEvidence.evaluate(rows,out.shadowRegionTrials[i],i+1,digest)
            check(e==actual&&e.selectedRank==i+1&&e.periodDays.toBits()==out.shadowRegionTrials[i].toBits())
        }
        check(terminal.allRequestedScoresFinite==terminal.states.all{it.evidence!!.maximumSignalResidue?.isFinite()==true})
        // Distinct pass, grid, input or order have separate identity and never re-use historical row.
        for(p in listOf(plan(pass=2),plan(gridId=hash("other")),plan(input=hash("other")),plan(periods=out.shadowRegionTrials.reversed()+2.0))){
            val other=board(p);check(other.identity!=c.identity&&!other.progress().allRequestedScoresFinite)
        }
        check(runCatching{plan(periods=listOf(1.0,1.0))}.isFailure)
        check(c.runRank(1,rows.dropLast(1)).state==ResearchAlternateCheckpoint.ReadState.CORRUPT_OR_UNVERIFIED)
        check(Files.readAllBytes(path(c,1)).contentEquals(oldBytes))
        // Hash corruption, old schema (rehashed), overflow, duplicate/out-of-order and missing are explicit.
        val corrupt=oldBytes.copyOf();corrupt[0]=(corrupt[0].toInt() xor 1).toByte();Files.write(path(c,1),corrupt)
        check(c.read(1).state==ResearchAlternateCheckpoint.ReadState.CORRUPT_OR_UNVERIFIED&&!c.progress().allRequestedScoresFinite)
        check(c.runRank(1,rows).state==ResearchAlternateCheckpoint.ReadState.CORRUPT_OR_UNVERIFIED&&Files.readAllBytes(path(c,1)).contentEquals(corrupt))
        val payload=oldBytes.copyOfRange(32,oldBytes.size)
        val marker="HUNTER_RESEARCH_ALTERNATE_RAW_SCORE_V3".toByteArray()
        check(payload.copyOfRange(2,2+marker.size).contentEquals(marker))
        payload[2+marker.size-1]='2'.code.toByte()
        Files.write(path(c,1),MessageDigest.getInstance("SHA-256").digest(payload)+payload)
        check(c.read(1).state==ResearchAlternateCheckpoint.ReadState.CORRUPT_OR_UNVERIFIED)
        Files.write(path(c,1),ByteArray(ResearchAlternateCheckpoint.MAX_ROW+1))
        check(c.read(1).state==ResearchAlternateCheckpoint.ReadState.CORRUPT_OR_UNVERIFIED)
        Files.write(path(c,1),oldBytes)
        val extra=path(c,out.shadowRegionTrials.size+1);Files.write(extra,oldBytes)
        check(c.progress().unexpectedEntries&&!c.progress().allRequestedRowsVerified);Files.delete(extra)
        if(out.shadowRegionTrials.size>=2){
            val p2=path(c,2);val b2=Files.readAllBytes(p2);Files.write(p2,oldBytes)
            check(c.read(2).state==ResearchAlternateCheckpoint.ReadState.CORRUPT_OR_UNVERIFIED);Files.write(p2,b2)
        }
        Files.delete(path(c,1));check(c.read(1).state==ResearchAlternateCheckpoint.ReadState.MISSING&&!c.progress().allRequestedRowsVerified)
        check(runCatching{c.runRank(1,rows){error("cancelled")}}.isFailure&&c.read(1).state==ResearchAlternateCheckpoint.ReadState.MISSING)
        check(c.runRank(1,rows)==first)
        // No measured score vs valid zero survive storage as distinctly typed evidence.
        val scattered=(0 until 10).map{i->RawFitsCadence(i/10.0,1.0,if(i%2==0).001 else 0.0,.01)}
        fun single(r:List<RawFitsCadence>,id:String)=board(plan(periods=listOf(1.0),input=AlternateScoreEvidence.inputDigest(r),gridId=hash(id)))
        val zero=single(scattered,"ZERO");val zr=checkNotNull(zero.runRank(1,scattered).evidence)
        check(zr.status==AlternateScoreEvidence.Status.FINITE_NO_BOX&&zr.maximumSignalResidue==0.0&&zero.progress().allRequestedScoresFinite)
        val flat=rows.map{it.copy(detrendedFlux=0.0)}
        val unavailable=single(flat,"UNAVAILABLE");val ur=checkNotNull(unavailable.runRank(1,flat).evidence)
        check(ur.status==AlternateScoreEvidence.Status.UNAVAILABLE&&ur.maximumSignalResidue==null&&unavailable.progress().allRequestedRowsVerified&&!unavailable.progress().allRequestedScoresFinite)
        val empty=board(plan(periods=emptyList(),gridId=hash("EMPTY")))
        check(empty.progress().allRequestedRowsVerified&&!empty.progress().allRequestedScoresFinite)
        println("ACTUAL_ADAPTIVE_RANK_CHECKPOINT_V3_PASS")
    }finally{temp.toFile().deleteRecursively()}
}
