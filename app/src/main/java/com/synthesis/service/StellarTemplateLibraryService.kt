package com.synthesis.service

import com.synthesis.domain.model.exoplanet.*
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.*

/**
 * Professional astrophysical service managing pre-defined stellar light curve templates
 * (planetary transits, eclipsing binaries, stellar flares, rotational spot modulations,
 * pulsating variables, gravitational microlensing) and performing statistical cross-matching
 * to provide space agency validation baselines.
 */
@Singleton
class StellarTemplateLibraryService @Inject constructor() {

    private val templatesList: List<StellarLightCurveTemplate> by lazy {
        listOf(
            createPlanetaryTransitTemplate(),
            createDetachedEclipsingBinaryTemplate(),
            createContactBinaryTemplate(),
            createGrazingBinaryTemplate(),
            createStellarFlareTemplate(),
            createStarspotModulationTemplate(),
            createPulsatingVariableTemplate(),
            createMicrolensingTemplate()
        )
    }

    /**
     * Returns all available pre-defined stellar light curve templates.
     */
    fun getAllTemplates(): List<StellarLightCurveTemplate> = templatesList

    /**
     * Finds a template by its unique identifier.
     */
    fun getTemplateById(id: String): StellarLightCurveTemplate? =
        templatesList.find { it.id.equals(id, ignoreCase = true) }

