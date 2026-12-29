package com.synthesis.engine.exoplanet

import com.synthesis.domain.model.exoplanet.AtmosphericMolecule
import com.synthesis.domain.model.exoplanet.BiosignatureAssessment
import com.synthesis.domain.model.exoplanet.TechnosignatureCandidate
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.min

/**
 * Biosignature & Technosignature Spectral Fingerprint Analyzer
 *
 * Single-reaction screening approximation, without full Gibbs minimization.
 * chemical thermodynamic disequilibrium free energy for CH4 + 2 O2 -> CO2 + 2 H2O,
 * and transit ingress/egress asymmetry diagnostics.
 */
@Singleton
class BiosignatureTechnosignatureEngine @Inject constructor() {

    companion object {
        private const val R_GAS_KJ_PER_MOL_K = 0.008314462618 // kJ / (mol * K)
        // Ideal-gas enthalpy and entropy of CH4(g) + 2 O2(g) -> CO2(g) + 2 H2O(g) at 1 bar standard state
        // Reference NIST/JANAF: ΔH°_298 = -802.3 kJ/mol, ΔS°_298 = -0.0051 kJ/(mol·K) => ΔG°(298.15 K) ≈ -800.78 kJ/mol
        private const val DELTA_H0_CH4_O2_KJ_PER_MOL = -802.3
        private const val DELTA_S0_CH4_O2_KJ_PER_MOL_K = -0.0051

        /**
         * Temperature-dependent standard Gibbs free energy ΔG°(T) ≈ ΔH° - T·ΔS° for gas-phase
         * CH4(g) + 2 O2(g) -> CO2(g) + 2 H2O(g) at P_ref = 1 bar (ideal-gas approximation).
         */
        fun standardDeltaGkJPerMol(tempK: Double): Double {
            require(tempK.isFinite() && tempK > 0.0) { "Temperature must be finite and > 0 K" }
            return DELTA_H0_CH4_O2_KJ_PER_MOL - tempK * DELTA_S0_CH4_O2_KJ_PER_MOL_K
        }
    }

