package com.synthesis.engine.terra

import com.synthesis.domain.model.terra.*
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

@Singleton
class TerraFrontierEngine @Inject constructor() {

    companion object {
        const val SURFACE_OCEANS_MASS_KG = 1.4e21       // Total mass of all Earth surface oceans (~1.4 billion km³)
        const val MANTLE_TRANSITION_ZONE_MASS_KG = 1.4e23 // Mass of 410-660 km mantle transition zone
        const val STANDARD_ATMOSPHERE_PA = 101325.0
        const val GRAVITY_ACCELERATION = 9.80665
        const val SEAWATER_DENSITY_SURFACE = 1025.0      // kg/m³
    }

    /**
     * Computes hydrostatic pressure at abyssal/hadal depths using a linear column-averaged
     * seawater compressibility approximation (~1025 kg/m³ surface, +0.21%/km; valid 0..11,500 m,
     * accuracy not independently validated against TEOS-10).
     */
    fun computeHadalPressure(depthMeters: Int): Double {
        if (depthMeters !in 0..11500) return Double.NaN
        if (depthMeters == 0) return 1.0
        val meanDensity = SEAWATER_DENSITY_SURFACE * (1.0 + (depthMeters / 1000.0) * 0.0021)
        val pressurePascals = meanDensity * GRAVITY_ACCELERATION * depthMeters
        return 1.0 + (pressurePascals / STANDARD_ATMOSPHERE_PA)
    }

    /**
     * Calculates the deep-mantle water budget stored inside hydrous wadsleyite and ringwoodite minerals,
     * and compares it against all surface oceans combined.
     */
    fun computeMantleHydrationBudget(waterWeightPercent: Double = 1.5): MantleWaterHydrationState {
        val clampedPercent = waterWeightPercent.coerceIn(0.1, 3.0)
        // Transition zone spans 410 to 660 km depth
        val estimatedWaterMassKg = MANTLE_TRANSITION_ZONE_MASS_KG * (clampedPercent / 100.0)
        val ratioToSurfaceOceans = estimatedWaterMassKg / SURFACE_OCEANS_MASS_KG

        // Subduction water pump delivers hydrous serpentinized oceanic slabs into deep mantle
        // ~1.8 x 10^11 kg/year (~180 Mt/year) surviving past sub-arc depths (van Keken et al. 2011)
        val subductionRateMtYear = 180.0 * (clampedPercent / 1.5)

        return MantleWaterHydrationState(
            mineralPhase = "Ringwoodit (γ-olivină) & Wadsleyit (β-fază)",
            depthRangeKm = "410 km - 660 km (Zona de Tranziție)",
            hydrationCapacityWeightPercent = clampedPercent,
            estimatedWaterMassKg = estimatedWaterMassKg,
            ratioToSurfaceOceans = (ratioToSurfaceOceans * 100.0).roundToInt() / 100.0,
            subductionWaterPumpRateMtYear = subductionRateMtYear
        )
    }

    /**
     * Deterministic linear projection model anchored to the IGRF-14 / ESA Swarm ~2026 baseline
     * for South Atlantic Anomaly decay and North Magnetic Pole drift (not live magnetometer telemetry).
     * Risk categories are heuristic screening bands based on modeled SAA minimum intensity.
     */
    fun simulateGeomagneticDecayAndDrift(year: Int): GeomagneticAnomalousState {
        val yearOffset = (year - 2026).coerceIn(-50, 50)
        val currentIntensity = (22.4 - (yearOffset * 0.08)).coerceAtLeast(14.0)
        val driftKmPerYear = (35.0 - (yearOffset * 0.4)).coerceIn(15.0, 60.0)

        val riskLevel = when {
            currentIntensity < 20.0 -> "CRITICĂ EXTREMĂ (Prag euristic <20 µT • proiecție model)"
            currentIntensity < 23.0 -> "ALERTĂ ÎNALTĂ (Prag euristic 20–23 µT • proiecție model)"
            else -> "MODERATĂ (Prag euristic ≥23 µT • proiecție model)"
        }

        val decayRatePerDecadePct = ((0.8 / currentIntensity) * 1000.0).roundToInt() / 10.0

        return GeomagneticAnomalousState(
            regionName = "Anomalia Atlanticului de Sud (Bazinul Brazilia-Africa)",
            currentIntensityMicroTesla = (currentIntensity * 10.0).roundToInt() / 10.0,
            intensityDecayRatePerDecadePercent = decayRatePerDecadePct,
            northMagneticDriftKmPerYear = (driftKmPerYear * 10.0).roundToInt() / 10.0,
            lowEarthOrbitRadiationRisk = riskLevel,
            isSplittingIntoDoubleCore = true, // Confirmed by ESA Swarm constellation: western and eastern sub-lobes
            isProjectionModel = true,
            modelBasis = "Model de proiecție liniară deterministă (ancoră IGRF-14 / ESA Swarm ~2026; interval valabil ±50 ani; praguri risc euristice — nu telemetrie live)"
        )
    }

