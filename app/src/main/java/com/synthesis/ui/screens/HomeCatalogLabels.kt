package com.synthesis.ui.screens

import com.synthesis.ui.i18n.AppLanguage

/** UI labels only: the route keys and Romanian search aliases remain stable. */
internal object HomeCatalogLabels {
    internal data class Label(val title: String, val subtitle: String)
    private data class Variants(val en: Label, val it: Label, val de: Label)
    private val entries = mapOf(
        "xilon_ai" to Variants(Label("Xilon AI: Autonomous Detection", "MAST photometry, BLS and photometric transit checks"), Label("Xilon AI: rilevamento autonomo", "Fotometria MAST, BLS e verifica fotometrica dei transiti"), Label("Xilon AI: Autonome Detektion", "MAST-Photometrie, BLS und photometrische Transitprüfung")),
        "deep_hunt" to Variants(Label("Deep Hunt: TESS Blind Spots", "Archive scans and long-period single transits"), Label("Deep Hunt: zone cieche di TESS", "Scansione degli archivi e transiti singoli a lungo periodo"), Label("Deep Hunt: Blinde Flecken von TESS", "Archivsuche und Einzeltransits mit langen Perioden")),
        "fits_summary" to Variants(Label("FITS Headers and Light Curves", "Observatory metadata, photometry, SNR slider and PDF export"), Label("Intestazioni FITS e curve di luce", "Metadati dell’osservatorio, fotometria, cursore SNR ed esportazione PDF"), Label("FITS-Header und Lichtkurven", "Observatoriumsmetadaten, Photometrie, SNR-Regler und PDF-Export")),
        "nasa_archive" to Variants(Label("NASA Exoplanet Catalogue (TAP)", "Official NASA Exoplanet Archive, Kepler and TESS databases"), Label("Catalogo NASA degli esopianeti (TAP)", "Banche dati ufficiali NASA Exoplanet Archive, Kepler e TESS"), Label("NASA-Exoplanetenkatalog (TAP)", "Offizielle Datenbanken: NASA Exoplanet Archive, Kepler und TESS")),
        "live_photometry" to Variants(Label("Live Photometry and NASA / CAS Protocols", "Differential flux and NASA TFOP, ESA VOTable and AAVSO export"), Label("Fotometria in tempo reale e protocolli NASA / CAS", "Flusso differenziale ed esportazione NASA TFOP, ESA VOTable e AAVSO"), Label("Live-Photometrie und NASA-/CAS-Protokolle", "Differenzieller Fluss und Export für NASA TFOP, ESA VOTable und AAVSO")),
        "gaia_rescue" to Variants(Label("False-Positive Review (Gaia De-Blender)", "Photometric separation of blended background stars and validation"), Label("Verifica dei falsi positivi (Gaia De-Blender)", "Separazione fotometrica delle stelle di fondo sovrapposte e verifica"), Label("Fehlalarmprüfung (Gaia De-Blender)", "Photometrische Trennung überlagerter Hintergrundsterne und Prüfung")),
        "harmonic_stitcher" to Variants(Label("Multi-Sector Harmonic Stitcher", "Harmonic stitching across multiple TESS photometry sectors"), Label("Unione armonica multisettore", "Unione armonica di più settori fotometrici TESS"), Label("Sektorübergreifende harmonische Verknüpfung", "Harmonische Verknüpfung mehrerer TESS-Photometriesektoren")),
        "smart_scope" to Variants(Label("Smart Scope Sync (Seestar and DWARF)", "Network discovery, ASCOM Alpaca and telemetry"), Label("Sincronizzazione Smart Scope (Seestar e DWARF)", "Rilevamento in rete, ASCOM Alpaca e telemetria"), Label("Smart-Scope-Synchronisierung (Seestar und DWARF)", "Netzwerkerkennung, ASCOM Alpaca und Telemetrie")),
        "telescope_goto" to Variants(Label("GoTo Telescope Mount Control", "Motor commands, slew rate and RA/Dec alignment"), Label("Controllo della montatura GoTo", "Comandi dei motori, velocità di puntamento e allineamento AR/Dec"), Label("Steuerung der GoTo-Teleskopmontierung", "Motorbefehle, Schwenkgeschwindigkeit und Ausrichtung in RA/Dec")),
        "sky_radar" to Variants(Label("Sky Radar and Transit Countdown", "Local GPS ephemerides: ingress and egress times and altitude"), Label("Radar del cielo e conto alla rovescia dei transiti", "Effemeridi GPS locali: orari di ingresso e uscita e altezza"), Label("Himmelsradar und Transit-Countdown", "Lokale GPS-Ephemeriden: Eintritts- und Austrittszeiten sowie Höhe")),
        "ar_sky_camera" to Variants(Label("AR Sky Camera (Live Sky)", "Real-time sky map over the device camera"), Label("Fotocamera del cielo in AR (cielo in diretta)", "Mappa del cielo sovrapposta in tempo reale alla fotocamera"), Label("AR-Himmelskamera (Live-Himmel)", "Echtzeit-Himmelskarte im Kamerabild")),
        "telescope_vision" to Variants(Label("Machine Vision and Focusing", "Automatic FWHM focusing and guide-star centroid centering"), Label("Visione artificiale e messa a fuoco", "Messa a fuoco FWHM automatica e centratura del centroide della stella guida"), Label("Bildverarbeitung und Fokussierung", "Automatische FWHM-Fokussierung und Zentrierung des Leitsterns")),
        "jwst_spectroscopy" to Variants(Label("JWST Transmission Spectroscopy", "NIRSpec and NIRISS absorption profiles: H₂O, CO₂, CH₄ and CO"), Label("Spettroscopia di trasmissione JWST", "Profili di assorbimento NIRSpec e NIRISS: H₂O, CO₂, CH₄ e CO"), Label("JWST-Transmissionsspektroskopie", "Absorptionsprofile von NIRSpec und NIRISS: H₂O, CO₂, CH₄ und CO")),
        "plato_astero" to Variants(Label("Kepler / TESS Asteroseismology", "Observed stellar p-mode oscillations (Δν, νmax); mass and radius estimation"), Label("Asterosismologia Kepler / TESS", "Oscillazioni stellari osservate nei modi p (Δν, νmax); stima di massa e raggio"), Label("Kepler-/TESS-Asteroseismologie", "Beobachtete stellare p-Moden (Δν, νmax); Schätzung von Masse und Radius")),
        "roman_microlensing" to Variants(Label("OGLE / MOA Microlensing (NASA)", "NASA Microlensing catalogue and Paczyński equations (Einstein ring)"), Label("Microlenti gravitazionali OGLE / MOA (NASA)", "Catalogo NASA Microlensing ed equazioni di Paczyński (anello di Einstein)"), Label("OGLE-/MOA-Mikrolinseneffekt (NASA)", "NASA-Mikrolinsenkatalog und Paczyński-Gleichungen (Einsteinring)")),
        "climate_simulator" to Variants(Label("1D Climate Simulator", "Budyko–Sellers 1D energy balance: insolation and albedo"), Label("Simulatore climatico 1D", "Bilancio energetico 1D di Budyko–Sellers: insolazione e albedo"), Label("1D-Klimasimulator", "Eindimensionale Budyko-Sellers-Energiebilanz: Einstrahlung und Albedo")),
        "exomoon_tidal" to Variants(Label("Exomoons and Tidal Oceans", "Tidal heating and habitability of subglacial oceans"), Label("Esolune e oceani mareali", "Riscaldamento mareale e abitabilità degli oceani subglaciali"), Label("Exomonde und Gezeitenozeane", "Gezeitenheizung und Bewohnbarkeit subglazialer Ozeane")),
        "biosignatures" to Variants(Label("Search for Extraterrestrial Life and Telescope References", "Mars (Cheyava Falls / SAM), JWST (K2-18 b CH₄/CO₂), SETI and NASA CoLD scale"), Label("Ricerca di vita extraterrestre e riferimenti ai telescopi", "Marte (Cheyava Falls / SAM), JWST (K2-18 b CH₄/CO₂), SETI e scala NASA CoLD"), Label("Suche nach außerirdischem Leben und Teleskopreferenzen", "Mars (Cheyava Falls / SAM), JWST (K2-18 b CH₄/CO₂), SETI und NASA-CoLD-Skala")),
        "terra_frontier" to Variants(Label("TERRA INCOGNITA: Deep Earth", "South Atlantic Magnetic Anomaly, mantle structure and oceanic trenches"), Label("TERRA INCOGNITA: Terra profonda", "Anomalia magnetica del Sud Atlantico, struttura del mantello e fosse oceaniche"), Label("TERRA INCOGNITA: Tiefes Erdinneres", "Südatlantische Magnetanomalie, Mantelstruktur und Tiefseegräben")),
        "black_holes" to Variants(Label("Black Holes and Kerr Relativity", "Kerr metric, event horizon, ISCO and shadow radius"), Label("Buchi neri e relatività di Kerr", "Metrica di Kerr, orizzonte degli eventi, ISCO e raggio dell’ombra"), Label("Schwarze Löcher und Kerr-Relativität", "Kerr-Metrik, Ereignishorizont, ISCO und Schattenradius")),
        "big_bang" to Variants(Label("Big Bang Cosmological Model (FLRW)", "Friedmann metric, cosmic microwave background (CMB) and reionization"), Label("Modello cosmologico del Big Bang (FLRW)", "Metrica di Friedmann, radiazione cosmica di fondo (CMB) e reionizzazione"), Label("Kosmologisches Urknallmodell (FLRW)", "Friedmann-Metrik, kosmische Mikrowellen-Hintergrundstrahlung (CMB) und Reionisierung")),
        "space_weather" to Variants(Label("Space Weather and Magnetosphere", "Kp geomagnetic indices, solar wind and magnetopause compression"), Label("Meteorologia spaziale e magnetosfera", "Indici geomagnetici Kp, vento solare e compressione della magnetopausa"), Label("Weltraumwetter und Magnetosphäre", "Geomagnetische Kp-Indizes, Sonnenwind und Kompression der Magnetopause")),
        "research_archive" to Variants(Label("Research and Reports Archive (Room DB)", "Persistent local database for analysis reports"), Label("Archivio di ricerche e rapporti (Room DB)", "Banca dati locale persistente per i rapporti di analisi"), Label("Forschungs- und Berichtsarchiv (Room DB)", "Persistente lokale Datenbank für Analyseberichte")),
    )
    private val badges = mapOf(
        "AI LIVE" to listOf("LIVE AI", "IA IN DIRETTA", "LIVE-KI"),
        "HARDWARE" to listOf("HARDWARE", "HARDWARE", "HARDWARE"),
        "GPS LIVE" to listOf("LIVE GPS", "GPS IN DIRETTA", "LIVE-GPS"),
        "EXOLUNI" to listOf("EXOMOONS", "ESOLUNE", "EXOMONDE"),
        "ARHIVE TELESCOAPE" to listOf("TELESCOPE ARCHIVES", "ARCHIVI DEI TELESCOPI", "TELESKOPARCHIVE"),
        "GEODINAMICĂ" to listOf("GEODYNAMICS", "GEODINAMICA", "GEODYNAMIK"),
        "RELATIVITATE" to listOf("RELATIVITY", "RELATIVITÀ", "RELATIVITÄT"),
        "COSMOLOGIE" to listOf("COSMOLOGY", "COSMOLOGIA", "KOSMOLOGIE"),
    )
    internal fun label(id: String, language: AppLanguage): Label? = entries[id]?.let {
        when (language) {
            AppLanguage.ROMANIAN -> null
            AppLanguage.ITALIAN -> it.it
            AppLanguage.GERMAN -> it.de
            else -> it.en
        }
    }
    internal fun badge(original: String?, language: AppLanguage): String? {
        if (original == null) return null
        val translated = badges[original] ?: return original
        return when (language) {
            AppLanguage.ROMANIAN -> original
            AppLanguage.ITALIAN -> translated[1]
            AppLanguage.GERMAN -> translated[2]
            else -> translated[0]
        }
    }
}