    /**
     * Evaluates atmospheric chemical disequilibrium and biosignature screening evidence strictly
     * from supplied molecular detections.
     *
     * Initial reaction energy scaled by the limiting reagent:
     *   Phi = n_lim * max(0, -DeltaG_rxn(T))
     * where:
     *   n_lim = min(X_CH4, X_O2 / 2)
     *   DeltaG_rxn(T) = DeltaG0(T) + R * T * ln( (X_CO2 * X_H2O^2) / (X_CH4 * X_O2^2) )
     *
     * Strictly requires MEASURED O2 (not O3 proxy) for observational Gibbs free energy.
     * Assumes ideal-gas activities at 1 bar reference state; represents single-reaction available
     * energy, NOT a full multi-species chemical equilibrium solver.
     */
    fun evaluateBiosignatures(
        planetName: String,
        hostStar: String,
        equilibriumTempK: Double,
        molecules: List<AtmosphericMolecule>
    ): BiosignatureAssessment {
        val normalized = molecules.map { m ->
            val formula = m.formula.trim().uppercase(Locale.US)
            m.copy(formula = if (formula == "(CH3)2S") "DMS" else formula)
        }
        val invalid = when {
            !equilibriumTempK.isFinite() || equilibriumTempK <= 0.0 -> "Temperatură invalidă"
            normalized.isEmpty() -> "Lipsesc măsurătorile moleculare"
            normalized.any { it.formula.isBlank() || !it.abundancePpm.isFinite() ||
                it.abundancePpm !in 0.0..1_000_000.0 || !it.detectionSigma.isFinite() ||
                it.detectionSigma < 0.0 } -> "Abundență sau semnificație invalidă"
            normalized.distinctBy { it.formula }.size != normalized.size -> "Specii duplicate, selectați o singură analiză"
            normalized.sumOf { it.abundancePpm } > 1_000_000.000001 -> "Totalul abundențelor depășește 100%"
            else -> null
        }
        if (invalid != null) return BiosignatureAssessment(
            planetName, hostStar, equilibriumTempK, Double.NaN, emptyList(), Double.NaN,
            invalid, "Nu se poate evalua originea semnalului.", thermodynamicAssumptions = "N/A"
        )
        val supported = normalized.filter { it.abundancePpm > 0.0 && it.detectionSigma >= 3.0 }
        val ch4 = supported.find { it.formula.equals("CH4", ignoreCase = true) }
        val o2 = supported.find { it.formula.equals("O2", ignoreCase = true) }
        val o3 = supported.find { it.formula.equals("O3", ignoreCase = true) }
        val dms = supported.find { it.formula.equals("DMS", ignoreCase = true) || it.formula.equals("(CH3)2S", ignoreCase = true) }
        val ph3 = supported.find { it.formula.equals("PH3", ignoreCase = true) }
        val co2 = supported.find { it.formula.equals("CO2", ignoreCase = true) }
        val h2o = supported.find { it.formula.equals("H2O", ignoreCase = true) }

        val ch4Mix = ch4?.abundancePpm?.takeIf { it.isFinite() && it > 0.0 }?.let { (it * 1e-6).coerceAtMost(1.0) } ?: 0.0
        // SYN-007: Do NOT synthesize observational O2 = O3 * 1000. Only use directly measured O2 for Gibbs free energy.
        val measuredO2Mix = o2?.abundancePpm?.takeIf { it.isFinite() && it > 0.0 }?.let { (it * 1e-6).coerceAtMost(1.0) } ?: 0.0
        val hasOnlyO3Proxy = measuredO2Mix <= 0.0 && o3 != null && o3.abundancePpm.isFinite() && o3.abundancePpm > 0.0

        val co2Mix = co2?.abundancePpm?.takeIf { it.isFinite() && it > 0.0 }?.let { (it * 1e-6).coerceAtMost(1.0) }
        val h2oMix = h2o?.abundancePpm?.takeIf { it.isFinite() && it > 0.0 }?.let { (it * 1e-6).coerceAtMost(1.0) }

        // Available Gibbs free energy in J/mol of atmosphere — computed strictly when CH4, MEASURED O2, CO2, H2O are available
        var disequilibriumJPerMolAtm = Double.NaN
        val phaseNote = when {
            equilibriumTempK < 273.15 -> "Regim sub 273 K (H2O solid/condensat; aproximare gaz ideal 1 bar cu incertitudine de fază)"
            equilibriumTempK > 1500.0 -> "Regim >1500 K (disociere termică semnificativă; necesită echilibru chimic complet)"
            else -> "Aproximare gaz ideal la 1 bar cu ΔG°(T)=ΔH°-T·ΔS° (afinitate inițială × reactant limitant; nu diferență Gibbs până la echilibru)"
        }
        if (ch4Mix > 0.0 && measuredO2Mix > 0.0 && co2Mix != null && h2oMix != null) {
            val logQ = ln(co2Mix) + 2.0 * ln(h2oMix) - ln(ch4Mix) - 2.0 * ln(measuredO2Mix)
            val deltaG0T = standardDeltaGkJPerMol(equilibriumTempK)
            val deltaGRxnKj = deltaG0T + R_GAS_KJ_PER_MOL_K * equilibriumTempK * logQ
            val limitingMolesPerMolAtm = min(ch4Mix, measuredO2Mix / 2.0)
            val initialAffinityProxyKjPerMolAtm = limitingMolesPerMolAtm * (-deltaGRxnKj).coerceAtLeast(0.0)
            disequilibriumJPerMolAtm = (initialAffinityProxyKjPerMolAtm * 1000.0).takeIf { it.isFinite() } ?: Double.NaN
        }

        // Heuristic screening score (0 - 100), explicitly NOT a calibrated probability of life
        var score = 0.0
        val reasons = mutableListOf<String>()
        val abioticRisks = mutableListOf<String>()

        val hasConfirmedCh4 = ch4 != null && ch4.detectionSigma.isFinite() && ch4.detectionSigma >= 3.0 && ch4Mix > 0.0
        val hasConfirmedO2 = o2 != null && o2.detectionSigma.isFinite() && o2.detectionSigma >= 3.0 && measuredO2Mix > 0.0
        val hasConfirmedO3 = o3 != null && o3.detectionSigma.isFinite() && o3.detectionSigma >= 3.0 && o3.abundancePpm.isFinite() && o3.abundancePpm > 0.0
        val hasConfirmedOxidant = hasConfirmedO2 || hasConfirmedO3

        if (hasConfirmedCh4) {
            score += 18.0
            reasons.add("Metan (CH4) detectat la ${ch4!!.abundancePpm} ppm (${String.format(Locale.US, "%.1f", ch4.detectionSigma)}σ)")
        }

        if (hasConfirmedOxidant) {
            val oxidant = if (hasConfirmedO2) o2!! else o3!!
            score += if (hasConfirmedO2) 22.0 else 14.0
            reasons.add(
                if (hasConfirmedO2) {
                    "Oxidant măsurat (O2) detectat la ${String.format(Locale.US, "%.1f", oxidant.detectionSigma)}σ"
                } else {
                    "Proxy fotochimic O3 detectat la ${String.format(Locale.US, "%.1f", oxidant.detectionSigma)}σ (O2 nemăsurat direct; Φ observațional necalculat)"
                }
            )
            if (hasConfirmedCh4 && hasConfirmedO2 && disequilibriumJPerMolAtm > 0.05) {
                score += 35.0
                reasons.add(
                    "Pereche redox CH4 + O2 în dezechilibru termodinamic " +
                        "(Φ = ${String.format(Locale.US, "%.2f", disequilibriumJPerMolAtm)} J/mol-atm la ${equilibriumTempK.toInt()} K)"
                )
            }
        }

        if (dms != null && dms.detectionSigma.isFinite() && dms.detectionSigma >= 3.0 && dms.abundancePpm.isFinite() && dms.abundancePpm > 0.0) {
            score += if (dms.detectionSigma >= 5.0) 15.0 else 6.0
            reasons.add(
                "Semnal candidat DMS (${String.format(Locale.US, "%.1f", dms.detectionSigma)}σ)" +
                    if (dms.detectionSigma < 5.0) " — necesită confirmare >5σ" else ""
            )
            abioticRisks.add("DMS sub 5σ se poate suprapune spectral cu CH4 și compuși fotochimici abiotici.")
        }

        if (ph3 != null && ph3.detectionSigma.isFinite() && ph3.detectionSigma >= 3.0 && ph3.abundancePpm.isFinite() && ph3.abundancePpm > 0.0) {
            score += 8.0
            reasons.add("Fosfină (PH3) la ${String.format(Locale.US, "%.1f", ph3.detectionSigma)}σ")
            abioticRisks.add("PH3 poate proveni din chimia profundă a atmosferelor reducătoare bogate în H2.")
        }

        if (co2 != null && co2.detectionSigma >= 3.0 && h2o != null && h2o.detectionSigma >= 3.0) {
            score += 5.0
            reasons.add("H2O + CO2 detectate (context climatic și volatili activi)")
        }

        if (hasConfirmedCh4 && !hasConfirmedOxidant) {
            abioticRisks.add("CH4 fără oxidanți puternici (O2/O3) poate fi produs abiotic prin serpentinizare, vulcanism sau chimie în atmosfere bogate în H2.")
        }
        if (hasConfirmedOxidant && !hasConfirmedCh4) {
            abioticRisks.add("O2/O3 izolat poate apărea abiotic prin fotoliza H2O și pierderea hidrogenului sub radiație XUV intensă.")
        }
        if (hasOnlyO3Proxy) {
            abioticRisks.add("O3 este doar un proxy fotochimic neliniar pentru O2; energia liberă Gibbs CH4-O2 necesită măsurare directă de O2 sau model fotochimic explicit.")
        } else if (disequilibriumJPerMolAtm < 0.05) {
            abioticRisks.add("Dezechilibru termodinamic CH4-O2 neglijabil (${String.format(Locale.US, "%.3f", disequilibriumJPerMolAtm)} J/mol-atm); originea abiotică nu este exclusă.")
        }
        if (equilibriumTempK > 400.0 || equilibriumTempK < 180.0) {
            score *= 0.4
            abioticRisks.add("Temperatura de echilibru (${equilibriumTempK.toInt()} K) este în afara regimului temperat pentru apă lichidă la suprafață.")
        }

        val clampedScore = score.coerceIn(0.0, 95.0)

        return BiosignatureAssessment(
            planetName = planetName,
            hostStar = hostStar,
            equilibriumTempK = equilibriumTempK,
            thermodynamicDisequilibriumMetric = disequilibriumJPerMolAtm,
            detectedMolecules = supported,
            biosignatureScore = clampedScore,
            biologicalExplanation = reasons.ifEmpty {
                listOf("Nicio moleculă biosemnătură nu depășește pragul statistic de detecție (≥3σ).")
            }.joinToString(". ") + " [Scor euristic de prioritizare, nu probabilitate biologică calibrată.]",
            abioticAlternativeRisk = abioticRisks.ifEmpty {
                listOf("Necesită modele fotochimice 3D și spectru de înaltă rezoluție pentru excluderea fals-pozitivelor abiotice.")
            }.joinToString(". "),
            isThermodynamicEnergyFromO3Proxy = false,
            thermodynamicAssumptions = if (disequilibriumJPerMolAtm.isFinite()) phaseNote else "Estimarea necesită CH4, O2, CO2 și H2O cu abundențe pozitive și semnificație ≥3σ."
        )
    }

