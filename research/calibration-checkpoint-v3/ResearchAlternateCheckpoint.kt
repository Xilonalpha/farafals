package com.synthesis.engine.xilon

import java.io.*
import java.nio.file.*
import java.security.MessageDigest

/** Research-only versioned raw-score checkpoint, never an Android worker or probability. */
internal class ResearchAlternateCheckpoint(root:Path, private val plan:Plan) {
    companion object {
        const val REVISION="HUNTER_RESEARCH_ALTERNATE_RAW_SCORE_V3"
        const val MAX_ROW=4096 // Existing production alternate envelope bound, symmetric here.
        private val hex=Regex("[0-9a-f]{64}")
        fun digest(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
        private fun bytes(write:(DataOutputStream)->Unit):ByteArray {
            val b=ByteArrayOutputStream();DataOutputStream(b).use(write);return b.toByteArray()
        }
        fun planIdentity(p:Plan):String = digest(bytes { d ->
            d.writeUTF(REVISION);d.writeUTF(AlternateScoreEvidence.BASE);d.writeUTF(p.planSha)
            d.writeUTF(p.gridSha);d.writeUTF(p.inputSha);d.writeInt(p.pass);d.writeUTF(p.reason)
            d.writeInt(p.periods.size);p.periods.forEach{d.writeLong(it.toBits())}
        })
    }
    class Plan(val planSha:String,val gridSha:String,val inputSha:String,val pass:Int,val reason:String,periods:List<Double>) {
        val periods=periods.toList()
        init{
            require(listOf(planSha,gridSha,inputSha).all{hex.matches(it)}&&pass>0&&reason.matches(Regex("[A-Z_]{1,64}")))
            require(this.periods.all{it.isFinite()&&it>0}&&this.periods.distinct().size==this.periods.size)
        }
    }
    val identity=planIdentity(plan)
    val directory:Path=root.resolve("alternates-v3-$identity")
    enum class ReadState { MISSING, VALID, CORRUPT_OR_UNVERIFIED }
    data class Read(val state:ReadState,val evidence:AlternateScoreEvidence.Evidence?=null)
    data class Progress(val states:List<Read>,val unexpectedEntries:Boolean) {
        val allRequestedRowsVerified get()=!unexpectedEntries&&states.all{it.state==ReadState.VALID}
        // No requested search and unavailable score are never certified rank values.
        val allRequestedScoresFinite get()=states.isNotEmpty()&&allRequestedRowsVerified&&
            states.all{it.evidence?.maximumSignalResidue?.isFinite()==true}
    }
    private fun path(rank:Int)=directory.resolve("rank-$rank.bin")
    private fun valid(rank:Int,e:AlternateScoreEvidence.Evidence):Boolean {
        if(rank !in 1..plan.periods.size || e.domain!=AlternateScoreEvidence.DOMAIN ||e.baseSha!=AlternateScoreEvidence.BASE||
            e.inputSha!=plan.inputSha||e.selectedRank!=rank||e.periodDays.toBits()!=plan.periods[rank-1].toBits()||
            e.phaseBins!=256||e.maxWidthBins!=25||!e.reason.matches(Regex("[A-Z_]{1,80}"))) return false
        val sr=e.maximumSignalResidue;val g=e.conditionalIndependentWhiteDeltaLogL;val b=e.box
        if(e.status==AlternateScoreEvidence.Status.UNAVAILABLE)return sr==null&&g==null&&b==null
        if(e.reason!="COMPLETE_FIXED_TRIAL"||sr==null||!sr.isFinite()||sr<0||
            e.weightingMode !in setOf("WEIGHTED_FLUX_ERR","UNWEIGHTED_NO_FLUX_ERR"))return false
        if(e.weightingMode=="WEIGHTED_FLUX_ERR"&&(g==null||!g.isFinite()||g<0))return false
        if(e.weightingMode=="UNWEIGHTED_NO_FLUX_ERR"&&g!=null)return false
        if(e.status==AlternateScoreEvidence.Status.FINITE_NO_BOX)return sr==0.0&&b==null&&(g==null||g==0.0)
        return sr>0&&b!=null&&b.periodDays.toBits()==e.periodDays.toBits()&&b.epochBtjd.isFinite()&&
            b.durationHours.isFinite()&&b.durationHours>0&&b.durationHours<=24*b.periodDays&&b.depthPpm.isFinite()&&b.depthPpm>0&&b.depthPpm<=1e6
    }
    private fun payload(rank:Int,e:AlternateScoreEvidence.Evidence):ByteArray=bytes { d ->
        fun string(v:String?){d.writeBoolean(v!=null);if(v!=null)d.writeUTF(v)}
        fun number(v:Double?){d.writeBoolean(v!=null);if(v!=null)d.writeLong(v.toBits())}
        d.writeUTF(REVISION);d.writeUTF(identity);d.writeInt(rank)
        d.writeUTF(e.domain);d.writeUTF(e.baseSha);d.writeUTF(e.inputSha);d.writeInt(e.selectedRank);d.writeLong(e.periodDays.toBits())
        d.writeInt(e.phaseBins);d.writeInt(e.maxWidthBins);string(e.weightingMode);d.writeUTF(e.status.name);d.writeUTF(e.reason)
        number(e.maximumSignalResidue);number(e.conditionalIndependentWhiteDeltaLogL)
        d.writeBoolean(e.box!=null);if(e.box!=null){d.writeLong(e.box.periodDays.toBits());d.writeLong(e.box.epochBtjd.toBits());d.writeLong(e.box.durationHours.toBits());d.writeLong(e.box.depthPpm.toBits())}
    }
    private fun envelope(rank:Int,e:AlternateScoreEvidence.Evidence):ByteArray {
        require(valid(rank,e))
        val p=payload(rank,e);val out=MessageDigest.getInstance("SHA-256").digest(p)+p
        require(out.size<=MAX_ROW);return out
    }
    private fun decode(rank:Int,raw:ByteArray):AlternateScoreEvidence.Evidence? {
        if(raw.size !in 33..MAX_ROW)return null
        val p=raw.copyOfRange(32,raw.size)
        if(!MessageDigest.isEqual(raw.copyOfRange(0,32),MessageDigest.getInstance("SHA-256").digest(p)))return null
        return try{
            DataInputStream(ByteArrayInputStream(p)).use { d ->
                fun string()=if(d.readBoolean())d.readUTF() else null
                fun number()=if(d.readBoolean())Double.fromBits(d.readLong()) else null
                if(d.readUTF()!=REVISION||d.readUTF()!=identity||d.readInt()!=rank)return null
                val domain=d.readUTF();val source=d.readUTF();val input=d.readUTF();val selected=d.readInt();val period=Double.fromBits(d.readLong())
                val bins=d.readInt();val widths=d.readInt();val mode=string();val status=AlternateScoreEvidence.Status.valueOf(d.readUTF());val reason=d.readUTF()
                val sr=number();val gain=number()
                val b=if(d.readBoolean())Engine.BlsDiagnosticBox(Double.fromBits(d.readLong()),Double.fromBits(d.readLong()),Double.fromBits(d.readLong()),Double.fromBits(d.readLong()))else null
                val e=AlternateScoreEvidence.Evidence(domain,source,input,selected,period,bins,widths,mode,status,reason,sr,gain,b)
                e.takeIf{d.read()==-1&&valid(rank,it)&&envelope(rank,it).contentEquals(raw)}
            }
        }catch(_:IOException){null}catch(_:IllegalArgumentException){null}
    }
    fun read(rank:Int):Read {
        require(rank in 1..plan.periods.size)
        val f=path(rank)
        if(!Files.exists(f,LinkOption.NOFOLLOW_LINKS))return Read(ReadState.MISSING)
        if(!Files.isRegularFile(f,LinkOption.NOFOLLOW_LINKS))return Read(ReadState.CORRUPT_OR_UNVERIFIED)
        return try {
            val raw=Files.newInputStream(f).use{it.readNBytes(MAX_ROW+1)}
            val e=decode(rank,raw)?:return Read(ReadState.CORRUPT_OR_UNVERIFIED)
            Read(ReadState.VALID,e)
        }catch(_:IOException){Read(ReadState.CORRUPT_OR_UNVERIFIED)}
    }
    fun progress():Progress {
        val expected=(1..plan.periods.size).map{"rank-$it.bin"}.toSet()
        val extra=try{Files.isDirectory(directory)&&Files.newDirectoryStream(directory).use{ds->ds.any{it.fileName.toString() !in expected}}}catch(_:IOException){true}
        return Progress((1..plan.periods.size).map(::read),extra)
    }
    /** Evaluates only the actual frozen shortlisted period and exact A input. A corrupt row is not silently replaced. */
    fun runRank(rank:Int,rows:List<RawFitsCadence>,checkActive:()->Unit={}):Read {
        require(rank in 1..plan.periods.size)
        if(AlternateScoreEvidence.inputDigest(rows)!=plan.inputSha)return Read(ReadState.CORRUPT_OR_UNVERIFIED)
        val prev=read(rank);if(prev.state!=ReadState.MISSING)return prev
        checkActive()
        val e=AlternateScoreEvidence.evaluate(rows,plan.periods[rank-1],rank,plan.inputSha,checkActive=checkActive)
        val raw=envelope(rank,e)
        checkActive()
        Files.createDirectories(directory)
        val temp=Files.createTempFile(directory,"rank-$rank-",".part")
        try{
            FileOutputStream(temp.toFile()).use{it.write(raw);it.fd.sync()}
            // Atomic no-replacement publication on the Linux research filesystem.
            // A concurrent/duplicate writer cannot overwrite evidence.
            try{Files.createLink(path(rank),temp)}catch(_:FileAlreadyExistsException){return Read(ReadState.CORRUPT_OR_UNVERIFIED)}
            val actual=Files.newInputStream(path(rank)).use{it.readNBytes(MAX_ROW+1)}
            if(!actual.contentEquals(raw))return Read(ReadState.CORRUPT_OR_UNVERIFIED)
            return read(rank)
        }finally{Files.deleteIfExists(temp)}
    }
}
