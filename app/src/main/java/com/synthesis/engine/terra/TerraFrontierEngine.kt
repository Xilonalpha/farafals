package com.synthesis.engine.terra

import com.synthesis.domain.model.terra.*
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

@Singleton
class TerraFrontierEngine @Inject constructor() {

    companion object {
        const val SURFACE_OCEANS_MASS_KG = 1.4e21       // Total mass of all Earth surface oceans (~1.4 billion km³)
        const val MANTLE_TRANSITION_ZONE_MASS_KG = 1.4e23 // Approximate spherical-shell mass; scenario input
        const val STANDARD_ATMOSPHERE_PA = TerraHydrostatic.STANDARD_ATMOSPHERE_PA
        const val GRAVITY_ACCELERATION = 9.80665
        // Fretwell et al. (2013), Bedmap2 Table 8; volume includes shelves, SLE uses grounded ice above flotation.
        const val BEDMAP2_TOTAL_ICE_VOLUME_KM3 = 26_920_000.0
        const val BEDMAP2_ANTARCTIC_SLE_METERS = 58.3
    }

    /** Absolute pressure in standard atmospheres for a TEOS-10 Reference Ocean. */
    fun computeHadalPressure(depthMeters: Int, latitudeDegrees: Double = 0.0): Double =
        TerraHydrostatic.absolutePressurePa(depthMeters.toDouble(),latitudeDegrees) /
            STANDARD_ATMOSPHERE_PA

    /** Bulk uniform water-mass-fraction scenario, not an observed reservoir or mineral capacity. */
    fun computeMantleHydrationBudget(waterWeightPercent: Double = 1.5): MantleWaterHydrationState {
        val percent = waterWeightPercent.takeIf { it.isFinite() && it in 0.1..3.0 } ?: Double.NaN
        val estimatedWaterMassKg = MANTLE_TRANSITION_ZONE_MASS_KG * (percent / 100.0)
        return MantleWaterHydrationState(
            mineralPhase = "Ringwoodit (γ-olivină) & Wadsleyit (β-fază)",
            depthRangeKm = "410 km - 660 km (Zona de Tranziție)",
            hydrationCapacityWeightPercent = percent,
            estimatedWaterMassKg = estimatedWaterMassKg,
            ratioToSurfaceOceans = estimatedWaterMassKg / SURFACE_OCEANS_MASS_KG,
            // Neither steady-state flux to 410–660 km nor a link to bulk hydration is established.
            subductionWaterPumpRateMtYear = Double.NaN
        )
    }

    /**
     * Historical geomagnetic reference only. A 36 km/year mean was reported for
     * the north magnetic dip pole over the 2025 assessment window (NOAA/BGS,
     * December 2025 State of the Geomagnetic Field, Swarm-informed model).
     * No IGRF harmonic coefficients or MHD solver are evaluated here.
     */
    fun simulateGeomagneticDecayAndDrift(year: Int): GeomagneticAnomalousState =
        GeomagneticAnomalousState(
            regionName = "Anomalia Atlanticului de Sud",
            currentIntensityMicroTesla = Double.NaN,
            intensityDecayRatePerDecadePercent = Double.NaN,
            northMagneticDriftKmPerYear = if (year == 2025) 36.0 else Double.NaN,
            lowEarthOrbitRadiationRisk = "Indisponibil: câmpul de suprafață nu estimează doza orbitală",
            isSplittingIntoDoubleCore = false,
            isProjectionModel = false,
            modelBasis = "Referință istorică NOAA/BGS (raport decembrie 2025; model bazat pe date ESA Swarm): ~36 km/an pentru polul magnetic nord în fereastra de evaluare 2025; alte epoci nu sunt calculate. Nu este telemetrie live și nu rulează un solver IGRF sau MHD."
        )

