package com.synthesis.service.worker

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption

/** Operational receipt only; no null label, complete-family assertion or FAP. */
internal object HunterTargetOutcomeReceipt {
    private const val GRID_SCORE_SCOPE = "EVALUATED_GLOBAL_BLS_GRID_ONLY_NOT_COMPLETE_SEARCH_FAMILY"
    private const val IDENTITY_SCOPE = "HUNTER_BLS_CHECKPOINT_INPUT_IDENTITY_NOT_SPECTRUM_CONTENT_SHA256"
    private const val MAXIMA_SCOPE = "OBSERVED_COMPLETED_BLS_GRIDS_ONLY_NO_FAMILY_MAXIMUM_OR_FAP"
    private val identityPattern = Regex("[0-9a-f]{64}")
    private val gridKeys = listOf("band","pass","minimumDays","maximumDays","requestedGridPoints",
        "completedGridPoints","remainingGridPoints","requiredGridPoints","executed","reason","phase",
        "scoreStore","requestedWork","spentWork","limitWork","discoverySpanDays","validationSpanDays",
        "gridDriftDays","discoveryCadences","phaseBins","maxWidthBins","completedAlternatives","requiredAlternatives","blocked",
        "spectrumIdentitySha256","spectrumIdentityScope","scoreEvidenceScope","scoreEvidenceStatus",
        "statisticId","uncensoredSdeStatisticId","algorithmRevision","uncensoredBlsSde","maximumBlsSignalResidue",
        "weightingMode","detectionStatus","winnerPeriodDays","winnerEpochBtjd","winnerDurationHours","winnerDepthPpm")
    fun compactGrid(value: JSONObject): JSONObject = JSONObject().apply {
        gridKeys.forEach { if (value.has(it)) put(it,value.opt(it) ?: JSONObject.NULL) }
    }

    private fun gridCount(grid: JSONObject, field: String): Int? {
        val n = (grid.opt(field) as? Number)?.toDouble() ?: return null
        return n.takeIf { it.isFinite() && it >= 0.0 && it <= Int.MAX_VALUE && it == it.toInt().toDouble() }?.toInt()
    }
    private fun completedGrid(grid: JSONObject): Boolean {
        val requested = gridCount(grid,"requestedGridPoints") ?: return false
        return requested >= 2 && grid.opt("executed") == true &&
            gridCount(grid,"completedGridPoints") == requested && gridCount(grid,"remainingGridPoints") == 0
    }

    private fun nonnegativeFinite(value: Double?): Double? =
        value?.takeIf { it.isFinite() && it >= 0.0 }
    private fun measured(grid: JSONObject, key: String): Double? =
        nonnegativeFinite((grid.opt(key) as? Number)?.toDouble())

    /** Keep the existing checkpoint's exact input SHA, not another hash of that SHA.
     * Partial/pending grid receipts can carry this identity without a score. */
    fun withBlsSpectrumIdentity(grid: JSONObject, checkpointIdentity: ByteArray): JSONObject {
        require(checkpointIdentity.size == 32)
        return grid.put("spectrumIdentitySha256", checkpointIdentity.joinToString("") { "%02x".format(it) })
            .put("spectrumIdentityScope", IDENTITY_SCOPE)
    }

    /** Preserve both *uncensored* BLS grid statistics prior to promotion/morphology
     * gates. A finite zero from the actual completed scan is measured; a missing,
     * nonfinite or incomplete result must not become zero. SDE is not FAP. */
    fun withCompletedBlsScore(
        grid: JSONObject, checkpointIdentity: ByteArray, uncensoredSde: Double?,
        maximumSignalResidue: Double?, weightingMode: String, detectionStatus: String,
        discoveryCadences: Int, winnerPeriodDays: Double? = null,
        winnerEpochBtjd: Double? = null, winnerDurationHours: Double? = null, winnerDepthPpm: Double? = null,
        algorithmRevision: String = "SINTESYS_BLS_256_PHASE_V1",
    ): JSONObject {
        require(algorithmRevision.isNotBlank())
        withBlsSpectrumIdentity(grid,checkpointIdentity)
        val complete = completedGrid(grid)
        val statisticId = when(weightingMode) {
            "WEIGHTED_FLUX_ERR" -> "KOTLIN_WEIGHTED_SIGNAL_RESIDUE_V1"
            "UNWEIGHTED_NO_FLUX_ERR" -> "KOTLIN_UNWEIGHTED_SIGNAL_RESIDUE_V1"
            else -> null
        }
        val sde = if (complete && statisticId != null) nonnegativeFinite(uncensoredSde) else null
        val sr = if (complete && statisticId != null) nonnegativeFinite(maximumSignalResidue) else null
        val winner = complete && winnerPeriodDays?.let { it.isFinite() && it > 0.0 } == true &&
            winnerEpochBtjd?.isFinite() == true && winnerDurationHours?.let { it.isFinite() && it > 0.0 } == true &&
            winnerDepthPpm?.let { it.isFinite() && it > 0.0 && it < 1e6 } == true
        return grid.put("scoreEvidenceScope",GRID_SCORE_SCOPE)
            .put("scoreEvidenceStatus", when {
                !complete -> "GRID_NOT_COMPLETE"
                sde == null || sr == null -> "GRID_STATISTIC_UNAVAILABLE"
                else -> "FINITE_UNCENSORED_GRID_STATISTICS"
            })
            .put("statisticId",statisticId ?: JSONObject.NULL)
            .put("algorithmRevision",algorithmRevision)
            .put("uncensoredSdeStatisticId",if(statisticId != null) "KOTLIN_BLS_GRID_SDE_V1" else JSONObject.NULL)
            .put("uncensoredBlsSde",sde ?: JSONObject.NULL)
            .put("maximumBlsSignalResidue",sr ?: JSONObject.NULL)
            .put("winnerPeriodDays",if(winner) winnerPeriodDays else JSONObject.NULL)
            .put("winnerEpochBtjd",if(winner) winnerEpochBtjd else JSONObject.NULL)
            .put("winnerDurationHours",if(winner) winnerDurationHours else JSONObject.NULL)
            .put("winnerDepthPpm",if(winner) winnerDepthPpm else JSONObject.NULL)
            .put("weightingMode",weightingMode)
            .put("detectionStatus",detectionStatus)
            .put("discoveryCadences",discoveryCadences.takeIf { it > 0 } ?: JSONObject.NULL)
    }

