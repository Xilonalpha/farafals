package com.synthesis.domain.model.exoplanet

enum class StellarTemplateCategory(val label: String) {
    PLANETARY_TRANSIT("Tranzit Planetar"),
    ECLIPSING_BINARY("Binară de Eclipsă"),
    STELLAR_FLARE("Flare Stelară"),
    ROTATIONAL_VARIABILITY("Variație Rotațională"),
    PULSATING_VARIABLE("Variabilă Pulsantă"),
    GRAVITATIONAL_MICROLENSING("Microlentilă Gravitațională");

    val displayName: String get() = label
}

data class TemplatePhasePoint(
    val phase: Double,
    val normalizedFlux: Double
)

data class StellarLightCurveTemplate(
    val id: String,
    val name: String,
    val category: StellarTemplateCategory,
    val astrophysicalClass: String,
    val badgeColorHex: String,
    val morphology: String,
    val physicsDescription: String,
    val diagnosticVerificationFeatures: List<String>,
    val falsePositiveRisk: String,
    val typicalPeriod: String,
    val typicalDepthPpm: String,
    val formulaDescription: String,
    val isPeriodic: Boolean = true,
    val defaultDepthPpm: Double = 1000.0,
    val defaultDurationPhase: Double = 0.1,
    val sampleCurve: List<TemplatePhasePoint> = emptyList()
) {
    fun generateCurve(
        numPoints: Int = 120,
        customDepthPpm: Double = defaultDepthPpm,
        customDurationPhase: Double = defaultDurationPhase,
        limbDarkeningU1: Double = 0.3,
        limbDarkeningU2: Double = 0.2,
        ingressFraction: Double = 0.18,
        paczynskiU0: Double = 0.3
    ): List<TemplatePhasePoint> {
        // 561: Require at least 2 points so phase grid never divides by 0 (0/0 = NaN)
        require(numPoints >= 2) {
            "numPoints must be >= 2 to sample phase [-0.5, 0.5] without division by zero (got $numPoints)"
        }
        // 562: Strict validation of depth and duration with separate rules for absorption vs amplification
        require(customDepthPpm.isFinite() && customDepthPpm >= 0.0) {
            "customDepthPpm must be finite and >= 0.0 (got $customDepthPpm)"
        }
        val isAmplificationModel = category == StellarTemplateCategory.STELLAR_FLARE ||
            category == StellarTemplateCategory.GRAVITATIONAL_MICROLENSING ||
            id == "stellar_flare_davenport" ||
            id == "gravitational_microlensing_paczynski"
        if (!isAmplificationModel) {
            require(customDepthPpm <= 1_000_000.0) {
                "Absorption/modulation depth cannot exceed 1,000,000 ppm (100% stellar flux); got $customDepthPpm"
            }
        }
        require(customDurationPhase.isFinite() && customDurationPhase > 0.0 && customDurationPhase <= 1.0) {
            "customDurationPhase must be finite and in (0.0, 1.0] (got $customDurationPhase)"
        }
        require(limbDarkeningU1.isFinite() && limbDarkeningU2.isFinite()) {
            "Limb-darkening coefficients u1, u2 must be finite (got u1=$limbDarkeningU1, u2=$limbDarkeningU2)"
        }
        if (id == "planetary_transit_mandel_agol") {
            require(limbDarkeningU1 >= 0.0 && limbDarkeningU1 + 2.0 * limbDarkeningU2 >= 0.0 &&
                limbDarkeningU1 + limbDarkeningU2 <= 1.0) {
                "Quadratic limb darkening must be nonnegative and monotonically brighter toward disk center"
            }
        }
        require(ingressFraction.isFinite() && ingressFraction > 0.0 && ingressFraction < 0.5) {
            "ingressFraction must be finite and in (0.0, 0.5) (got $ingressFraction)"
        }
        require(paczynskiU0.isFinite() && paczynskiU0 > 0.0) {
            "Paczyński impact parameter u0 must be finite and > 0.0 (got $paczynskiU0)"
        }

        val points = ArrayList<TemplatePhasePoint>(numPoints)
        val depthFrac = customDepthPpm / 1_000_000.0
        val effectiveDurPhase = customDurationPhase
        val halfWidth = effectiveDurPhase / 2.0

        for (i in 0 until numPoints) {
            val phase = -0.5 + (i.toDouble() / (numPoints - 1))
            val flux = when (id) {
                "planetary_transit_mandel_agol" -> {
                    // 556: Smooth quadratic limb-darkened transit profile with circular-chord ingress/egress
                    // I(mu) = 1 - u1*(1 - mu) - u2*(1 - mu)^2 normalized by disk average (1 - u1/3 - u2/6)
                    val x = kotlin.math.abs(phase) / halfWidth
                    if (x >= 1.0 || depthFrac == 0.0) {
                        1.0
                    } else {
                        val p = kotlin.math.sqrt(depthFrac).coerceIn(0.005, 0.35)
                        val meanIntensity = (1.0 - limbDarkeningU1 / 3.0 - limbDarkeningU2 / 6.0)
                        fun limbIntensityRatio(rProj: Double): Double {
                            val rClamped = rProj.coerceIn(0.0, 1.0)
                            val mu = kotlin.math.sqrt((1.0 - rClamped * rClamped).coerceAtLeast(0.0))
                            val oneMinusMu = 1.0 - mu
                            val localI = (1.0 - limbDarkeningU1 * oneMinusMu - limbDarkeningU2 * oneMinusMu * oneMinusMu)
                                .coerceAtLeast(0.0)
                            return localI / meanIntensity
                        }
                        val innerContact = 1.0 - ingressFraction
                        val deltaFlux = if (x <= innerContact) {
                            val rProj = (x / innerContact) * (1.0 - p)
                            (depthFrac * limbIntensityRatio(rProj)).coerceIn(0.0, 1.0)
                        } else {
                            // Smooth circular-chord overlap fraction f_occ(s) for s in (0, 1)
                            val s = ((1.0 - x) / ingressFraction).coerceIn(0.0, 1.0)
                            val c = (1.0 - 2.0 * s).coerceIn(-1.0, 1.0)
                            val fOcc = (kotlin.math.acos(c) - c * kotlin.math.sqrt((1.0 - c * c).coerceAtLeast(0.0))) / Math.PI
                            val rChord = ((1.0 - p) + p * (1.0 - s)).coerceIn(0.0, 1.0)
                            (depthFrac * fOcc * limbIntensityRatio(rChord)).coerceIn(0.0, 1.0)
                        }
                        1.0 - deltaFlux
                    }
                }
                "eclipsing_binary_detached_ea" -> {
                    val inPrim = kotlin.math.abs(phase) <= halfWidth
                    val inSec = kotlin.math.abs(phase - 0.5) <= halfWidth || kotlin.math.abs(phase + 0.5) <= halfWidth
                    when {
                        inPrim -> 1.0 - depthFrac
                        inSec -> 1.0 - (depthFrac * 0.4)
                        else -> 1.0
                    }
                }
                "eclipsing_binary_contact_ew" -> {
                    1.0 - (depthFrac * 0.5 * (1.0 + kotlin.math.cos(4.0 * Math.PI * phase)))
                }
                "grazing_eclipsing_binary_v_shape" -> {
                    if (kotlin.math.abs(phase) <= halfWidth) {
                        1.0 - depthFrac * (1.0 - (kotlin.math.abs(phase) / halfWidth))
                    } else 1.0
                }
                "stellar_flare_davenport" -> {
                    // 557: Davenport et al. (2014, ApJ 797, 122) continuous polynomial rise (-1 <= t <= 0)
                    // + smooth bi-exponential decay (t >= 0) without discontinuous jump or abrupt tail cutoff
                    val tHalf = effectiveDurPhase / 4.0
                    val t = phase / tHalf
                    val relAmp = when {
                        t <= -1.0 -> 0.0
                        t < 0.0 -> {
                            val poly = 1.0 + 1.941 * t - 0.175 * t * t - 2.246 * t * t * t - 1.125 * t * t * t * t
                            // Tiny linear endpoint correction (+0.005 * t) guarantees exact C0 continuity at t = -1.0 and t = 0.0
                            (poly + 0.005 * t).coerceIn(0.0, 1.0)
                        }
                        else -> {
                            0.6890 * kotlin.math.exp(-1.600 * t) + 0.3110 * kotlin.math.exp(-0.2783 * t)
                        }
                    }
                    1.0 + depthFrac * relAmp
                }
                "starspot_rotational_bydra" -> {
                    // 558: Harmonic starspot rotational modulation F(phi) matching cos(2*pi*phi) + h*cos(4*pi*phi)
                    val h = 0.25
                    val raw = kotlin.math.cos(2.0 * Math.PI * phase) + h * kotlin.math.cos(4.0 * Math.PI * phase)
                    // raw ranges in [-0.75, +1.25] -> normalize to [0.0, 1.0] so flux stays in [1 - depthFrac, 1.0]
                    val normalizedMod = ((raw + 0.75) / 2.0).coerceIn(0.0, 1.0)
                    1.0 - depthFrac * normalizedMod
                }
                "pulsating_rr_lyrae" -> {
                    // 559: Asymmetric sawtooth radial pulsation (fast rise 0.18 phase, slow fall 0.82 phase)
                    val u = ((phase + 0.5) % 1.0 + 1.0) % 1.0
                    val riseFraction = 0.18
                    val saw = if (u < riseFraction) {
                        u / riseFraction
                    } else {
                        1.0 - (u - riseFraction) / (1.0 - riseFraction)
                    }
                    1.0 + depthFrac * (saw - 0.5)
                }
                "gravitational_microlensing_paczynski" -> {
                    // 560: Symmetric Paczyński (1986) point-source point-lens amplification A(u) > 1 for all finite u > 0
                    val tE = effectiveDurPhase / 2.0
                    val u = kotlin.math.hypot(paczynskiU0, phase / tE)
                    // Evaluate the ratio of excess amplifications in log space, avoiding
                    // cancellation at large u and overflow at small u.
                    fun logExcess(v: Double): Double {
                        val h = kotlin.math.hypot(v, 2.0)
                        val logSum = kotlin.math.ln(h) + kotlin.math.ln(1.0 + v / h)
                        return kotlin.math.ln(16.0) - kotlin.math.ln(v) - kotlin.math.ln(h) - 2.0 * logSum
                    }
                    1.0 + depthFrac * kotlin.math.exp((logExcess(u) - logExcess(paczynskiU0)).coerceAtMost(0.0))
                }
                else -> {
                    if (kotlin.math.abs(phase) <= halfWidth) 1.0 - depthFrac else 1.0
                }
            }
            points.add(TemplatePhasePoint(phase, flux))
        }
        return points
    }
}