    /**
     * Cross-correlates an observed FITS light curve against all templates in the library.
     * Computes Pearson cross-correlation, Reduced Chi-Squared (χ²_red), and Bayesian posterior
     * probability to rank the astrophysical scenarios and flag potential false positives.
     */
    fun matchObservedLightCurve(
        points: List<PhotometricDataPoint>,
        periodDays: Double? = null,
        durationHours: Double? = null
    ): List<TemplateMatchScore> {
        val validPoints = points.filter {
            it.relativeFlux.isFinite() && it.relativeFlux > 0.0 &&
                it.bjdTime.isFinite() && it.minuteOffset.isFinite()
        }
        if (validPoints.size < 5) {
            return templatesList.map { tmpl ->
                TemplateMatchScore(
                    template = tmpl,
                    reducedChiSquared = Double.NaN,
                    crossCorrelation = 0.0,
                    bayesPosteriorProbability = 0.0,
                    confidencePercent = 0.0,
                    morphologyVerdict = "Puncte valide insuficiente pentru inferență statistică",
                    diagnosticNotes = "Sunt necesare cel puțin 5 puncte fotometrice finite pozitive pentru calculul χ².",
                    isBestMatch = false
                )
            }
        }

        // SYN-268: Validate baseline strictly (already filtered > 0 finite) and document empirical MAD noise estimate
        val sortedFluxes = validPoints.map { it.relativeFlux }.sorted()
        val baseFlux = sortedFluxes[sortedFluxes.size / 2]
        val absDevs = sortedFluxes.map { abs(it - baseFlux) }.sorted()
        val rawMadSigma = 1.4826 * absDevs[absDevs.size / 2]
        val hasValidPointErrors = validPoints.any { it.fluxError.isFinite() && it.fluxError > 0.0 }
        val measuredErrors = validPoints.map { it.fluxError }.filter { it.isFinite() && it > 0.0 }.sorted()
        val empiricalSigma = if (measuredErrors.size == validPoints.size) measuredErrors[measuredErrors.size / 2] else rawMadSigma
        if (!empiricalSigma.isFinite() || empiricalSigma <= 0.0) return templatesList.map { tmpl ->
            TemplateMatchScore(template = tmpl, reducedChiSquared = Double.NaN, crossCorrelation = 0.0,
                bayesPosteriorProbability = 0.0, confidencePercent = 0.0,
                morphologyVerdict = "Zgomot neestimabil", diagnosticNotes = "Incertitudini insuficiente pentru clasificare statistică", isBestMatch = false)
        }

        val minPoint = validPoints.minByOrNull { it.relativeFlux }
        val maxPoint = validPoints.maxByOrNull { it.relativeFlux }
        val minFlux = minPoint?.relativeFlux ?: baseFlux
        val maxFlux = maxPoint?.relativeFlux ?: baseFlux
        val negAmplitudePpm = (((baseFlux - minFlux) / baseFlux) * 1_000_000.0).coerceAtLeast(0.0)
        val posAmplitudePpm = (((maxFlux - baseFlux) / baseFlux) * 1_000_000.0).coerceAtLeast(0.0)

        val hasNegativeDip = negAmplitudePpm >= 10.0 && (baseFlux - minFlux) >= 1.5 * empiricalSigma
        // SYN-276: Support purely positive excursions (stellar flares, microlensing) without requiring a negative dip
        val hasPositiveExcursion = posAmplitudePpm >= 50.0 && (maxFlux - baseFlux) >= 2.5 * empiricalSigma

        if (!hasNegativeDip && !hasPositiveExcursion) {
            return templatesList.map { tpl ->
                TemplateMatchScore(
                    template = tpl,
                    reducedChiSquared = Double.NaN,
                    crossCorrelation = 0.0,
                    bayesPosteriorProbability = 0.0,
                    confidencePercent = 0.0,
                    morphologyVerdict = "Curbă plată — niciun dip sau flare semnificativ detectat",
                    diagnosticNotes = "Amplitudini observate (-${String.format(java.util.Locale.US, "%.0f", negAmplitudePpm)} / +${String.format(java.util.Locale.US, "%.0f", posAmplitudePpm)} ppm) sub pragul de detecție față de zgomotul empiric.",
                    isBestMatch = false
                )
            }
        }

        val isPositiveDominated = !hasNegativeDip || (hasPositiveExcursion && posAmplitudePpm > 1.5 * negAmplitudePpm)
        val anchorPoint = if (isPositiveDominated) maxPoint else minPoint
        val observedAmplitudePpm = if (isPositiveDominated) posAmplitudePpm else negAmplitudePpm

        val centerBjd = anchorPoint?.bjdTime ?: validPoints.first().bjdTime
        val centerMin = anchorPoint?.minuteOffset ?: validPoints.first().minuteOffset

        // SYN-269: Require ALL points to be on a consistent BJD-like scale (> 1000) rather than `any > 1000`
        val allBjdScale = validPoints.all { it.bjdTime > 1000.0 }
        val knownPeriod = periodDays?.takeIf { it.isFinite() && it > 0.001 }
        val knownDurationHours = durationHours?.takeIf { it.isFinite() && it > 0.0 }

        val timeSpanDays: Double
        val foldedObserved = if (allBjdScale && knownPeriod != null) {
            timeSpanDays = knownPeriod
            validPoints.map { pt ->
                var phase = ((pt.bjdTime - centerBjd) / knownPeriod) % 1.0
                while (phase > 0.5) phase -= 1.0
                while (phase < -0.5) phase += 1.0
                // SYN-270: Preserve valid positive fluxError without clamping to [1e-5, 0.2]
                val err = if (pt.fluxError.isFinite() && pt.fluxError > 0.0) pt.fluxError else empiricalSigma
                Triple(phase, pt.relativeFlux / baseFlux, err / baseFlux)
            }
        } else if (allBjdScale) {
            val bjdSpan = (validPoints.maxOf { it.bjdTime } - validPoints.minOf { it.bjdTime }).coerceAtLeast(1e-5)
            timeSpanDays = bjdSpan
            validPoints.map { pt ->
                val phase = ((pt.bjdTime - centerBjd) / bjdSpan).coerceIn(-0.5, 0.5)
                val err = if (pt.fluxError.isFinite() && pt.fluxError > 0.0) pt.fluxError else empiricalSigma
                Triple(phase, pt.relativeFlux / baseFlux, err / baseFlux)
            }
        } else {
            val minT = validPoints.minOf { it.minuteOffset }
            val maxT = validPoints.maxOf { it.minuteOffset }
            val tSpanMin = (maxT - minT).coerceAtLeast(1.0)
            timeSpanDays = tSpanMin / 1440.0
            validPoints.map { pt ->
                val phase = ((pt.minuteOffset - centerMin) / tSpanMin).coerceIn(-0.5, 0.5)
                val err = if (pt.fluxError.isFinite() && pt.fluxError > 0.0) pt.fluxError else empiricalSigma
                Triple(phase, pt.relativeFlux / baseFlux, err / baseFlux)
            }
        }

        // SYN-267: Use caller-supplied durationHours to scale template phase duration when available
        val customDurationPhase: Double? = if (knownDurationHours != null && timeSpanDays > 0.0) {
            ((knownDurationHours / 24.0) / timeSpanDays).coerceIn(0.01, 0.8)
        } else {
            null
        }

        val n = foldedObserved.size
        val meanObs = foldedObserved.map { it.second }.average()
        val hasSecondaryPhaseCoverage = foldedObserved.any { abs(abs(it.first) - 0.5) <= 0.12 }

        // Flat-line null hypothesis (F = 1.0) log-likelihood for explicit model comparison (SYN-272)
        val flatChiSq = foldedObserved.sumOf { (_, obsFlux, sigma) ->
            val d = obsFlux - 1.0
            (d * d) / (sigma * sigma)
        }
        val flatLogLikelihood = -flatChiSq / 2.0

        val scores = mutableListOf<TemplateMatchScore>()

        for (template in templatesList) {
            val templateDepthPpm = when (template.category) {
                StellarTemplateCategory.STELLAR_FLARE,
                StellarTemplateCategory.GRAVITATIONAL_MICROLENSING ->
                    (if (hasPositiveExcursion) posAmplitudePpm else observedAmplitudePpm).coerceAtLeast(0.0)
                else ->
                    (if (hasNegativeDip) negAmplitudePpm else observedAmplitudePpm).coerceIn(0.0, 1_000_000.0)
            }
            val templatePoints = template.generateCurve(
                numPoints = 120,
                customDepthPpm = templateDepthPpm,
                customDurationPhase = customDurationPhase ?: template.defaultDurationPhase
            )

            val interpModelFluxes = foldedObserved.map { (phase, _, _) ->
                interpolateModelFlux(templatePoints, phase)
            }
            val meanModel = interpModelFluxes.average()

            var chiSqSum = 0.0
            var covSum = 0.0
            var varObsSum = 0.0
            var varModelSum = 0.0

            for (i in 0 until n) {
                val (_, obsFlux, sigma) = foldedObserved[i]
                val modelFlux = interpModelFluxes[i]
                val diff = obsFlux - modelFlux
                chiSqSum += (diff * diff) / (sigma * sigma)

                val diffObs = obsFlux - meanObs
                val diffModel = modelFlux - meanModel
                covSum += diffObs * diffModel
                varObsSum += diffObs * diffObs
                varModelSum += diffModel * diffModel
            }

            // SYN-273: Preserve actual reduced chi-squared without clamping at 999.0; dof = n - 2 (baseline + amplitude)
            val dof = (n - 2).coerceAtLeast(1)
            val redChiSq = chiSqSum / dof

            val denom = sqrt(varObsSum * varModelSum)
            val pearsonR = if (denom > 1e-12) (covSum / denom).coerceIn(-1.0, 1.0) else 0.0

            val (verdict, notes) = generateDiagnosticEvaluation(
                template = template,
                redChiSq = redChiSq,
                pearsonR = pearsonR,
                depthPpm = templateDepthPpm,
                hasSecondaryPhaseCoverage = hasSecondaryPhaseCoverage,
                hasValidPointErrors = hasValidPointErrors,
                usedCustomDuration = customDurationPhase != null
            )

            // Relative plug-in log-likelihood score (NOT marginalized Bayesian evidence — SYN-271)
            val logLikelihood = -chiSqSum / 2.0

            scores.add(
                TemplateMatchScore(
                    template = template,
                    reducedChiSquared = redChiSq,
                    crossCorrelation = pearsonR,
                    bayesPosteriorProbability = logLikelihood,
                    confidencePercent = 0.0,
                    morphologyVerdict = verdict,
                    diagnosticNotes = notes
                )
            )
        }

        // Softmax relative fit weights including the flat-line null model explicitly (SYN-271, SYN-272)
        val maxLogL = maxOf(flatLogLikelihood, scores.maxOfOrNull { it.bayesPosteriorProbability } ?: flatLogLikelihood)
        val flatExpWeight = exp((flatLogLikelihood - maxLogL).coerceIn(-500.0, 0.0))
        val expWeights = scores.map { exp((it.bayesPosteriorProbability - maxLogL).coerceIn(-500.0, 0.0)) }
        val sumExp = (flatExpWeight + expWeights.sum()).coerceAtLeast(1e-300)
        val flatRelativeWeight = flatExpWeight / sumExp

        val normalizedScores = scores.mapIndexed { idx, item ->
            val relWeight = expWeights[idx] / sumExp
            val scorePct = relWeight * 100.0
            item.copy(
                bayesPosteriorProbability = relWeight,
                confidencePercent = scorePct
            )
        }.sortedByDescending { it.confidencePercent }

        // SYN-272: Best match MUST strictly beat the flat null model weight (relWeight > flatRelativeWeight) AND > 0.15
        return normalizedScores.mapIndexed { idx, item ->
            val beatsFlatNull = item.bayesPosteriorProbability > flatRelativeWeight && item.bayesPosteriorProbability > 0.15
            item.copy(isBestMatch = idx == 0 && beatsFlatNull)
        }
    }

