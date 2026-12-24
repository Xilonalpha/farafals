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
        "scoreStore","requestedWork","spentWork","attemptWorkSpent","workChunkRenewals","workLimitScope",
        "limitWork","discoverySpanDays","validationSpanDays",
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
        // Immutable transition history within this attempt. A later note or
        // repeated adaptive lane cannot erase the earlier event/receipt.
        private val transitions=mutableListOf<JSONObject>()
        private var pass=0
        private val periodic=listOf("STANDARD","SHORT_REVIEW_ONLY","ULTRA_REVIEW_ONLY",
            "DENSE_PHASE_REVIEW_ONLY","DENSE_PHASE_A_ONLY_NOMINATION","DENSE_PHASE_FIXED_B_REVIEW",
            "SHORT_FIXED_B_REVIEW","ULTRA_FIXED_B_REVIEW","COHERENT_A_ONLY_NOMINATION","COHERENT_FIXED_B_REVIEW",
            "ASTROPY_REFIT","ALTERNATE_REFIT","STANDARD_FIXED_B_AND_MORPHOLOGY","CATALOG_ASSOCIATION",
            "SPATIAL_AND_EXTERNAL_VETTING","RESIDUAL_CONTINUATION")
        private fun record(p:Int,lane:String,status:String,detail:JSONObject?=null) {
            val row=JSONObject().put("pass",p).put("lane",lane).put("status",status)
            if(detail!=null)row.put("detail",JSONObject(detail.toString()))
            states[Lane(p,lane)]=row
            // Do not replicate cumulative receipt arrays or scientific
            // diagnostic payloads on every transition. Current lane detail
            // and raw content-addressed reviews remain in their normal stores.
            val transition=JSONObject().put("pass",p).put("lane",lane).put("status",status)
                .put("ordinal",transitions.size.toLong()+1)
            if(detail!=null){
                transition.put("detailSha256",hashText(detail.toString()))
                val compact=JSONObject()
                for(key in listOf("reason","reviewStatus","requested","returned","completedAlternatives",
                    "requiredAlternatives","completedGridPoints","requiredGridPoints","requestedGridPoints",
                    "spectrumIdentitySha256","reviewReceiptSha256","nominationSha256","identitySha256",
                    "gateA","gateB","remainingA","remainingB","holdoutStatus")){
                    if(detail.has(key))compact.put(key,detail.opt(key))
                }
                val refs=detail.optJSONArray("receipts")
                if(refs!=null&&refs.length()>0)compact.put("latestReceipt",refs.optJSONObject(refs.length()-1))
                if(compact.length()>0)transition.put("compactDetail",compact)
            }
            transitions.add(transition)
        }
        private fun declare(p:Int,lane:String,status:String) {
            if(Lane(p,lane) !in states)record(p,lane,status)
        }
        /** A branch ended before a declared lane was visited. This is explicit
         * path evidence, not proof the skipped opportunity was searched. */
        fun closePass(reason:String, continues:Boolean=false){
            require(reason.isNotBlank())
            states.entries.filter{it.key.pass==pass && it.value.optString("status")=="NOT_REACHED_OR_POLICY_UNRESOLVED"}
                .map{it.key}.forEach{k->record(k.pass,k.name,"NOT_VISITED_BEFORE_PASS_BRANCH_END",
                    JSONObject().put("reason",reason).put("continuesResidual",continues))}
            record(pass,"PASS_BRANCH_END",if(continues)"RESIDUAL_CONTINUES" else "WORKER_BRANCH_RETURNED",
                JSONObject().put("reason",reason))
        }
        init {
            for(lane in listOf("CAMPAIGN_PREFLIGHT","PHOTOMETRY_A","PHOTOMETRY_B","MONO_SCREEN"))
                declare(0,lane,"NOT_REACHED_OR_POLICY_UNRESOLVED")
        }
        fun beginPass(p:Int,native:Boolean){
            require(p>0);pass=p
            for(lane in periodic){
                val nativeOnly=lane in listOf("SHORT_REVIEW_ONLY","ULTRA_REVIEW_ONLY","SHORT_FIXED_B_REVIEW","ULTRA_FIXED_B_REVIEW",
                    "DENSE_PHASE_REVIEW_ONLY","DENSE_PHASE_A_ONLY_NOMINATION","DENSE_PHASE_FIXED_B_REVIEW",
                    "COHERENT_A_ONLY_NOMINATION","COHERENT_FIXED_B_REVIEW")
                val firstOnly=lane in listOf("DENSE_PHASE_REVIEW_ONLY","DENSE_PHASE_A_ONLY_NOMINATION","DENSE_PHASE_FIXED_B_REVIEW",
                    "COHERENT_A_ONLY_NOMINATION","COHERENT_FIXED_B_REVIEW")
                declare(p,lane,if(nativeOnly && !native || firstOnly && p!=1)
                    "NOT_APPLICABLE_TO_DECLARED_POLICY" else "NOT_REACHED_OR_POLICY_UNRESOLVED")
            }
        }
        fun note(lane:String,status:String,detail:JSONObject?=null,atPass:Int=pass) {
            require(lane.isNotBlank() && status.isNotBlank() && atPass>=0)
            record(atPass,lane,status,detail)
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
            .put("transitions",JSONArray(transitions.map{JSONObject(it.toString())}))
            .put("transitionScope","CURRENT_ATTEMPT_ONLY_NOT_MERGED_WITH_RESTARTS")
            .put("completeFamilyStatus","UNRESOLVED_NOT_FULL_WORKER")
            .put("completeFamilyMaximum",JSONObject.NULL)
    }

    /**
     * Executable maximum for an explicitly predeclared *homogeneous* score
     * contract, not the current heterogeneous worker. Every required terminal
     * event is fixed in advance, including non-scored policy actions, and
     * binds exact input/algorithm/provenance. No null or censored trial is
     * converted to zero. This helper never certifies a calibration family or FAP.
     */
    enum class RequiredTerminalKind { UNCENSORED_SCORE, POLICY_ACTION }
    data class RequiredTerminalEvent(val id:String,val inputEventIdentitySha256:String,val kind:RequiredTerminalKind)
    data class FrozenHomogeneousContract(val familyId:String,val protocolSha256:String,
        val targetInputSha256:String,val productBindingSha256:String,val algorithmRevision:String,
        val statisticId:String,val events:List<RequiredTerminalEvent>)
    data class TerminalEventEvidence(val id:String,val inputEventIdentitySha256:String,
        val targetInputSha256:String,val productBindingSha256:String,val algorithmRevision:String,
        val status:String,val statisticId:String?,val uncensoredScore:Double?,val resultEvidenceSha256:String)
    fun frozenHomogeneousMaximum(contract:FrozenHomogeneousContract,evidence:List<TerminalEventEvidence>):JSONObject {
        val reasons=linkedSetOf<String>()
        val expected=contract.events.associateBy{it.id}
        if(contract.familyId.isBlank()||contract.algorithmRevision.isBlank()||contract.statisticId.isBlank()||
            listOf(contract.protocolSha256,contract.targetInputSha256,contract.productBindingSha256).any{!it.matches(identityPattern)}||
            contract.events.any{it.id.isBlank()||!it.inputEventIdentitySha256.matches(identityPattern)}||
            expected.size!=contract.events.size||contract.events.none{it.kind==RequiredTerminalKind.UNCENSORED_SCORE})
            reasons.add("INVALID_FROZEN_CONTRACT")
        val grouped=evidence.groupBy{it.id}
        if(grouped.keys!=expected.keys)reasons.add("MISSING_OR_UNEXPECTED_REQUIRED_EVENT")
        if(grouped.values.any{it.distinct().size!=1})reasons.add("CONFLICTING_DUPLICATE_EVENT")
        // Exact retry copies are retained but cannot increase the maximum.
        val result=grouped.values.map{it.first()}
        val scores=ArrayList<Double>()
        for(e in result){
            val want=expected[e.id]?:continue
            if(e.inputEventIdentitySha256!=want.inputEventIdentitySha256||e.targetInputSha256!=contract.targetInputSha256||
                e.productBindingSha256!=contract.productBindingSha256||e.algorithmRevision!=contract.algorithmRevision||
                !e.resultEvidenceSha256.matches(identityPattern))reasons.add("EVENT_PROVENANCE_MISMATCH")
            when(want.kind){
                RequiredTerminalKind.UNCENSORED_SCORE -> {
                    if(e.status!="FINITE_UNCENSORED_SCORE"||e.statisticId!=contract.statisticId||
                        e.uncensoredScore?.isFinite()!=true)reasons.add("MISSING_CENSORED_OR_INCOMPARABLE_SCORE")
                    else scores.add(e.uncensoredScore)
                }
                RequiredTerminalKind.POLICY_ACTION -> if(e.status!="TERMINAL_PREDECLARED_POLICY_ACTION"||
                    e.statisticId!=null||e.uncensoredScore!=null)reasons.add("POLICY_ACTION_NOT_TERMINAL")
            }
        }
        val value=if(reasons.isEmpty())scores.maxOrNull() else null
        return JSONObject().put("scope","EXACT_DECLARED_HOMOGENEOUS_CONTRACT_ONLY_NOT_FULL_WORKER_CERTIFICATION")
            .put("status",if(value==null)"UNAVAILABLE_INCOMPLETE_OR_INVALID_CONTRACT" else "COMPUTED_CONTRACT_MAXIMUM_ONLY")
            .put("familyId",contract.familyId).put("protocolSha256",contract.protocolSha256)
            .put("statisticId",contract.statisticId).put("maximum",value?:JSONObject.NULL)
            .put("requiredEvents",contract.events.size).put("uniqueEvidenceEvents",result.size)
            .put("duplicateEvidenceEvents",evidence.size-result.size).put("reasons",JSONArray(reasons.toList()))
            .put("sourceBytesVerificationRequired",true).put("calibrationEligible",false)
    }

    private fun exactInt(value:Any?):Int? =
        (value as? Number)?.toString()?.toBigDecimalOrNull()?.let{
            try{it.intValueExact()}catch(_:ArithmeticException){null}
        }
    private fun arrayObjects(a:JSONArray?):List<JSONObject>? {
        if(a==null)return null
        return (0 until a.length()).map{i->a.optJSONObject(i)?:return null}
    }
    private fun strings(a:JSONArray?):List<String>? {
        if(a==null)return null
        return (0 until a.length()).map{i->a.opt(i) as? String?:return null}
    }
    private fun hashText(value:String)=MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it)}

    /** Validate the exact admitted A/B identities against selected products.
     * Hashes are the previously verified input files, not a new verification
     * of the sky/source or an assertion of independence. */
    private fun productBinding(record:JSONObject):Pair<String?,String> {
        val plan=record.optJSONObject("selectedPlan")?:return null to "MISSING_SELECTED_PLAN"
        val a=strings(plan.optJSONArray("discoveryFiles"))?:return null to "MISSING_DISCOVERY_PLAN"
        val b=strings(plan.optJSONArray("validationFiles"))?:return null to "MISSING_VALIDATION_PLAN"
        val mono=record.optString("campaign")=="SINGLE_DIP_REVIEW"
        if(a.isEmpty()||(!mono&&b.isEmpty())||(mono&&b.isNotEmpty())||
            (a+b).any{it.isBlank()}||(a+b).distinct().size!=a.size+b.size)return null to "INVALID_OR_OVERLAPPING_PRODUCT_PLAN"
        val rows=arrayObjects(record.optJSONArray("verifiedProducts"))?:return null to "MISSING_ADMITTED_PRODUCTS"
        val expected=(a.map{"FITS_A" to it}+b.map{"FITS_B" to it})
        val actual=rows.map{it.optString("lane") to it.optString("filename")}
        if(actual.size!=expected.size||actual.toSet()!=expected.toSet()||actual.distinct().size!=actual.size)
            return null to "SELECTED_ADMITTED_PRODUCTS_MISSING_EXTRA_OR_DUPLICATED"
        val byKey=rows.associateBy{it.optString("lane") to it.optString("filename")}
        val digests=rows.map{it.optString("sha256")}
        if(digests.any{!it.matches(identityPattern)}||digests.distinct().size!=digests.size)
            return null to "INVALID_OR_REUSED_PRODUCT_DIGEST"
        if(rows.any{r->
            val provenance=r.optJSONObject("photometricProvenance")
            provenance==null||provenance.optString("requestedArchiveMission")!="TESS"||
                provenance.optString("missionCalibrationScope")!="TESS_ONLY_NOT_CROSS_MISSION_CALIBRATED"||
                provenance.optString("fitsMissionIdentityStatus") !in setOf(
                    "TESS_PRIMARY_AND_LIGHTCURVE_HEADERS","TESS_PRIMARY_HEADER_ONLY","TESS_LIGHTCURVE_HEADER_ONLY")||
                exactInt(r.opt("retainedCadences"))?.let{it>0}!=true||
                exactInt(r.opt("sector"))?.let{it>0}!=true
            })return null to "MISSING_OR_INCOMPATIBLE_PHOTOMETRIC_PROVENANCE"
        // Canonical list in the exact discovery/validation plan order. Include
        // provenance JSON as emitted by the worker, not a normalized catalog.
        val identity=JSONArray(expected.map{key->val r=requireNotNull(byKey[key])
            JSONObject().put("lane",key.first).put("filename",key.second).put("sha256",r.optString("sha256"))
                .put("sector",r.opt("sector")).put("retainedCadences",r.opt("retainedCadences"))
                .put("photometricProvenance",r.optJSONObject("photometricProvenance"))})
        return hashText(identity.toString()) to "MATCHED_SELECTED_AND_ADMITTED_PRODUCT_RECEIPTS"
    }

    /** Re-verify the content-addressed review bytes, then compare their
     * target/source scope and exact product hashes with this attempt. The
     * retained review may itself be incomplete or unscored. Large records
     * remain preserved, but are explicitly unavailable to this parser.
     */
    private fun linkedReviewChecks(record:JSONObject,root:File?,checkActive:()->Unit,timeAvailable:()->Boolean,
        resourcesAvailable:(Int)->Boolean):JSONArray {
        val refs=strings(record.optJSONArray("unpromotedEvidenceSha256"))?:return JSONArray().put(
            JSONObject().put("status","MISSING_REVIEW_REFERENCE_LIST"))
        val selected=arrayObjects(record.optJSONArray("verifiedProducts")).orEmpty()
        val byLane=selected.groupBy{it.optString("lane")}.mapValues{(_,rows)->
            rows.map{it.optString("filename") to it.optString("sha256")}.toSet()}
        val out=JSONArray()
        for(hash in refs){
            checkActive()
            fun result(status:String, review:JSONObject?=null)=JSONObject().put("sha256",hash)
                .put("status",status).put("reviewLane",review?.opt("reviewLane")?:JSONObject.NULL)
                .put("reviewOutcome",review?.optJSONObject("diagnostic")?.opt("status")?:JSONObject.NULL)
            if(!timeAvailable()){out.put(result("REVIEW_VERIFICATION_DEFERRED_TIME_SLICE"));continue}
            val limit=8*1024*1024 // existing outcome reader safety bound; no data deleted
            if(root==null||!hash.matches(identityPattern)){
                out.put(result("REVIEW_BYTES_OR_DIGEST_UNAVAILABLE"));continue
            }
            val path=root.toPath().resolve(hash.take(2)).resolve("$hash.json")
            try{
                if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)){
                    out.put(result("REVIEW_FILE_MISSING"));continue
                }
                val size=Files.size(path)
                if(size>limit){
                    out.put(result("REVIEW_FILE_PARSER_RESOURCE_LIMIT_RAW_RETAINED"));continue
                }
                if(!resourcesAvailable(size.toInt())){
                    out.put(result("REVIEW_VERIFICATION_DEFERRED_RESOURCE_PRESSURE"));continue
                }
                val bytes=Files.newInputStream(path).use{input->
                    val sink=ByteArrayOutputStream();val buffer=ByteArray(8192)
                    var n=input.read(buffer)
                    while(n>=0 && sink.size()+n<=limit&&timeAvailable()){
                        checkActive();sink.write(buffer,0,n);n=input.read(buffer)
                    }
                    if(n>=0)null else sink.toByteArray()
                }
                if(bytes==null){
                    out.put(result(if(timeAvailable())"REVIEW_FILE_PARSER_RESOURCE_LIMIT_RAW_RETAINED"
                        else "REVIEW_VERIFICATION_DEFERRED_TIME_SLICE"));continue
                }
                val actual=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
                if(actual!=hash){out.put(result("REVIEW_CONTENT_DIGEST_MISMATCH"));continue}
                val review=JSONObject(Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString())
                if(review.optLong("tic")!=record.optLong("tic")||review.optString("campaign")!=record.optString("campaign")||
                    review.optString("inputIdentity")!=record.optString("inputIdentity")||
                    review.optString("inputIdentitySha256")!=record.optString("inputIdentitySha256")){
                    out.put(result("REVIEW_TARGET_OR_INPUT_SCOPE_MISMATCH",review));continue
                }
                val build=record.optJSONObject("receiptWriterBuild")?.optString("source_exact_git_commit")
                val reviewBuild=review.optJSONObject("receiptWriterBuild")?.optString("source_exact_git_commit")
                if(build.isNullOrBlank()||build!=reviewBuild){
                    out.put(result("REVIEW_SOURCE_BUILD_UNVERIFIED",review));continue
                }
                val diagnostic=review.optJSONObject("diagnostic")
                fun keys(value:JSONArray?):Set<Pair<String,String>>? {
                    val rows=arrayObjects(value)?:return null
                    val pairs=rows.map{it.optString("filename") to it.optString("sha256")}
                    return pairs.toSet().takeIf{it.size==pairs.size&&pairs.all{p->p.first.isNotBlank()&&p.second.matches(identityPattern)}}
                }
                val a=keys(review.optJSONArray("discoveryProducts")?:diagnostic?.optJSONArray("discoveryProducts"))
                val b=keys(review.optJSONArray("validationProducts")?:diagnostic?.optJSONArray("validationProducts"))
                if(a==null||b==null||a!=byLane["FITS_A"]||b!=byLane["FITS_B"]){
                    out.put(result("REVIEW_PRODUCT_SCOPE_UNVERIFIED",review));continue
                }
                out.put(result("CONTENT_AND_OPERATING_SCOPE_MATCHED_NOT_SCIENTIFIC_COMPLETENESS",review))
            }catch(_:IOException){out.put(result("REVIEW_BYTES_UNREADABLE"))}
            catch(_:org.json.JSONException){out.put(result("REVIEW_RECORD_INVALID_JSON"))}
        }
        return out
    }

    /** Operational precommit endpoint. Existing science output is never changed.
     * Current source has no frozen homogeneous statistic across BLS, native
     * alternative scores, diagnostic reviews, mono, and adaptive branches.
     * Retain observed uncensored GRID values elsewhere. Do NOT manufacture a
     * terminal family maximum, or a zero from no promotion / early exit. */
    fun terminalFamilyEndpoint(record:JSONObject, trace:JSONObject,
        alertEligibleBeforeHistory:Int?, adaptivePlan:JSONObject?, reviewRoot:File?=null,
        checkActive:()->Unit={},reviewTimeAvailable:()->Boolean={true},
        reviewResourcesAvailable:(Int)->Boolean={true}):JSONObject {
        val reasons=linkedSetOf<String>()
        val event=record.optString("event")
        val decision=record.optString("workerScientificDecision")
        val excluded=decision=="hunter1|CAMPAIGN_OUT_OF_SCOPE"
        val mono=record.optString("campaign")=="SINGLE_DIP_REVIEW"
        if(event!="WORKER_RETURNED_PRECOMMIT"&&event!="CURSOR_COMMITTED")reasons.add("WORKER_NOT_TERMINAL")
        if(!record.isNull("pendingGrid"))reasons.add("PENDING_GRID_OR_REVIEW")
        if(excluded)reasons.add("CAMPAIGN_POLICY_OUT_OF_SCOPE")
        if(mono)reasons.add("MONO_SCREEN_NOT_PERIODIC_SCORE_FAMILY")
        if(record.optString("inputIdentitySha256")!=hashText(record.optString("inputIdentity")))
            reasons.add("TARGET_INPUT_IDENTITY_DIGEST_MISMATCH")
        val (binding,bindingStatus)=productBinding(record)
        if(binding==null)reasons.add(bindingStatus)
        val gridEvidence=record.optJSONObject("observedBlsGridScoreEvidence")
        if(gridEvidence==null||(gridEvidence.optInt("missingOrInvalidGridScoreReceiptCount",-1)!=0))
            reasons.add("MISSING_OR_INVALID_GRID_STATISTIC")
        if(gridEvidence?.optInt("conflictingScoredGridInputCount",-1)!=0)reasons.add("UNRESOLVED_CONFLICTING_GRID_IDENTITIES")
        if(gridEvidence?.optInt("uniqueFiniteScoredGridInputCount",0)==0)reasons.add("NO_FINITE_COMPLETED_PERIODIC_GRID")
        val laneRows=arrayObjects(trace.optJSONArray("lanes"))
        val transitions=arrayObjects(trace.optJSONArray("transitions"))
        if(laneRows==null||transitions==null||transitions.isEmpty()||
            transitions.indices.any{(transitions[it].opt("ordinal") as? Number)?.toLong()!=it+1L})
            reasons.add("MISSING_OR_INVALID_ATTEMPT_TRANSITION_HISTORY")
        val unresolved=(laneRows?:emptyList()).filter{row->
            row.optString("status") in setOf("NOT_REACHED_OR_POLICY_UNRESOLVED","NOT_VISITED_BEFORE_PASS_BRANCH_END",
                "STARTED_OUTCOME_UNRESOLVED","PENDING_REVIEW","PENDING_GRID","BLOCKED_GRID",
                "GRID_RETURNED_INCOMPLETE","PREPARATION_UNAVAILABLE","NO_REQUESTED_RANKS",
                "GRID_NOT_COMPLETE","UNREPRESENTABLE_REVIEW_GRID","NO_ELIGIBLE_WINDOW",
                "NO_ESTIMABLE_NOMINATION","NO_VALID_FIXED_B_GEOMETRY")
        }.map{JSONObject(it.toString())}
        if(unresolved.isNotEmpty())reasons.add("REQUIRED_OR_CONDITIONAL_LANES_UNRESOLVED")
        val links=linkedReviewChecks(record,reviewRoot,checkActive,reviewTimeAvailable,reviewResourcesAvailable)
        if((arrayObjects(links)?:emptyList()).any{it.optString("status")!="CONTENT_AND_OPERATING_SCOPE_MATCHED_NOT_SCIENTIFIC_COMPLETENESS"})
            reasons.add("LINKED_REVIEW_CONTENT_OR_PROVENANCE_UNRESOLVED")
        if((laneRows?:emptyList()).any{it.optString("status")=="REVIEW_RECEIPTS_RETAINED"})
            reasons.add("LINKED_REVIEW_COMPLETENESS_AND_COMPARABLE_SCORE_NOT_CERTIFIED")
        if(adaptivePlan!=null)reasons.add("ADAPTIVE_METADATA_SCOPE_NOT_COMPLETE_SEARCH_FAMILY")
        if(decision in setOf("hunter1|RESIDUAL_INSUFFICIENT","hunter1|RESIDUAL_SPLIT_FAILED",
                "hunter1|OVERLAPPING","hunter1|B_NO_COVERAGE","hunter1|B_INVALID_PREDICTION",
                "hunter1|B_CONTROL_UNCOVERED","hunter1|FITS_INVALID","hunter1|FITS_UNVERIFIED","hunter1|FITS_TOO_FEW",
                "hunter1|CAMPAIGN_UNVERIFIED")||decision.startsWith("hunter1|FITS_GONE|"))
            reasons.add("SCIENTIFIC_INPUT_OR_COVERAGE_UNAVAILABLE")
        // A live roster digest is not a frozen independent validation frame,
        // and no actual full-family common raw statistic is defined.
        reasons.add("OPERATIONAL_ROSTER_NOT_FROZEN_CALIBRATION_FRAME")
        reasons.add("NO_APPROVED_HOMOGENEOUS_UNCENSORED_FULL_FAMILY_STATISTIC")
        val count=exactInt(record.opt("workerCandidateCountBeforeHistory"))
        val terminal=event=="WORKER_RETURNED_PRECOMMIT"||event=="CURSOR_COMMITTED"
        val standardTested=arrayObjects(record.optJSONArray("completedGrids")).orEmpty().any{g->
            g.optString("band")=="STANDARD"&&completedGrid(g)&&
                g.optString("scoreEvidenceStatus")=="FINITE_UNCENSORED_GRID_STATISTICS"}
        val descriptive=alertEligibleBeforeHistory?.takeIf{terminal&&!excluded&&!mono&&binding!=null&&standardTested&&
            count!=null&&it in 0..count&&decision.startsWith("hunter1|")&&
            "SCIENTIFIC_INPUT_OR_COVERAGE_UNAVAILABLE" !in reasons&&
            "UNRESOLVED_CONFLICTING_GRID_IDENTITIES" !in reasons}
        val incompleteLane=unresolved.any{it.optString("status") in setOf("STARTED_OUTCOME_UNRESOLVED","PENDING_REVIEW",
            "PENDING_GRID","BLOCKED_GRID","GRID_RETURNED_INCOMPLETE","PREPARATION_UNAVAILABLE","GRID_NOT_COMPLETE",
            "UNREPRESENTABLE_REVIEW_GRID","NO_ELIGIBLE_WINDOW")}
        val status=when{
            excluded->"OUT_OF_SCOPE"
            !terminal||binding==null||incompleteLane||"SCIENTIFIC_INPUT_OR_COVERAGE_UNAVAILABLE" in reasons||
                "PENDING_GRID_OR_REVIEW" in reasons->"INCOMPLETE"
            else->"UNRESOLVED"
        }
        return JSONObject().put("schema","SINTESYS_HUNTER_TERMINAL_FAMILY_ENDPOINT_V1")
            .put("scope","ACTUAL_OPERATIONAL_ATTEMPT_NOT_CERTIFIED_FROZEN_CALIBRATION_FAMILY")
            .put("status",status).put("workerScientificDecision",decision.takeIf{it.isNotBlank()}?:JSONObject.NULL)
            .put("inputIdentitySha256",record.opt("inputIdentitySha256")?:JSONObject.NULL)
            .put("selectedProductBindingSha256",binding?:JSONObject.NULL).put("productBindingStatus",bindingStatus)
            .put("adaptivePlan",adaptivePlan?:JSONObject.NULL)
            .put("linkedReviewVerification",links)
            .put("unresolvedLanes",JSONArray(unresolved)).put("reasons",JSONArray(reasons.toList()))
            .put("operationalAlertEligibleBeforeHistoryCount",descriptive?:JSONObject.NULL)
            .put("operationalAlertEligibleBeforeHistory",descriptive?.let{it>0}?:JSONObject.NULL)
            .put("operationalObservationStatus",when {
                descriptive==null -> "UNAVAILABLE_OR_OUT_OF_SCOPE"
                descriptive>0 -> "WORKER_REVIEW_ALERT_ELIGIBLE_BEFORE_HISTORY"
                decision=="hunter1|A_BELOW_THRESHOLD" && standardTested ->
                    "OBSERVED_DISCOVERY_GATE_NONDETECTION_NOT_FULL_FAMILY_NEGATIVE"
                decision in setOf("hunter1|B_NOT_RECOVERED","hunter1|B_PARTIAL","hunter1|B_ONE_EVENT",
                    "hunter1|B_ECLIPSE_WARNING","hunter1|B_CONTROL_ALERT") ->
                    "OBSERVED_FIXED_B_NONPROMOTION_NOT_FULL_FAMILY_NEGATIVE"
                else -> "OBSERVED_OPERATIONAL_NON_ALERT_NOT_FULL_FAMILY_NEGATIVE"
            })
            .put("operationalDecisionScope","DESCRIPTIVE_NOT_NULL_LABEL_OR_UNCENSORED_STATISTIC")
            .put("rankableStatisticId",JSONObject.NULL).put("completeFamilyMaximum",JSONObject.NULL)
            .put("calibrationEligible",false).put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
    }

    /** Legacy target records lacking this field remain historical evidence.
     * Current endpoint records can never export a claimed rankable family
     * maximum, fabricated calibration status or mismatched scope as trusted. */
    fun validTerminalEndpointForExport(record:JSONObject):Boolean {
        if(!record.has("terminalFamilyEndpoint"))return true
        val e=record.optJSONObject("terminalFamilyEndpoint")?:return false
        if(e.optString("schema")!="SINTESYS_HUNTER_TERMINAL_FAMILY_ENDPOINT_V1"||
            e.optString("scope")!="ACTUAL_OPERATIONAL_ATTEMPT_NOT_CERTIFIED_FROZEN_CALIBRATION_FAMILY"||
            e.optString("status") !in setOf("OUT_OF_SCOPE","INCOMPLETE","UNRESOLVED")||
            !e.has("rankableStatisticId")||!e.isNull("rankableStatisticId")||
            !e.has("completeFamilyMaximum")||!e.isNull("completeFamilyMaximum")||
            e.opt("calibrationEligible")!=false||e.optString("fapStatus")!="UNAVAILABLE_NOT_ESTIMATED"||
            e.optString("operationalDecisionScope")!="DESCRIPTIVE_NOT_NULL_LABEL_OR_UNCENSORED_STATISTIC"||
            !e.has("inputIdentitySha256")||e.opt("inputIdentitySha256")!=record.opt("inputIdentitySha256")||
            record.optString("inputIdentitySha256")!=hashText(record.optString("inputIdentity"))||
            !e.has("workerScientificDecision")||e.opt("workerScientificDecision")!=record.opt("workerScientificDecision")||
            e.optString("operationalObservationStatus").isBlank())return false
        val (productHash,productStatus)=productBinding(record)
        if(!e.has("selectedProductBindingSha256")||e.opt("selectedProductBindingSha256")!=(productHash?:JSONObject.NULL)||
            e.optString("productBindingStatus")!=productStatus)return false
        val outOfScope=record.optString("workerScientificDecision")=="hunter1|CAMPAIGN_OUT_OF_SCOPE"
        if((e.optString("status")=="OUT_OF_SCOPE")!=outOfScope)return false
        if(!outOfScope&&(productHash==null||record.optString("event") !in setOf(
            "WORKER_RETURNED_PRECOMMIT","CURSOR_COMMITTED"))&&e.optString("status")!="INCOMPLETE")return false
        val why=strings(e.optJSONArray("reasons"))?:return false
        if("NO_APPROVED_HOMOGENEOUS_UNCENSORED_FULL_FAMILY_STATISTIC" !in why||
            "OPERATIONAL_ROSTER_NOT_FROZEN_CALIBRATION_FRAME" !in why)return false
        if(arrayObjects(e.optJSONArray("unresolvedLanes"))==null||arrayObjects(e.optJSONArray("linkedReviewVerification"))==null)
            return false
        if(!e.has("operationalAlertEligibleBeforeHistoryCount")||!e.has("operationalAlertEligibleBeforeHistory"))return false
        val count=exactInt(e.opt("operationalAlertEligibleBeforeHistoryCount"))
        if(e.isNull("operationalAlertEligibleBeforeHistoryCount"))return e.isNull("operationalAlertEligibleBeforeHistory")
        val n=exactInt(record.opt("workerCandidateCountBeforeHistory"))?:return false
        return count!=null&&n>=0&&count in 0..n&&e.opt("operationalAlertEligibleBeforeHistory")== (count>0)&&
            e.optString("status")!="OUT_OF_SCOPE"&&productHash!=null&&
            record.optString("event") in setOf("WORKER_RETURNED_PRECOMMIT","CURSOR_COMMITTED")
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