    /**
     * Returns the curated catalog of Hadal Trenches and abyssal oceanic frontiers.
     * Per-trench unmapped percentages are set to null (UNAVAILABLE) because no single standardized
     * per-trench high-resolution multibeam percentage is published uniformly; global GEBCO Seabed 2030
     * baseline (~71.3% unmapped globally) is cited in [HadalTrenchProfile.mappingCoverageProvenance].
     */
    fun getHadalTrenchCatalog(): List<HadalTrenchProfile> {
        val gebcoProvenance = "GEBCO Seabed 2030 (GEBCO_2026): ~71.3% din fundul oceanic global necartografiat la rezoluție modernă; acoperirea exactă pe fosă variază după campanii multibeam (indisponibilă ca procent unic verificat)."
        return listOf(
            HadalTrenchProfile(
                name = "Groapa Marianelor (Challenger Deep)",
                location = "Pacificul de Vest (Insulele Mariane)",
                maxDepthMeters = 10994,
                pressureAtmospheres = computeHadalPressure(10994),
                unmappedFloorPercent = null,
                temperatureCelsius = 1.4,
                chemicalEnergySource = "Serpentinizare abiotică a peridotitelor & emanare H2",
                primaryEndemicOrganisms = listOf("Amfipodul gigant Alicella", "Peștele melc Mariana (Pseudoliparis swirei)", "Xenofiofore gigantice unicelulare"),
                mappingCoverageProvenance = gebcoProvenance
            ),
            HadalTrenchProfile(
                name = "Groapa Tonga (Horizon Deep)",
                location = "Pacificul de Sud-Vest",
                maxDepthMeters = 10882,
                pressureAtmospheres = computeHadalPressure(10882),
                unmappedFloorPercent = null,
                temperatureCelsius = 1.1,
                chemicalEnergySource = "Metanogeneză geotermală & sedimente vulcanice",
                primaryEndemicOrganisms = listOf("Echinoderme hadale pelagice", "Bacterii piezofile barotolerante", "Anemone abisale de presiune extremă"),
                mappingCoverageProvenance = gebcoProvenance
            ),
            HadalTrenchProfile(
                name = "Groapa Kermadec",
                location = "Nordul Noii Zeelande",
                maxDepthMeters = 10047,
                pressureAtmospheres = computeHadalPressure(10047),
                unmappedFloorPercent = null,
                temperatureCelsius = 1.2,
                chemicalEnergySource = "Curenți de turbiditate hidrotermali",
                primaryEndemicOrganisms = listOf("Peștele melc Kermadec (Notoliparis kermadecensis)", "Crustacee necrofage hadale"),
                mappingCoverageProvenance = gebcoProvenance
            ),
            HadalTrenchProfile(
                name = "Groapa Kuril-Kamchatka",
                location = "Pacificul de Nord-Vest",
                maxDepthMeters = 9600,
                pressureAtmospheres = computeHadalPressure(9600),
                unmappedFloorPercent = null,
                temperatureCelsius = 1.5,
                chemicalEnergySource = "Flux dens de carbon organic dizolvat",
                primaryEndemicOrganisms = listOf("Izopode gigante abisale", "Holoturii hadale bioluminescente"),
                mappingCoverageProvenance = gebcoProvenance
            ),
            HadalTrenchProfile(
                name = "Groapa Puerto Rico (Milwaukee Deep)",
                location = "Oceanul Atlantic de Nord / Marea Caraibilor",
                maxDepthMeters = 8376,
                pressureAtmospheres = computeHadalPressure(8376),
                unmappedFloorPercent = null,
                temperatureCelsius = 2.0,
                chemicalEnergySource = "Fisuri hidrotermale de metan și sulfiți",
                primaryEndemicOrganisms = listOf("Bureți hexactinelizi de sticlă", "Polichete tubulare chemotrofe"),
                mappingCoverageProvenance = gebcoProvenance
            ),
            HadalTrenchProfile(
                name = "Groapa Java / Sunda",
                location = "Oceanul Indian de Est",
                maxDepthMeters = 7290,
                pressureAtmospheres = computeHadalPressure(7290),
                unmappedFloorPercent = null,
                temperatureCelsius = 2.4,
                chemicalEnergySource = "Rupturi de subducție de megatrust (Cutremure abisale)",
                primaryEndemicOrganisms = listOf("Caracatițe Dumbo de adâncime", "Tunicieri pedunculați hadali și pești melc hadali (Pseudoliparis)"),
                mappingCoverageProvenance = gebcoProvenance
            )
        )
    }