    private data class GridLane(val band: String, val statistic: String, val revision: String,
                                val phaseBins: Int?, val maxWidthBins: Int?)
    private fun lane(grid: JSONObject) = GridLane(grid.optString("band"),grid.optString("statisticId"),
        grid.optString("algorithmRevision"),gridCount(grid,"phaseBins"),gridCount(grid,"maxWidthBins"))

    /** Missing legacy geometry remains unknown; declared invalid geometry is
     * rejected from score summaries, not silently mapped to a legacy lane. */
    private fun validGridGeometry(grid: JSONObject): Boolean {
        val phase = gridCount(grid,"phaseBins")
        val width = gridCount(grid,"maxWidthBins")
        if (grid.has("phaseBins") || grid.has("maxWidthBins")) {
            return phase != null && width != null && phase >= 2 && width in 1 until phase
        }
        return true
    }

    /** Describe the maxima of only the BLS grids actually represented in this
     * receipt. Do not mix other algorithms' scores, certify search-family
     * completion, count nulls, or calculate a probability. A duplicate input
     * identity is reported explicitly rather than silently double-counted. */
    private fun observedBlsScores(grids: List<JSONObject>, pending: JSONObject?): JSONObject {
        val eligible = grids.filter { grid ->
            completedGrid(grid) && validGridGeometry(grid) &&
                grid.opt("scoreEvidenceScope") == GRID_SCORE_SCOPE &&
                grid.opt("scoreEvidenceStatus") == "FINITE_UNCENSORED_GRID_STATISTICS" &&
                grid.opt("spectrumIdentityScope") == IDENTITY_SCOPE &&
                (grid.opt("spectrumIdentitySha256") as? String)?.matches(identityPattern) == true &&
                grid.opt("statisticId") in setOf("KOTLIN_WEIGHTED_SIGNAL_RESIDUE_V1","KOTLIN_UNWEIGHTED_SIGNAL_RESIDUE_V1") &&
                grid.opt("uncensoredSdeStatisticId") == "KOTLIN_BLS_GRID_SDE_V1" &&
                grid.opt("band") in setOf("STANDARD","SHORT_REVIEW_ONLY","ULTRA_REVIEW_ONLY","DENSE_PHASE_REVIEW_ONLY") &&
                (grid.opt("algorithmRevision") as? String)?.isNotBlank() == true &&
                measured(grid,"uncensoredBlsSde") != null &&
                measured(grid,"maximumBlsSignalResidue") != null
        }
        val byIdentity = eligible.groupBy { it.optString("spectrumIdentitySha256") }
        val duplicates = eligible.size - byIdentity.size
        val conflicts = byIdentity.values.count { group ->
            group.map { listOf(lane(it),it.opt("pass"),it.opt("minimumDays"),it.opt("maximumDays"),
                it.opt("requestedGridPoints"),it.opt("discoveryCadences"),
                it.opt("discoverySpanDays"),it.opt("validationSpanDays"),it.opt("gridDriftDays"),
                measured(it,"uncensoredBlsSde"),measured(it,"maximumBlsSignalResidue")) }.distinct().size > 1
        }
        val usable = if(conflicts == 0) byIdentity.values.map { it.first() } else emptyList()
        val byLane = usable.groupBy(::lane)
            .toList().sortedWith(compareBy({ it.first.band },{ it.first.statistic },{ it.first.revision },
                { it.first.phaseBins },{ it.first.maxWidthBins })).map { (lane,rows) ->
                JSONObject().put("band",lane.band).put("statisticId",lane.statistic).put("algorithmRevision",lane.revision)
                    .put("phaseBins",lane.phaseBins ?: JSONObject.NULL)
                    .put("maxWidthBins",lane.maxWidthBins ?: JSONObject.NULL)
                    .put("uncensoredSdeStatisticId","KOTLIN_BLS_GRID_SDE_V1")
                    .put("observedGridCount",rows.size)
                    .put("observedMaxUncensoredBlsSde",rows.mapNotNull { measured(it,"uncensoredBlsSde") }.maxOrNull() ?: JSONObject.NULL)
                    .put("observedMaxBlsSignalResidue",rows.mapNotNull { measured(it,"maximumBlsSignalResidue") }.maxOrNull() ?: JSONObject.NULL)
                    .put("scope","OBSERVED_LANE_MAXIMA_NOT_CALIBRATION_STATISTICS")
            }
        return JSONObject().put("scope",MAXIMA_SCOPE)
            .put("gridReceiptCount",grids.size).put("finiteScoredGridReceiptCount",eligible.size)
            .put("missingOrInvalidGridScoreReceiptCount",grids.size-eligible.size)
            .put("uniqueFiniteScoredGridInputCount",byIdentity.size)
            .put("duplicateScoredGridInputCount",duplicates)
            .put("conflictingScoredGridInputCount",conflicts)
            .put("pendingGridOrReviewPresent",pending != null)
            .put("observedLaneMaxima",JSONArray(byLane))
            .put("completeSearchFamilyMaximum",JSONObject.NULL)
            .put("completeSearchFamilyMaximumStatus","UNAVAILABLE_FULL_FAMILY_NOT_CERTIFIED")
    }
    /** Exact ordered roster for THIS operational scope, including EB
     * exclusions. Stream the canonical binary manifest into existing outcome
     * custody and bind its SHA; no duplicated in-memory TIC array. */
    fun rosterIdentity(eligible: List<Long>, withheld: List<Long>, input: String,
                       campaign: String, seedPair: String, policy: String,
                       analysisRevision: String, writer: JSONObject,
                       outcomeRoot: File? = null, checkActive: () -> Unit = {}): JSONObject {
        val md=MessageDigest.getInstance("SHA-256")
        val dir=outcomeRoot?.toPath()?.resolve("rosters")
        dir?.let{Files.createDirectories(it)}
        val tmp=dir?.let{Files.createTempFile(it,"roster-",".part")}
        val file=tmp?.let{java.io.FileOutputStream(it.toFile())}
        val sink=file ?: object: java.io.OutputStream(){ override fun write(b:Int)=Unit }
        try {
            java.io.DataOutputStream(java.security.DigestOutputStream(java.io.BufferedOutputStream(sink),md)).use { out ->
                out.writeUTF("SINTESYS_OPERATIONAL_ROSTER_V1")
                out.writeUTF(input);out.writeUTF(campaign);out.writeUTF(seedPair)
                out.writeUTF(policy);out.writeUTF(analysisRevision)
                val buildKeys=writer.keys().asSequence().toList().sorted()
                require(buildKeys.size<=64){"Roster writer metadata schema"}
                out.writeInt(buildKeys.size)
                for(k in buildKeys){out.writeUTF(k);out.writeUTF(writer.opt(k)?.let { if(it==JSONObject.NULL) "NULL" else it.javaClass.simpleName+":"+it.toString() } ?: "ABSENT")}
                out.writeInt(eligible.size);out.writeInt(withheld.size)
                var a=0;var b=0;var previous=0L
                while(a<eligible.size || b<withheld.size){
                    if((a+b)%4096==0)checkActive()
                    val admit=b==withheld.size || (a<eligible.size && eligible[a]<withheld[b])
                    val tic=if(admit) eligible[a++] else withheld[b++]
                    require(tic>previous){"Roster must be strictly sorted and disjoint"}
                    out.writeLong(tic);out.writeBoolean(admit);previous=tic
                }
                checkActive();out.flush();file?.fd?.sync()
            }
            val hash=md.digest().joinToString(""){"%02x".format(it)}
            if(tmp!=null){
                val dest=dir.resolve("$hash.roster")
                if(!Files.exists(dest,LinkOption.NOFOLLOW_LINKS))
                    Files.move(tmp,dest,java.nio.file.StandardCopyOption.ATOMIC_MOVE)
                if(!Files.isRegularFile(dest,LinkOption.NOFOLLOW_LINKS) || fileSha(dest,checkActive)!=hash)
                    throw IOException("Roster evidence integrity")
            }
            return JSONObject().put("scope","CURRENT_OPERATIONAL_ROSTER_DIGEST_NOT_FROZEN_VALIDATION_FRAME")
                .put("identitySha256",hash)
                .put("eligibleCount",eligible.size).put("withheldByEbPolicyCount",withheld.size)
                .put("totalRosterCount",eligible.size.toLong()+withheld.size)
                .put("policy",policy).put("analysisRevision",analysisRevision)
                .put("serialization","SINTESYS_OPERATIONAL_ROSTER_V1_BIG_ENDIAN_SORTED_TIC_WITH_POLICY_BIT")
                .put("exactIdListArchivedHere",tmp!=null)
        }finally{if(tmp!=null)Files.deleteIfExists(tmp)}
    }

