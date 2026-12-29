package com.synthesis.service.worker

import android.content.Context
import com.synthesis.BuildConfig
import com.synthesis.engine.xilon.HunterSectorPair
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardOpenOption
import org.json.JSONArray
import org.json.JSONObject

/** An opaque external authorization digest binds a target to the declared plan;
 * it is not itself proof of source independence or permission to access protected data. */
internal data class HunterCandidateHostPlanEntry(
    val tic: Long, val pair: HunterSectorPair, val authorizationSha256: String, val cap: Long,
) {
    init {
        require(tic > 0 && cap > 0 && authorizationSha256.matches(Regex("[0-9a-f]{64}")))
    }
}

internal class HunterCandidateHostQueuePlan(
    ordered: List<HunterCandidateHostPlanEntry>, val abiSha256: String, expectedRosterSha256: String,
) {
    val entries = ordered.toList()
    val sha256 = fingerprint(entries, abiSha256)
    init { require(sha256 == expectedRosterSha256) { "Candidate-host roster changed." } }
    fun subplan(ordinal: Int): String {
        require(ordinal in entries.indices)
        val entry = entries[ordinal]
        return HunterResumableTransport.sha(("CANDIDATE_HOST_QUEUE_ENTRY_V1\n$sha256\n$ordinal\n${entry.tic}\n${entry.pair.name}").toByteArray(Charsets.UTF_8))
    }
    companion object {
        fun fingerprint(ordered: List<HunterCandidateHostPlanEntry>, abiSha256: String): String {
            require(ordered.isNotEmpty() && ordered.map { it.tic }.distinct().size == ordered.size)
            require(abiSha256.matches(Regex("[0-9a-f]{64}")))
            val bytes = ByteArrayOutputStream()
            DataOutputStream(bytes).use { out ->
                out.writeUTF("CANDIDATE_HOST_QUEUE_V1"); out.writeUTF(abiSha256); out.writeInt(ordered.size)
                for ((i, e) in ordered.withIndex()) {
                    out.writeInt(i); out.writeLong(e.tic); out.writeUTF(e.pair.name)
                    out.writeUTF(e.authorizationSha256); out.writeLong(e.cap)
                }
            }
            return HunterResumableTransport.sha(bytes.toByteArray())
        }
    }
}

/** An append-only cursor, bound to the exact original roster and each verified manifest.
 * It advances only after the actual runner reports COMPLETE and its terminal custody verifies. */
internal class HunterCandidateHostQueueJournal(private val file: File, private val plan: HunterCandidateHostQueuePlan) {
    private val hashPattern = Regex("[0-9a-f]{64}")
    private val journalCap = 16L * 1024 * 1024 // same existing research progress journal safety envelope
    data class Completion(val ordinal: Int, val subplan: String, val manifestSha256: String)
    fun load(verify: (HunterCandidateHostPlanEntry, String, String) -> Unit): List<Completion> {
        if (!Files.exists(file.toPath(), LinkOption.NOFOLLOW_LINKS)) return emptyList()
        require(Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS) && file.length() in 66L..journalCap)
        val raw = file.readBytes(); val content = raw.copyOfRange(65, raw.size)
        val hash = raw.copyOfRange(0, 64).toString(Charsets.US_ASCII)
        require(raw[64] == '\n'.code.toByte() && hashPattern.matches(hash) && HunterResumableTransport.sha(content) == hash)
        val doc = JSONObject(content.toString(Charsets.UTF_8))
        require(doc.getString("schema") == "CANDIDATE_HOST_QUEUE_PROGRESS_V1" && doc.getString("rosterSha256") == plan.sha256)
        val completed = doc.getJSONArray("completed")
        require(completed.length() <= plan.entries.size)
        return List(completed.length()) { i ->
            val item = completed.getJSONObject(i); val entry = plan.entries[i]; val subplan = plan.subplan(i)
            val manifestSha = item.getString("manifestSha256")
            require(item.getInt("ordinal") == i && item.getLong("tic") == entry.tic && item.getString("pair") == entry.pair.name &&
                item.getString("subplan") == subplan && hashPattern.matches(manifestSha))
            verify(entry, subplan, manifestSha)
            Completion(i, subplan, manifestSha)
        }
    }
    fun append(previous: List<Completion>, verifiedManifestSha256: String,
               verify: (HunterCandidateHostPlanEntry, String, String) -> Unit) {
        // Re-read and compare before writing; caller holds exclusive queue lock.
        require(previous == load(verify) && previous.size < plan.entries.size && hashPattern.matches(verifiedManifestSha256))
        val ordinal = previous.size; val subplan = plan.subplan(ordinal)
        verify(plan.entries[ordinal], subplan, verifiedManifestSha256)
        val completed = previous + Completion(ordinal, subplan, verifiedManifestSha256)
        val rows = JSONArray(completed.map { e -> JSONObject().put("ordinal", e.ordinal)
            .put("tic", plan.entries[e.ordinal].tic).put("pair", plan.entries[e.ordinal].pair.name)
            .put("subplan", e.subplan).put("manifestSha256", e.manifestSha256) })
        val content = JSONObject().put("schema", "CANDIDATE_HOST_QUEUE_PROGRESS_V1")
            .put("rosterSha256", plan.sha256).put("completed", rows).toString().toByteArray(Charsets.UTF_8)
        val prefix = (HunterResumableTransport.sha(content) + "\n").toByteArray(Charsets.US_ASCII)
        require(content.size + prefix.size <= journalCap)
        HunterResumableTransport.atomicWrite(file, content, prefix)
        require(load(verify) == completed)
    }
}