    /**
     * Curated catalog of profound Earth frontier mysteries, misconceptions,
     * and recent breakthrough discoveries.
     */
    fun getFrontierMysteries(): List<TerraFrontierMystery> {
        return listOf(
            TerraFrontierMystery(
                id = "hadal_uncharted",
                title = "Oceanele Hadale: Peste 71% din Fundul Planetar e Necartografiat",
                domain = TerraDomain.HADAL_OCEANS,
                misconception = "„Fundul oceanelor este plat, bine cartografiat de sateliți și în mare parte un deșert biologic lipsit de viață.”",
                scientificDiscovery = "Avem hărți topografice mai detaliate ale Lunii și planetei Marte decât ale propriilor oceane terestre! Conform GEBCO Seabed 2030 (GEBCO_2026), doar ~28.7% din fundul oceanic este cartografiat la rezoluție modernă; restul reliefului fin este ascuns sub 4–11 km de apă. În gropile hadale, viața proliferează fără lumină prin chimiosinteză pe bază de sulfură de hidrogen și serpentinizare minerală.",
                physicalPrinciple = "Presiune hidrostatică P = P₀ + ρ̄·g·h (~1.091 atm la 10.994 m) & serpentinizare 3Fe2SiO4 + 2H2O -> 2Fe3O4 + 3SiO2 + 2H2",
                keyMetricLabel = "Fund Oceanic Necartografiat (GEBCO)",
                keyMetricValue = "~71.3%",
                explorationReadinessPercent = 29,
                implicationsForLife = "Originea vieții pe Terra: primele celule biologice au apărut probabil în fisuri hidrotermale alcaline de adâncime, protejate de impacturile cosmice de la suprafață."
            ),
            TerraFrontierMystery(
                id = "mantle_water_reservoir",
                title = "Oceanul din Manta: Apa Ascunsă la 500 km Adâncime",
                domain = TerraDomain.DEEP_MANTLE_WATER,
                misconception = "„Toată apa planetei Terra se află la suprafață în oceane, calote glaciare și atmosferă.”",
                scientificDiscovery = "La adâncimi de 410–660 km, în Zona de Tranziție a mantalei, mineralele de înaltă presiune (Ringwoodit și Wadsleyit) stochează apă în rețeaua cristalină ca ioni de hidroxil (OH-). Un diamant adus din adâncuri în Brazilia conținea incluziuni de ringwoodit cu 1.5% apă. Volumul total de apă din mantaua Pământului depășește de 1.5 până la 3 ori toate oceanele de la suprafață combinate!",
                physicalPrinciple = "Solubilitatea H2O în rețeaua spinelică a ringwooditului Mg2SiO4 la presiuni de 14-24 GPa",
                keyMetricLabel = "Volum Apă Mantaua Terrei",
                keyMetricValue = "1.5x - 3.0x Toate Oceanele",
                explorationReadinessPercent = 28,
                implicationsForLife = "Subducția plăcilor tectonice pompează continuu apă în manta, iar erupțiile vulcanice o readuc la suprafață, menținând stabilitatea hidrosferei de 4 miliarde de ani."
            ),
            TerraFrontierMystery(
                id = "theia_blobs_llsvp",
                title = "Structurile LLSVP: Rămășițele Protoplanetei Theia în Adâncul Terrei",
                domain = TerraDomain.THEIA_LLSVP,
                misconception = "„Interiorul Pământului e format din straturi concentrice perfect omogene de rocă și fier topit.”",
                scientificDiscovery = "Tomografia seismică globală a descoperit două structuri colosale, de mărimea unor continente, situate la 2.900 km adâncime pe limita nucleu-manta (D'' layer): 'Tuzo' sub Africa și 'Jason' sub Pacific. Undele seismice încetinesc drastic traversându-le (Large Low-Shear-Velocity Provinces). Studii publicate în Nature (2023) arată că sunt resturile dense de manta ale protoplanetei Theia, care a lovit Terra acum 4.5 miliarde de ani.",
                physicalPrinciple = "Deficit de viteză a undelor de forfecare δ ln(Vs) de -2% până la -4% datorită îmbogățirii cu fier (Fe/Mg ratio ridicat)",
                keyMetricLabel = "Volum Structuri LLSVP",
                keyMetricValue = "~8% din Mantaua Terrei",
                explorationReadinessPercent = 34,
                implicationsForLife = "Marginile LLSVP ghidează coloanele ascendente de magmă (mantle plumes) care declanșează supervulcani și destrămarea supercontinentelor (Pangea, Rodinia)."
            ),
            TerraFrontierMystery(
                id = "south_atlantic_anomaly",
                title = "Anomalia Atlanticului de Sud & Deriva Polului Nord Magnetic",
                domain = TerraDomain.GEOMAGNETIC_SAA,
                misconception = "„Scutul magnetic al Terrei este un dipol stabil și neschimbat care ne protejează uniform.”",
                scientificDiscovery = "Câmpul magnetic global a slăbit cu aproape 10% în ultimii 150 de ani. În Anomalia Atlanticului de Sud (SAA), câmpul e atât de redus încât particulele încărcate din centura Van Allen coboară la 200 km altitudine, inducând erori în electronica sateliților LEO și crescând doza de radiație la bordul ISS. Constelația de sateliți ESA Swarm a arătat că anomalia s-a scindat în două centre. În plus, Polul Nord magnetic s-a deplasat rapid din Canada spre Siberia (atingând ~55 km/an în anii 2000), iar conform modelelor WMM2025 și IGRF-14 a încetinit în 2025–2026 la ~35 km/an datorită competiției dintre două fluxuri de fier lichid în nucleul exterior.",
                physicalPrinciple = "Ecuația inducției magnetohidrodinamice în geodinam: ∂B/∂t = ∇×(v×B) + η∇²B",
                keyMetricLabel = "Intensitate Minimă SAA",
                keyMetricValue = "22.4 µT (față de 60 µT poli)",
                explorationReadinessPercent = 42,
                implicationsForLife = "Slăbirea continuă a scutului sporește expunerea rețelelor electrice, a zborurilor aeriene polare și a tehnologiei orbitale la furtuni geomagnetice de clasă Carrington."
            ),
            TerraFrontierMystery(
                id = "deep_biosphere_radiolysis",
                title = "Biosfera Profundă: Viața Subterană Hrănită de Radiație Nucleară",
                domain = TerraDomain.DEEP_BIOSPHERE,
                misconception = "„Fără fotosinteză și lumina Soarelui, viața nu poate exista pe Terra.”",
                scientificDiscovery = "Până la 5 km în adâncul scoarței continentale și oceanice trăiesc bacterii și arhee („Deep Life”), totalizând o biomasă de până la 23 miliarde de tone de carbon (de sute de ori mai mult decât întreaga omenire). Complet izolate de suprafață de milioane de ani, aceste organisme nu folosesc lumina, ci hidrogenul și sulfații produși prin radioliza apei generată de dezintegrarea uraniului, toriului și potasiului-40 din rocă.",
                physicalPrinciple = "Radioliza apei: H2O + α/β/γ -> e_aq, H•, OH• -> generare H2 + H2O2",
                keyMetricLabel = "Biomasă Subterană Estimată",
                keyMetricValue = "15 - 23 Gt Carbon",
                explorationReadinessPercent = 22,
                implicationsForLife = "Demonstrează că viața poate prospera în adâncurile reci sau fierbinți ale altor corpuri cerești (Marte, Europa, Enceladus) complet lipsite de lumină sau atmosferă."
            ),
            TerraFrontierMystery(
                id = "abyssal_heat_engine",
                title = "Transportorul Termic Abisal: Aerul Condiționat Planetar al Terrei",
                domain = TerraDomain.ABYSSAL_HEAT_ENGINE,
                misconception = "„Încălzirea planetei se petrece în principal în aerul atmosferic pe care îl respirăm.”",
                scientificDiscovery = "Peste 90% din întregul surplus de energie termică acumulat de Terra în ultimii 50 de ani nu se află în atmosferă, ci a fost absorbit de oceane, în special la adâncimi sub 2.000 metri. Curenții abisali (Circulația Termohalină AMOC și Apa de Fund Antarctică AABW) transportă această căldură spre poli. Schimbările de salinitate din topirea ghețarilor riscă să decupleze acest motor, cu consecințe climatice asimetrice majore.",
                physicalPrinciple = "Capacitatea calorică specifică masivă a apei (c = 4.184 J/g·K, de ~4 ori mai mare ca a aerului) & flux de flotabilitate densimetrică",
                keyMetricLabel = "Căldură Absorbită de Oceane",
                keyMetricValue = "> 90% din Total Planetar",
                explorationReadinessPercent = 38,
                implicationsForLife = "Fără amortizorul termic al oceanelor adânci, dacă toată energia calorică acumulată ar fi rămas în atmosferă, temperatura medie atmosferică ar fi fost cu peste 20°C mai ridicată."
            ),
            TerraFrontierMystery(
                id = "antarctica_subglacial_continent",
                title = "Antarctica Subglaciară: Continentul Îngropat Sub 4 Km de Gheață",
                domain = TerraDomain.ANTARCTIC_SUBGLACIAL,
                misconception = "„Antarctica este doar un bloc plat și steril de gheață fără relief sau viață subterană.”",
                scientificDiscovery = "Sub calota de 27 milioane km³ de gheață se ascunde un relief continental complex cartografiat prin radar de adâncime (BedMachine / Bedmap2): Munții Gamburtsev (vârfuri de 2.700 m acoperite de ~1.400 m de gheață și văi sub 3.000–4.000 m de gheață, sub Domul A de ~4.093 m altitudine), Canionul Denman (adânc de -3.500 m sub nivelul mării - cel mai adânc canion continental de pe Terra) și o rețea de peste 400 de lacuri subglaciare cu apă lichidă complet izolate de 15-25 milioane de ani.",
                physicalPrinciple = "Presiunea litostatică a gheții (P = ρ_ice · g · h ≈ 350 atm) coboară punctul de topire al gheții + fluxul geotermal al scoarței (50-80 mW/m²)",
                keyMetricLabel = "Lacuri Subglaciare Descoperite",
                keyMetricValue = "> 400 Bazine Lichide",
                explorationReadinessPercent = 29,
                implicationsForLife = "Ecosistemele microbiene din lacurile Vostok și Mercer reprezintă cel mai precis analog terestru pentru explorarea oceanelor subglaciare de pe Europa și Enceladus."
            )
        )
    }

