package com.synthesis.service.worker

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
) {
    private val shaPattern = Regex("[0-9a-f]{64}")
    private val namePattern = Regex("[A-Za-z0-9][A-Za-z0-9._-]*")
    private val files = linkedMapOf<String, JSONObject>()
    private val fits = linkedMapOf<String, String>()
    private var used = 0L
    var failure: String? = null
        private set
    init {
        require(targetTic > 0 && maxBytes > 0)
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
    fun captureTerminal(payload: ByteArray, outcomeRoot: File, reviewRoot: File,
                        checkActive: () -> Unit = {}) {
        if (failure != null || File(root,"manifest.json").exists()) return
        try {
            val record = JSONObject(payload.toString(Charsets.UTF_8))
            if (record.optLong("tic") != targetTic) return
            requireEvidence(record.optString("event") == "CURSOR_COMMITTED" &&
                record.isNull("pendingGrid"), "NONTERMINAL_RECEIPT")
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
                .put("rankableStatistic",JSONObject.NULL).put("completeFamilyMaximum",JSONObject.NULL)
                .put("calibrationEligible",false).put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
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
