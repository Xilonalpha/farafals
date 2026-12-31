package syntesys.research.terminal

import java.security.MessageDigest
import kotlin.math.abs

/** Experimental declared-contract statistic only. No astronomical probability. */
object HeterogeneousTerminal {
    private val hash = Regex("[0-9a-f]{64}")
    private fun token(s: String) = s.isNotBlank() && s.none { it == '\n' || it == '\r' || it == '\t' || it == '\u0000' }
    enum class Direction { HIGHER, LOWER }
    enum class Kind { SCORE, POLICY_ACTION }
    enum class Status { FINITE_UNCENSORED, TERMINAL_POLICY_ACTION, UNAVAILABLE }
    data class Scale(val statisticId: String, val direction: Direction,
                     val center: Double, val positiveUnit: Double, val developmentSha256: String) {
        fun valid() = token(statisticId) && center.isFinite() && positiveUnit.isFinite() &&
            positiveUnit > 0.0 && hash.matches(developmentSha256)
        fun transformed(raw: Double): Double? {
            if (!valid() || !raw.isFinite()) return null
            val v = (if (direction == Direction.HIGHER) raw - center else center - raw) / positiveUnit
            return v.takeIf { it.isFinite() }
        }
    }
    data class Protocol(val id: String, val algorithmRevision: String,
                        val semanticsSha256: String, val scales: List<Scale>)
    data class Requirement(val id: String, val inputEventSha256: String, val kind: Kind,
                           val statisticId: String?, val policyAction: String?)
    data class Roster(val protocolSha256: String, val targetInputSha256: String,
                      val productBindingSha256: String, val requirements: List<Requirement>)
    data class Evidence(val id: String, val inputEventSha256: String, val targetInputSha256: String,
                        val productBindingSha256: String, val algorithmRevision: String,
                        val status: Status, val statisticId: String?, val raw: Double?,
                        val policyAction: String?, val resultSha256: String)
    data class Result(val status: String, val declaredMaximum: Double?, val perStatisticMaximum: Map<String,Double>,
                      val required: Int, val observedUnique: Int, val exactRetries: Int, val reasons: List<String>,
                      val scope: String = "EXPERIMENTAL_DECLARED_HETEROGENEOUS_CONTRACT_ONLY",
                      val calibrationEligible: Boolean = false, val fapStatus: String = "UNAVAILABLE_NOT_ESTIMATED")
    private fun digest(lines: List<String>): String {
        val md = MessageDigest.getInstance("SHA-256")
        // Length-prefix UTF-8 bytes for unambiguous canonical binding.
        for (x in lines) {
            val b = x.toByteArray(Charsets.UTF_8)
            md.update(b.size.toString().toByteArray(Charsets.US_ASCII))
            md.update(0.toByte())
            md.update(b)
        }
        return md.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }
    fun protocolDigest(p: Protocol): String = digest(listOf("HUNTER_HETERO_PROTOCOL_V1",p.id,p.algorithmRevision,p.semanticsSha256) +
        p.scales.sortedBy { it.statisticId }.flatMap { listOf(it.statisticId,it.direction.name,it.center.toRawBits().toString(),
            it.positiveUnit.toRawBits().toString(),it.developmentSha256) })
    fun rosterDigest(r: Roster): String = digest(listOf("HUNTER_HETERO_ROSTER_V1",r.protocolSha256,r.targetInputSha256,r.productBindingSha256) +
        r.requirements.sortedBy { it.id }.flatMap { listOf(it.id,it.inputEventSha256,it.kind.name,it.statisticId ?: "",it.policyAction ?: "") })

    /** Development-only robust affine map. No inference from calibration/test scores. */
    fun fitScale(statisticId: String, direction: Direction, values: List<Double>, developmentSha256: String): Scale? {
        if (values.size < 2 || values.any { !it.isFinite() } || !hash.matches(developmentSha256)) return null
        fun median(xs: List<Double>): Double {
            val q = xs.sorted(); val m = q.size / 2
            // Avoid same-sign overflow for even length.
            return if (q.size % 2 == 1) q[m] else q[m-1]/2.0 + q[m]/2.0
        }
        val center = median(values)
        val dev = values.map { abs(it - center) }
        if (dev.any { !it.isFinite() }) return null
        return Scale(statisticId,direction,center,median(dev),developmentSha256).takeIf { it.valid() }
    }