    /**
     * Returns the 2 pipeline stages for the Terra Incognita geophysical solver.
     */
    fun getInitialPipelineStages(): List<PipelineStageItem> {
        return listOf(
            PipelineStageItem(
                stageNumber = 1,
                codeName = "GEOPHYSICAL_REFERENCE_MODELS",
                title = "Modele Geofizice & Batimetrie",
                subtitle = "GEBCO, IGRF-14 / ESA Swarm, BedMachine Antarctica",
                status = PipelineStageStatus.COMPLETED,
                throughputRate = "Calcule locale deterministe",
                processedSamples = 0L,
                primaryMetric = "Referințe publicate",
                details = listOf(
                    "Ecuația hidrostatică adiabatică pentru fosele hadale (GEBCO)",
                    "Model empiric de evoluție a Anomaliei Atlanticului de Sud (IGRF / Swarm)",
                    "Bilanț hidric al zonei de tranziție a mantalei (410–660 km, ringwoodit)",
                    "Rebound izostatic antarctic (ρ_gheață / ρ_manta ≈ 0.278)"
                )
            ),
            PipelineStageItem(
                stageNumber = 2,
                codeName = "HYDROSTATIC_MANTLE_SOLVER",
                title = "Solver Hidrostatic & Manta",
                subtitle = "Presiune hadală, hidratare ringwoodit, izostazie",
                status = PipelineStageStatus.IDLE,
                throughputRate = "On-device CPU",
                processedSamples = 0L,
                primaryMetric = "P(10994m) ≈ 1091 atm",
                details = listOf(
                    "Calcul presiune hidrostatică cu compresibilitate adiabatică a apei de mare",
                    "Calcul rezervor de apă din zona de tranziție în funcție de % masic OH-",
                    "Calcul ridicare izostatică și creștere a nivelului mării din topire glaciară"
                )
            )
        )
    }