    /** An immutable metadata-only coverage ranking of all currently eligible
     * TICs. The operational cursor remains strictly ascending TIC. No measured
     * precision, magnitude, validation data or FAP is imputed from an index.
     * Store the ranked IDs once, not repeated in each target receipt. */
    fun coveragePriorityPlan(eligible: List<Long>, discoverySeedIndexes: List<Set<Long>>,
        input: String, campaign: String, seedPair: String, rosterSha: String,
        outcomeRoot: File, checkActive: () -> Unit = {}): JSONObject {
        require(rosterSha.matches(identityPattern) && discoverySeedIndexes.isNotEmpty())
        val counts=IntArray(eligible.size)
        var previous=0L
        for(i in eligible.indices){
            if((i and 4095)==0)checkActive()
            val tic=eligible[i]
            require(tic>previous){"Priority input roster must be strictly sorted"}
            counts[i]=discoverySeedIndexes.count{tic in it};previous=tic
        }
        val dir=outcomeRoot.toPath().resolve("priority-plans")
        Files.createDirectories(dir)
        val tmp=Files.createTempFile(dir,"priority-",".part")
        val md=MessageDigest.getInstance("SHA-256")
        try{
            java.io.FileOutputStream(tmp.toFile()).use { file->
                java.io.DataOutputStream(java.security.DigestOutputStream(java.io.BufferedOutputStream(file),md)).use{out->
                    out.writeUTF("SINTESYS_A_SEED_COVERAGE_PRIORITY_V1")
                    out.writeUTF(input);out.writeUTF(campaign);out.writeUTF(seedPair);out.writeUTF(rosterSha)
                    out.writeInt(discoverySeedIndexes.size);out.writeInt(eligible.size)
                    // Ranking uses only known A seed coverage, descending
                    // product count, then the original ascending TIC tie-break.
                    // Exactly one group per eligible target including count 0.
                    var written=0
                    for(n in discoverySeedIndexes.size downTo 0){
                        for(i in eligible.indices){
                            if((i and 4095)==0)checkActive()
                            if(counts[i]==n){out.writeLong(eligible[i]);out.writeInt(n);written++}
                        }
                    }
                    check(written==eligible.size)
                    out.flush();file.fd.sync()
                }
            }
            val hash=md.digest().joinToString(""){"%02x".format(it)}
            val dest=dir.resolve("$hash.priority")
            if(!Files.exists(dest,LinkOption.NOFOLLOW_LINKS))Files.move(tmp,dest,java.nio.file.StandardCopyOption.ATOMIC_MOVE)
            if(!Files.isRegularFile(dest,LinkOption.NOFOLLOW_LINKS)||fileSha(dest,checkActive)!=hash)
                throw IOException("Priority plan evidence integrity")
            return JSONObject().put("scope","FROZEN_METADATA_COVERAGE_PRIORITY_PLAN_NOT_EXECUTION_ORDER")
                .put("identitySha256",hash).put("operationalRosterSha256",rosterSha)
                .put("policy","A_SEED_PRODUCT_COUNT_DESCENDING_THEN_ASCENDING_TIC")
                .put("serialization","SINTESYS_A_SEED_COVERAGE_PRIORITY_V1_BIG_ENDIAN_RANKED_TIC_WITH_A_COUNT")
                .put("eligibleCount",eligible.size).put("zeroASeedProductCount",counts.count{it==0})
                .put("maxConfiguredASeedProducts",discoverySeedIndexes.size)
                .put("photometricPrecisionStatus","UNKNOWN_UNTIL_DISCOVERY_A_FITS_IS_ADMITTED")
                .put("usesValidationPhotometry",false).put("reordersCurrentCursor",false)
                .put("targetExclusionsAdded",0).put("exactRankedIdListArchivedHere",true)
                .put("rankedIdListExportSupported",true)
                .put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
        }finally{Files.deleteIfExists(tmp)}
    }

