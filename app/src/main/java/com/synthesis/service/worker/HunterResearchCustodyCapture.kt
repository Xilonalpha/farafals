package com.synthesis.service.worker

import com.synthesis.engine.xilon.AstropyBls
import com.synthesis.engine.xilon.HunterSectorPair
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** Stream the provider body to a private temporary file, with an explicit
 * budget, exact digest, reported length check and interruption propagation.
 * The caller alone may publish a verified content-addressed response. */
internal fun streamCandidateCatalogueBody(
    input:java.io.InputStream,temporary:File,remaining:Long,declaredLength:Long?,checkActive:()->Unit,
): Pair<String,Long> {
    if(remaining<=0 || declaredLength!=null&&(declaredLength<=0||declaredLength>remaining))
        throw IOException("CATALOGUE_COPY_CAP_OR_LENGTH")
    val md=MessageDigest.getInstance("SHA-256")
    var n=0L
    temporary.outputStream().use { out ->
        val block=ByteArray(16384)
        while(true) {
            checkActive()
            val k=input.read(block)
            if(k<0)break
            if(k<=0||k.toLong()>remaining-n||declaredLength!=null&&k.toLong()>declaredLength-n)
                throw IOException("CATALOGUE_COPY_CAP_OR_LENGTH")
            out.write(block,0,k);md.update(block,0,k);n+=k
        }
        out.fd.sync()
    }
    if(n<=0||declaredLength!=null&&declaredLength!=n)throw IOException("CATALOGUE_BODY_LENGTH")
    return md.digest().joinToString(""){"%02x".format(it)} to n
}

/** Explicitly opt-in, private research capture. No scientific gate or FAP.
 * A fresh root and an externally adjudicated single target are required.
 * A partial directory without manifest.json is never an evidence package. */