    /**
     * Published geophysical reference bulletins (not fake real-time sensor streams).
     */
    fun getRealtimeTelemetryFeeds(): List<TelemetryFeedItem> {
        return listOf(
            TelemetryFeedItem(
                timestamp = "Ref. GEBCO",
                sourceDomain = TerraDomain.HADAL_OCEANS,
                sourceName = "GEBCO Seabed 2030",
                eventMessage = "Groapa Marianelor / Tonga: presiuni de până la ~1.091 atm și sisteme chimiosintetice de serpentinizare",
                anomalyScore = 0.0,
                formulaBadge = "P = ρ(z)·g·h"
            ),
            TelemetryFeedItem(
                timestamp = "Ref. Pearson 2014",
                sourceDomain = TerraDomain.DEEP_MANTLE_WATER,
                sourceName = "Nature (Pearson et al. 2014)",
                eventMessage = "Incluziuni de ringwoodit hidratat (~1.5% wt H2O) confirmă rezervoare vaste în zona de tranziție 410–660 km",
                anomalyScore = 0.0,
                formulaBadge = "Mg2SiO4:OH-"
            ),
            TelemetryFeedItem(
                timestamp = "Ref. ESA Swarm",
                sourceDomain = TerraDomain.GEOMAGNETIC_SAA,
                sourceName = "ESA Swarm / IGRF-14",
                eventMessage = "Anomalia Atlanticului de Sud (~22.4 µT minim) prezintă evoluție spre două nuclee distincte",
                anomalyScore = 0.0,
                formulaBadge = "∂B/∂t = ∇×(v×B) + η∇²B"
            ),
            TelemetryFeedItem(
                timestamp = "Ref. Nature 2023",
                sourceDomain = TerraDomain.THEIA_LLSVP,
                sourceName = "Yuan et al. (2023, Nature)",
                eventMessage = "Structurile LLSVP ('Tuzo' și 'Jason') la 2.900 km prezintă deficit de viteză a undelor S (δ ln Vs ≈ -2%..-4%)",
                anomalyScore = 0.0,
                formulaBadge = "δ ln(Vs) ≈ -3%"
            )
        )
    }