    /** Verify the exact eligible-set correspondence to the archived roster,
     * then emit the priority header and members in rank order. Only one head
     * per distinct A-product-count group is kept during the merge. */
    fun forEachPriorityPlan(root:File?,consume:(String,JSONObject)->Unit):RosterReadSummary{
        val stats=RosterReadSummary()
        val dir=root?.toPath()?.resolve("priority-plans")?:return stats
        if(!Files.exists(dir,LinkOption.NOFOLLOW_LINKS))return stats
        if(!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS)){stats.rejected++;return stats}
        data class Group(val start:Long,val end:Long)
        data class Head(val tic:Long,val next:Long,val end:Long)
        fun parse(path:java.nio.file.Path,hash:String,emit:Boolean):Long{
            if(fileSha(path)!=hash)throw IOException("Priority digest")
            java.io.RandomAccessFile(path.toFile(),"r").use{plan->
                if(plan.readUTF()!="SINTESYS_A_SEED_COVERAGE_PRIORITY_V1")throw IOException("Priority schema")
                val source=plan.readUTF();val campaign=plan.readUTF();val pair=plan.readUTF();val rosterSha=plan.readUTF()
                val max=plan.readInt();val count=plan.readInt()
                val start=plan.filePointer
                if(!rosterSha.matches(identityPattern)||max<1||count<0||
                    count.toLong()*12!=plan.length()-start)throw IOException("Priority header")
                val groups=mutableListOf<Group>()
                var lastCount=max+1L;var lastTic=0L;var groupStart=start
                repeat(count){
                    val offset=plan.filePointer;val tic=plan.readLong();val coverage=plan.readInt()
                    if(tic<=0||coverage !in 0..max||coverage.toLong()>lastCount||
                        coverage.toLong()==lastCount&&tic<=lastTic)throw IOException("Priority order")
                    if(coverage.toLong()!=lastCount){
                        if(offset>start)groups.add(Group(groupStart,offset))
                        groupStart=offset;lastCount=coverage.toLong()
                    }
                    lastTic=tic
                }
                if(count>0)groups.add(Group(groupStart,plan.filePointer))
                if(plan.filePointer!=plan.length())throw IOException("Priority record count")
                val roster=dir.parent.resolve("rosters").resolve("$rosterSha.roster")
                if(!Files.isRegularFile(roster,LinkOption.NOFOLLOW_LINKS)||fileSha(roster)!=rosterSha)
                    throw IOException("Priority roster integrity")
                val queue=java.util.PriorityQueue<Head>(compareBy{it.tic})
                fun head(offset:Long,end:Long):Head {
                    plan.seek(offset);val tic=plan.readLong()
                    return Head(tic,offset+12,end)
                }
                groups.forEach{queue.add(head(it.start,it.end))}
                java.io.DataInputStream(java.io.BufferedInputStream(Files.newInputStream(roster))).use{rr->
                    if(rr.readUTF()!="SINTESYS_OPERATIONAL_ROSTER_V1"||rr.readUTF()!=source||
                        rr.readUTF()!=campaign||rr.readUTF()!=pair)throw IOException("Priority roster source")
                    rr.readUTF();rr.readUTF()
                    val fields=rr.readInt()
                    if(fields !in 0..64)throw IOException("Priority roster writer fields")
                    repeat(fields){rr.readUTF();rr.readUTF()}
                    val eligible=rr.readInt();val withheld=rr.readInt()
                    if(eligible!=count||withheld<0||eligible.toLong()+withheld>Files.size(roster)/9)
                        throw IOException("Priority roster count")
                    var prior=0L;var seen=0L;var admitted=0L
                    while(seen<eligible.toLong()+withheld){
                        val tic=rr.readLong();val status=rr.readUnsignedByte()
                        if(tic<=prior||status !in 0..1)throw IOException("Priority roster order")
                        prior=tic;seen++
                        if(status==1){
                            val next=queue.poll()?:throw IOException("Priority omitted eligible TIC")
                            if(next.tic!=tic)throw IOException("Priority duplicate or changed eligible set")
                            admitted++
                            if(next.next<next.end)queue.add(head(next.next,next.end))
                        }
                    }
                    if(admitted!=count.toLong()||queue.isNotEmpty()||rr.read()!=-1)
                        throw IOException("Priority roster mismatch")
                }
                if(fileSha(roster)!=rosterSha||fileSha(path)!=hash)throw IOException("Priority input changed")
                if(emit){
                    consume(hash,JSONObject().put("recordType","HEADER").put("sourceIdentity",source)
                        .put("campaign",campaign).put("seedPair",pair).put("operationalRosterSha256",rosterSha)
                        .put("eligibleCount",count).put("maxConfiguredASeedProducts",max)
                        .put("scope","FROZEN_METADATA_COVERAGE_PRIORITY_PLAN_NOT_EXECUTION_ORDER")
                        .put("photometricPrecisionStatus","UNKNOWN_UNTIL_DISCOVERY_A_FITS_IS_ADMITTED")
                        .put("reordersCurrentCursor",false))
                    plan.seek(start)
                    repeat(count){rank->
                        consume(hash,JSONObject().put("recordType","MEMBER").put("rank",rank.toLong()+1)
                            .put("tic",plan.readLong()).put("indexedASeedProductCount",plan.readInt()))
                    }
                    if(fileSha(path)!=hash)throw IOException("Priority changed during export")
                }
                return count.toLong()
            }
        }
        Files.newDirectoryStream(dir,"*.priority").use{files->
            for(path in files){
                val hash=path.fileName.toString().removeSuffix(".priority")
                if(!hash.matches(identityPattern)||!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)){
                    stats.rejected++;continue
                }
                val n=try{parse(path,hash,false)}catch(_:IOException){stats.rejected++;continue}
                if(parse(path,hash,true)!=n)throw IOException("Priority changed during export")
                stats.verified++;stats.memberRows+=n
            }
        }
        return stats
    }

    private fun fileSha(path:java.nio.file.Path,check:()->Unit={}):String {
        val md=MessageDigest.getInstance("SHA-256")
        Files.newInputStream(path).use { stream ->
            val bytes=ByteArray(8192)
            while(true){check();val n=stream.read(bytes);if(n<0)break;md.update(bytes,0,n)}
        }
        return md.digest().joinToString(""){"%02x".format(it)}
    }
    data class RosterReadSummary(var verified:Long=0,var rejected:Long=0,var memberRows:Long=0)
    /** A SHA-authenticated manifest is parsed twice: validate entire structure
     * before emitting any row, then stream exact header and members. If a
     * concurrent mutation or writer failure occurs, abort rather than certify
     * a partial export. No size cap or whole-manifest RAM allocation. */
    fun forEachRoster(root:File?,consume:(String,JSONObject)->Unit):RosterReadSummary{
        val stats=RosterReadSummary()
        val dir=root?.toPath()?.resolve("rosters") ?: return stats
        if(!Files.exists(dir,LinkOption.NOFOLLOW_LINKS))return stats
        if(!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS)){stats.rejected++;return stats}
        fun parse(path:java.nio.file.Path,hash:String,emit:Boolean):Long {
            val md=MessageDigest.getInstance("SHA-256")
            java.io.DataInputStream(java.security.DigestInputStream(java.io.BufferedInputStream(Files.newInputStream(path)),md)).use { input ->
                if(input.readUTF()!="SINTESYS_OPERATIONAL_ROSTER_V1")throw IOException("Roster schema")
                val header=JSONObject().put("recordType","HEADER")
                    .put("sourceIdentity",input.readUTF()).put("campaign",input.readUTF()).put("seedPair",input.readUTF())
                    .put("policy",input.readUTF()).put("analysisRevision",input.readUTF())
                val count=input.readInt()
                if(count !in 0..64 || count.toLong()>Files.size(path)/4)throw IOException("Roster build fields")
                val build=JSONArray();var prior=""
                repeat(count){
                    val k=input.readUTF();val v=input.readUTF()
                    if(k.isBlank() || k<=prior)throw IOException("Roster build order")
                    prior=k;build.put(JSONObject().put("key",k).put("serializedValue",v))
                }
                val a=input.readInt();val b=input.readInt()
                val total=a.toLong()+b
                if(a<0||b<0||total>Files.size(path)/9)throw IOException("Roster count")
                header.put("writerFields",build).put("eligibleCount",a).put("withheldCount",b)
                    .put("scope","OPERATIONAL_NOT_FROZEN_NULL_CONTROL")
                if(emit)consume(hash,header)
                var prev=0L;var admitted=0L;var i=0L
                while(i<total){
                    val tic=input.readLong();val status=input.readUnsignedByte()
                    if(tic<=prev||status !in 0..1)throw IOException("Roster member order or status")
                    val eligible=status==1
                    if(eligible)admitted++
                    if(emit)consume(hash,JSONObject().put("recordType","MEMBER").put("tic",tic).put("eligible",eligible))
                    prev=tic;i++
                }
                if(admitted!=a.toLong() || input.read()!=-1)throw IOException("Roster member count")
                if(md.digest().joinToString(""){"%02x".format(it)}!=hash)throw IOException("Roster digest")
                return total
            }
        }
        Files.newDirectoryStream(dir,"*.roster").use { files ->
            for(path in files){
                val hash=path.fileName.toString().removeSuffix(".roster")
                if(!hash.matches(identityPattern)||!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)){
                    stats.rejected++;continue
                }
                val n=try{parse(path,hash,false)}catch(_:IOException){stats.rejected++;continue}
                // Output exceptions and unexpected file changes are not suppressed.
                if(parse(path,hash,true)!=n)throw IOException("Roster changed during export")
                stats.verified++;stats.memberRows+=n
            }
        }
        return stats
    }

    /** Per-attempt operational coverage, NOT a global search-family maximum.
     * Unvisited conditional paths are never converted into negatives. State
     * records completed grids before a later exception can discard Search.
     * Historical outcomes remain compatible and earlier attempt receipts remain
     * independently content-addressed. */
    class AnalysisTrace {
        private data class Lane(val pass:Int,val name:String)
        private val states=linkedMapOf<Lane,JSONObject>()
        private val grids=mutableListOf<JSONObject>()
        private var pass=0
        private val periodic=listOf("STANDARD","SHORT_REVIEW_ONLY","ULTRA_REVIEW_ONLY",
            "DENSE_PHASE_REVIEW_ONLY","COHERENT_A_ONLY_NOMINATION","COHERENT_FIXED_B_REVIEW",
            "ASTROPY_REFIT","ALTERNATE_REFIT","STANDARD_FIXED_B_AND_MORPHOLOGY","CATALOG_ASSOCIATION",
            "SPATIAL_AND_EXTERNAL_VETTING","RESIDUAL_CONTINUATION")
        private fun declare(p:Int,lane:String,status:String) {
            states.putIfAbsent(Lane(p,lane),JSONObject().put("pass",p).put("lane",lane).put("status",status))
        }
        init {
            for(lane in listOf("CAMPAIGN_PREFLIGHT","PHOTOMETRY_A","PHOTOMETRY_B","MONO_SCREEN"))
                declare(0,lane,"NOT_REACHED_OR_POLICY_UNRESOLVED")
        }
        fun beginPass(p:Int,native:Boolean){
            require(p>0);pass=p
            for(lane in periodic){
                val nativeOnly=lane in listOf("SHORT_REVIEW_ONLY","ULTRA_REVIEW_ONLY",
                    "DENSE_PHASE_REVIEW_ONLY","COHERENT_A_ONLY_NOMINATION","COHERENT_FIXED_B_REVIEW")
                val firstOnly=lane in listOf("DENSE_PHASE_REVIEW_ONLY","COHERENT_A_ONLY_NOMINATION","COHERENT_FIXED_B_REVIEW")
                declare(p,lane,if(nativeOnly && !native || firstOnly && p!=1)
                    "NOT_APPLICABLE_TO_DECLARED_POLICY" else "NOT_REACHED_OR_POLICY_UNRESOLVED")
            }
        }
        fun note(lane:String,status:String,detail:JSONObject?=null,atPass:Int=pass) {
            require(lane.isNotBlank() && status.isNotBlank() && atPass>=0)
            val row=JSONObject().put("pass",atPass).put("lane",lane).put("status",status)
            if(detail!=null)row.put("detail",JSONObject(detail.toString()))
            states[Lane(atPass,lane)]=row
        }
        fun reviewReceipt(lane:String,hash:String,status:Any?) {
            require(hash.matches(identityPattern))
            val key=Lane(pass,lane)
            val prior=states[key]?.optJSONObject("detail")?.optJSONArray("receipts") ?: JSONArray()
            prior.put(JSONObject().put("sha256",hash).put("reviewStatus",status ?: JSONObject.NULL))
            note(lane,"REVIEW_RECEIPTS_RETAINED",JSONObject().put("receipts",prior))
        }
        fun grid(grid:JSONObject){
            val p=gridCount(grid,"pass") ?: pass
            val lane=grid.optString("band")
            val small=compactGrid(grid)
            val complete=completedGrid(grid)
            note(lane,if(complete) "GRID_RETURNED_COMPLETE" else "GRID_RETURNED_INCOMPLETE",small,p)
            if(complete)grids.add(small)
        }
        fun completedGrids():List<JSONObject> = grids.map{JSONObject(it.toString())}
        fun snapshot():JSONObject=JSONObject()
            .put("scope","OBSERVED_CURRENT_ATTEMPT_LANES_NOT_FULL_FAMILY")
            .put("declaredPasses",pass)
            .put("lanes",JSONArray(states.values.map{JSONObject(it.toString())}))
            .put("completeFamilyStatus","UNRESOLVED_NOT_FULL_WORKER")
            .put("completeFamilyMaximum",JSONObject.NULL)
    }

    data class ReadSummary(val directoryPresent: Boolean, var verified: Long = 0, var rejected: Long = 0,
                           var unreadableShards: Int = 0, var oversized: Long = 0)
    /** One immutable receipt at a time; oversized/corrupt records stay on
     * disk and are counted explicitly. This is a live scan, not a frozen roster. */
    fun forEachVerified(root: File?, consume: (String,String) -> Boolean): ReadSummary {
        val dir=root?.toPath()
        val stats=ReadSummary(dir != null && Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS))
        if (!stats.directoryPresent || dir == null) return stats
        val maxBytes=8*1024*1024
        for (i in 0..255) {
            val prefix="%02x".format(i)
            val shard=dir.resolve(prefix)
            if (!Files.exists(shard,LinkOption.NOFOLLOW_LINKS)) continue
            if (!Files.isDirectory(shard,LinkOption.NOFOLLOW_LINKS)) { stats.unreadableShards++; continue }
            val stream=try { Files.newDirectoryStream(shard,"*.json") }
                catch(_:IOException){stats.unreadableShards++;continue}
            try {
                stream.use { files ->
                    for(path in files) {
                        val name=path.fileName.toString()
                        val hash=name.removeSuffix(".json")
                        if (!hash.matches(Regex("[0-9a-f]{64}")) || !hash.startsWith(prefix) ||
                            !Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)) { stats.rejected++; continue }
                        // A single record over this defensive export memory limit is
                        // not silently truncated; the raw file remains conserved.
                        val size=try{Files.size(path)}catch(_:IOException){stats.rejected++;continue}
                        if(size>maxBytes){stats.oversized++;continue}
                        val bytes=try {
                            Files.newInputStream(path).use { stream ->
                                val out=ByteArrayOutputStream()
                                val buffer=ByteArray(8192)
                                var n=stream.read(buffer)
                                while(n>=0 && out.size()+n<=maxBytes) { out.write(buffer,0,n);n=stream.read(buffer) }
                                if(n>=0) null else out.toByteArray()
                            }
                        } catch(_:IOException){stats.rejected++;continue}
                        if(bytes==null){stats.oversized++;continue}
                        val actual=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){ "%02x".format(it) }
                        if(actual!=hash){stats.rejected++;continue}
                        // Do not catch output writer failures: a partial export is not a successful export.
                        val raw=try { Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString() }
                            catch(_:java.nio.charset.CharacterCodingException){stats.rejected++;continue}
                        if (consume(hash,raw)) stats.verified++ else stats.rejected++
                    }
                }
            } catch(_:java.nio.file.DirectoryIteratorException){ stats.unreadableShards++ }
            // Other IO errors, including output failures, propagate to the exporter.
        }
        return stats
    }
    /** Recover the terminal receipt from the exact durable precommit recorded
     * by the same transaction that advanced the scientific cursor.
     * A retry after a process death must not repeat the committed science.
     * The derived bytes are deterministic on the same JSON implementation. */
    fun committedFromPrecommit(
        root: File, precommitSha: String, tic: Long, campaign: String,
        seedPair: String, sourceDigest: String,
    ): ByteArray {
        require(precommitSha.matches(Regex("[0-9a-f]{64}")) && tic > 0)
        val path = root.toPath().resolve(precommitSha.take(2)).resolve("$precommitSha.json")
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) > 8L * 1024 * 1024)
            throw IOException("Missing or oversized Hunter precommit")
        val bytes = Files.readAllBytes(path)
        val actual = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        if (actual != precommitSha) throw IOException("Hunter precommit integrity")
        val record = try {
            JSONObject(Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString())
        } catch (e: Exception) {
            throw IOException("Invalid Hunter precommit", e)
        }
        if (record.optString("schema") != "SINTESYS_HUNTER_TARGET_OUTCOME_V1" ||
            record.optString("event") != "WORKER_RETURNED_PRECOMMIT" ||
            !record.isNull("relatedPrecommitSha256") ||
            record.optLong("tic") != tic || record.optString("campaign") != campaign ||
            record.optString("seedPair") != seedPair || record.optString("inputIdentity") != sourceDigest)
            throw IOException("Hunter precommit scope mismatch")
        return record.put("event", "CURSOR_COMMITTED")
            .put("relatedPrecommitSha256", precommitSha).toString().toByteArray(Charsets.UTF_8)
    }

    fun build(
        tic: Long, campaign: String, seedPair: String, sourceDigest: String, writer: JSONObject,
        selectedPlan: JSONObject, products: JSONArray, gridReceipts: List<JSONObject>,
        pendingGrid: JSONObject?, event: String, scientificDecision: String?,
        cursorDisposition: String?, candidateCount: Int?, dedupCount: Int?,
        catalogAlertEligibleCount: Int?, preflight: JSONObject?,
        diagnosticType: String? = null, precommitSha: String? = null,
    ): JSONObject {
        require(tic>0 && campaign.isNotBlank() && seedPair.isNotBlank() && sourceDigest.isNotBlank())
        require(event in setOf("WORKER_RETURNED_PRECOMMIT","CURSOR_COMMITTED","UNRESOLVED_PENDING_GRID",
            "UNRESOLVED_CAMPAIGN_PREFLIGHT","UNRESOLVED_WORKER_EXCEPTION"))
        require(if (event=="CURSOR_COMMITTED") precommitSha?.matches(Regex("[0-9a-f]{64}"))==true else precommitSha==null)
        require(listOf(candidateCount,dedupCount,catalogAlertEligibleCount).all{it==null||it>=0})
        require(candidateCount==null||dedupCount==null||dedupCount<=candidateCount)
        require(dedupCount==null||catalogAlertEligibleCount==null||catalogAlertEligibleCount<=dedupCount)
        return JSONObject().put("schema","SINTESYS_HUNTER_TARGET_OUTCOME_V1")
            .put("tic",tic).put("campaign",campaign).put("seedPair",seedPair)
            .put("inputIdentity",sourceDigest)
            .put("inputIdentitySha256",MessageDigest.getInstance("SHA-256").digest(sourceDigest.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) })
            .put("receiptWriterBuild",writer).put("selectedPlan",selectedPlan)
            .put("verifiedProducts",products).put("completedGrids",JSONArray(gridReceipts.map(::compactGrid)))
            .put("pendingGrid",pendingGrid?.let(::compactGrid) ?: JSONObject.NULL)
            .put("observedBlsGridScoreEvidence",observedBlsScores(gridReceipts,pendingGrid))
            .put("event",event).put("relatedPrecommitSha256",precommitSha ?: JSONObject.NULL)
            .put("workerScientificDecision",scientificDecision ?: JSONObject.NULL)
            .put("cursorDisposition",cursorDisposition ?: JSONObject.NULL)
            .put("workerCandidateCountBeforeHistory",candidateCount ?: JSONObject.NULL)
            .put("savedAfterHistoryCount",dedupCount ?: JSONObject.NULL)
            .put("catalogAlertEligibleAfterHistoryCount",catalogAlertEligibleCount ?: JSONObject.NULL)
            .put("notificationDelivery","NOT_ASSERTED")
            .put("preflight",preflight ?: JSONObject.NULL).put("diagnosticType",diagnosticType ?: JSONObject.NULL)
            .put("coverageClaim","PARTIAL_WORKER_RECEIPT_NOT_COMPLETE_CALIBRATION_ENDPOINT")
            .put("calibrationEndpointStatus","UNRESOLVED_NOT_FULL_WORKER")
            .put("nullAdjudication","NOT_PERFORMED").put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
            .put("fppStatus","UNAVAILABLE_NOT_ESTIMATED").put("nfppStatus","UNAVAILABLE_NOT_ESTIMATED")
    }
}