internal class HunterResearchCustodyCapture private constructor(
    private val targetTic: Long,
    private val root: File,
    private val maxBytes: Long,
    private val expectedNativeAbiSha256: String?,
    private val resumePlan:String?, reopen:Boolean,
    private val candidateHostPair: HunterSectorPair? = null,
) {
    constructor(targetTic:Long,root:File,maxBytes:Long,expectedNativeAbiSha256:String?=null):
        this(targetTic,root,maxBytes,expectedNativeAbiSha256,null,false)
    fun requirePublicPlan(plan:String) { require(plan==resumePlan) }
    data class CandidateHostScope(val tic: Long, val planSha256: String, val pair: HunterSectorPair)
    fun candidateHostScopeOrNull() = candidateHostPair?.let { CandidateHostScope(targetTic, requireNotNull(resumePlan), it) }

    private val shaPattern = Regex("[0-9a-f]{64}")
    private val namePattern = Regex("[A-Za-z0-9][A-Za-z0-9._-]*")
    private val files = linkedMapOf<String, JSONObject>()
    private val fits = linkedMapOf<String, String>()
    private val nativeStatusByJournal = linkedMapOf<String, JSONObject>()
    private val coherentByReview = linkedMapOf<String,JSONObject>()
    private val catalogueResponses = linkedMapOf<String,JSONObject>()
    private var used = 0L
    var failure: String? = null
        private set
    init {
        require(targetTic > 0 && maxBytes > 0 &&
            (expectedNativeAbiSha256 == null || shaPattern.matches(expectedNativeAbiSha256)))
        if(reopen) require(root.isDirectory && resumePlan!=null) else require(root.mkdir()) { "Research capture requires a fresh private directory" }
    }

    // Explicit, single-writer resumable research sessions. The caller supplies
    // the same pre-registered plan digest on every open. No implicit recovery
    // of legacy directories and reconcile interrupted writes only against verified originals.
    companion object {
        fun openResumable(base:File, name:String, tic:Long, cap:Long, abi:String,
                          plan:String, reopen:Boolean, candidateHostPair: HunterSectorPair? = null):HunterResearchCustodyCapture {
            require(name.matches(Regex("hunter-replay-[a-zA-Z0-9_-]+")) && base.isDirectory &&
                !Files.isSymbolicLink(base.toPath()) && plan.matches(Regex("[0-9a-f]{64}")) &&
                abi.matches(Regex("[0-9a-f]{64}")))
            val dir=File(base,name)
            require(dir.canonicalFile.parentFile==base.canonicalFile && !Files.isSymbolicLink(dir.toPath()))
            if (candidateHostPair != null) require(com.synthesis.BuildConfig.APPLICATION_ID == "com.synthesis.research.offline")
            return HunterResearchCustodyCapture(tic,dir,cap,abi,plan,reopen,candidateHostPair).also { x ->
                x.requireAppPrivateRoot(base)
                x.requireNativeResearchAbi()
                if(reopen)x.restoreIndex() else x.publishIndex()
            }
        }
    }

    private val ledger get()=File(root,"research-progress-v1")
    private fun publishIndex() {
        val plan=resumePlan ?:return
        requireEvidence(failure==null && !File(root,"manifest.json").exists(),"CLOSED_CAPTURE")
        val state=JSONObject().put("schema","HUNTER_PROGRESS_V1").put("tic",targetTic)
            .put("plan",plan).put("abi",expectedNativeAbiSha256).put("cap",maxBytes)
            .put("bytes",used).put("fits",JSONObject(fits)).put("files",JSONArray(files.values.toList()))
            .put("ranks",JSONObject(nativeStatusByJournal)).put("coherent",JSONObject(coherentByReview))
        if(candidateHostPair!=null)state.put("catalogueResponses",JSONObject(catalogueResponses))
        val bytes=state.toString().toByteArray(Charsets.UTF_8)
        val hash=HunterResumableTransport.sha(bytes)
        requireEvidence(bytes.size+65L<=maxBytes-used && bytes.size+65L<=16L*1024*1024,"PROGRESS_CAP")
        HunterResumableTransport.atomicWrite(ledger,bytes,(hash+"\n").toByteArray(Charsets.US_ASCII))
        requireEvidence(ledger.length()==bytes.size+65L && ledger.readBytes().contentEquals((hash+"\n").toByteArray(Charsets.US_ASCII)+bytes),
            "PROGRESS_READBACK")
    }
    private fun restoreIndex() {
        // A terminal manifest may already have been atomically published while
        // the cursor still points to a pending outcome. Restore only the original
        // indexed inputs here; terminal recovery re-verifies every linked byte.
        requireEvidence(Files.isRegularFile(ledger.toPath(),LinkOption.NOFOLLOW_LINKS) &&
            ledger.length() in 66L..minOf(maxBytes,16L*1024*1024),"INVALID_PROGRESS_FILE")
        val raw=ledger.readBytes()
        val content=raw.copyOfRange(65,raw.size)
        requireEvidence(raw[64]==10.toByte() && HunterResumableTransport.sha(content)==
            String(raw,0,64,Charsets.US_ASCII),"CORRUPT_PROGRESS")
        val index=JSONObject(content.toString(Charsets.UTF_8))
        requireEvidence(index.getString("schema")=="HUNTER_PROGRESS_V1" &&
            index.getLong("tic")==targetTic && index.getString("plan")==resumePlan &&
            index.getString("abi")==expectedNativeAbiSha256 && index.getLong("cap")==maxBytes,
            "PROGRESS_SCOPE_CHANGED")
        val list=index.getJSONArray("files")
        for (i in 0 until list.length()) {
            val entry=list.getJSONObject(i)
            val path=entry.getString("path")
            val sha=entry.getString("sha256")
            val n=entry.getLong("bytes")
            requireEvidence(shaPattern.matches(sha) && n>0 && n<=maxBytes-used &&
                (path in setOf("fits/$sha.fits","native-rank-status-v2/${sha.take(2)}/$sha.json",
                              "coherent-original-grid-v1/${sha.take(2)}/$sha.bin") ||
                    candidateHostPair!=null && path=="catalogue-response-v1/${sha.take(2)}/$sha.bin") &&
                !files.containsKey(path),"PROGRESS_ENTRY")
            var file=root
            for(part in path.split('/')) {
                file=File(file,part)
                requireEvidence(!Files.isSymbolicLink(file.toPath()),"PROGRESS_SYMLINK")
            }
            requireEvidence(file.length()==n && digest(file,{})==(sha to n),"PROGRESS_DIGEST")
            files[path]=entry
            used+=n
        }
        requireEvidence(index.getLong("bytes")==used && raw.size.toLong()<=maxBytes-used,"PROGRESS_SIZE")
        val linked=linkedSetOf<String>()
        val inputs=index.getJSONObject("fits")
        for(name in inputs.keys()) {
            val sha=inputs.getString(name)
            val key="fits/$sha.fits"
            requireEvidence(namePattern.matches(name) && key in files,"PROGRESS_FITS")
            fits[name]=sha
            linked.add(key)
        }
        for((tag,table) in listOf("ranks" to nativeStatusByJournal,"coherent" to coherentByReview)) {
            val rows=index.getJSONObject(tag)
            for(id in rows.keys()) {
                val row=rows.getJSONObject(id)
                val rank=tag=="ranks"
                val key=if(rank)"rankJournalIdentitySha256" else "reviewReceiptSha256"
                requireEvidence(shaPattern.matches(id) && row.getString(key)==id,"PROGRESS_ROSTER")
                val refs=if(rank)row.getJSONArray("sidecars") else JSONArray().put(row)
                if(rank)requireEvidence(row.getString("abiSha256")==expectedNativeAbiSha256 &&
                    row.getInt("requestedRanks")==refs.length(),"PROGRESS_RANKS")
                for(i in 0 until refs.length()) {
                    val ref=refs.getJSONObject(i)
                    val path=ref.getString("path")
                    requireEvidence(files[path]?.getString("sha256")==ref.getString("sha256"),"PROGRESS_LINK")
                    linked.add(path)
                }
                table[id]=row
            }
        }
        if(candidateHostPair!=null) {
            val catalog=index.getJSONObject("catalogueResponses")
            for(id in catalog.keys()) {
                val row=catalog.getJSONObject(id)
                val responseSha=row.getString("responseSha256")
                val path=row.getString("path")
                val kind=row.getString("kind")
                val request=row.getString("request")
                requireEvidence(shaPattern.matches(responseSha)&&path=="catalogue-response-v1/${responseSha.take(2)}/$responseSha.bin"&&
                    id==catalogueResponseIdentity(kind,request,responseSha)&&
                    row.getLong("tic")==targetTic&&files[path]?.getString("sha256")==responseSha&&
                    files[path]?.getLong("bytes")==row.getLong("bytes"),"PROGRESS_CATALOGUE_LINK")
                catalogueResponses[id]=row;linked.add(path)
            }
        }
        requireEvidence(linked==files.keys,"PROGRESS_UNBOUND")
    }
    fun requireOpenCapture(allowTerminalRecovery:Boolean=false) {
        requireEvidence(failure==null && (allowTerminalRecovery || !hasTerminalManifest()),
            "CAPTURE_NOT_OPEN")
        if(resumePlan!=null) {
            requireEvidence(Files.isRegularFile(ledger.toPath(),LinkOption.NOFOLLOW_LINKS),"MISSING_PROGRESS")
        }
    }

    fun hasTerminalManifest():Boolean = Files.exists(File(root,"manifest.json").toPath(),LinkOption.NOFOLLOW_LINKS)

    /** Bound in the very same preferences transaction as the scientific cursor.
     * An unrelated historical precommit is never admissible. A non-resumable
     * root cannot be reopened, even if its marker survives a process death. */
    fun terminalHandoffIdentity(tic:Long, campaign:String, pair:String,
                                sourceDigest:String, precommit:String):String {
        requireEvidence(tic==targetTic && shaPattern.matches(precommit) &&
            campaign.isNotBlank() && pair.isNotBlank() && sourceDigest.isNotBlank(),
            "TERMINAL_HANDOFF_SCOPE")
        val fields=listOf("HUNTER_RESEARCH_TERMINAL_HANDOFF_V1",root.name,
            resumePlan ?: "FRESH_ONLY",targetTic.toString(),maxBytes.toString(),
            expectedNativeAbiSha256 ?: "NO_NATIVE_CAPTURE",campaign,pair,sourceDigest,precommit)
        return HunterResumableTransport.sha(fields.joinToString("") {
            val n=it.toByteArray(Charsets.UTF_8).size
            "$n:$it"
        }.toByteArray(Charsets.UTF_8))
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
                           expectedLength: Long?, checkActive: () -> Unit,
                           verifiedTerminalSource:Boolean=false) {
        val path = relative.split('/')
        requireEvidence(path.all { namePattern.matches(it) && it !in setOf(".", "..") }, "UNSAFE_PATH")
        val destination = File(root, relative)
        if(resumePlan!=null) {
            var f=root
            for(part in path) {
                f=File(f,part)
                requireEvidence(!Files.isSymbolicLink(f.toPath()),"SYMLINK_IN_RESEARCH_COPY")
            }
        }
        val old = files[relative]
        if (old != null) {
            val (actual, n) = digest(destination, checkActive)
            requireEvidence(actual == old.getString("sha256") && n == old.getLong("bytes") &&
                (expectedSha == null || actual == expectedSha) &&
                (expectedLength == null || n == expectedLength) &&
                (!verifiedTerminalSource || digest(source,checkActive)==(actual to n)),
                "CONFLICTING_DUPLICATE_OR_CORRUPTION")
            return
        }
        requireEvidence(Files.isRegularFile(source.toPath(), LinkOption.NOFOLLOW_LINKS), "MISSING_OR_NONREGULAR_SOURCE")
        val length = source.length()
        requireEvidence(length > 0 && length <= maxBytes-used &&
            (expectedLength == null || length == expectedLength), "CAP_OR_SOURCE_LENGTH")
        requireEvidence(destination.parentFile?.let { it.isDirectory || it.mkdirs() }==true, "CREATE_DIRECTORY")
        // The atomic move may have completed before the containing roster
        // was indexed. A new copy request must independently supply all bytes.
        if (resumePlan!=null && destination.exists()) {
            val contentAddressedInput=expectedSha!=null && expectedLength==length &&
                relative in setOf("fits/$expectedSha.fits",
                    "native-rank-status-v2/${expectedSha.take(2)}/$expectedSha.json",
                    "coherent-original-grid-v1/${expectedSha.take(2)}/$expectedSha.bin",
                    "catalogue-response-v1/${expectedSha.take(2)}/$expectedSha.bin")
            // Terminal archives are not all content-addressed by byte hash.
            // Admit an interrupted copy only within an explicitly verified
            // terminal receipt, by hashing BOTH the authoritative source and
            // its existing destination. No destination is overwritten.
            if(contentAddressedInput || verifiedTerminalSource) {
                val (actual,n)=digest(source,checkActive)
                requireEvidence(n==length && (expectedSha==null || actual==expectedSha) &&
                    digest(destination,checkActive)==(actual to n),"INTERRUPTED_COPY_MISMATCH")
                files[relative]=JSONObject().put("path",relative).put("sha256",actual).put("bytes",n)
                used+=n
                return
            }
        }
        requireEvidence(!destination.exists(), "UNEXPECTED_EXISTING_DESTINATION")
        val partial = File(destination.parentFile, destination.name + ".part")
        if(resumePlan!=null)requireEvidence(!Files.isSymbolicLink(partial.toPath()) &&
            (!partial.exists() || Files.isRegularFile(partial.toPath(),LinkOption.NOFOLLOW_LINKS) && partial.delete()),
            "INVALID_PARTIAL")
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
            publishIndex()
        } catch (_: IOException) { failure = "FITS_CUSTODY_FAILED" }
    }
    private fun catalogueResponseIdentity(kind:String,request:String,responseSha:String):String {
        requireEvidence(kind in setOf("NASA_TOI","NASA_CONFIRMED","NASA_TOI_COUNT","NASA_CONFIRMED_COUNT","EXOMAST_TCE","EXOFOP_CTOI") &&
            request.isNotBlank() && request.length<=8192 && shaPattern.matches(responseSha),"CATALOGUE_REQUEST_IDENTITY")
        return HunterResumableTransport.sha(JSONArray(listOf(kind,request,responseSha)).toString().toByteArray(Charsets.UTF_8))
    }
    data class CatalogueBody(val file:File,val responseSha256:String,val bytes:Long)
    /** Research-only capture of the one actual provider response. An interrupted
     * request never publishes a complete body. Distinct responses to the same
     * query are retained independently, not silently overwritten. */
    fun captureCatalogueResponse(tic:Long,kind:String,request:String,input:java.io.InputStream,
                                 declaredLength:Long?,checkActive:()->Unit):CatalogueBody {
        requireEvidence(candidateHostPair!=null&&tic==targetTic&&failure==null&&!hasTerminalManifest(),
            "CATALOGUE_CAPTURE_SCOPE")
        val temporary=File.createTempFile("catalogue-received-",".part",root)
        try {
            val (sha,n)=streamCandidateCatalogueBody(input,temporary,maxBytes-used,declaredLength,checkActive)
            val id=catalogueResponseIdentity(kind,request,sha)
            val path="catalogue-response-v1/${sha.take(2)}/$sha.bin"
            recordCopy(temporary,path,sha,n,checkActive)
            val row=JSONObject().put("tic",tic).put("kind",kind).put("request",request)
                .put("responseSha256",sha).put("path",path).put("bytes",n)
            requireEvidence(catalogueResponses[id]?.toString()?.let{it==row.toString()}!=false,
                "CATALOGUE_RESPONSE_CONFLICT")
            catalogueResponses[id]=row
            publishIndex()
            return CatalogueBody(File(root,path),sha,n)
        } catch(e:IOException) {
            failure="CATALOGUE_CUSTODY_FAILED";throw e
        } finally { temporary.delete() }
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
            publishIndex()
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
                publishIndex()
            } finally {temp.delete()}
        } catch (_: IOException) {failure="COHERENT_GRID_CUSTODY_FAILED"}
          catch (_: org.json.JSONException) {failure="COHERENT_GRID_RECEIPT_INVALID"}
    }

    fun captureTerminal(payload: ByteArray, outcomeRoot: File, reviewRoot: File,
                        checkActive: () -> Unit = {}) {
        requireEvidence(failure==null,"TERMINAL_CAPTURE_ALREADY_FAILED")
        val manifestFile=File(root,"manifest.json")
        try {
            requireEvidence(!Files.isSymbolicLink(manifestFile.toPath()),"TERMINAL_MANIFEST_SYMLINK")
            val record = JSONObject(payload.toString(Charsets.UTF_8))
            requireEvidence(record.optLong("tic")==targetTic &&
                record.optString("event") == "CURSOR_COMMITTED" &&
                shaPattern.matches(record.optString("relatedPrecommitSha256")) &&
                record.isNull("pendingGrid"), "NONTERMINAL_RECEIPT")
            if(candidateHostPair!=null)verifyCandidateHostCatalogueBindings(record,JSONArray(catalogueResponses.values.toList()))
            requireEvidence(verifyResidualTransitionBindings(record),"RESIDUAL_TRANSITION_BINDING_MISMATCH")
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
                    requireEvidence(n>0,"GRID_BYTE_CAP")
                    if(rel !in files) {
                        requireEvidence(n<=maxBytes-used-gridBytes,"GRID_BYTE_CAP")
                        gridBytes+=n
                    }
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
                recordCopy(File(from,sourceRelative),rel,identity.takeIf { contentHash },null,checkActive,
                    verifiedTerminalSource=true)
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
            recordCopy(File(outcomeRoot,"rosters/$roster.roster"),"rosters/$roster.roster",roster,null,checkActive,
                verifiedTerminalSource=true)
            val receiptHash = hex(MessageDigest.getInstance("SHA-256").digest(payload))
            recordCopy(File(outcomeRoot,"${receiptHash.take(2)}/$receiptHash.json"),"terminal-receipt.json",
                receiptHash,payload.size.toLong(),checkActive,verifiedTerminalSource=true)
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
            if(candidateHostPair!=null)manifest.put("catalogueResponses",JSONArray(catalogueResponses.values.toList()))
            if(expectedNativeAbiSha256!=null)manifest.put("researchNativeAbiSha256",expectedNativeAbiSha256)
                .put("nativeStatusRosters",JSONArray(nativeStatusByJournal.values.toList()))
            val bytes = manifest.toString().toByteArray(Charsets.UTF_8)
            requireEvidence(bytes.size.toLong() <= maxBytes-used-(if(resumePlan!=null)ledger.length() else 0L),"MANIFEST_CAP")
            if(manifestFile.exists()) {
                // A restart after manifest publication must not trust an
                // unrelated or corrupted manifest merely because it exists.
                requireEvidence(resumePlan!=null && digest(manifestFile,checkActive)==
                    (HunterResumableTransport.sha(bytes) to bytes.size.toLong()),"TERMINAL_MANIFEST_MISMATCH")
                return
            }
            val partial = File(root,"manifest.json.part")
            if(resumePlan!=null)requireEvidence(!Files.isSymbolicLink(partial.toPath()) &&
                (!partial.exists() || Files.isRegularFile(partial.toPath(),LinkOption.NOFOLLOW_LINKS) &&
                    partial.delete()),"INVALID_TERMINAL_MANIFEST_PARTIAL")
            try {
                partial.outputStream().use { it.write(bytes); it.fd.sync() }
                checkActive()
                Files.move(partial.toPath(),manifestFile.toPath(),StandardCopyOption.ATOMIC_MOVE)
                requireEvidence(digest(manifestFile,checkActive)==
                    (HunterResumableTransport.sha(bytes) to bytes.size.toLong()),"TERMINAL_MANIFEST_READBACK")
            } finally { partial.delete() }
        } catch (e: IOException) {
            failure = "TERMINAL_CUSTODY_FAILED"
            throw e
        } catch (e: org.json.JSONException) {
            failure = "TERMINAL_RECEIPT_INVALID"
            throw IOException("TERMINAL_RECEIPT_INVALID",e)
        }
    }
}