    /**
     * Published physical reference benchmarks of Earth frontier exploration (GEBCO, Pearson 2014, Yuan 2023, ESA Swarm, BedMachine).
     */
    fun getFrontierProgressMetrics(): List<FrontierProgressMetric> {
        return listOf(
            FrontierProgressMetric(
                title = "Cartografiere Fund Oceanic (GEBCO Seabed 2030)",
                currentPercent = 0.287f,
                targetLabel = "28.7% Cartografiat (71.3% Necartografiat)",
                unitValue = "Date GEBCO_2026 (Seabed 2030)",
                badgeColorHex = 0xFF00E5FF
            ),
            FrontierProgressMetric(
                title = "Hidratare Ringwoodit Zona de Tranziție (410–660 km)",
                currentPercent = 0.50f,
                targetLabel = "~1.5% wt H₂O măsurat (prag max ~3.0% wt)",
                unitValue = "Pearson et al. (2014, Nature)",
                badgeColorHex = 0xFF00E676
            ),
            FrontierProgressMetric(
                title = "Volum Structuri Seismice LLSVP ('Tuzo' & 'Jason')",
                currentPercent = 0.08f,
                targetLabel = "~8% din volumul total al mantalei",
                unitValue = "Yuan et al. (2023, Nature)",
                badgeColorHex = 0xFFFF9100
            ),
            FrontierProgressMetric(
                title = "Intensitate Minimă Câmp Magnetic SAA vs Poli",
                currentPercent = 0.373f,
                targetLabel = "~22.4 µT minim SAA (37.3% din ~60 µT la poli)",
                unitValue = "IGRF-14 / ESA Swarm",
                badgeColorHex = 0xFFFF5252
            ),
            FrontierProgressMetric(
                title = "Volum Calotă Glaciară Antarctică (BedMachine)",
                currentPercent = 0.583f,
                targetLabel = "27.0 M km³ gheață (echivalent +58.3 m nivel marin)",
                unitValue = "Morlighem et al. (BedMachine)",
                badgeColorHex = 0xFF80DEEA
            )
        )
    }

    private fun computeSubglacialPressureAtm(iceThicknessMeters: Int, meanWaterDepthMeters: Int): Double {
        // Approximate glaciostatic overburden pressure (rho_ice = 917 kg/m^3) + mid-column freshwater pressure (1000 kg/m^3)
        val icePa = 917.0 * GRAVITY_ACCELERATION * iceThicknessMeters
        val waterPa = 1000.0 * GRAVITY_ACCELERATION * (meanWaterDepthMeters * 0.5)
        val atm = 1.0 + (icePa + waterPa) / STANDARD_ATMOSPHERE_PA
        return (atm * 10.0).roundToInt() / 10.0
    }

    /**
     * Catalog of scientifically surveyed Antarctic subglacial lakes
     * based on NASA, British Antarctic Survey, and Roscosmos radar sounding data.
     */
    fun getAntarcticSubglacialLakes(): List<AntarcticSubglacialLake> {
        return listOf(
            AntarcticSubglacialLake(
                id = "lake_vostok",
                name = "Lacul Vostok",
                region = "Antarctica de Est (Platoul Polar)",
                iceThicknessMeters = 3769,
                estimatedWaterDepthMeters = 500,
                pressureAtmospheres = computeSubglacialPressureAtm(3769, 500),
                isolationAgeYears = "15 - 25 Milioane Ani",
                extremaType = "Apă suprasaturată cu oxigen (50x apa de suprafață), întuneric total, bacterii chemolitotrofe",
                geothermalHeatFluxMwM2 = 54.0,
                researchStatus = "Sondat prin carote de gheață sterile (Vostok Core 5G)",
                scientificSignificance = "Cel mai mare lac subglaciar de pe Pământ (~15.790 km²). Analogul principal pentru oceanul de sub crusta de gheață a satelitului Europa (Jupiter)."
            ),
            AntarcticSubglacialLake(
                id = "lake_mercer",
                name = "Lacul Mercer",
                region = "Antarctica de Vest (Câmpia de Gheață Whillans)",
                iceThicknessMeters = 1067,
                estimatedWaterDepthMeters = 15,
                pressureAtmospheres = computeSubglacialPressureAtm(1067, 15),
                isolationAgeYears = "Episodic (rețea hidrologică activă)",
                extremaType = "10.000 celule microbiene/ml apă, oxidare anaerobă de metan și fier",
                geothermalHeatFluxMwM2 = 88.0,
                researchStatus = "Penetrat cu foraj cu apă caldă sterilă (proiect SALSA)",
                scientificSignificance = "A demonstrat existența unui râu și a unui ciclu hidrologic activ la 1 km sub gheață, hrănind biosfera marină subcrustală."
            ),
            AntarcticSubglacialLake(
                id = "lake_whillans",
                name = "Lacul Whillans",
                region = "Bariera de Gheață Ross (subgheață)",
                iceThicknessMeters = 800,
                estimatedWaterDepthMeters = 2,
                pressureAtmospheres = computeSubglacialPressureAtm(800, 2),
                isolationAgeYears = "Drenaj periodic la fiecare 3 ani",
                extremaType = "Peste 3.900 specii de microorganisme filogenetice, consum de amoniu subglaciar",
                geothermalHeatFluxMwM2 = 110.0,
                researchStatus = "Mostră directă de apă și sediment prelevată de WISSARD",
                scientificSignificance = "Prima dovadă directă că patul de gheață al Antarcticii nu este steril, ci găzduiește ecosisteme dense fără energie solară."
            ),
            AntarcticSubglacialLake(
                id = "lake_concordia",
                name = "Lacul Concordia",
                region = "Dome C (Platoul Antarctic)",
                iceThicknessMeters = 4000,
                estimatedWaterDepthMeters = 200,
                pressureAtmospheres = computeSubglacialPressureAtm(4000, 200),
                isolationAgeYears = "> 30 Milioane Ani",
                extremaType = "Temperatură minimă a gheții de suprafață: -80°C, apă lichidă bazală la -2°C",
                geothermalHeatFluxMwM2 = 45.0,
                researchStatus = "Cartografiat complet prin radar aerian (EPICA Dome C)",
                scientificSignificance = "Gheața de deasupra sa a furnizat arhiva continuă a climei Terrei pentru ultimii 800.000 de ani (concentrații CO2 și temperaturi glaciare)."
            ),
            AntarcticSubglacialLake(
                id = "lake_ellsworth",
                name = "Lacul Ellsworth",
                region = "Antarctica de Vest (Munții Ellsworth)",
                iceThicknessMeters = 3170,
                estimatedWaterDepthMeters = 150,
                pressureAtmospheres = computeSubglacialPressureAtm(3170, 150),
                isolationAgeYears = "> 500.000 Ani",
                extremaType = "Canion tectonic îngropat, izolare topografică totală",
                geothermalHeatFluxMwM2 = 62.0,
                researchStatus = "Cartografiat seismic și radar de British Antarctic Survey",
                scientificSignificance = "Reper esențial pentru înțelegerea stabilității calotei glaciare vest-antarctice (WAIS) în perioadele interglaciare calde."
            )
        )
    }