    private fun interpolateModelFlux(templatePoints: List<TemplatePhasePoint>, targetPhase: PhaseDouble): Double {
        if (templatePoints.isEmpty()) return 1.0
        val clamped = targetPhase.coerceIn(-0.5, 0.5)

        var left = templatePoints.first()
        var right = templatePoints.last()

        for (i in 0 until templatePoints.size - 1) {
            if (templatePoints[i].phase <= clamped && templatePoints[i + 1].phase >= clamped) {
                left = templatePoints[i]
                right = templatePoints[i + 1]
                break
            }
        }

        val dPhase = right.phase - left.phase
        return if (abs(dPhase) > 1e-7) {
            val t = (clamped - left.phase) / dPhase
            left.normalizedFlux + t * (right.normalizedFlux - left.normalizedFlux)
        } else {
            left.normalizedFlux
        }
    }

    private fun generateDiagnosticEvaluation(
        template: StellarLightCurveTemplate,
        redChiSq: Double,
        pearsonR: Double,
        depthPpm: Double,
        hasSecondaryPhaseCoverage: Boolean,
        hasValidPointErrors: Boolean,
        usedCustomDuration: Boolean
    ): Pair<String, String> {
        val metaSuffix = buildString {
            append(" [Scor relativ plug-in, nu evidență Bayesiană marginalizată;")
            append(if (hasValidPointErrors) " σ din fluxError" else " σ din MAD empiric")
            append(if (usedCustomDuration) ", durată ajustată la durationHours.]" else ", durată fixă șablon.]")
        }
        return when (template.id) {
            "planetary_transit_mandel_agol" -> {
                if (redChiSq < 1.8 && pearsonR > 0.6) {
                    Pair(
                        "Semnătură U-Shape Compatibilă cu Șablonul de Tranzit",
                        "Morfologie compatibilă cu un profil de tip box/U-shape (r=${String.format(java.util.Locale.US, "%.2f", pearsonR)}, χ²_red=${String.format(java.util.Locale.US, "%.2f", redChiSq)}). Necesită analiză completă de vetting pentru excluderea fals-pozitivelor.$metaSuffix"
                    )
                } else if (redChiSq < 3.5) {
                    Pair(
                        "Compatibilitate Moderată Tranzit",
                        "Profil U-shape plauzibil. Recomandat fotometrie multicolor și vetting de diluție.$metaSuffix"
                    )
                } else {
                    Pair(
                        "Incompatibil cu Șablonul U-Shape",
                        "Profilul observat deviază de la șablonul de tranzit (χ²_red = ${String.format(java.util.Locale.US, "%.2f", redChiSq)}).$metaSuffix"
                    )
                }
            }
            "eclipsing_binary_detached_ea" -> {
                // SYN-274: Do NOT treat 3% as universal planetary limit (M-dwarfs can have >3% planetary transits)
                // and do NOT claim secondary eclipse absent without phase 0.5 coverage
                if (depthPpm > 30000.0) {
                    Pair(
                        "Adâncime Ridicată (>3%) — Verificați Raza Stelei",
                        "Adâncimea (${String.format(java.util.Locale.US, "%.0f", depthPpm)} ppm) necesită verificarea razei stelei gazdă (poate fi eclipsă stelară sau gigant gazos pe pitică M).$metaSuffix"
                    )
                } else if (!hasSecondaryPhaseCoverage) {
                    Pair(
                        "Fază Secundară (φ≈0.5) Neacoperită",
                        "Lipsesc date în jurul fazei 0.5; eclipsa secundară nu poate fi testată sau exclusă pe aceste observații.$metaSuffix"
                    )
                } else {
                    Pair(
                        "Nicio Eclipsă Secundară Evidentă în Șablon",
                        "Șablonul EA cu eclipsă secundară la φ=0.5 are potrivire slabă (r=${String.format(java.util.Locale.US, "%.2f", pearsonR)}), dar nu exclude fizic binare excentrice sau diluate.$metaSuffix"
                    )
                }
            }
            "eclipsing_binary_contact_ew" -> {
                if (pearsonR > 0.7 && redChiSq < 2.0) {
                    Pair(
                        "Compatibil Binară de Contact (W UMa)",
                        "Variație continuă compatibilă cu modulație elipsoidală (r=${String.format(java.util.Locale.US, "%.2f", pearsonR)}).$metaSuffix"
                    )
                } else {
                    // SYN-275: Report template incompatibility, NOT physical exclusion
                    Pair(
                        "Incompatibil cu Șablonul EW",
                        "Profilul nu se potrivește șablonului sinusoidal continuu EW (nu constituie excludere fizică fără acoperire de fază completă).$metaSuffix"
                    )
                }
            }
            "grazing_eclipsing_binary_v_shape" -> {
                if (redChiSq < 1.6 && pearsonR > 0.7) {
                    Pair(
                        "Avertisment Morfologie V-Shape (Posibil Grazing)",
                        "Profil compatibil cu șablonul ascuțit în V (r=${String.format(java.util.Locale.US, "%.2f", pearsonR)}). Risc ridicat de fals-pozitiv grazing.$metaSuffix"
                    )
                } else {
                    // SYN-275: Do NOT declare grazing binary physically excluded solely from poor template match
                    Pair(
                        "Potrivire Slabă cu Șablonul V-Shape",
                        "Profilul nu se potrivește direct cu șablonul V-shape implicit (χ²_red=${String.format(java.util.Locale.US, "%.2f", redChiSq)}); nu exclude fizic o eclipsă grazing fără modelare Mandel & Agol a parametrului de impact b.$metaSuffix"
                    )
                }
            }
            "stellar_flare_davenport" -> {
                if (pearsonR > 0.5) {
                    Pair(
                        "Semnătură Compatibilă Flare Stelară (Excursie Pozitivă)",
                        "Creștere pozitivă impulsivă urmată de declin asimetric compatibilă cu modelul Davenport (2014).$metaSuffix"
                    )
                } else {
                    Pair(
                        "Potrivire Slabă cu Șablonul Flare",
                        "Semnalul nu se potrivește profilului impulsiv pozitiv de flare (r=${String.format(java.util.Locale.US, "%.2f", pearsonR)}).$metaSuffix"
                    )
                }
            }
            "starspot_rotational_bydra" -> {
                Pair(
                    "Modulație Rotațională Cvasisinusoidală",
                    "Comparat cu șablonul rotațional BY Dra (r=${String.format(java.util.Locale.US, "%.2f", pearsonR)}, χ²_red=${String.format(java.util.Locale.US, "%.2f", redChiSq)}).$metaSuffix"
                )
            }
            "pulsating_rr_lyrae" -> {
                Pair(
                    "Comparat cu Șablon Pulsant Asimetric",
                    "Profil tip dinte de fierăstrău (r=${String.format(java.util.Locale.US, "%.2f", pearsonR)}, χ²_red=${String.format(java.util.Locale.US, "%.2f", redChiSq)}).$metaSuffix"
                )
            }
            "gravitational_microlensing_paczynski" -> {
                Pair(
                    "Comparat cu Șablon Microlentilă (Paczyński)",
                    "Amplificare simetrică pozitivă Paczyński (r=${String.format(java.util.Locale.US, "%.2f", pearsonR)}, χ²_red=${String.format(java.util.Locale.US, "%.2f", redChiSq)}).$metaSuffix"
                )
            }
            else -> Pair("Analiză Șablon Finalizată", "Date comparate cu modelul astrofizic.$metaSuffix")
        }
    }