/** Offline research orchestration only. The existing actual Kotlin A/B runner is
 * the sole detector. One immutable, externally authorized entry at a time; the
 * original single-target custody invariant remains in force. No normal workers,
 * no alerts, no FAP, and never an automatically selected public/protected target. */
internal class HunterCandidateHostResearchQueue(
    private val context: Context, private val plan: HunterCandidateHostQueuePlan,
) {
    private val base = context.noBackupFilesDir
    private val lock = File(base, "candidate-host-queue-${plan.sha256}.lock")
    private val journal = HunterCandidateHostQueueJournal(File(base, "candidate-host-queue-${plan.sha256}.journal"), plan)
    init {
        require(BuildConfig.APPLICATION_ID == "com.synthesis.research.offline")
        require(base.isDirectory && !Files.isSymbolicLink(base.toPath()))
    }
    private fun captureDir(subplan: String) = File(base, "hunter-replay-$subplan")
    private fun manifestSha(entry: HunterCandidateHostPlanEntry, subplan: String): String {
        val dir = captureDir(subplan)
        require(dir.canonicalFile.parentFile == base.canonicalFile && !Files.isSymbolicLink(dir.toPath()))
        fun bounded(name: String): ByteArray {
            val f = File(dir, name)
            require(Files.isRegularFile(f.toPath(), LinkOption.NOFOLLOW_LINKS) && f.length() in 1L..minOf(entry.cap, 16L * 1024 * 1024))
            return f.readBytes()
        }
        val bytes = bounded("manifest.json"); val manifest = JSONObject(bytes.toString(Charsets.UTF_8))
        require(manifest.getString("schema") == "HUNTER_PRIVATE_RESEARCH_TERMINAL_CUSTODY_V1" &&
            !manifest.getBoolean("calibrationEligible") && manifest.getString("fapStatus") == "UNAVAILABLE_NOT_ESTIMATED" &&
            manifest.has("rankableStatistic") && manifest.isNull("rankableStatistic") && manifest.getInt("verifiedGridCount") > 0 &&
            manifest.getString("researchNativeAbiSha256") == plan.abiSha256)
        val receipt = bounded("terminal-receipt.json")
        require(HunterResumableTransport.sha(receipt) == manifest.getString("terminalReceiptSha256"))
        val terminal = JSONObject(receipt.toString(Charsets.UTF_8))
        require(terminal.getString("event") == "CURSOR_COMMITTED" && terminal.getLong("tic") == entry.tic &&
            terminal.getString("campaign") == HunterDiscoveryCampaign.UNCONFIRMED_HOST_RESIDUALS_RESEARCH.name &&
            terminal.getString("seedPair") == entry.pair.name)
        return HunterResumableTransport.sha(bytes)
    }
    private fun verify(entry: HunterCandidateHostPlanEntry, subplan: String, expected: String) {
        require(manifestSha(entry, subplan) == expected) { "Previously committed terminal manifest changed." }
    }
    suspend fun runNext(runner: HunterSurveyRunner, sliceMillis: Long?): HunterSurveyRunner.Outcome {
        if (Files.isSymbolicLink(lock.toPath())) return HunterSurveyRunner.Outcome.ABORTED
        FileChannel.open(lock.toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS).use { channel ->
            val acquired = try { channel.tryLock() } catch (_: OverlappingFileLockException) { null }
                ?: return HunterSurveyRunner.Outcome.BUSY
            acquired.use {
                val previous = journal.load(::verify)
                if (previous.size == plan.entries.size) return HunterSurveyRunner.Outcome.COMPLETE
                val ordinal = previous.size; val entry = plan.entries[ordinal]; val subplan = plan.subplan(ordinal)
                val dir = captureDir(subplan)
                require(!Files.isSymbolicLink(dir.toPath()))
                val capture = HunterResearchCustodyCapture.openResumable(base, dir.name, entry.tic, entry.cap,
                    plan.abiSha256, subplan, reopen = dir.exists(), candidateHostPair = entry.pair)
                val result = runner.runResearchCapture(null, HunterRunSource.MANUAL_WORK, sliceMillis, capture)
                if (result != HunterSurveyRunner.Outcome.COMPLETE) return result
                // Out-of-scope/no-product cases cannot produce a complete scientific receipt.
                if (!capture.hasTerminalManifest()) return HunterSurveyRunner.Outcome.ABORTED
                // Actual runner already verified all linked bytes (also on restart).
                // The queue binds the resulting manifest and exact receipt, not a second detector.
                val sha = manifestSha(entry, subplan)
                journal.append(previous, sha, ::verify)
                return if (ordinal + 1 == plan.entries.size) HunterSurveyRunner.Outcome.COMPLETE else HunterSurveyRunner.Outcome.YIELDED
            }
        }
    }
}