    /**
     * Topographic and geologic bedrock structures hidden underneath the Antarctic ice sheet,
     * revealed by airborne radar sounding (BedMachine / Bedmap2).
     */
    fun getAntarcticBedrockFeatures(): List<AntarcticBedrockFeature> {
        return listOf(
            AntarcticBedrockFeature(
                id = "denman_canyon",
                name = "Canionul Subglaciar Denman",
                type = "Canion Abisal Subglaciar",
                bedrockElevationMeters = -3500, // Deepest subaerial canyon on Earth
                iceCoverThicknessMeters = 3500,
                locationDescription = "Antarctica de Est, sub Ghețarul Denman (Ținutul Reginei Mary)",
                discoveryMethod = "Modelare de conservare a masei radar BedMachine (Morlighem et al.)",
                isostaticReboundEstimateMeters = 980,
                description = "Cel mai adânc punct continental de pe Pământ care nu se află sub un ocean lichid (-3.500m sub nivelul mării, depășind cu mult Marea Moartă). Canionul are o lățime de 20 km și 100 km lungime, umplut complet cu gheață."
            ),
            AntarcticBedrockFeature(
                id = "gamburtsev_mountains",
                name = "Munții Subglaciari Gamburtsev",
                type = "Lanț Montan Îngropat",
                bedrockElevationMeters = 2700, // Peaks up to +2700 m (under Dome A ~4,093 m surface)
                iceCoverThicknessMeters = 1400, // ~1,400 m over the 2,700 m peaks (~3,000–4,000 m in surrounding valleys)
                locationDescription = "Inima Antarcticii de Est, sub Domul A",
                discoveryMethod = "Proiectul Internațional AGAP (gravimetrie și radar aerian)",
                isostaticReboundEstimateMeters = 390,
                description = "Un lanț muntos de dimensiunile Alpilor europeni (lungime 1.200 km, vârfuri de peste 2.700 m) complet îngropat sub calota Domului A (~1.400 m de gheață peste creste și 3.000–4.000 m peste văi). Relieful este conservat sub gheață de peste 34 milioane de ani."
            ),
            AntarcticBedrockFeature(
                id = "bentley_subglacial_trench",
                name = "Fosa Subglaciară Bentley",
                type = "Depresiune Tectonică Masivă",
                bedrockElevationMeters = -2540,
                iceCoverThicknessMeters = 3000,
                locationDescription = "Ținutul Marie Byrd, Antarctica de Vest",
                discoveryMethod = "Sondaj seismic de refracție realizat de Charles Bentley",
                isostaticReboundEstimateMeters = 820,
                description = "O depresiune tectonică imensă de mărimea Mexicului, coborând la -2.540m sub nivelul mării. Dacă gheața ar dispărea și marea ar pătrunde, ar forma o mare interioară uriașă până la revenirea izostatică a scoarței."
            ),
            AntarcticBedrockFeature(
                id = "wilkes_subglacial_basin",
                name = "Bazinul Subglaciar Wilkes",
                type = "Bazin Marin Subglaciar Tectonic",
                bedrockElevationMeters = -1200,
                iceCoverThicknessMeters = 2800,
                locationDescription = "Sectorul Wilkes Land, orientat spre Australia",
                discoveryMethod = "Anomalii gravimetrice GRACE & radar Bedmap2",
                isostaticReboundEstimateMeters = 778,
                description = "Bazin marin continental vast unde patul stâncos se înclină spre interiorul continentului (retrograd). Stochează un volum de gheață echivalent cu o ridicare a nivelului global al mărilor de 3-4 metri."
            )
        )
    }