    // --- TEMPLATE FACTORY BUILDERS ---

    private fun createPlanetaryTransitTemplate(): StellarLightCurveTemplate {
        val tmpl = StellarLightCurveTemplate(
            id = "planetary_transit_mandel_agol",
            name = "Tranzit Planetar (aproximare U-Shape)",
            category = StellarTemplateCategory.PLANETARY_TRANSIT,
            astrophysicalClass = "Exoplanet Transit — profil aproximativ, nu soluția analitică Mandel & Agol",
            badgeColorHex = "#00E5FF", // Cyan
            morphology = "U-shape aplatizat cu limb-darkening quadratic și pante simetrice de ingress/egress",
            physicsDescription = "Ocultarea discului stelar de către o exoplanetă pe o orbită circulară sau excentrică. Produce o curbă de lumină caracteristică în formă de 'U' cu fund aplatizat, determinată de întunecarea către margine (limb darkening) a fotosferei stelare.",
            diagnosticVerificationFeatures = listOf(
                "Simetrie strictă între ingress (faza de intrare) și egress (faza de ieșire)",
                "Fund aplatizat cu curbură limb-darkening (u1 ≈ 0.3, u2 ≈ 0.2)",
                "Absența eclipsei secundare detectabile la faza 0.5 nu exclude un companion stelar fără evaluarea sensibilității și acoperirii",
                "Lățime fizică de tranzit conformă cu a 3-a lege a lui Kepler: T_dur ≈ (P / π) · (R_* / a) ∝ P^(1/3) · R_* · M_*^(-1/3)",
                "Adâncimi compatibile între filtre în limitele incertitudinilor și ale efectelor cromatice"
            ),
            falsePositiveRisk = "Scăzut dacă fundul este neted și fără eclipsă secundară. Atenție la binare contaminate optic în același pixel (blended EBs).",
            typicalPeriod = "0.5 – 365+ zile",
            typicalDepthPpm = "100 – 15,000 ppm (0.01% – 1.5%)",
            formulaDescription = "F(φ) = 1.0 - (Rp/R*)^2 * Ω(φ, u1, u2)",
            defaultDepthPpm = 1200.0,
            defaultDurationPhase = 0.08
        )
        return tmpl.copy(sampleCurve = tmpl.generateCurve())
    }

