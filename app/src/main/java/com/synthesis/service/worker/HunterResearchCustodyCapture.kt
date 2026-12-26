package com.synthesis.service.worker

import com.synthesis.engine.xilon.AstropyBls
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** Explicitly opt-in, private research capture. No scientific gate or FAP.
 * A fresh root and an externally adjudicated single target are required.
 * A partial directory without manifest.json is never an evidence package. */
internal class HunterResearchCustodyCapture(
    private val targetTic: Long,
    private val root: File,
    private val maxBytes: Long,
    private val expectedNativeAbiSha256: String? = null,
) {
    private val shaPattern = Regex("[0-9a-f]{64}")
    private val namePattern = Regex("[A-Za-z0-9][A-Za-z0-9._-]*")
    private val files = linkedMapOf<String, JSONObject>()
    private val fits = linkedMapOf<String, String>()
    private val nativeStatusByJournal = linkedMapOf<String, JSONObject>()
    private val coherentByReview = linkedMapOf<String,JSONObject>()
    private var used = 0L
    var failure: String? = null
        private set
    init {
        require(targetTic > 0 && maxBytes > 0 &&
            (expectedNativeAbiSha256 == null || shaPattern.matches(expectedNativeAbiSha256)))
        require(root.mkdir()) { "Research capture requires a fresh private directory" }
    }
    /** Actual Android entry point must confine capture to its app-private root. */
    fun requireAppPrivateRoot(base: File) {
        require(root.absoluteFile.parentFile == base.absoluteFile &&
            root.canonicalFile.parentFile == base.canonicalFile &&
            !Files.isSymbolicLink(root.toPath()) &&
            !Files.isSymbolicLink(base.toPath())) { "Capture must be a fresh direct child of noBackupFilesDir" }
    }
    /** Do not filter/reorder the normal worker. Refuse an experiment unless
     * the unchanged pending scientific frame contains exactly its permitted target. */
    fun acceptsOnlyRemainingFrame(eligible: List<Long>, cursor: Long): Boolean {
        var seen = false
        for (tic in eligible) if (tic > cursor) {
            if (tic != targetTic || seen) return false
            seen = true
        }
        return seen
    }
    private fun requireEvidence(ok: Boolean, reason: String) {
        if (!ok) throw IOException(reason)
    }
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
    private fun digest(file: File, checkActive: () -> Unit): Pair<String, Long> {
        requireEvidence(Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS), "MISSING_OR_NONREGULAR_FILE")
        val md = MessageDigest.getInstance("SHA-256")
        var count = 0L
        file.inputStream().buffered(16384).use { stream ->
            val block = ByteArray(16384)
            while (true) {
                checkActive()
                val n = stream.read(block)
                if (n < 0) break
                requireEvidence(n > 0, "NO_READ_PROGRESS")
                md.update(block, 0, n)
                count += n
            }
        }
        return hex(md.digest()) to count
    }
    private fun recordCopy(source: File, relative: String, expectedSha: String?,
                           expectedLength: Long?, checkActive: () -> Unit) {
        val path = relative.split('/')
        requireEvidence(path.all { namePattern.matches(it) && it !in setOf(".", "..") }, "UNSAFE_PATH")
        val destination = File(root, relative)
        val old = files[relative]
        if (old != null) {
            val (actual, n) = digest(destination, checkActive)
            requireEvidence(actual == old.getString("sha256") && n == old.getLong("bytes") &&
                (expectedSha == null || actual == expectedSha) &&
                (expectedLength == null || n == expectedLength), "CONFLICTING_DUPLICATE_OR_CORRUPTION")
            return
        }
        requireEvidence(Files.isRegularFile(source.toPath(), LinkOption.NOFOLLOW_LINKS), "MISSING_OR_NONREGULAR_SOURCE")
        val length = source.length()
        requireEvidence(length > 0 && length <= maxBytes-used &&
            (expectedLength == null || length == expectedLength), "CAP_OR_SOURCE_LENGTH")
        requireEvidence(destination.parentFile.isDirectory || destination.parentFile.mkdirs(), "CREATE_DIRECTORY")
        requireEvidence(!destination.exists(), "UNEXPECTED_EXISTING_DESTINATION")
        val partial = File(destination.parentFile, destination.name + ".part")
        val md = MessageDigest.getInstance("SHA-256")
        var count = 0L
        try {
            source.inputStream().buffered(16384).use { input ->
                partial.outputStream().use { output ->
                    val block = ByteArray(16384)
                    while (true) {
                        checkActive()
                        val n = input.read(block)
                        if (n < 0) break
                        requireEvidence(n > 0 && n.toLong() <= maxBytes-used-count &&
                            n.toLong() <= length-count, "CAP_OR_SOURCE_CHANGED")
                        output.write(block, 0, n)
                        md.update(block, 0, n)
                        count += n
                    }
                    output.fd.sync()
                }
            }
            val actual = hex(md.digest())
            requireEvidence(count == length && source.length() == length &&
                (expectedSha == null || actual == expectedSha), "SOURCE_DIGEST_OR_LENGTH")
            requireEvidence(digest(partial, checkActive) == (actual to count), "COPY_READBACK_MISMATCH")
            Files.move(partial.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE)
            used += count
            files[relative] = JSONObject().put("path",relative).put("sha256",actual).put("bytes",count)
        } finally { partial.delete() }
    }
    // Only storage failures are isolated. Cancellation/checkActive failures
    // are not swallowed and preserve existing worker cancellation behavior.
    fun captureFits(tic: Long, filename: String, sha: String, length: Long,
                    source: File, checkActive: () -> Unit = {}) {
        if (tic != targetTic || failure != null) return
        try {
            requireEvidence(namePattern.matches(filename) && shaPattern.matches(sha), "INVALID_FITS_IDENTITY")
            requireEvidence(fits[filename] == null || fits[filename] == sha, "CONFLICTING_FITS_FILENAME")
            recordCopy(source,"fits/$sha.fits",sha,length,checkActive)
            fits[filename] = sha
        } catch (_: IOException) { failure = "FITS_CUSTODY_FAILED" }
    }
    /** This optional extension is confined to the actual research capture.
     * An already-loaded legacy backend is not an authenticated host ABI. */
    fun requireNativeResearchAbi() {
        if(expectedNativeAbiSha256!=null)
            require(AstropyBls.boundResearchHostAbiSha256()==expectedNativeAbiSha256)
    }

    /** Capture only the actual legacy nomination call, plus one distinct typed
     * companion after the original A seal and before B. No adaptive input or decision changes. */
    fun nativeNominationCapture(prepared:AstropyBls.Prepared,checkActive:()->Unit,
        checkResources:()->Unit):((Double)->Pair<JSONObject,()->JSONObject?>)? {
        val abi=expectedNativeAbiSha256 ?: return null
        requireNativeResearchAbi()
        val inputSha=prepared.researchInputSha256V2(checkActive)
        return { period ->
            checkResources()
            var raw:List<Long>?=null
            val fit=prepared.fitObserved(period,checkActive){raw=it}
            val nomination=nativeRankNomination(fit)
            val original=raw
            nomination to {
                try {
                    val typed=prepared.measureFixedRankStatusV1(period,checkActive)
                    nativeAInvocationEvidenceV2(period,abi,inputSha,original,typed)
                } catch (_: org.json.JSONException) { failure="NATIVE_A_INVOCATION_ENCODING";null }
            }
        }
    }

    /** Read actual original invocation evidence from the immutable research receipt bound to A seal.
     * Older recovered A seals are not re-evaluated to fabricate custody. */
    fun captureNativeRankStatuses(progress: HunterAlternativeCheckpoint.Progress,
        prepared: AstropyBls.Prepared, checkActive: () -> Unit): JSONObject? {
        val abi=expectedNativeAbiSha256 ?: return null
        if(failure!=null) return null
        try {
            requireEvidence(AstropyBls.boundResearchHostAbiSha256()==abi,"NATIVE_ABI_UNBOUND")
            requireEvidence(progress.complete,"NATIVE_RANK_ROSTER_INCOMPLETE")
            val scope=progress.sealedScope ?: throw IOException("NATIVE_RANK_SCOPE_UNAVAILABLE")
            val journal=scope.journalIdentity
            val periodBits=progress.outcomes.joinToString("\n"){
                it.getDouble("trialPeriodDays").toRawBits().toString()
            }.toByteArray(Charsets.UTF_8)
            requireEvidence(shaPattern.matches(journal) &&
                hex(MessageDigest.getInstance("SHA-256").digest(periodBits))==scope.orderedPeriodBitsSha256,
                "NATIVE_RANK_JOURNAL_OR_PERIOD_ROSTER")
            val inputSha=prepared.researchInputSha256V2(checkActive)
            val old=nativeStatusByJournal[journal]
            if(old!=null) {
                requireEvidence(old.getString("preparedInputSha256")==inputSha,"NATIVE_DUPLICATE_PREPARED_INPUT")
                val refs=old.getJSONArray("sidecars")
                requireEvidence(refs.length()==progress.required,"NATIVE_DUPLICATE_ROSTER")
                for(i in 0 until refs.length()) {
                    val ref=refs.getJSONObject(i)
                    val path=ref.getString("path")
                    val content=files[path] ?: throw IOException("NATIVE_DUPLICATE_MISSING")
                    requireEvidence(ref.getString("aSealSha256")==progress.outcomes[i].getString("aSealSha256") &&
                        digest(File(root,path),checkActive)==(content.getString("sha256") to content.getLong("bytes")),
                        "NATIVE_DUPLICATE_CORRUPTION")
                }
                return JSONObject(old.toString())
            }
            val refs=JSONArray()
            var measured=0
            var unresolved=0
            for((i,outcome) in progress.outcomes.withIndex()) {
                checkActive()
                val row=nativeSidecarFromOriginalSealV2(progress,i,abi,inputSha)
                val bytes=row.toString().toByteArray(Charsets.UTF_8)
                requireEvidence(bytes.size.toLong()<=maxBytes-used,"NATIVE_SIDECAR_CAP")
                val sha=hex(MessageDigest.getInstance("SHA-256").digest(bytes))
                val relative="native-rank-status-v2/${sha.take(2)}/$sha.json"
                val temp=File.createTempFile("native-status-", ".part", root)
                try {
                    temp.outputStream().use { out->out.write(bytes);out.fd.sync() }
                    recordCopy(temp,relative,sha,bytes.size.toLong(),checkActive)
                } finally { temp.delete() }
                refs.put(JSONObject().put("rank",i+1).put("path",relative).put("sha256",sha)
                    .put("aSealSha256",row.getString("aSealSha256")).put("status",row.getString("status")))
                if(!row.isNull("rawScoreBits"))measured++
                else if(row.getString("status") !in setOf("NO_ESTIMABLE_WINDOW","NO_DIP_ELIGIBLE_WINDOW"))unresolved++
            }
            val result=JSONObject().put("schema","HUNTER_NATIVE_RANK_STATUS_ROSTER_RESEARCH_V2")
                .put("abiSha256",abi).put("preparedInputSha256",inputSha).put("rankJournalIdentitySha256",journal)
                .put("discoveryRankPlanIdentitySha256",scope.discoveryPlanIdentity)
                .put("validationSeriesIdentitySha256",scope.validationIdentity)
                .put("orderedRequestedPeriodBitsSha256",scope.orderedPeriodBitsSha256)
                .put("requestedRanks",progress.required).put("measuredRanks",measured)
                .put("unresolvedRanks",unresolved).put("sidecars",refs)
                .put("completeFamilyMaximum",JSONObject.NULL).put("calibrationEligible",false)
            nativeStatusByJournal[journal]=result
            return JSONObject(result.toString())
        } catch (_: IOException) { failure="NATIVE_RANK_STATUS_CUSTODY_FAILED";return null }
          catch (_: org.json.JSONException) { failure="NATIVE_RANK_STATUS_RECEIPT_INVALID";return null }
          catch (_: IllegalArgumentException) { failure="NATIVE_RANK_STATUS_BINDING_INVALID";return null }
    }

    /** Exact sidecar rosters must be echoed by the terminal attempt's actual
     * ASTROPY_REFIT RANKS_RETURNED lanes. No unlinked sidecar or restored old
     * V3 receipt can count as a typed native status record. */
    private fun verifyNativeStatusLinks(record:JSONObject,checkActive:()->Unit) {
        if(expectedNativeAbiSha256==null)return
        val lanes=record.getJSONObject("analysisLaneTrace").getJSONArray("lanes")
        val found=linkedSetOf<String>()
        for(i in 0 until lanes.length()) {
            checkActive()
            val lane=lanes.getJSONObject(i)
            if(lane.optString("lane")!="ASTROPY_REFIT" || lane.optString("status")!="RANKS_RETURNED")continue
            val detail=lane.getJSONObject("detail")
            val roster=detail.getJSONObject("nativeStatusResearch")
            val id=roster.getString("rankJournalIdentitySha256")
            requireEvidence(found.add(id) && nativeStatusByJournal[id]?.toString()==roster.toString() &&
                roster.getInt("requestedRanks")==detail.getInt("requested"),"NATIVE_STATUS_ROSTER_UNLINKED")
            val refs=roster.getJSONArray("sidecars")
            requireEvidence(refs.length()==roster.getInt("requestedRanks"),"NATIVE_STATUS_ROSTER_COUNT")
            for(j in 0 until refs.length()) {
                val ref=refs.getJSONObject(j)
                val path=ref.getString("path")
                val hash=ref.getString("sha256")
                val evidence=files[path] ?: throw IOException("NATIVE_STATUS_MISSING")
                val file=File(root,path)
                requireEvidence(ref.getInt("rank")==j+1 && shaPattern.matches(hash) &&
                    path=="native-rank-status-v2/${hash.take(2)}/$hash.json" &&
                    evidence.getLong("bytes") in 1L..65536L &&
                    digest(file,checkActive)==(hash to evidence.getLong("bytes")),
                    "NATIVE_STATUS_READBACK")
                val row=JSONObject(file.readText(Charsets.UTF_8))
                requireEvidence(row.optString("schema")=="HUNTER_NATIVE_RANK_STATUS_RESEARCH_V2" &&
                    row.getInt("rank")==j+1 && row.getString("abiSha256")==expectedNativeAbiSha256 &&
                    row.getString("preparedInputSha256")==roster.getString("preparedInputSha256") &&
                    row.getString("originalWordsOrigin")=="ACTUAL_LEGACY_NOMINATION_POWER_RETURN" &&
                    row.getString("typedWordsOrigin")=="SEPARATE_SOURCE_EQUIVALENT_COMPANION_AFTER_A_SEAL_BEFORE_B_NOT_ORIGINAL_CALL" &&
                    row.getString("rankJournalIdentitySha256")==id &&
                    row.getString("aSealSha256")==ref.getString("aSealSha256") &&
                    row.getString("status")==ref.getString("status"),
                    "NATIVE_STATUS_LINKED_ROW_MISMATCH")
            }
        }
        requireEvidence(found==nativeStatusByJournal.keys,"NATIVE_STATUS_UNBOUND_CAPTURE")
    }

    /** Research-only original frequency-max words, bound to the already committed
     * ordinary A nomination receipt; no modification to ordinary evidence or gates. */
    fun captureCoherentGrid(reviewSha:String, grid:com.synthesis.engine.xilon.HunterCoherentGridEvidence,
                            checkActive:()->Unit) {
        if(failure!=null) return
        try {
            val n=grid.maximumPositiveGain.size
            val d=grid.durationsDays.size
            val bytes=36L+8L*d+24L*n
            requireEvidence(shaPattern.matches(reviewSha)&&n in 2..40000&&d in 1..8&&
                grid.finiteInformationCounts.size==n&&grid.nonrepresentableInformationCounts.size==n&&
                grid.originBtjd.isFinite()&&grid.firstFrequency.isFinite()&&grid.firstFrequency>0&&
                grid.frequencyStep.isFinite()&&grid.frequencyStep>0&&grid.durationsDays.all{it.isFinite()&&it>0},
                "COHERENT_GRID_INVALID")
            requireEvidence(bytes<=maxBytes-used,"COHERENT_GRID_CAP")
            var finite=0L
            var unresolved=0L
            var maximum=0.0
            val temp=File.createTempFile("coherent-original-", ".part",root)
            try {
                temp.outputStream().use { raw ->
                    val out=java.io.DataOutputStream(raw)
                    out.writeInt(0x434f4831) // COH1, big endian
                    out.writeInt(n);out.writeInt(d)
                    out.writeLong(grid.originBtjd.toRawBits())
                    out.writeLong(grid.firstFrequency.toRawBits())
                    out.writeLong(grid.frequencyStep.toRawBits())
                    grid.durationsDays.forEach{out.writeLong(it.toRawBits())}
                    for(i in 0 until n) {
                        if(i%1024==0)checkActive()
                        val v=grid.maximumPositiveGain[i]
                        val a=grid.finiteInformationCounts[i]
                        val b=grid.nonrepresentableInformationCounts[i]
                        requireEvidence(v.isFinite()&&v>=0&&a in 0..512L*d&&b in 0..512L*d&&a+b<=512L*d&&
                            (v==0.0||a>0),"COHERENT_GRID_RECORD")
                        finite+=a;unresolved+=b;maximum=maxOf(maximum,v)
                        out.writeLong(v.toRawBits());out.writeLong(a);out.writeLong(b)
                    }
                    out.flush();raw.fd.sync()
                }
                val (sha,length)=digest(temp,checkActive)
                requireEvidence(length==bytes,"COHERENT_GRID_LENGTH")
                val rel="coherent-original-grid-v1/${sha.take(2)}/$sha.bin"
                val entry=JSONObject().put("reviewReceiptSha256",reviewSha).put("path",rel)
                    .put("sha256",sha).put("records",n).put("finite",finite).put("nonrepresentable",unresolved)
                    .put("maximum",if(finite>0&&unresolved==0L) maximum else JSONObject.NULL)
                val old=coherentByReview[reviewSha]
                requireEvidence(old==null||old.toString()==entry.toString(),"COHERENT_DUPLICATE_CONFLICT")
                recordCopy(temp,rel,sha,length,checkActive)
                coherentByReview[reviewSha]=entry
            } finally {temp.delete()}
        } catch (_: IOException) {failure="COHERENT_GRID_CUSTODY_FAILED"}
          catch (_: org.json.JSONException) {failure="COHERENT_GRID_RECEIPT_INVALID"}
    }

    fun captureTerminal(payload: ByteArray, outcomeRoot: File, reviewRoot: File,
                        checkActive: () -> Unit = {}) {
        if (failure != null || File(root,"manifest.json").exists()) return
        try {
            val record = JSONObject(payload.toString(Charsets.UTF_8))
            if (record.optLong("tic") != targetTic) return
            requireEvidence(record.optString("event") == "CURSOR_COMMITTED" &&
                record.isNull("pendingGrid"), "NONTERMINAL_RECEIPT")
            verifyNativeStatusLinks(record,checkActive)
            // Bound all linked grid bytes before either streaming verifier reads them.
            val declared = record.optJSONArray("completedGrids") ?: throw IOException("MISSING_GRID_ROSTER")
            val gridLinks = linkedSetOf<String>()
            var gridBytes = 0L
            for (i in 0 until declared.length()) {
                checkActive()
                val g = declared.getJSONObject(i)
                val links = listOf(
                    "ordered-grid-v1" to g.getJSONObject("orderedScoreReadback").getJSONObject("rawArchive").getString("identitySha256"),
                    "ordered-window-counts-v1" to g.getJSONObject("windowCountCheckpointEvidence").getJSONObject("rawStatusArchive").getString("identitySha256"))
                for ((directory, id) in links) {
                    requireEvidence(shaPattern.matches(id),"BAD_GRID_LINK")
                    val rel = "$directory/${id.take(2)}/$id.bin"
                    requireEvidence(gridLinks.add(rel),"DUPLICATE_GRID_LINK")
                    val path = File(outcomeRoot,rel)
                    requireEvidence(Files.isRegularFile(path.toPath(),LinkOption.NOFOLLOW_LINKS),"MISSING_GRID_LINK")
                    val n = path.length()
                    requireEvidence(n > 0 && n <= maxBytes-used-gridBytes,"GRID_BYTE_CAP")
                    gridBytes += n
                }
            }
            val local = HunterTargetOutcomeReceipt.verifiedLocalGridScoreReadback(outcomeRoot,record,checkActive)
            requireEvidence(local.optString("status") == "LOCAL_GRID_READBACK_COMPLETE_NOT_FAMILY", "LOCAL_GRID_INCOMPLETE")
            val products = record.optJSONArray("verifiedProducts") ?: throw IOException("MISSING_PRODUCTS")
            requireEvidence(products.length() > 0, "EMPTY_PRODUCTS")
            val productNames = linkedSetOf<String>()
            val productKeys = linkedSetOf<Pair<String,String>>()
            for (i in 0 until products.length()) {
                checkActive()
                val row = products.getJSONObject(i)
                val filename = row.getString("filename")
                val sha = row.getString("sha256")
                requireEvidence(productKeys.add(row.getString("lane") to filename) &&
                    fits[filename] == sha && files["fits/$sha.fits"]?.getLong("bytes") == row.getLong("downloadBytes"),
                    "MISSING_OR_DUPLICATE_ADMITTED_PRODUCT")
                requireEvidence(digest(File(root,"fits/$sha.fits"),checkActive) ==
                    (sha to row.getLong("downloadBytes")), "FITS_CUSTODY_CHANGED")
                productNames.add(filename)
            }
            requireEvidence(productNames == fits.keys, "UNBOUND_CAPTURED_PRODUCT")
            fun copyLinked(directory: String, identity: String, ext: String, from: File, contentHash: Boolean) {
                requireEvidence(shaPattern.matches(identity),"BAD_LINK_IDENTITY")
                val rel = "$directory/${identity.take(2)}/$identity.$ext"
                val sourceRelative = if (directory == "reviews") "${identity.take(2)}/$identity.$ext" else rel
                recordCopy(File(from,sourceRelative),rel,identity.takeIf { contentHash },null,checkActive)
            }
            val rows = local.getJSONArray("grids")
            for (i in 0 until rows.length()) {
                val row = rows.getJSONObject(i)
                copyLinked("ordered-grid-v1",row.getString("scoreArchiveIdentitySha256"),"bin",outcomeRoot,false)
                copyLinked("ordered-window-counts-v1",row.getString("statusArchiveIdentitySha256"),"bin",outcomeRoot,false)
            }
            // Read back exact copied archive bytes with the same authoritative verifier.
            val copied = HunterTargetOutcomeReceipt.verifiedLocalGridScoreReadback(root,record,checkActive)
            requireEvidence(copied.toString() == local.toString(), "COPIED_GRID_READBACK_MISMATCH")
            val reviews = record.optJSONArray("unpromotedEvidenceSha256") ?: throw IOException("MISSING_REVIEW_LINKS")
            val reviewIds = linkedSetOf<String>()
            for (i in 0 until reviews.length()) {
                val id = reviews.getString(i)
                requireEvidence(reviewIds.add(id),"DUPLICATE_REVIEW_LINK")
                copyLinked("reviews",id,"json",reviewRoot,true)
            }
            // Require one original sidecar for each completed coherent A local surface.
            // No retrospective reconstruction from an old receipt is permitted.
            val expectedCoherent=linkedSetOf<String>()
            for(id in reviewIds){
                val pathToReview="reviews/${id.take(2)}/$id.json"
                requireEvidence((files[pathToReview]?.getLong("bytes")?:0L) in 1L..2_097_152L,
                    "COHERENT_LINK_REVIEW_PARSE_CAP")
                val row=JSONObject(File(root,pathToReview).readText(Charsets.UTF_8))
                if(row.optString("reviewLane")!="COHERENT_A_ONLY_NOMINATION")continue
                val q=row.getJSONObject("diagnostic")
                if(q.isNull("evaluatedFiniteInformationTemplates")||q.isNull("nonrepresentableInformationTemplates"))continue
                val side=coherentByReview[id] ?: throw IOException("COHERENT_ORIGINAL_GRID_MISSING")
                requireEvidence(side.getInt("records")==q.getInt("trialPeriods")&&
                    side.getLong("finite")==q.getLong("evaluatedFiniteInformationTemplates")&&
                    side.getLong("nonrepresentable")==q.getLong("nonrepresentableInformationTemplates")&&
                    (if(q.isNull("rawMaximumConditionalWhiteGain")) side.isNull("maximum")
                     else !side.isNull("maximum")&&side.getDouble("maximum").toRawBits()==q.getDouble("rawMaximumConditionalWhiteGain").toRawBits()),
                    "COHERENT_ORIGINAL_GRID_REVIEW_MISMATCH")
                val path=side.getString("path")
                val f=files[path] ?: throw IOException("COHERENT_ORIGINAL_GRID_FILE_UNBOUND")
                requireEvidence(digest(File(root,path),checkActive)==(side.getString("sha256") to f.getLong("bytes")),
                    "COHERENT_ORIGINAL_GRID_CHANGED")
                expectedCoherent.add(id)
            }
            requireEvidence(expectedCoherent==coherentByReview.keys,"COHERENT_ORIGINAL_GRID_UNBOUND")
            val roster = record.getJSONObject("selectedPlan").getJSONObject("operationalRosterIdentity").getString("identitySha256")
            requireEvidence(shaPattern.matches(roster),"BAD_ROSTER_ID")
            recordCopy(File(outcomeRoot,"rosters/$roster.roster"),"rosters/$roster.roster",roster,null,checkActive)
            val receiptHash = hex(MessageDigest.getInstance("SHA-256").digest(payload))
            recordCopy(File(outcomeRoot,"${receiptHash.take(2)}/$receiptHash.json"),"terminal-receipt.json",
                receiptHash,payload.size.toLong(),checkActive)
            val manifest = JSONObject().put("schema","HUNTER_PRIVATE_RESEARCH_TERMINAL_CUSTODY_V1")
                .put("scope","SELECTED_ACTUAL_WORKER_ATTEMPT_CUSTODY_NOT_COMPLETE_SEARCH_FAMILY_REPLAY")
                .put("terminalReceiptSha256",receiptHash)
                .put("fitsByFilename",JSONObject(fits))
                .put("verifiedGridCount",local.getInt("verifiedGridCount"))
                .put("files",JSONArray(files.values.toList()))
                .put("originalInputReplayVerified",false)
                .put("coherentOriginalGridRosters",JSONArray(coherentByReview.values.toList()))
                .put("rankableStatistic",JSONObject.NULL).put("completeFamilyMaximum",JSONObject.NULL)
                .put("calibrationEligible",false).put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
            if(expectedNativeAbiSha256!=null)manifest.put("researchNativeAbiSha256",expectedNativeAbiSha256)
                .put("nativeStatusRosters",JSONArray(nativeStatusByJournal.values.toList()))
            val bytes = manifest.toString().toByteArray(Charsets.UTF_8)
            requireEvidence(bytes.size.toLong() <= maxBytes-used,"MANIFEST_CAP")
            val partial = File(root,"manifest.json.part")
            try {
                partial.outputStream().use { it.write(bytes); it.fd.sync() }
                checkActive()
                Files.move(partial.toPath(),File(root,"manifest.json").toPath(),StandardCopyOption.ATOMIC_MOVE)
            } finally { partial.delete() }
        } catch (_: IOException) { failure = "TERMINAL_CUSTODY_FAILED" }
          catch (_: org.json.JSONException) { failure = "TERMINAL_RECEIPT_INVALID" }
    }
}