    /**
     * Real polar altimetry and satellite metrics from NASA ICESat-2 (ATLAS) and ESA CryoSat-2.
     */
    fun getPolarAltimetryState(): PolarAltimetryState {
        return PolarAltimetryState(
            activeMission = "NASA ICESat-2 (ATLAS) & ESA CryoSat-2",
            sensorType = "Altimetru Laser Numărător de Fotoni (532 nm) & Radar SAR Interferometric",
            photonCountPerPulse = "~10¹⁴ fotoni emiși / puls (~6–12 fotoni returnați pe zăpadă/gheață)",
            pulseRepetitionRateHz = "10.000 Hz (10 kHz • rezoluție orizontală ~70 cm)",
            totalIceVolumeKm3 = 27000000.0, // 27.0 ± 0.5 million km³ (Bedmap2 / BedMachine)
            annualIceMassBalanceGtYear = -148.0, // ~-148 ± 25 Gt/yr (IMBIE 1992–2020 reference)
            seaLevelEquivalentTotalMeters = 58.3, // 58.3 ± 0.5 m SLE (BedMachine v3)
            iceVelocityMaxMetersPerYear = 3800.0, // Pine Island / Thwaites glacier grounding lines
            radarPenetrationDepthMeters = 4200,
            lastCalibrationTime = "Valori de referință publicate (IMBIE 1992–2020 / BedMachine v3 / ICESat-2)",
            isHistoricalReference = true,
            referenceEpochAndSources = "Referințe istorice (nu telemetrie live): volum 27.0 ± 0.5 M km³ și SLE 58.3 ± 0.5 m (Bedmap2 / BedMachine v3); bilanț masic -148 ± 25 Gt/an (IMBIE 1992–2020)."
        )
    }

    /**
     * Computes the physical Isostatic Rebound (ridicarea crustală izostatică)
     * if the Antarctic ice sheet were to melt by a given percentage.
     * Principle: Δh_rebound = h_ice * (ρ_ice / ρ_mantle)
     * where ρ_ice ≈ 917 kg/m³, ρ_mantle ≈ 3300 kg/m³ (~27.8% of ice thickness).
     */
    fun computeIsostaticRebound(meltFraction: Float): IsostaticReboundSimulation {
        val clamped = meltFraction.coerceIn(0.0f, 1.0f)
        val totalIceKm3 = 27000000.0
        val lostIceKm3 = totalIceKm3 * clamped

        // 1 km³ ice ≈ 0.917 Gt. Total grounded Antarctic ice melt corresponds to ~58.3 m SLE (BedMachine).
        val seaLevelRiseMeters = 58.3 * clamped

        // Distinguish continental mean ice column (~2,160 m -> ~600.5 m mean equilibrium rebound)
        // from local peak domes (~4,200 m -> ~1,167.6 m peak equilibrium rebound), using Airy ratio rho_ice/rho_mantle ≈ 0.278.
        val meanIceThickness = 2160.0
        val peakIceThickness = 4200.0
        val meanReboundMeters = (meanIceThickness * 0.278) * clamped
        val maxReboundMeters = (peakIceThickness * 0.278) * clamped

        // First-order linear area scaling (upper-bound proxy; does not solve 2D BedMachine coastline hypsometry)
        val exposedArea = 14000000.0 * clamped

        return IsostaticReboundSimulation(
            iceMeltPercent = clamped,
            iceVolumeLostKm3 = lostIceKm3,
            globalSeaLevelRiseMeters = (seaLevelRiseMeters * 10).roundToInt() / 10.0,
            crustalReboundMaxMeters = (maxReboundMeters * 10).roundToInt() / 10.0,
            newExposedLandAreaKm2 = exposedArea,
            crustalReboundMeanMeters = (meanReboundMeters * 10).roundToInt() / 10.0,
            isSimplifiedLinearModel = true,
            modelUncertaintyNote = "Model izostatic Airy liniar de ordinul I (medie continentală ~${(meanReboundMeters * 10).roundToInt() / 10.0} m vs. maxim local ~${(maxReboundMeters * 10).roundToInt() / 10.0} m; aria expusă este scalare liniară orientativă, nu simulare GIA/BedMachine 2D)."
        )
    }
}