    private fun createDetachedEclipsingBinaryTemplate(): StellarLightCurveTemplate {
        val tmpl = StellarLightCurveTemplate(
            id = "eclipsing_binary_detached_ea",
            name = "Binară de Eclipsă Detașată (Tip Algol / EA)",
            category = StellarTemplateCategory.ECLIPSING_BINARY,
            astrophysicalClass = "Detached Eclipsing Binary (EA / Algol)",
            badgeColorHex = "#E040FB", // Purple / Magenta
            morphology = "Eclipsă primară adâncă însoțită de eclipsă secundară distinctă la faza 0.5",
            physicsDescription = "Două stele legate gravitațional ce se eclipsează reciproc fără a fi în contact fizic direct. Eclipsa primară apare la conjuncția inferioară a stelei cu temperatură mai mică, iar eclipsa secundară la faza 0.5.",
            diagnosticVerificationFeatures = listOf(
                "Prezența eclipsei secundare clare la faza 0.5",
                "Adâncime frecvent > 30,000 ppm (> 3% din flux)",
                "Diferență de adâncime dependentă de lungimea de undă (variație cromatică pronunțată)",
                "Efecte subtile de reflexie stelar-stelar între eclipse"
            ),
            falsePositiveRisk = "Critic. Eclipsa secundară sau o binară atenuată de o a treia stea din fundal (blended binary) imită perfect un tranzit de exoplanetă.",
            typicalPeriod = "1.0 – 50 zile",
            typicalDepthPpm = "50,000 – 500,000 ppm (5% – 50%)",
            formulaDescription = "F(φ) = 1.0 - δ_prim(φ) - δ_sec(φ - 0.5)",
            defaultDepthPpm = 180000.0,
            defaultDurationPhase = 0.12
        )
        return tmpl.copy(sampleCurve = tmpl.generateCurve())
    }