    /**
     * Evaluates transit light-curve ingress/egress asymmetry as a HEURISTIC anomaly index
     * (never a calibrated probability of artificial megastructures).
     */
    fun evaluateTechnosignatures(
        candidateName: String,
        hostStar: String,
        ingressDurationHours: Double,
        egressDurationHours: Double,
        depthVariancePpm: Double,
        cfcPollutionSigma: Double?
    ): TechnosignatureCandidate {
        if (!ingressDurationHours.isFinite() || !egressDurationHours.isFinite() || !depthVariancePpm.isFinite() ||
            ingressDurationHours < 0.0 || egressDurationHours < 0.0 || depthVariancePpm < 0.0 ||
            (cfcPollutionSigma != null && (!cfcPollutionSigma.isFinite() || cfcPollutionSigma < 0.0))
        ) {
            return TechnosignatureCandidate(
                candidateName = candidateName,
                hostStar = hostStar,
                transitAsymmetryIndex = Double.NaN,
                ingressDurationHours = ingressDurationHours,
                egressDurationHours = egressDurationHours,
                depthVariancePpm = depthVariancePpm,
                cfcPollutionSigma = cfcPollutionSigma,
                artificialMegastructureProbability = Double.NaN,
                heuristicAnomalyIndex = Double.NaN,
                physicalDescription = "Intrări fizice invalide (valori negative sau non-finite) pentru analiza asimetriei de tranzit.",
                naturalPhenomenaHypothesis = "Date invalide — nu se poate evalua profilul fotometric."
            )
        }
        val totalDuration = (ingressDurationHours + egressDurationHours).takeIf { it.isFinite() && ingressDurationHours > 0.0 && egressDurationHours > 0.0 } ?: 0.0

        if (totalDuration <= 0.0 && cfcPollutionSigma == null) {
            return TechnosignatureCandidate(
                candidateName = candidateName,
                hostStar = hostStar,
                transitAsymmetryIndex = Double.NaN,
                ingressDurationHours = ingressDurationHours,
                egressDurationHours = egressDurationHours,
                depthVariancePpm = depthVariancePpm,
                cfcPollutionSigma = cfcPollutionSigma,
                artificialMegastructureProbability = Double.NaN,
                heuristicAnomalyIndex = Double.NaN,
                physicalDescription = "Nu există măsurători valide de asimetrie ingress/egress sau benzi spectroscopice artificiale.",
                naturalPhenomenaHypothesis = "Date insuficiente pentru a exclude anomalii fotometrice sau spectrale."
            )
        }

        val asymmetryIndex = if (totalDuration > 0.0) {
            (abs(ingressDurationHours - egressDurationHours) / totalDuration).coerceIn(0.0, 1.0)
        } else Double.NaN

        // Heuristic photometric/spectral anomaly index (0..90), explicitly NOT a calibrated probability
        var anomalyScore = if (asymmetryIndex.isFinite()) asymmetryIndex * 35.0 + (depthVariancePpm / 500.0).coerceIn(0.0, 15.0) else Double.NaN
        if (cfcPollutionSigma != null && cfcPollutionSigma >= 5.0) {
            anomalyScore += ((cfcPollutionSigma - 3.0) * 10.0).coerceAtMost(45.0)
        }
        anomalyScore = anomalyScore.coerceIn(0.0, 90.0)

        val description = buildString {
            if (!asymmetryIndex.isFinite()) {
                append("Asimetrie fotometrică indisponibilă. ")
            } else if (asymmetryIndex > 0.25) {
                append(
                    "Profil asimetric: ingress ${String.format(Locale.US, "%.2f", ingressDurationHours)}h vs " +
                        "egress ${String.format(Locale.US, "%.2f", egressDurationHours)}h (indice = ${String.format(Locale.US, "%.2f", asymmetryIndex)}). "
                )
            } else {
                append("Profil fotometric cu asimetrie sub pragul euristic (asimetrie = ${String.format(Locale.US, "%.2f", asymmetryIndex)}). ")
            }
            if (cfcPollutionSigma != null && cfcPollutionSigma >= 5.0) {
                append("Semnal spectral neobișnuit în banda IR de tip CFC (${String.format(Locale.US, "%.1f", cfcPollutionSigma)}σ) — necesită verificare independentă. ")
            }
            append("[Indice euristic de anomalie, nu probabilitate de structură artificială.]")
        }

        val naturalHypothesis = if (!asymmetryIndex.isFinite()) {
            "Profil fotometric neevaluat."
        } else if (asymmetryIndex > 0.25) {
            "Planete stâncoase în dezintegrare cu coadă de praf (tip KIC 12557548), exocomete, inele circumplanetare înclinate sau pete stelare."
        } else {
            "Tranzit planetar sferic standard cu întunecare spre margine (limb darkening)."
        }

        return TechnosignatureCandidate(
            candidateName = candidateName,
            hostStar = hostStar,
            transitAsymmetryIndex = asymmetryIndex,
            ingressDurationHours = ingressDurationHours,
            egressDurationHours = egressDurationHours,
            depthVariancePpm = depthVariancePpm,
            cfcPollutionSigma = cfcPollutionSigma,
            artificialMegastructureProbability = Double.NaN,
            heuristicAnomalyIndex = anomalyScore,
            physicalDescription = description.trim(),
            naturalPhenomenaHypothesis = naturalHypothesis
        )
    }
}