    /**
     * Returns the curated catalog of Hadal Trenches and abyssal oceanic frontiers.
     * Per-trench unmapped percentages are set to null (UNAVAILABLE) because no single standardized
     * per-trench high-resolution multibeam percentage is published uniformly; global GEBCO Seabed 2030
     * baseline (~71.3% unmapped globally) is cited in [HadalTrenchProfile.mappingCoverageProvenance].
     */
    fun getHadalTrenchCatalog(): List<HadalTrenchProfile> {
        val gebcoProvenance = "GEBCO_2026 / Seabed 2030: 28,7% din fundul oceanic la standarde moderne; 71,3% sub aceste standarde. Grila globală include și estimări cu rezoluție mai redusă; procentul pe fosă nu este disponibil."
        return listOf(
            HadalTrenchProfile(
                name = "Groapa Marianelor (Challenger Deep)",
                location = "Pacificul de Vest (Insulele Mariane)",
                maxDepthMeters = 10994,
                pressureAtmospheres = computeHadalPressure(10994, 11.37),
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
                title = "Oceanele Hadale: Acoperire la Standarde Moderne",
                domain = TerraDomain.HADAL_OCEANS,
                misconception = "„Fundul oceanelor este plat, bine cartografiat de sateliți și în mare parte un deșert biologic lipsit de viață.”",
                scientificDiscovery = "GEBCO_2026 (Seabed 2030, 27 aprilie 2026) raportează 28,7% din fundul oceanic cartografiat la standarde moderne, față de 27,3% în 2025. Restul nu are acoperire la acele standarde; nu înseamnă că lipsește orice hartă.",
                physicalPrinciple = "Presiune hidrostatică P_abs = P_atm + ∫ρ(P)g(z)dz (ocean de referință TEOS-10; presiune modelată) & serpentinizare 3Fe2SiO4 + 2H2O -> 2Fe3O4 + 3SiO2 + 2H2",
                keyMetricLabel = "Fund Oceanic Sub Standardele Moderne (GEBCO_2026)",
                keyMetricValue = "~71.3%",
                implicationsForLife = "Originea vieții la izvoare hidrotermale este o ipoteză, nu o concluzie a datelor batimetrice."
            ),
            TerraFrontierMystery(
                id = "mantle_water_reservoir",
                title = "Apă Legată în Mineralele Mantalei",
                domain = TerraDomain.DEEP_MANTLE_WATER,
                misconception = "„Toată apa planetei Terra se află la suprafață în oceane, calote glaciare și atmosferă.”",
                scientificDiscovery = "Pearson et al. (2014) au observat o incluziune de ringwoodit hidratat într-un diamant din Juína. Recalibrarea lui Thomas et al. (2014) a estimat 1,43 ± 0,27% masic H₂O pentru acea probă. Este o dovadă locală, nu concentrația medie a mantalei și nu apă lichidă.",
                physicalPrinciple = "Solubilitatea H2O în rețeaua spinelică a ringwooditului Mg2SiO4 la presiuni de 14-24 GPa",
                keyMetricLabel = "Apă în Incluziunea Locală (Recalibrare IR)",
                keyMetricValue = "1,43 ± 0,27% masic H₂O (Thomas et al., 2014)",
                implicationsForLife = "Subducția și vulcanismul participă la ciclul profund al apei; observația locală nu măsoară fluxul global."
            ),
            TerraFrontierMystery(
                id = "theia_blobs_llsvp",
                title = "Provinciile Seismice LLSVP și Ipoteza Theia",
                domain = TerraDomain.THEIA_LLSVP,
                misconception = "„Interiorul Pământului e format din straturi concentrice perfect omogene de rocă și fier topit.”",
                scientificDiscovery = "Tomografia arată provincii lente sub Africa și Pacific, la baza mantalei (~2.900 km adâncime). Cottaar și Lekic (2016) estimează 8,0 ± 0,9% din volum pentru clasificarea lor; procentul depinde de model și prag. Yuan et al. (2023) propun originea Theia prin simulări, nu ca identificare directă.",
                physicalPrinciple = "Viteza undelor S depinde de temperatură și compoziție; deficitul seismic variază cu regiunea, adâncimea și modelul, nu este uniform 2–4%.",
                keyMetricLabel = "Observație și Interpretare",
                keyMetricValue = "8,0 ± 0,9% din volumul mantalei (estimare tomografică Cottaar–Lekic, 2016)",
                implicationsForLife = "Legătura cu coloanele ascendente din manta este o ipoteză geodinamică, nu o predicție a erupțiilor.",
            ),
            TerraFrontierMystery(
                id = "south_atlantic_anomaly",
                title = "Anomalia Atlanticului de Sud & Deriva Polului Nord Magnetic",
                domain = TerraDomain.GEOMAGNETIC_SAA,
                misconception = "„Scutul magnetic al Terrei este un dipol stabil și neschimbat care ne protejează uniform.”",
                scientificDiscovery = "ESA Swarm a raportat extinderea anomaliei în 2014–2025 și slăbirea accelerată a unei regiuni la sud-vest de Africa după 2020. Separat, IGRF-14 modelează la suprafață, pentru epoca 2025,0, un minim de 22,071 µT la 26,223° S, 60,028° V (IAGA/GFZ). Nu este telemetrie live sau un calcul pentru anul selectat.",
                physicalPrinciple = "Inducția magnetohidrodinamică explică evoluția câmpului; ecuația este doar o referință, nu un calcul în aplicație.",
                keyMetricLabel = "Minim Regional SAA la Suprafață (Model IGRF-14)",
                keyMetricValue = "22,071 µT la 26,223° S, 60,028° V • 2025,0 • altitudine 0 km",
                implicationsForLife = "Riscurile pentru sateliți depind de orbită, particule și ecranare; intensitatea câmpului singură nu estimează doza de radiație.",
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
                implicationsForLife = "Existența vieții în subsolul terestru motivează căutarea în medii analoge; nu demonstrează viață pe alte corpuri."
            ),
            TerraFrontierMystery(
                id = "abyssal_heat_engine",
                title = "Transportorul Termic Abisal: Aerul Condiționat Planetar al Terrei",
                domain = TerraDomain.ABYSSAL_HEAT_ENGINE,
                misconception = "„Încălzirea planetei se petrece în principal în aerul atmosferic pe care îl respirăm.”",
                scientificDiscovery = "IPCC AR6, tabelul 7.1: în 1971–2018, oceanele au stocat aproximativ 91% din surplusul energetic global, inclusiv 55,6% între 0–700 m, 28,3% între 700–2.000 m și 7,1% sub 2.000 m.",
                physicalPrinciple = "Capacitatea calorică specifică masivă a apei (c = 4.184 J/g·K, de ~4 ori mai mare ca a aerului) & flux de flotabilitate densimetrică",
                keyMetricLabel = "Căldură Absorbită de Oceane",
                keyMetricValue = "> 90% din Total Planetar",
                implicationsForLife = "Oceanele redistribuie și stochează căldură; aceste proporții istorice nu sunt o prognoză directă a temperaturii atmosferei.",
            ),
            TerraFrontierMystery(
                id = "antarctica_subglacial_continent",
                title = "Antarctica Subglaciară: Continentul Îngropat Sub 4 Km de Gheață",
                domain = TerraDomain.ANTARCTIC_SUBGLACIAL,
                misconception = "„Antarctica este doar un bloc plat și steril de gheață fără relief sau viață subterană.”",
                scientificDiscovery = "Bedmap2 a estimat 26,92 milioane km³ de gheață cu platforme incluse și un potențial de 58,3 m echivalent de nivel marin. Bedmap3 (2025) estimează 27,17 milioane km³ și aproximativ 58 m. Hărțile de relief subglaciar sunt construcții din produse radar, altimetrie și modelare.",
                physicalPrinciple = "Presiunea litostatică a gheții (P = ρ_ice · g · h ≈ 350 atm) coboară punctul de topire al gheții + fluxul geotermal al scoarței (50-80 mW/m²)",
                keyMetricLabel = "Lacuri Subglaciare Descoperite",
                keyMetricValue = "> 400 Bazine Lichide",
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
                    "Ecuație hidrostatică de referință TEOS-10; GEBCO furnizează batimetrie",
                    "Referință geomagnetică istorică NOAA/BGS (ESA Swarm), nu solver",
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
                primaryMetric = "Presiune absolută modelată (TEOS-10; nu sondaj local)",
                details = listOf(
                    "Calcul de referință cu volum specific dependent de presiune și g dependentă de adâncime/latitudine",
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
                eventMessage = "Groapa Marianelor / Tonga: adâncimi din referințe batimetrice; presiunea din aplicație este modelată",
                anomalyScore = 0.0,
                formulaBadge = "P_abs = P_atm + ∫ρ(P)g(z)dz"
            ),
            TelemetryFeedItem(
                timestamp = "Ref. Pearson 2014",
                sourceDomain = TerraDomain.DEEP_MANTLE_WATER,
                sourceName = "Nature (Pearson et al. 2014)",
                eventMessage = "Incluziune de ringwoodit din Juína: 1,43 ± 0,27% masic H₂O după recalibrarea IR Thomas et al. (2014); rezultat local.",
                anomalyScore = 0.0,
                formulaBadge = "Mg2SiO4:OH-"
            ),
            TelemetryFeedItem(
                timestamp = "Ref. ESA Swarm",
                sourceDomain = TerraDomain.GEOMAGNETIC_SAA,
                sourceName = "ESA Swarm / IGRF-14",
                eventMessage = "ESA Swarm: minim regional de aproximativ 22 µT în 2020; extindere și slăbire neuniformă a anomaliei în 2014–2025.",
                anomalyScore = 0.0,
                formulaBadge = "∂B/∂t = ∇×(v×B) + η∇²B"
            ),
            TelemetryFeedItem(
                timestamp = "Ref. Nature 2023",
                sourceDomain = TerraDomain.THEIA_LLSVP,
                sourceName = "Yuan et al. (2023, Nature)",
                eventMessage = "Yuan et al. (2023): originea posibilă în materialul lui Theia este o interpretare prin simulare, nu o identificare directă.",
                anomalyScore = 0.0,
                formulaBadge = "Abatere Vs: depinde de regiune și de model"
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
                targetLabel = "28,7% la standarde moderne (71,3% sub aceste standarde)",
                unitValue = "GEBCO_2026, 27 aprilie 2026 (Seabed 2030)",
                badgeColorHex = 0xFF00E5FF
            ),
            FrontierProgressMetric(
                title = "Hidratare Ringwoodit Zona de Tranziție (410–660 km)",
                currentPercent = Float.NaN,
                targetLabel = "1,43 ± 0,27% masic H₂O într-o incluziune locală; nu medie globală",
                unitValue = "Pearson 2014 / recalibrare Thomas et al. 2014",
                badgeColorHex = 0xFF00E676
            ),
            FrontierProgressMetric(
                title = "Provincii Seismice LLSVP",
                currentPercent = Float.NaN,
                targetLabel = "8,0 ± 0,9% din volumul mantalei pentru o clasificare; nu procent cartografiat",
                unitValue = "Cottaar–Lekic (2016); Theia = ipoteză Yuan et al. (2023)",
                badgeColorHex = 0xFFFF9100
            ),
            FrontierProgressMetric(
                title = "Minim Câmp Magnetic SAA la Suprafață",
                currentPercent = Float.NaN,
                targetLabel = "22,071 µT; 26,223° S, 60,028° V; 0 km; 2025,0",
                unitValue = "IGRF-14 (IAGA/GFZ; referință de model)",
                badgeColorHex = 0xFFFF5252
            ),
            FrontierProgressMetric(
                title = "Volum Calotă Glaciară Antarctică (Bedmap2)",
                currentPercent = Float.NaN,
                targetLabel = "26,92 M km³ inclusiv platforme; 58,3 m echivalent potențial",
                unitValue = "Fretwell et al. (2013), tabelul 8",
                badgeColorHex = 0xFF80DEEA
            )
        )
    }

    /** Local ice–water interface reference only; not a measured pressure or lake midpoint. */
    private fun computeSubglacialPressureAtm(iceThicknessMeters: Double): Double {
        val standardAtm=TerraHydrostatic.STANDARD_ATMOSPHERE_PA
        return (standardAtm + 917.0 * 9.80665 * iceThicknessMeters)/standardAtm
    }

    fun getAntarcticSubglacialLakes(): List<AntarcticSubglacialLake> = listOf(
        AntarcticSubglacialLake(
            id="lake_vostok",name="Lacul Vostok",region="Platoul Antarctic de Est",
            iceThicknessMeters=3769.3,estimatedWaterDepthMeters=null,pressureAtmospheres=computeSubglacialPressureAtm(3769.3),
            isolationAgeYears="N/A",extremaType="5G: contact cu apa la foraj, 5 februarie 2012.",
            geothermalHeatFluxMwM2=null,researchStatus="Raport de foraj 5G",
            scientificSignificance="Adâncimea apei la acest punct nu este raportată aici. Estimările medii pentru întregul lac nu sunt măsurători la foraj.",
            sourceReference="https://www.cambridge.org/core/journals/annals-of-glaciology/article/special-aspects-of-ice-drilling-and-results-of-5g-hole-drilling-at-vostok-station-antarctica/FA921E86C45FD1717A633155B1266C75"
        ),
        AntarcticSubglacialLake(
            id="lake_mercer",name="Lacul Mercer",region="Antarctica de Vest • 84,640287° S, 149,501340° V",
            iceThicknessMeters=1087.0,estimatedWaterDepthMeters=15.0,pressureAtmospheres=computeSubglacialPressureAtm(1087.0),
            isolationAgeYears="N/A",extremaType="15 m coloană de apă la forajul SALSA din decembrie 2018.",
            geothermalHeatFluxMwM2=null,researchStatus="Acces prin foraj cu apă caldă și probe de apă/sediment",
            scientificSignificance="Lac dintr-un bazin subglaciar conectat; coloana de apă este locală, nu adâncime uniformă.",
            sourceReference="https://www.cambridge.org/core/journals/annals-of-glaciology/article/scientific-access-into-mercer-subglacial-lake-scientific-objectives-drilling-operations-and-initial-observations/9A16F531EAE690233DB4FAB81DAE7FC3"
        ),
        AntarcticSubglacialLake(
            id="lake_whillans",name="Lacul Whillans",region="Antarctica de Vest • Whillans Ice Stream",
            iceThicknessMeters=801.0,estimatedWaterDepthMeters=2.2,pressureAtmospheres=computeSubglacialPressureAtm(801.0),
            isolationAgeYears="N/A",extremaType="~2,2 m coloană de apă la eșantionarea WISSARD din ianuarie 2013.",
            geothermalHeatFluxMwM2=285.0,geothermalUncertaintyMwM2=80.0,
            researchStatus="Probe de apă și sediment; umplere și drenaj episodice",
            scientificSignificance="Fluxul geotermic din sediment este local. Fluxul ascendent măsurat prin gheață este o mărime diferită.",
            sourceReference="https://doi.org/10.3189/2014AoG65A009 • https://doi.org/10.3389/fmicb.2016.01457 • https://doi.org/10.1126/sciadv.1500093"
        ),
        AntarcticSubglacialLake(
            id="lake_concordia",name="Lacul Concordia",region="Dome C, Antarctica de Est",
            iceThicknessMeters=4055.0,estimatedWaterDepthMeters=59.0,pressureAtmospheres=computeSubglacialPressureAtm(4055.0),
            isolationAgeYears="N/A",extremaType="MODEL: în inversia Thoma et al., grosime medie 4.055 m și apă 59 m în medie (maxim modelat 126 m).",
            geothermalHeatFluxMwM2=null,researchStatus="Interpretare radar și gravimetrică, nu eșantionare a lacului",
            scientificSignificance="Presiunea folosește grosimea medie modelată. Carota de climă EPICA din regiune nu este o probă din acest lac.",
            sourceReference="https://doi.org/10.1016/j.epsl.2009.06.037"
        ),
        AntarcticSubglacialLake(
            id="lake_ellsworth",name="Lacul Ellsworth",region="Antarctica de Vest • Munții Ellsworth",
            iceThicknessMeters=3200.0,estimatedWaterDepthMeters=null,pressureAtmospheres=computeSubglacialPressureAtm(3200.0),
            isolationAgeYears="N/A",extremaType="~3,2 km de gheață; prospectarea estimează apă de 52–156 m în lungul lacului.",
            geothermalHeatFluxMwM2=null,researchStatus="Prospectare geofizică British Antarctic Survey",
            scientificSignificance="Interval spațial din prospectare. Nu indică o adâncime uniformă sau prelevarea directă de apă.",
            sourceReference="https://doi.org/10.1029/2010GL042884 • https://doi.org/10.1029/2007GL030769"
        )
    )

    fun getAntarcticBedrockFeatures(): List<AntarcticBedrockFeature> = listOf(
        AntarcticBedrockFeature(id="denman_canyon",name="Canionul Subglaciar Denman",type="Canion subglaciar",
            bedrockElevationMeters=-3500,iceCoverThicknessMeters=null,locationDescription="Antarctica de Est • Ghețarul Denman",
            discoveryMethod="Reconstrucție BedMachine între profile radar",isostaticReboundEstimateMeters=null,
            description="Aproximativ 3.500 m sub nivelul mării în modelul BedMachine; altitudinea patului nu este grosimea gheții.",
            sourceReference="https://doi.org/10.1038/s41561-019-0510-8"),
        AntarcticBedrockFeature(id="gamburtsev_mountains",name="Munții Subglaciari Gamburtsev",type="Lanț muntos îngropat",
            bedrockElevationMeters=null,iceCoverThicknessMeters=null,locationDescription="Sub Domul A, Antarctica de Est",
            discoveryMethod="AGAP: radar și gravimetrie",isostaticReboundEstimateMeters=null,
            description="Studiul AGAP raportează creste de peste 2.700 m. Grosimea gheții nu este uniformă la scara lanțului.",
            sourceReference="https://doi.org/10.1002/2014GL061491"),
        AntarcticBedrockFeature(id="bentley_subglacial_trench",name="Fosa Subglaciară Bentley",type="Depresiune subglaciară",
            bedrockElevationMeters=null,iceCoverThicknessMeters=null,locationDescription="Ținutul Marie Byrd, Antarctica de Vest",
            discoveryMethod="Denumire din gazetarul SCAR",isostaticReboundEstimateMeters=null,
            description="Depresiune documentată. Nu este atribuit aici un minim modern de altitudine fără produs și coordonate.",
            sourceReference="https://placenames.aq/place-names/122428"),
        AntarcticBedrockFeature(id="wilkes_subglacial_basin",name="Bazinul Subglaciar Wilkes",type="Bazin marin subglaciar",
            bedrockElevationMeters=null,iceCoverThicknessMeters=null,locationDescription="Wilkes Land, Antarctica de Est",
            discoveryMethod="Scenariu publicat de retragere glaciară",isostaticReboundEstimateMeters=null,
            description="3–4 m echivalent marin: rezultat condiționat al unui scenariu PISM de eliminare a unui prag glaciar, nu observație sau prognoză datată.",
            sourceReference="https://doi.org/10.1038/nclimate2226")
    )

    /**
     * Real polar altimetry and satellite metrics from NASA ICESat-2 (ATLAS) and ESA CryoSat-2.
     */
    fun getPolarAltimetryState(): PolarAltimetryState {
        return PolarAltimetryState(
            activeMission = "NASA ICESat-2 (ATLAS) & ESA CryoSat-2",
            sensorType = "Altimetru Laser Numărător de Fotoni (532 nm) & Radar SAR Interferometric",
            photonCountPerPulse = "Numărul de fotoni recepționați depinde de suprafață și condițiile de observație.",
            pulseRepetitionRateHz = "10.000 Hz (10 kHz; ~0,7 m între centrele amprentelor de-a lungul orbitei)",
            totalIceVolumeKm3 = BEDMAP2_TOTAL_ICE_VOLUME_KM3,
            annualIceMassBalanceGtYear = -2671.0 / 29.0, // IMBIE 1992–2020 cumulative loss divided by span
            seaLevelEquivalentTotalMeters = BEDMAP2_ANTARCTIC_SLE_METERS,
            iceVelocityMaxMetersPerYear = Double.NaN, // No dated flow field and site for a continent-wide maximum
            radarPenetrationDepthMeters = null, // Depends on instrument, temperature, geology and site
            lastCalibrationTime = "Referințe publicate: Bedmap2 (2013) și IMBIE 1992–2020; nu recalibrare live.",
            isHistoricalReference = true,
            referenceEpochAndSources = "Bedmap2: 26,92 M km³ inclusiv platforme și 58,3 m potențial echivalent marin (Fretwell et al., 2013, tabelul 8). IMBIE 1992–2020: −92 ± 18 Gt/an pentru Antarctica (Otosaka et al., 2023, tabelul 2; 2671 Gt în 29 de ani). Nu sunt măsurători live.",
        )
    }

    /**
     * Computes the physical Isostatic Rebound (ridicarea crustală izostatică)
     * if the Antarctic ice sheet were to melt by a given percentage.
     * Principle: Δh_rebound = h_ice * (ρ_ice / ρ_mantle)
     * where ρ_ice ≈ 917 kg/m³, ρ_mantle ≈ 3300 kg/m³ (~27.8% of ice thickness).
     */
    fun computeIsostaticRebound(meltFraction: Float): IsostaticReboundSimulation {
        val clamped = meltFraction.takeIf { it.isFinite() && it in 0.0f..1.0f } ?: Float.NaN
        val totalIceKm3 = BEDMAP2_TOTAL_ICE_VOLUME_KM3
        val lostIceKm3 = totalIceKm3 * clamped

        // 1 km³ ice ≈ 0.917 Gt. Total grounded Antarctic ice melt corresponds to 58.3 m SLE (Bedmap2 reference).
        val seaLevelRiseMeters = BEDMAP2_ANTARCTIC_SLE_METERS * clamped

        // Distinguish continental mean ice column (~2,160 m -> ~600.5 m mean equilibrium rebound)
        // from local peak domes (~4,200 m -> ~1,167.6 m peak equilibrium rebound), using Airy ratio rho_ice/rho_mantle ≈ 0.278.
        val meanIceThickness = 2160.0
        val peakIceThickness = 4200.0
        val airyDensityRatio = 917.0 / 3300.0
        val meanReboundMeters = meanIceThickness * airyDensityRatio * clamped
        val maxReboundMeters = peakIceThickness * airyDensityRatio * clamped

        return IsostaticReboundSimulation(
            iceMeltPercent = clamped,
            iceVolumeLostKm3 = lostIceKm3,
            globalSeaLevelRiseMeters = seaLevelRiseMeters,
            crustalReboundMaxMeters = maxReboundMeters,
            newExposedLandAreaKm2 = Double.NaN,
            crustalReboundMeanMeters = meanReboundMeters,
            isSimplifiedLinearModel = true,
            modelUncertaintyNote = "Scenariu Airy local de echilibru, pentru pierdere uniformă din grosimi ipotetice de 2.160 m și 4.200 m; fără timp, vâscozitate, flexură sau încărcare marină. SLE este scalarea condiționată a reperului 58,3 m, nu prognoză de nivel marin. Aria de teren expusă nu a fost calculată."
        )
    }
}