    private fun createContactBinaryTemplate(): StellarLightCurveTemplate {
        val tmpl = StellarLightCurveTemplate(
            id = "eclipsing_binary_contact_ew",
            name = "Binară de Contact (Tip W Ursae Majoris / EW)",
            category = StellarTemplateCategory.ECLIPSING_BINARY,
            astrophysicalClass = "Contact / Overcontact Binary (EW)",
            badgeColorHex = "#FF5252", // Red
            morphology = "Variație continuă sinusoid-dublă cu minime aproape egale și distorsiune elipsoidală",
            physicsDescription = "Sistem binar strâns în care ambele componente își umplu lobii Roche și împart o anvelopă fotosferică comună. Variația de lumină este continuă, cauzată de distorsiunea mareică a corpurilor stelare.",
            diagnosticVerificationFeatures = listOf(
                "Niciun segment de flux plat (variație neîntreruptă pe parcursul orbitei)",
                "Două minime succesive de adâncimi comparabile",
                "Perioadă orbitală foarte scurtă (tipic sub 0.8 zile)",
                "Luminanță maximă la fazele de cuadratură 0.25 și 0.75"
            ),
            falsePositiveRisk = "Ușor de distins de tranzitul planetar datorită modulației continue din afara eclipselor.",
            typicalPeriod = "0.2 – 0.8 zile",
            typicalDepthPpm = "100,000 – 400,000 ppm (10% – 40%)",
            formulaDescription = "F(φ) = 1.0 - A1 * cos(4πφ) - A2 * cos(2πφ)",
            defaultDepthPpm = 220000.0,
            defaultDurationPhase = 0.50
        )
        return tmpl.copy(sampleCurve = tmpl.generateCurve())
    }

