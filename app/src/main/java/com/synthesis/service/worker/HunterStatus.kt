package com.synthesis.service.worker

/** A durable event, not a sentence. Translate on display, including after app language changes. */
internal data class HunterStatus(val kind: Kind, val arguments: List<Long> = emptyList()) {
    enum class Kind(val arity: Int = 0) {
        IDLE, SCHEDULED, PERIODIC_OFF, QUEUED, MANUAL_STOPPED, TIMEOUT, SOURCE_FAILED,
        INDEX(2), SOURCE_CHANGED, EXHAUSTED, ANALYZING(1),
        A_BELOW_THRESHOLD, A_ECLIPSE_WARNING, OVERLAPPING, B_INVALID_PREDICTION,
        B_NO_COVERAGE, B_CONTROL_ALERT, B_CONTROL_UNCOVERED, B_NOT_RECOVERED, B_PARTIAL,
        B_ONE_EVENT, B_REPEATED, B_OTHER, B_ECLIPSE_WARNING, KNOWN_TARGET, REVIEW_SAVED,
        TCE_REDETECTED, ARCHIVE_REDETECTED, RESIDUAL_INSUFFICIENT, RESIDUAL_SPLIT_FAILED, RESIDUAL_WORK_LIMIT, KNOWN_UNCONFIRMED, CATALOGUED_HOST, NO_CATALOG_MATCH,
        CAMPAIGN_OUT_OF_SCOPE, CAMPAIGN_UNVERIFIED, HARMONIC_REVIEW, CATALOG_EVENT_UNRESOLVED, MONO_SCREEN_REVIEW, MONO_SCREEN_UNRESOLVED,
        DUPLICATE_REVIEW, FITS_GONE(1), FITS_INVALID, FITS_UNVERIFIED, FITS_TOO_FEW, UNKNOWN,
    }

    init { require(arguments.size == kind.arity && arguments.all { it > 0 }) }

    fun encode(): String = (listOf(PREFIX, kind.name) + arguments.map(Long::toString)).joinToString("|")

    companion object {
        private const val PREFIX = "hunter1"

        fun of(kind: Kind, vararg arguments: Long): HunterStatus = HunterStatus(kind, arguments.toList())

        fun repeatFailure(status: String): HunterStatus = of(when (status) {
            "INVALID_PREDICTION" -> Kind.B_INVALID_PREDICTION
            "NO_COVERAGE" -> Kind.B_NO_COVERAGE
            "CONTROL_ALERT" -> Kind.B_CONTROL_ALERT
            "CONTROL_UNCOVERED" -> Kind.B_CONTROL_UNCOVERED
            "NOT_RECOVERED" -> Kind.B_NOT_RECOVERED
            "PARTIAL" -> Kind.B_PARTIAL
            "ONE_EVENT" -> Kind.B_ONE_EVENT
            "REPEATED" -> Kind.B_REPEATED
            else -> Kind.B_OTHER
        })

        private val index = Regex("INDEX MAST • sectoarele (\\d+), (\\d+)")
        private val analysis = Regex("ANALIZĂ FITS • TIC (\\d+)")
        private val gone = Regex("FITS RESPINS • Produsul FITS enumerat nu mai este disponibil \\(HTTP (\\d+)\\)")
        private const val CHECK = "B • repetarea nu trece verificarea fixă: "

        private val legacy = mapOf(
            "OPRIT" to Kind.IDLE,
            "OPRIT • alege o pereche sau rulează manual" to Kind.IDLE,
            "PROGRAMAT • Android execută atunci când permite sistemul" to Kind.SCHEDULED,
            "SONDAJ PERIODIC OPRIT" to Kind.PERIODIC_OFF,
            "LOT ÎN AȘTEPTARE • rețea, baterie și spațiu suficiente" to Kind.QUEUED,
            "LOT MANUAL OPRIT • sondajul periodic nu este modificat" to Kind.MANUAL_STOPPED,
            "LIMITĂ DE TIMP • reia de la cursor" to Kind.TIMEOUT,
            "SURSĂ INDISPONIBILĂ SAU DATE INVALIDATE • lot incomplet, fără alertă nevalidată" to Kind.SOURCE_FAILED,
            "SURSA S-A SCHIMBAT • lotul parțial a fost păstrat; următorul lot va folosi noul index" to Kind.SOURCE_CHANGED,
            "LOT EPUIZAT • nicio țintă nouă până la o actualizare a indexului" to Kind.EXHAUSTED,
            "A • semnal sub pragurile documentate ale sondajului" to Kind.A_BELOW_THRESHOLD,
            "A • diagnosticul eclipselor este neconcludent sau ridică un avertisment" to Kind.A_ECLIPSE_WARNING,
            "A/B • observații suprapuse sau produs repetat" to Kind.OVERLAPPING,
            "B • diagnosticul eclipselor este neconcludent sau ridică un avertisment" to Kind.B_ECLIPSE_WARNING,
            "Țintă deja asociată unui catalog NASA" to Kind.KNOWN_TARGET,
            "Semnal repetat, salvat pentru verificare manuală" to Kind.REVIEW_SAVED,
            "Semnal deja salvat pentru acest TIC" to Kind.DUPLICATE_REVIEW,
            "FITS RESPINS • FITS invalid sau incomplet" to Kind.FITS_INVALID,
            "FITS RESPINS • Identitate, cadență, QUALITY sau erori FITS nevalidate" to Kind.FITS_UNVERIFIED,
            "FITS RESPINS • Acoperire insuficientă după preprocesare" to Kind.FITS_TOO_FEW,
        )

        fun decode(stored: String?): HunterStatus {
            if (stored.isNullOrEmpty()) return of(Kind.IDLE)
            fun withArguments(kind: Kind, args: List<String>): HunterStatus {
                val numbers = args.mapNotNull(String::toLongOrNull)
                return if (numbers.size == args.size && numbers.size == kind.arity && numbers.all { it > 0 })
                    HunterStatus(kind, numbers) else of(Kind.UNKNOWN)
            }
            if (stored.startsWith("$PREFIX|")) {
                val tokens = stored.split('|', limit = 5)
                val code = Kind.entries.firstOrNull { it.name == tokens[1] } ?: return of(Kind.UNKNOWN)
                return withArguments(code, tokens.drop(2))
            }
            legacy[stored]?.let { return of(it) }
            if (stored.startsWith(CHECK)) return repeatFailure(stored.removePrefix(CHECK))
            index.matchEntire(stored)?.let { return withArguments(Kind.INDEX, it.groupValues.drop(1)) }
            analysis.matchEntire(stored)?.let { return withArguments(Kind.ANALYZING, it.groupValues.drop(1)) }
            gone.matchEntire(stored)?.let { return withArguments(Kind.FITS_GONE, it.groupValues.drop(1)) }
            return of(Kind.UNKNOWN)
        }
    }
}