    /** Roster is a deliberately declared scope; caller's whole-worker completeness is NOT certified. */
    fun evaluate(protocol: Protocol, roster: Roster, expectedRosterSha256: String, evidence: List<Evidence>): Result {
        val why = linkedSetOf<String>()
        val specs = protocol.scales.associateBy { it.statisticId }
        if (!token(protocol.id) || !token(protocol.algorithmRevision) || !hash.matches(protocol.semanticsSha256) ||
            specs.size != protocol.scales.size || specs.isEmpty() || protocol.scales.any { !it.valid() })
            why.add("INVALID_PROTOCOL_SCALE_CONTRACT")
        if (roster.protocolSha256 != protocolDigest(protocol) ||
            !hash.matches(roster.targetInputSha256) || !hash.matches(roster.productBindingSha256) ||
            !hash.matches(expectedRosterSha256) || rosterDigest(roster) != expectedRosterSha256)
            why.add("ROSTER_BINDING_MISMATCH")
        val required = roster.requirements.associateBy { it.id }
        if (required.size != roster.requirements.size || roster.requirements.none { it.kind == Kind.SCORE } ||
            roster.requirements.any { r ->
                !token(r.id) || !hash.matches(r.inputEventSha256) || when(r.kind) {
                    Kind.SCORE -> r.statisticId !in specs || r.policyAction != null
                    Kind.POLICY_ACTION -> r.statisticId != null || r.policyAction?.let { token(it) } != true
                }
            }) why.add("INVALID_REQUIRED_EVENT")
        val grouped = evidence.groupBy { it.id }
        if (grouped.keys != required.keys) why.add("MISSING_OR_UNEXPECTED_REQUIRED_EVENT")
        if (grouped.values.any { it.distinct().size != 1 }) why.add("CONFLICTING_DUPLICATE_EVENT")
        val maxima = sortedMapOf<String,Double>()
        for ((id,rows) in grouped) {
            val e = rows.first(); val r = required[id] ?: continue
            if (e.inputEventSha256 != r.inputEventSha256 || e.targetInputSha256 != roster.targetInputSha256 ||
                e.productBindingSha256 != roster.productBindingSha256 || e.algorithmRevision != protocol.algorithmRevision ||
                !hash.matches(e.resultSha256)) why.add("EVIDENCE_PROVENANCE_MISMATCH")
            when (r.kind) {
                Kind.SCORE -> {
                    val spec = specs[r.statisticId]
                    if (e.status != Status.FINITE_UNCENSORED || e.statisticId != r.statisticId || e.policyAction != null ||
                        e.raw?.isFinite() != true || spec == null) {
                        why.add("MISSING_CENSORED_OR_INCOMPARABLE_SCORE")
                    } else {
                        val v = spec.transformed(e.raw)
                        if (v == null) why.add("NONFINITE_TRANSFORM")
                        else maxima[spec.statisticId] = maxOf(maxima[spec.statisticId] ?: v, v)
                    }
                }
                Kind.POLICY_ACTION -> if (e.status != Status.TERMINAL_POLICY_ACTION || e.statisticId != null ||
                    e.raw != null || e.policyAction != r.policyAction) why.add("POLICY_ACTION_NOT_TERMINAL")
            }
        }
        if (maxima.isEmpty()) why.add("NO_FINITE_SCORE")
        val ok = why.isEmpty()
        return Result(if (ok) "COMPUTED_DECLARED_CONTRACT_ONLY" else "UNAVAILABLE_INCOMPLETE_OR_INVALID_CONTRACT",
            if (ok) maxima.values.maxOrNull() else null, if (ok) maxima.toMap() else emptyMap(),
            roster.requirements.size, grouped.size, evidence.size-grouped.size, why.toList())
    }
}