    private fun createGrazingBinaryTemplate(): StellarLightCurveTemplate {
        val tmpl = StellarLightCurveTemplate(
            id = "grazing_eclipsing_binary_v_shape",
            name = "Binară Grazing (V-Shape False Positive)",
            category = StellarTemplateCategory.ECLIPSING_BINARY,
            astrophysicalClass = "Grazing Stellar Eclipse (b > 1 - Rp/Rs)",
            badgeColorHex = "#FF9100", // Orange
            morphology = "Profil ascuțit în formă de 'V', fără segment plat la minim",
            physicsDescription = "Eclipsă stelară în care discul secundar nu este complet cuprins în interiorul discului primar (parametru de impact b apropiat de 1.0). Doar marginea este parțial acoperită, generând o cădere de flux ascuțită în V.",
            diagnosticVerificationFeatures = listOf(
                "Raport durata ingress-egress / durata totală = 1.0 (zero fund plat)",
                "Unghi ascuțit la faza minimă",
                "Frecvent însoțită de semnale de contaminare astrometrică a centrului de masă (centroid shift)"
            ),
            falsePositiveRisk = "Extrem de ridicat. Una dintre cele mai frecvente capcane pentru algoritmii automați de detecție NASA TESS / Kepler.",
            typicalPeriod = "0.8 – 20 zile",
            typicalDepthPpm = "5,000 – 60,000 ppm (0.5% – 6%)",
            formulaDescription = "F(φ) = 1.0 - δ * (1 - |φ| / φ_0)",
            defaultDepthPpm = 25000.0,
            defaultDurationPhase = 0.09
        )
        return tmpl.copy(sampleCurve = tmpl.generateCurve())
    }

    private fun createStellarFlareTemplate(): StellarLightCurveTemplate {
        val tmpl = StellarLightCurveTemplate(
            id = "stellar_flare_davenport",
            name = "Flare Stelară (Model Davenport 2014)",
            category = StellarTemplateCategory.STELLAR_FLARE,
            astrophysicalClass = "Impulsive Stellar Flare / Coronal Event",
            badgeColorHex = "#FFD600", // Yellow
            morphology = "Creștere impulsivă bruscă cubică urmată de descreștere lentă biexponențială",
            physicsDescription = "Eliberare violentă de energie magnetică prin reconectare în coronosfera stelei gazdă (frecventă la stele M-dwarf / pitice roșii). Produce o creștere bruscă a fluxului optic urmată de răcire termică treptată.",
            diagnosticVerificationFeatures = listOf(
                "Asimetrie temporală extremă: t_crestere << t_descrestere",
                "Semn pozitiv de flux (+ΔF > 0), spre deosebire de tranzitul de absorbție (-ΔF < 0)",
                "Comportament aperiodic singular",
                "Fază de descreștere modelată precis prin două exponențiale de răcire: e^(-1.6t) și e^(-0.27t)"
            ),
            falsePositiveRisk = "Risc de perturbare a liniei de bază fotometrice a tranzitelor reale la stele M-dwarf active.",
            typicalPeriod = "Aperiodic / stocastic",
            typicalDepthPpm = "+10,000 – +500,000 ppm (+1% – +50%)",
            formulaDescription = "Rise (-1<t<0): 1 + 1.941t - 0.175t² - 2.246t³ - 1.125t⁴; Decay (t≥0): 1 + A·(0.689 e^(-1.600t) + 0.311 e^(-0.2783t))",
            isPeriodic = false,
            defaultDepthPpm = 80000.0,
            defaultDurationPhase = 0.15
        )
        return tmpl.copy(sampleCurve = tmpl.generateCurve())
    }

    private fun createStarspotModulationTemplate(): StellarLightCurveTemplate {
        val tmpl = StellarLightCurveTemplate(
            id = "starspot_rotational_bydra",
            name = "Pete Stelare & Variație Rotațională (Tip BY Dra)",
            category = StellarTemplateCategory.ROTATIONAL_VARIABILITY,
            astrophysicalClass = "Starspot Rotational Modulation",
            badgeColorHex = "#76FF03", // Bright Lime Green
            morphology = "Modulație continuă cvasisinusoidală cu armonici de rotație diferențială",
            physicsDescription = "Pete magnetice reci de pe fotosfera stelei se rotesc odată cu aceasta, modulând periodic cantitatea de flux luminos receptat pe Pământ. Perioada corespunde perioadei de rotație stelare P_rot.",
            diagnosticVerificationFeatures = listOf(
                "Variație lină sinusoidală pe întreaga durată a rotației",
                "Evoluție lentă a amplitudinii pe săptămâni din cauza apariției/dispariției petelor",
                "Sub-structuri armonice cauzate de grupuri multiple de pete dispuse la latitudini diferite"
            ),
            falsePositiveRisk = "Poate distorsiona linia de bază a unui tranzit dacă nu este aplicat un algoritm de detrending gaussian sau spline.",
            typicalPeriod = "2 – 45 zile (perioada de rotație stelară)",
            typicalDepthPpm = "5,000 – 40,000 ppm (0.5% – 4%)",
            formulaDescription = "F(φ) = 1.0 - A_spot * [cos(2πφ) + h * cos(4πφ)]",
            defaultDepthPpm = 20000.0,
            defaultDurationPhase = 0.50
        )
        return tmpl.copy(sampleCurve = tmpl.generateCurve())
    }

    private fun createPulsatingVariableTemplate(): StellarLightCurveTemplate {
        val tmpl = StellarLightCurveTemplate(
            id = "pulsating_rr_lyrae",
            name = "Variabilă Pulsantă (Tip RR Lyrae / Cefeidă)",
            category = StellarTemplateCategory.PULSATING_VARIABLE,
            astrophysicalClass = "Radially Pulsating Star (RR Lyrae / Cepheid)",
            badgeColorHex = "#64FFDA", // Mint Teal
            morphology = "Profil dinte de fierăstrău asimetric: ascensiune rapidă spre maxim și declin lent",
            physicsDescription = "Pulsare radială a straturilor exterioare ale stelei alimentată de mecanismul kappa (ionizarea heliului și opacitatea). Raza și temperatura stelei oscilează periodic.",
            diagnosticVerificationFeatures = listOf(
                "Asimetrie clară în formă de dinte de fierăstrău",
                "Amplitudine mare (zeci de sutimi de magnitudine)",
                "Schimbare concomitentă a tipului spectral și culorii stelare"
            ),
            falsePositiveRisk = "Scăzut pentru tranzite planetare datorită amplitudinii mari și formei de undă net distincte.",
            typicalPeriod = "0.2 – 2.0 zile (RR Lyrae) / 1 – 50 zile (Cefeide)",
            typicalDepthPpm = "100,000 – 800,000 ppm (10% – 80%)",
            formulaDescription = "F(φ) = Sawtooth(φ, t_rise = 0.18)",
            defaultDepthPpm = 300000.0,
            defaultDurationPhase = 0.50
        )
        return tmpl.copy(sampleCurve = tmpl.generateCurve())
    }

    private fun createMicrolensingTemplate(): StellarLightCurveTemplate {
        val tmpl = StellarLightCurveTemplate(
            id = "gravitational_microlensing_paczynski",
            name = "Microlentilă Gravitațională (Paczyński 1986)",
            category = StellarTemplateCategory.GRAVITATIONAL_MICROLENSING,
            astrophysicalClass = "Single-Lens Gravitational Microlensing",
            badgeColorHex = "#40C4FF", // Sky Blue
            morphology = "Creștere simetrică în clopot, perfect acromatică și singulară",
            physicsDescription = "Devierea relativistă a razelor de lumină ale unei stele îndepărtate de către câmpul gravitațional al unui obiect masiv intermediar (stea sau planetă rătăcitoare). Produce o amplificare luminoasă temporară fără variație de culoare.",
            diagnosticVerificationFeatures = listOf(
                "Simetrie temporală riguroasă în jurul maximului de amplificare t_0",
                "Eveniment singular strict neperiodic",
                "Acromatism în modelul ideal; blendingul și sursa extinsă pot introduce diferențe",
                "Posibilă apariție a unor mici vârfuri scurte secundare în caz de lentilă binară (planetă pe orbită)"
            ),
            falsePositiveRisk = "Ușor de separat de tranzite datorită creșterii de flux și naturii singulare neperiodice.",
            typicalPeriod = "Eveniment unic (durată Einstein t_E ≈ 10 – 60 zile)",
            typicalDepthPpm = "+50,000 – +1,000,000+ ppm (+5% – +100%+)",
            formulaDescription = "Profil normalizat: F = 1 + d · (A(u) − 1)/(A(u0) − 1), A(u) = (u² + 2)/(u√(u² + 4))",
            isPeriodic = false,
            defaultDepthPpm = 250000.0,
            defaultDurationPhase = 0.30
        )
        return tmpl.copy(sampleCurve = tmpl.generateCurve())
    }
}

private typealias PhaseDouble = Double
