package com.synthesis.ui.i18n

/**
 * Parameterized dynamic UI string rules (JWST/Exomoon/PLATO/Photometry/FITS/Research, Cosmology, Terra, Real Vetting & Xilon).
 */
internal object SynthesisDynamicRulesLabAndXilon {

    private fun tr(s: String, l: AppLanguage): String = SynthesisTranslator.translate(s, l)

    val rules: List<DynamicRule> by lazy {
        listOf(
            DynamicRule(Regex("^Buletine listate NOAA SWPC: (\\d+|N/A)$")) { m, l ->
                val count = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Bollettini elencati NOAA SWPC: $count"
                    AppLanguage.GERMAN -> "Gelistete NOAA-SWPC-Meldungen: $count"
                    else -> "Listed NOAA SWPC bulletins: $count"
                }
            },
            // JWST Transmission Spectroscopy, Exomoon, PLATO, Live Photometry, FITS, Research Archive
            DynamicRule(Regex("^Instrument: (.+?) \\| Gazdă: (.+)$")) { m, l ->
                val inst = m.groupValues[1]
                val host = m.groupValues[2]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Strumento: $inst | Stella ospite: $host"
                    AppLanguage.GERMAN -> "Instrument: $inst | Mutterstern: $host"
                    else -> "Instrument: $inst | Host: $host"
                }
            },
            DynamicRule(Regex("^Raza: (.+)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Raza: $v"
                    AppLanguage.ITALIAN -> "Raggio: $v"
                    AppLanguage.GERMAN -> "Radius: $v"
                    else -> "Radius: $v"
                }
            },
            DynamicRule(Regex("^Scară H: (.+)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Scară H: $v"
                    AppLanguage.ITALIAN -> "Altezza Scala H: $v"
                    AppLanguage.GERMAN -> "Skalenhöhe H: $v"
                    else -> "Scale Height H: $v"
                }
            },
            DynamicRule(Regex("^Canale: (\\d+) puncte$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Canale: $n puncte"
                    AppLanguage.ITALIAN -> "Canali: $n punti"
                    AppLanguage.GERMAN -> "Kanäle: $n Punkte"
                    else -> "Channels: $n points"
                }
            },
            DynamicRule(Regex("^Facilitate înregistrată: (.+)$")) { m, l ->
                val f = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Struttura registrata: $f"
                    AppLanguage.GERMAN -> "Registrierte Einrichtung: $f"
                    else -> "Registered Facility: $f"
                }
            },
            DynamicRule(Regex("^Anomalii Spectrale Identificate \\((\\d+)\\):$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Anomalie Spettrali Identificate ($n):"
                    AppLanguage.GERMAN -> "Identifizierte Spektralanomalien ($n):"
                    else -> "Identified Spectral Anomalies ($n):"
                }
            },
            DynamicRule(Regex("^Observat: (.+)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Observat: $v"
                    AppLanguage.ITALIAN -> "Osservato: $v"
                    AppLanguage.GERMAN -> "Beobachtet: $v"
                    else -> "Observed: $v"
                }
            },
            DynamicRule(Regex("^Așteptat: (.+)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Așteptat: $v"
                    AppLanguage.ITALIAN -> "Atteso: $v"
                    AppLanguage.GERMAN -> "Erwartet: $v"
                    else -> "Expected: $v"
                }
            },
            DynamicRule(Regex("^Reziduu: (.+)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Reziduu: $v"
                    AppLanguage.ITALIAN -> "Residuo: $v"
                    AppLanguage.GERMAN -> "Residuum: $v"
                    else -> "Residual: $v"
                }
            },
            DynamicRule(Regex("^Stea: (.+?) \\| T_eq: (.+?) \\| g: (.+)$")) { m, l ->
                val star = m.groupValues[1]
                val teq = m.groupValues[2]
                val g = m.groupValues[3]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Stella: $star | T_eq: $teq | g: $g"
                    AppLanguage.GERMAN -> "Stern: $star | T_eq: $teq | g: $g"
                    else -> "Star: $star | T_eq: $teq | g: $g"
                }
            },
            DynamicRule(Regex("^(.+?) ppm \\(±(.+?) euristic\\)$")) { m, l ->
                val d = m.groupValues[1]
                val err = m.groupValues[2]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "$d ppm (±$err euristico)"
                    AppLanguage.GERMAN -> "$d ppm (±$err heuristisch)"
                    else -> "$d ppm (±$err heuristic)"
                }
            },
            DynamicRule(Regex("^Planetă: (.+?) \\| Stea: (.+)$")) { m, l ->
                val p = m.groupValues[1]
                val s = m.groupValues[2]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Pianeta: $p | Stella: $s"
                    AppLanguage.GERMAN -> "Planet: $p | Stern: $s"
                    else -> "Planet: $p | Star: $s"
                }
            },
            DynamicRule(Regex("^Stabilitate sferă Hill: R_Hill = (.+?) \\| Orbită Lună: (.+?) \\(Stabilă: (.+?)\\)$")) { m, l ->
                val rh = m.groupValues[1]
                val om = m.groupValues[2]
                val st = tr(m.groupValues[3], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "Stabilitate sferă Hill: R_Hill = $rh | Orbită Lună: $om (Stabilă: $st)"
                    AppLanguage.ITALIAN -> "Stabilità sfera di Hill: R_Hill = $rh | Orbita Luna: $om (Stabile: $st)"
                    AppLanguage.GERMAN -> "Hill-Sphären-Stabilität: R_Hill = $rh | Mondbahn: $om (Stabil: $st)"
                    else -> "Hill Sphere Stability: R_Hill = $rh | Moon Orbit: $om (Stable: $st)"
                }
            },
            DynamicRule(Regex("^±(\\d+)% \\(SCENARIU PLATO\\)$")) { m, l ->
                val p = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "±$p% (SCENARIO PLATO)"
                    AppLanguage.GERMAN -> "±$p% (PLATO-SZENARIO)"
                    else -> "±$p% (PLATO SCENARIO)"
                }
            },
            DynamicRule(Regex("^±(\\d+)% \\(ERORI PROPAGATE\\)$")) { m, l ->
                val p = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "±$p% (ERRORI PROPAGATI)"
                    AppLanguage.GERMAN -> "±$p% (FORTGEPFLANZTE FEHLER)"
                    else -> "±$p% (PROPAGATED ERRORS)"
                }
            },
            DynamicRule(Regex("^Observator: (.+?) \\(AAVSO: (.+?)\\) • (.+)$")) { m, l ->
                val obs = m.groupValues[1]
                val code = m.groupValues[2]
                val loc = m.groupValues[3]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Osservatore: $obs (AAVSO: $code) • $loc"
                    AppLanguage.GERMAN -> "Beobachter: $obs (AAVSO: $code) • $loc"
                    else -> "Observer: $obs (AAVSO: $code) • $loc"
                }
            },
            DynamicRule(Regex("^Optică: (.+?) • Cameră: (.+?) • Filtru: (.+)$")) { m, l ->
                val o = m.groupValues[1]
                val c = m.groupValues[2]
                val f = m.groupValues[3]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Ottica: $o • Fotocamera: $c • Filtro: $f"
                    AppLanguage.GERMAN -> "Optik: $o • Kamera: $c • Filter: $f"
                    else -> "Optics: $o • Camera: $c • Filter: $f"
                }
            },
            DynamicRule(Regex("^Observații de arhivă TESS \\((\\d+) puncte\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Observații de arhivă TESS ($n puncte)"
                    AppLanguage.ITALIAN -> "Osservazioni d'archivio TESS ($n punti)"
                    AppLanguage.GERMAN -> "TESS-Archivbeobachtungen ($n Punkte)"
                    else -> "TESS archive observations ($n points)"
                }
            },
            DynamicRule(Regex("^Date reale importate \\((\\d+) puncte, (.+)\\)$")) { m, l ->
                val n = m.groupValues[1]
                val scale = m.groupValues[2]
                when (l) {
                    AppLanguage.ROMANIAN -> "Date reale importate ($n puncte, $scale)"
                    AppLanguage.ITALIAN -> "Dati reali importati ($n punti, $scale)"
                    AppLanguage.GERMAN -> "Importierte Messdaten ($n Punkte, $scale)"
                    else -> "Imported real data ($n points, $scale)"
                }
            },
            DynamicRule(Regex("^Model sintetic neobservațional \\((\\d+) puncte — nu se exportă\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Model sintetic neobservațional ($n puncte — nu se exportă)"
                    AppLanguage.ITALIAN -> "Modello sintetico non osservativo ($n punti, non esportabile)"
                    AppLanguage.GERMAN -> "Synthetisches Modell, keine Beobachtung ($n Punkte, kein Export)"
                    else -> "Synthetic model, not an observation ($n points, no export)"
                }
            },
            DynamicRule(Regex("^Stare: (.+)$")) { m, l ->
                val st = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "Stare: $st"
                    AppLanguage.ITALIAN -> "Stato: $st"
                    AppLanguage.GERMAN -> "Status: $st"
                    else -> "State: $st"
                }
            },
            DynamicRule(Regex("^Puncte valide: (\\d+)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Punti validi: $n"
                    AppLanguage.GERMAN -> "Gültige Punkte: $n"
                    else -> "Valid points: $n"
                }
            },
            DynamicRule(Regex("^Exportă raportul bazat pe datele tale reale \\((.+?)\\)\\. Formatul generat este recunoscut de ETD \\(Exoplanet Transit Database\\) și asociația AAVSO\\.$")) { m, l ->
                val ts = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Esporta il report basato sui tuoi dati reali ($ts). Il formato generato è riconosciuto da ETD (Exoplanet Transit Database) e dall'associazione AAVSO."
                    AppLanguage.GERMAN -> "Exportiert den Bericht auf Basis Ihrer echten Daten ($ts). Das erzeugte Format wird von ETD (Exoplanet Transit Database) und der AAVSO anerkannt."
                    else -> "Export the report based on your real data ($ts). The generated format is recognized by ETD (Exoplanet Transit Database) and AAVSO."
                }
            },
            DynamicRule(Regex("^Fișier FITS încărcat \\((.+)\\)!$")) { m, l ->
                val sz = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Fișier FITS încărcat ($sz)!"
                    AppLanguage.ITALIAN -> "File FITS caricato ($sz)!"
                    AppLanguage.GERMAN -> "FITS-Datei geladen ($sz)!"
                    else -> "FITS file loaded ($sz)!"
                }
            },
            DynamicRule(Regex("^Antet FITS validat \\((.+?) KB\\) — trimis la parser\\.$")) { m, l ->
                val kb = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Intestazione FITS validata ($kb KB) — inviata al parser."
                    AppLanguage.GERMAN -> "FITS-Header validiert ($kb KB) — an Parser übergeben."
                    else -> "FITS header validated ($kb KB) — sent to parser."
                }
            },
            DynamicRule(Regex("^Fișierul depășește limita de securitate \\((.+?) MB\\)\\.$")) { m, l ->
                val mb = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Il file supera il limite di sicurezza ($mb MB)."
                    AppLanguage.GERMAN -> "Datei überschreitet das Sicherheitslimit ($mb MB)."
                    else -> "File exceeds security limit ($mb MB)."
                }
            },
            DynamicRule(Regex("^Eroare la citirea FITS: (.+)$")) { m, l ->
                val err = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Errore nella lettura FITS: $err"
                    AppLanguage.GERMAN -> "Fehler beim Lesen der FITS-Datei: $err"
                    else -> "Error reading FITS: $err"
                }
            },
            DynamicRule(Regex("^(\\d+) rapoarte sintetizate offline$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "$n report sintetizzati offline"
                    AppLanguage.GERMAN -> "$n Berichte offline synthetisiert"
                    else -> "$n offline synthesized reports"
                }
            },
            DynamicRule(Regex("^(\\d+) rezultate găsite$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "$n risultati trovati"
                    AppLanguage.GERMAN -> "$n Ergebnisse gefunden"
                    else -> "$n results found"
                }
            },
            DynamicRule(Regex("^Sigur doriți să ștergeți sinteza '(.+)' din baza de date\\?$")) { m, l ->
                val t = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Sei sicuro di voler eliminare la sintesi '$t' dal database?"
                    AppLanguage.GERMAN -> "Möchten Sie die Synthese '$t' wirklich aus der Datenbank löschen?"
                    else -> "Are you sure you want to delete synthesis '$t' from the database?"
                }
            },
            DynamicRule(Regex("^(\\d+) surse$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "$n surse"
                    AppLanguage.ITALIAN -> "$n fonti"
                    AppLanguage.GERMAN -> "$n Quellen"
                    else -> "$n sources"
                }
            },
            DynamicRule(Regex("^Notă observator: (.+)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Notă observator: $n"
                    AppLanguage.ITALIAN -> "Nota osservatore: $n"
                    AppLanguage.GERMAN -> "Beobachternotiz: $n"
                    else -> "Observer note: $n"
                }
            },
            DynamicRule(Regex("^Evaluare subiectivă \\(nevalidată\\): (\\d+)%$")) { m, l ->
                val p = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Valutazione soggettiva (non validata): $p%"
                    AppLanguage.GERMAN -> "Subjektive Bewertung (unvalidiert): $p%"
                    else -> "Subjective evaluation (unvalidated): $p%"
                }
            },

            // Cosmology & Black Holes
            DynamicRule(Regex("^Lookback: (.+) Gyr$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Lookback: $v Gyr"
                    AppLanguage.ITALIAN -> "Lookback: $v Gyr"
                    AppLanguage.GERMAN -> "Rückblickzeit: $v Gyr"
                    else -> "Lookback: $v Gyr"
                }
            },
            DynamicRule(Regex("^Factor scară a = (.+)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Factor scară a = $v"
                    AppLanguage.ITALIAN -> "Fattore di scala a = $v"
                    AppLanguage.GERMAN -> "Skalenfaktor a = $v"
                    else -> "Scale factor a = $v"
                }
            },
            DynamicRule(Regex("^(.+?) Mld$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "$v Mld"
                    AppLanguage.ITALIAN -> "$v Mrd"
                    AppLanguage.GERMAN -> "$v Mrd."
                    else -> "$v B"
                }
            },
            DynamicRule(Regex("^(.+?) Mil$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "$v Mil"
                    AppLanguage.ITALIAN -> "$v Mln"
                    AppLanguage.GERMAN -> "$v Mio."
                    else -> "$v M"
                }
            },
            DynamicRule(Regex("^Spin a\\*: (.+?) \\(asumat\\)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Spin a*: $v (asumat)"
                    AppLanguage.ITALIAN -> "Spin a*: $v (stimato)"
                    AppLanguage.GERMAN -> "Spin a*: $v (angenommen)"
                    else -> "Spin a*: $v (assumed)"
                }
            },
            DynamicRule(Regex("^Sursă: (.+)$")) { m, l ->
                val s = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Sursă: $s"
                    AppLanguage.ITALIAN -> "Fonte: $s"
                    AppLanguage.GERMAN -> "Quelle: $s"
                    else -> "Source: $s"
                }
            },

            // Terra Frontier, Antarctica, Discovery Pipeline
            DynamicRule(Regex("^Seisme Adânci \\(top 100\\): (.+)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Terremoti Profondi (top 100): $v"
                    AppLanguage.GERMAN -> "Tiefbeben (Top 100): $v"
                    else -> "Deep Earthquakes (top 100): $v"
                }
            },
            DynamicRule(Regex("^TELEMETRIE MARINĂ DE SUPRAFAȚĂ \\((.+)\\)$")) { m, l ->
                val st = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "TELEMETRIA MARINA SUPERFICIALE ($st)"
                    AppLanguage.GERMAN -> "OBERFLÄCHEN-MEERESTELEMETRIE ($st)"
                    else -> "SURFACE MARINE TELEMETRY ($st)"
                }
            },
            DynamicRule(Regex("^Valuri: (.+?) • Perioadă: (.+?) • SST: (.+)$")) { m, l ->
                val w = m.groupValues[1]
                val p = m.groupValues[2]
                val sst = m.groupValues[3]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Onde: $w • Periodo: $p • SST: $sst"
                    AppLanguage.GERMAN -> "Wellen: $w • Periode: $p • SST: $sst"
                    else -> "Waves: $w • Period: $p • SST: $sst"
                }
            },
            DynamicRule(Regex("^Apă în Ringwoodit: (.+)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Apă în Ringwoodit: $v"
                    AppLanguage.ITALIAN -> "Acqua nella Ringwoodite: $v"
                    AppLanguage.GERMAN -> "Wasser in Ringwoodit: $v"
                    else -> "Water in Ringwoodite: $v"
                }
            },
            DynamicRule(Regex("^(.+?)x Toate Oceanele Terrei$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "${v}x Tutti gli Oceani della Terra"
                    AppLanguage.GERMAN -> "${v}x Alle Ozeane der Erde"
                    else -> "${v}x All Earth Oceans"
                }
            },
            DynamicRule(Regex("^Pompă Tectonică de Subducție: (.+?) de apă pompate în adâncime de plăcile oceanice\\.$")) { m, l ->
                val r = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "Pompă Tectonică de Subducție: $r de apă pompate în adâncime de plăcile oceanice."
                    AppLanguage.ITALIAN -> "Pompa Tettonica di Subduzione: $r d'acqua pompate in profondità dalle placche oceaniche."
                    AppLanguage.GERMAN -> "Tektonische Subduktionspumpe: $r Wasser werden von ozeanischen Platten in die Tiefe gepumpt."
                    else -> "Tectonic Subduction Pump: $r of water pumped deep by oceanic plates."
                }
            },
            DynamicRule(Regex("^~(\\d+) Megatone/an$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "~$v Megatoni/anno"
                    AppLanguage.GERMAN -> "~$v Megatonnen/Jahr"
                    else -> "~$v Megatons/yr"
                }
            },
            DynamicRule(Regex("^An Proiecție \\(Model\\): (.+)$")) { m, l ->
                val y = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "An Proiecție (Model): $y"
                    AppLanguage.ITALIAN -> "Anno di Proiezione (Modello): $y"
                    AppLanguage.GERMAN -> "Projektionsjahr (Modell): $y"
                    else -> "Projection Year (Model): $y"
                }
            },
            DynamicRule(Regex("^Intensitate \\(Model\\): (.+)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Intensitate (Model): $v"
                    AppLanguage.ITALIAN -> "Intensità (Modello): $v"
                    AppLanguage.GERMAN -> "Intensität (Modell): $v"
                    else -> "Intensity (Model): $v"
                }
            },
            DynamicRule(Regex("^(.+?) km/an$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "$v km/an"
                    AppLanguage.ITALIAN -> "$v km/anno"
                    AppLanguage.GERMAN -> "$v km/Jahr"
                    else -> "$v km/yr"
                }
            },
            DynamicRule(Regex("^Evaluare Model Radiație: (.+)$")) { m, l ->
                val r = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "Evaluare Model Radiație: $r"
                    AppLanguage.ITALIAN -> "Valutazione Modello Radiazioni: $r"
                    AppLanguage.GERMAN -> "Strahlungsmodell-Bewertung: $r"
                    else -> "Radiation Model Assessment: $r"
                }
            },
            DynamicRule(Regex("^NOAA SWPC LIVE: Kp=(.+?) • Vânt Solar=(.+?) • Alerte=(.+)$")) { m, l ->
                val kp = m.groupValues[1]
                val sw = m.groupValues[2]
                val al = m.groupValues[3]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "NOAA SWPC LIVE: Kp=$kp • Vento Solare=$sw • Allerte=$al"
                    AppLanguage.GERMAN -> "NOAA SWPC LIVE: Kp=$kp • Sonnenwind=$sw • Warnungen=$al"
                    else -> "NOAA SWPC LIVE: Kp=$kp • Solar Wind=$sw • Alerts=$al"
                }
            },
            DynamicRule(Regex("^Explorat: (\\d+)%$")) { m, l ->
                val p = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Explorat: $p%"
                    AppLanguage.ITALIAN -> "Esplorato: $p%"
                    AppLanguage.GERMAN -> "Erforscht: $p%"
                    else -> "Explored: $p%"
                }
            },
            DynamicRule(Regex("^VALORI DE REFERINȚĂ ISTORICE \\(NU TELEMETRIE LIVE\\) • Repetiție: (.+)$")) { m, l ->
                val rep = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "VALORI DI RIFERIMENTO STORICI (NON TELEMETRIA LIVE) • Ripetizione: $rep"
                    AppLanguage.GERMAN -> "HISTORISCHE REFERENZWERTE (KEINE LIVE-TELEMETRIE) • Wiederholung: $rep"
                    else -> "HISTORICAL REFERENCE VALUES (NOT LIVE TELEMETRY) • Repeat: $rep"
                }
            },
            DynamicRule(Regex("^(.+?) Gt/an$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "$v Gt/an"
                    AppLanguage.ITALIAN -> "$v Gt/anno"
                    AppLanguage.GERMAN -> "$v Gt/Jahr"
                    else -> "$v Gt/yr"
                }
            },
            DynamicRule(Regex("^LACURI SUBGLACIARE IZOLATE \\((\\d+)\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "LAGHI SUBGLACIALI ISOLATI ($n)"
                    AppLanguage.GERMAN -> "ISOLIERTE SUBGLAZIALE SEEN ($n)"
                    else -> "ISOLATED SUBGLACIAL LAKES ($n)"
                }
            },
            DynamicRule(Regex("^Grosime gheață: (.+)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Grosime gheață: $v"
                    AppLanguage.ITALIAN -> "Spessore ghiaccio: $v"
                    AppLanguage.GERMAN -> "Eisdicke: $v"
                    else -> "Ice thickness: $v"
                }
            },
            DynamicRule(Regex("^RELIEF CONTINENTAL ÎNGROPAT \\((\\d+)\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "RILIEVO CONTINENTALE SEPOLTO ($n)"
                    AppLanguage.GERMAN -> "BEGRABENES KONTINENTALRELIEF ($n)"
                    else -> "BURIED CONTINENTAL RELIEF ($n)"
                }
            },
            DynamicRule(Regex("^Altitudine rocă: (.+)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Altitudine rocă: $v"
                    AppLanguage.ITALIAN -> "Altitudine roccia: $v"
                    AppLanguage.GERMAN -> "Felshöhe: $v"
                    else -> "Bedrock elevation: $v"
                }
            },
            DynamicRule(Regex("^Fracție topire calotă antarctică: (\\d+)%$")) { m, l ->
                val p = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Frazione scioglimento calotta antartica: $p%"
                    AppLanguage.GERMAN -> "Schmelzanteil antarktischer Eisschild: $p%"
                    else -> "Antarctic ice sheet melt fraction: $p%"
                }
            },
            DynamicRule(Regex("^Ridicare crustală: (.+)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Ridicare crustală: $v"
                    AppLanguage.ITALIAN -> "Sollevamento crostale: $v"
                    AppLanguage.GERMAN -> "Krustenhebung: $v"
                    else -> "Crustal rebound: $v"
                }
            },
            DynamicRule(Regex("^Nivel mări: (.+)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Nivel mări: $v"
                    AppLanguage.ITALIAN -> "Livello del mare: $v"
                    AppLanguage.GERMAN -> "Meeresspiegel: $v"
                    else -> "Sea level: $v"
                }
            },
            DynamicRule(Regex("^NASA EONET • EVENIMENTE PLANETARE ACTIVE \\((\\d+)\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "NASA EONET • EVENTI PLANETARI ATTIVI ($n)"
                    AppLanguage.GERMAN -> "NASA EONET • AKTIVE PLANETARE EREIGNISSE ($n)"
                    else -> "NASA EONET • ACTIVE PLANETARY EVENTS ($n)"
                }
            },
            DynamicRule(Regex("^SURSE DE ALIMENTARE & REFERINȚE \\((\\d+)\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "FONTI DATI & RIFERIMENTI ($n)"
                    AppLanguage.GERMAN -> "DATENQUELLEN & REFERENZEN ($n)"
                    else -> "DATA FEEDS & REFERENCES ($n)"
                }
            },

            // RealTransitPlannerPanel & RealVettingAndFitsCards
            DynamicRule(Regex("^Observator rezultat: (.+)$")) { m, l ->
                val rest = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Observator rezultat: $rest"
                    AppLanguage.ITALIAN -> "Osservatorio risultante: $rest"
                    AppLanguage.GERMAN -> "Ergebnis-Observatorium: $rest"
                    else -> "Resulting observatory: $rest"
                }
            },
            DynamicRule(Regex("^• (\\d+) tranzituri observabile din subsetul de (\\d+) ținte NASA$")) { m, l ->
                val e = m.groupValues[1]
                val p = m.groupValues[2]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "• $e transiti osservabili dal sottoinsieme di $p bersagli NASA"
                    AppLanguage.GERMAN -> "• $e beobachtbare Transits aus der Teilmenge von $p NASA-Zielen"
                    else -> "• $e observable transits from the subset of $p NASA targets"
                }
            },
            DynamicRule(Regex("^Actualizare în curs pentru (.+?) \\(rezultatele afișate corespund locației (.+?)\\)\\.$")) { m, l ->
                val s = m.groupValues[1]
                val d = m.groupValues[2]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Aggiornamento in corso per $s (i risultati mostrati corrispondono alla posizione $d)."
                    AppLanguage.GERMAN -> "Aktualisierung für $s läuft (angezeigte Ergebnisse entsprechen Standort $d)."
                    else -> "Updating for $s (displayed results correspond to location $d)."
                }
            },
            DynamicRule(Regex("^Nu există tranzituri observabile în subsetul evaluat \\((\\d+) ținte NASA filtrate V < 12\\.8, Alt > 25°, noapte astronomică\\) în următoarele 7 zile pentru (.+)\\.$")) { m, l ->
                val n = m.groupValues[1]
                val loc = m.groupValues[2]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Nessun transito osservabile nel sottoinsieme valutato ($n bersagli NASA filtrati V < 12.8, Alt > 25°, notte astronomica) nei prossimi 7 giorni per $loc."
                    AppLanguage.GERMAN -> "Keine beobachtbaren Transits in der ausgewerteten Teilmenge ($n NASA-Ziele gefiltert V < 12.8, Alt > 25°, astronomische Nacht) in den nächsten 7 Tagen für $loc."
                    else -> "No observable transits in the evaluated subset ($n NASA targets filtered V < 12.8, Alt > 25°, astronomical night) over the next 7 days for $loc."
                }
            },
            DynamicRule(Regex("^Altitudine: (.+?) \\| Soare: (.+?) \\| Lună: (.+?) la (.+)$")) { m, l ->
                val alt = m.groupValues[1]
                val sun = m.groupValues[2]
                val moon = m.groupValues[3]
                val sep = m.groupValues[4]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Altitudine: $alt | Sole: $sun | Luna: $moon a $sep"
                    AppLanguage.GERMAN -> "Höhe: $alt | Sonne: $sun | Mond: $moon bei $sep"
                    else -> "Altitude: $alt | Sun: $sun | Moon: $moon at $sep"
                }
            },
            DynamicRule(Regex("^Descarcă fișierul FITS binar public al stelei TIC (.+?) din arhiva STScI MAST, elimină trendul stelar și rulează o căutare BLS independentă pe datele brute\\.$")) { m, l ->
                val tic = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Scarica il file FITS binario pubblico della stella TIC $tic dall'archivio STScI MAST, rimuove il trend stellare ed esegue una ricerca BLS indipendente sui dati grezzi."
                    AppLanguage.GERMAN -> "Lädt die öffentliche binäre FITS-Datei von Stern TIC $tic aus dem STScI-MAST-Archiv, entfernt den Sterntrend und führt eine unabhängige BLS-Suche auf Rohdaten durch."
                    else -> "Downloads the public binary FITS file of star TIC $tic from STScI MAST, detrends stellar variability, and runs an independent BLS search on raw data."
                }
            },
            DynamicRule(Regex("^Fotografie astronomică reală (.+)$")) { m, l ->
                val s = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Fotografia astronomica reale $s"
                    AppLanguage.GERMAN -> "Echte astronomische Aufnahme $s"
                    else -> "Real astronomical photograph $s"
                }
            },
            DynamicRule(Regex("^Vecini Gaia DR3 \\(< 60\"\\) — afișați (\\d+) din (\\d+):$")) { m, l ->
                val a = m.groupValues[1]
                val b = m.groupValues[2]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Vicini Gaia DR3 (< 60\") — mostrati $a su $b:"
                    AppLanguage.GERMAN -> "Gaia DR3-Nachbarn (< 60\") — $a von $b angezeigt:"
                    else -> "Gaia DR3 Neighbors (< 60\") — showing $a of $b:"
                }
            },
            DynamicRule(Regex("^Toți \\((\\d+)\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Toți ($n)"
                    AppLanguage.ITALIAN -> "Tutti ($n)"
                    AppLanguage.GERMAN -> "Alle ($n)"
                    else -> "All ($n)"
                }
            },

            // TIC 141913165 & 167418703 & Xilon Discovery Components & Screen
            DynamicRule(Regex("^Fază: (.+?) • Flux: (.+?) • (.+)$")) { m, l ->
                val ph = m.groupValues[1]
                val fl = m.groupValues[2]
                val d = m.groupValues[3]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Fase: $ph • Flusso: $fl • $d"
                    AppLanguage.GERMAN -> "Phase: $ph • Fluss: $fl • $d"
                    else -> "Phase: $ph • Flux: $fl • $d"
                }
            },
            DynamicRule(Regex("^Nu există curbă de lumină încărcată local pentru TIC (\\d+) \\(starea arhivei MAST este necunoscută offline\\)\\.$")) { m, l ->
                val tic = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Nessuna curva di luce caricata localmente per TIC $tic (stato archivio MAST sconosciuto offline)."
                    AppLanguage.GERMAN -> "Keine lokal geladene Lichtkurve für TIC $tic (MAST-Archivstatus offline unbekannt)."
                    else -> "No locally loaded light curve for TIC $tic (MAST archive status unknown offline)."
                }
            },
            DynamicRule(Regex("^Nu există curbă de lumină încărcată local pentru TIC (\\d+) \\(stare arhivă MAST necunoscută offline\\)\\.$")) { m, l ->
                val tic = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Nessuna curva di luce caricata localmente per TIC $tic (stato archivio MAST sconosciuto offline)."
                    AppLanguage.GERMAN -> "Keine lokal geladene Lichtkurve für TIC $tic (MAST-Archivstatus offline unbekannt)."
                    else -> "No locally loaded light curve for TIC $tic (MAST archive status unknown offline)."
                }
            },
            DynamicRule(Regex("^Model \\((.+?) ppm\\)$")) { m, l ->
                val p = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Model ($p ppm)"
                    AppLanguage.ITALIAN -> "Modello ($p ppm)"
                    AppLanguage.GERMAN -> "Modell ($p ppm)"
                    else -> "Model ($p ppm)"
                }
            },
            DynamicRule(Regex("^PARAMETRI DERIVAȚI \\(CHEN & KIPPING 2017\\) • (.+)$")) { m, l ->
                val arch = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "PARAMETRI DERIVAȚI (CHEN & KIPPING 2017) • $arch"
                    AppLanguage.ITALIAN -> "PARAMETRI DERIVATI (CHEN & KIPPING 2017) • $arch"
                    AppLanguage.GERMAN -> "ABGELEITETE PARAMETER (CHEN & KIPPING 2017) • $arch"
                    else -> "DERIVED PARAMETERS (CHEN & KIPPING 2017) • $arch"
                }
            },
            DynamicRule(Regex("^SCANER AUTOMAT DIP-URI: (.+)$")) { m, l ->
                val v = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "SCANER AUTOMAT DIP-URI: $v"
                    AppLanguage.ITALIAN -> "SCANNER AUTOMATICO DIP: $v"
                    AppLanguage.GERMAN -> "AUTOMATISCHER DIP-SCANNER: $v"
                    else -> "AUTOMATED DIP SCANNER: $v"
                }
            },
            DynamicRule(Regex("^Sec\\. Eclipse: (.+)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Eclipsă Sec.: $v"
                    AppLanguage.ITALIAN -> "Eclissi Sec.: $v"
                    AppLanguage.GERMAN -> "Sek.-Finsternis: $v"
                    else -> "Sec. Eclipse: $v"
                }
            },
            DynamicRule(Regex("^Coordonate ICRS \\(RA/Dec\\): N/A \\(indisponibile în cataloagele interogate pentru TIC (\\d+)\\)$")) { m, l ->
                val tic = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Coordinate ICRS (RA/Dec): N/D (non disponibili nei cataloghi interrogati per TIC $tic)"
                    AppLanguage.GERMAN -> "ICRS-Koordinaten (RA/Dec): k. A. (in abgefragten Katalogen für TIC $tic nicht verfügbar)"
                    else -> "ICRS Coordinates (RA/Dec): N/A (unavailable in queried catalogs for TIC $tic)"
                }
            },
            DynamicRule(Regex("^Evaluare TIC (.+)$")) { m, l ->
                val tic = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Evaluare TIC $tic"
                    AppLanguage.ITALIAN -> "Valutazione TIC $tic"
                    AppLanguage.GERMAN -> "Bewertung TIC $tic"
                    else -> "TIC $tic Assessment"
                }
            },
            DynamicRule(Regex("^Groq / Mistral AI sintetizează dosarul fotometric pentru TIC (.+?)\\.\\.\\.$")) { m, l ->
                val tic = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Groq / Mistral AI sta sintetizzando il dossier fotometrico per TIC $tic..."
                    AppLanguage.GERMAN -> "Groq / Mistral AI fasst das photometrische Dossier für TIC $tic zusammen..."
                    else -> "Groq / Mistral AI is synthesizing the photometric dossier for TIC $tic..."
                }
            },
            DynamicRule(Regex("^DIALOG ASTROFIZIC \\(TIC (.+)\\)$")) { m, l ->
                val tic = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "DIALOGO ASTROFISICO (TIC $tic)"
                    AppLanguage.GERMAN -> "ASTROPHYSIKALISCHER DIALOG (TIC $tic)"
                    else -> "ASTROPHYSICAL DIALOG (TIC $tic)"
                }
            },
            DynamicRule(Regex("^(\\d+) mesaje$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "$n mesaje"
                    AppLanguage.ITALIAN -> "$n messaggi"
                    AppLanguage.GERMAN -> "$n Nachrichten"
                    else -> "$n messages"
                }
            },
            DynamicRule(Regex("^Pune o întrebare despre parametrii fizici ai TIC (.+?) sau alege un subiect rapid:$")) { m, l ->
                val tic = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Fai una domanda sui parametri fisici di TIC $tic oppure scegli un argomento rapido:"
                    AppLanguage.GERMAN -> "Stellen Sie eine Frage zu den physikalischen Parametern von TIC $tic oder wählen Sie ein Schnellthema:"
                    else -> "Ask a question about the physical parameters of TIC $tic or pick a quick topic:"
                }
            },
            DynamicRule(Regex("^Conversație \\((\\d+)\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Conversație ($n)"
                    AppLanguage.ITALIAN -> "Conversazione ($n)"
                    AppLanguage.GERMAN -> "Unterhaltung ($n)"
                    else -> "Conversation ($n)"
                }
            },
            DynamicRule(Regex("^Nu există încă o evaluare generată pentru TIC (.+)\\.$")) { m, l ->
                val tic = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Nessuna valutazione ancora generata per TIC $tic."
                    AppLanguage.GERMAN -> "Noch keine Bewertung für TIC $tic erstellt."
                    else -> "No assessment generated yet for TIC $tic."
                }
            },
            DynamicRule(Regex("^Începe dialogul cu astrofizicianul Groq / Mistral pentru TIC (.+)\\.$")) { m, l ->
                val tic = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Avvia il dialogo con l'astrofisico Groq / Mistral per TIC $tic."
                    AppLanguage.GERMAN -> "Starten Sie den Dialog mit dem Groq / Mistral-Astrophysiker für TIC $tic."
                    else -> "Start dialog with the Groq / Mistral astrophysicist for TIC $tic."
                }
            },
            DynamicRule(Regex("^(\\d+) partiții • (.+?) ms$")) { m, l ->
                val p = m.groupValues[1]
                val ms = m.groupValues[2]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "$p partizioni • $ms ms"
                    AppLanguage.GERMAN -> "$p Partitionen • $ms ms"
                    else -> "$p partitions • $ms ms"
                }
            },
            DynamicRule(Regex("^🪐 TIC FĂRĂ TOI \\((\\d+)\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "🪐 TIC SENZA TOI ($n)"
                    AppLanguage.GERMAN -> "🪐 TIC OHNE TOI ($n)"
                    else -> "🪐 TIC WITHOUT TOI ($n)"
                }
            },
            DynamicRule(Regex("^Descoperirea TIC (.+?) a fost salvată în Room DB!$")) { m, l ->
                val tic = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Scoperta TIC $tic salvata in Room DB!"
                    AppLanguage.GERMAN -> "Entdeckung TIC $tic in Room DB gespeichert!"
                    else -> "Discovery TIC $tic saved to Room DB!"
                }
            },
            DynamicRule(Regex("^Semnal nou recepționat: (.+)$")) { m, l ->
                val name = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Nuovo segnale ricevuto: $name"
                    AppLanguage.GERMAN -> "Neues Signal empfangen: $name"
                    else -> "New signal received: $name"
                }
            },
            DynamicRule(Regex("^Actualizează baza Room în fundal • (.+)$")) { m, l ->
                val st = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "Actualizează baza Room în fundal • $st"
                    AppLanguage.ITALIAN -> "Aggiorna il database Room in background • $st"
                    AppLanguage.GERMAN -> "Room-Datenbank im Hintergrund aktualisieren • $st"
                    else -> "Updates Room database in background • $st"
                }
            },
            DynamicRule(Regex("^Afișează următorii 15 candidați \\((\\d+) rămași\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Mostra i prossimi 15 candidati ($n rimanenti)"
                    AppLanguage.GERMAN -> "Nächste 15 Kandidaten anzeigen ($n verbleibend)"
                    else -> "Show next 15 candidates ($n remaining)"
                }
            },
            DynamicRule(Regex("^Tip estimat: (.+)$")) { m, l ->
                val t = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "Tip estimat: $t"
                    AppLanguage.ITALIAN -> "Tipo stimato: $t"
                    AppLanguage.GERMAN -> "Geschätzter Typ: $t"
                    else -> "Estimated type: $t"
                }
            },
            DynamicRule(Regex("^De ce NU are TOI: (.+)$")) { m, l ->
                val r = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "De ce NU are TOI: $r"
                    AppLanguage.ITALIAN -> "Perché NON ha TOI: $r"
                    AppLanguage.GERMAN -> "Warum kein TOI: $r"
                    else -> "Why NO TOI: $r"
                }
            },
            DynamicRule(Regex("^VEZI GRAFIC RECHARTS \\((.+)\\)$")) { m, l ->
                val inner = m.groupValues[1]
                    .replace("SIMETRIE", tr("SIMETRIE", l))
                when (l) {
                    AppLanguage.ROMANIAN -> "VEZI GRAFIC RECHARTS ($inner)"
                    AppLanguage.ITALIAN -> "VEDI GRAFICO RECHARTS ($inner)"
                    AppLanguage.GERMAN -> "RECHARTS-DIAGRAMM ANSEHEN ($inner)"
                    else -> "VIEW RECHARTS CHART ($inner)"
                }
            },
            DynamicRule(Regex("^Motiv științific: (.+)$")) { m, l ->
                val r = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "Motiv științific: $r"
                    AppLanguage.ITALIAN -> "Motivo scientifico: $r"
                    AppLanguage.GERMAN -> "Wissenschaftlicher Grund: $r"
                    else -> "Scientific rationale: $r"
                }
            },
            DynamicRule(Regex("^ARHIVA LOCALĂ ROOM DB \\((\\d+) SALVATE\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "ARCHIVIO LOCALE ROOM DB ($n SALVATE)"
                    AppLanguage.GERMAN -> "LOKALES ROOM-DB-ARCHIV ($n GESPEICHERT)"
                    else -> "LOCAL ROOM DB ARCHIVE ($n SAVED)"
                }
            },
            DynamicRule(Regex("^SCANARE FOTOMETRICĂ AUTONOMĂ: TIC (.+)$")) { m, l ->
                val tic = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "SCANSIONE FOTOMETRICA AUTONOMA: TIC $tic"
                    AppLanguage.GERMAN -> "AUTONOMER PHOTOMETRISCHER SCAN: TIC $tic"
                    else -> "AUTONOMOUS PHOTOMETRIC SCAN: TIC $tic"
                }
            },
            DynamicRule(Regex("^Etapa (\\d+) din (\\d+)$")) { m, l ->
                val a = m.groupValues[1]
                val b = m.groupValues[2]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Fase $a di $b"
                    AppLanguage.GERMAN -> "Schritt $a von $b"
                    else -> "Stage $a of $b"
                }
            },
            DynamicRule(Regex("^Scor: (\\d+)%$")) { m, l ->
                val s = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Scor: $s%"
                    AppLanguage.ITALIAN -> "Punteggio: $s%"
                    AppLanguage.GERMAN -> "Score: $s%"
                    else -> "Score: $s%"
                }
            },
            DynamicRule(Regex("^🎯 CALIBRARE PE PLANETĂ CONFIRMATĂ NASA \\((.+)\\)$")) { m, l ->
                val name = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "🎯 CALIBRAZIONE SU PIANETA CONFERMATO NASA ($name)"
                    AppLanguage.GERMAN -> "🎯 KALIBRIERUNG AUF NASA-BESTÄTIGTEN PLANETEN ($name)"
                    else -> "🎯 CALIBRATION ON NASA CONFIRMED PLANET ($name)"
                }
            },
            DynamicRule(Regex("^Dispoziție oficială: (.+?) • Descoperire: (.+)$")) { m, l ->
                val d = tr(m.groupValues[1], l)
                val f = m.groupValues[2]
                when (l) {
                    AppLanguage.ROMANIAN -> "Dispoziție oficială: $d • Descoperire: $f"
                    AppLanguage.ITALIAN -> "Disposizione ufficiale: $d • Scoperta: $f"
                    AppLanguage.GERMAN -> "Offizielle Einstufung: $d • Entdeckung: $f"
                    else -> "Official Disposition: $d • Discovery: $f"
                }
            },
            DynamicRule(Regex("^Dispoziție oficială: (.+?) • Catalogat ca (.+)$")) { m, l ->
                val d = tr(m.groupValues[1], l)
                val c = m.groupValues[2]
                when (l) {
                    AppLanguage.ROMANIAN -> "Dispoziție oficială: $d • Catalogat ca $c"
                    AppLanguage.ITALIAN -> "Disposizione ufficiale: $d • Catalogato come $c"
                    AppLanguage.GERMAN -> "Offizielle Einstufung: $d • Katalogisiert als $c"
                    else -> "Official Disposition: $d • Cataloged as $c"
                }
            },
            DynamicRule(Regex("^GPS \\((.+)\\)$")) { m, _ ->
                val c = m.groupValues[1]
                "GPS ($c)"
            },
            // Render persisted worker status in the current locale, including runs saved before a language switch.
            DynamicRule(Regex("""^SUCCESS \(\+(\d+) noi ținte reale\)$""")) { m, l ->
                val count = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Sincronizare reușită · ținte noi: $count"
                    AppLanguage.ITALIAN -> "Sincronizzazione riuscita · nuovi obiettivi: $count"
                    AppLanguage.GERMAN -> "Synchronisierung erfolgreich · neue Ziele: $count"
                    else -> "Synchronization succeeded · new targets: $count"
                }
            },
            DynamicRule(Regex("""^STANDBY \(Programat la (\d+)h\)$""")) { m, l ->
                val hours = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "În așteptare · programat la fiecare $hours h"
                    AppLanguage.ITALIAN -> "In attesa · programmato ogni $hours h"
                    AppLanguage.GERMAN -> "Bereit · alle $hours h geplant"
                    else -> "Standby · scheduled every $hours h"
                }
            },
            DynamicRule(Regex("""^(ERROR|DEGRADED) \(TAP: (.*?); VizieR: (.*)\)$""", RegexOption.DOT_MATCHES_ALL)) { m, l ->
                val head = if (m.groupValues[1] == "ERROR") when (l) {
                    AppLanguage.ROMANIAN -> "Sincronizare nereușită"
                    AppLanguage.ITALIAN -> "Sincronizzazione non riuscita"
                    AppLanguage.GERMAN -> "Synchronisierung fehlgeschlagen"
                    else -> "Synchronization failed"
                } else when (l) {
                    AppLanguage.ROMANIAN -> "Sincronizare parțială"
                    AppLanguage.ITALIAN -> "Sincronizzazione parziale"
                    AppLanguage.GERMAN -> "Teilweise Synchronisierung"
                    else -> "Partial synchronization"
                }
                // Provider diagnostics are literal evidence; translate our status, not their payload.
                "$head (TAP: ${m.groupValues[2]}; VizieR: ${m.groupValues[3]})"
            },
            DynamicRule(Regex("""^(FAILED|NETWORK_ERROR):\s*(.*)$""", RegexOption.DOT_MATCHES_ALL)) { m, l ->
                val head = if (m.groupValues[1] == "NETWORK_ERROR") when (l) {
                    AppLanguage.ROMANIAN -> "Eroare de rețea"
                    AppLanguage.ITALIAN -> "Errore di rete"
                    AppLanguage.GERMAN -> "Netzwerkfehler"
                    else -> "Network error"
                } else when (l) {
                    AppLanguage.ROMANIAN -> "Analiză nereușită"
                    AppLanguage.ITALIAN -> "Analisi non riuscita"
                    AppLanguage.GERMAN -> "Analyse fehlgeschlagen"
                    else -> "Analysis failed"
                }
                val detail = m.groupValues[2]
                if (detail.isBlank() || detail == "null") head
                else if (detail == "Archive unreachable") "$head: ${tr(detail, l)}"
                else "$head: $detail"
            },
            DynamicRule(Regex("^Imediat: (.+)$")) { m, l ->
                val st = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "Imediat: $st"
                    AppLanguage.ITALIAN -> "Immediato: $st"
                    AppLanguage.GERMAN -> "Sofort: $st"
                    else -> "Immediate: $st"
                }
            },
            DynamicRule(Regex("^Periodic: (.+?) • Imediat: (.+)$")) { m, l ->
                val per = tr(m.groupValues[1], l)
                val imm = tr(m.groupValues[2], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "Periodic: $per • Imediat: $imm"
                    AppLanguage.ITALIAN -> "Periodico: $per • Immediato: $imm"
                    AppLanguage.GERMAN -> "Periodisch: $per • Sofort: $imm"
                    else -> "Periodic: $per • Immediate: $imm"
                }
            },
            DynamicRule(Regex("^OUT_OF_DOMAIN: z=(.+?) depășește domeniul recombinării CMB \\(z ≤ 1100\\); evaluat în modelul simplificat, fără validare fizică la energii pre-recombinare\\.$")) { m, l ->
                val z = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "OUT_OF_DOMAIN: z=$z supera il dominio di ricombinazione CMB (z ≤ 1100); valutato con il modello semplificato, senza validazione fisica prima della ricombinazione."
                    AppLanguage.GERMAN -> "OUT_OF_DOMAIN: z=$z überschreitet den CMB-Rekombinationsbereich (z ≤ 1100); im vereinfachten Modell ohne physikalische Validierung vor der Rekombination berechnet."
                    else -> "OUT_OF_DOMAIN: z=$z exceeds the CMB recombination domain (z ≤ 1100); evaluated with the simplified model, without physical validation before recombination."
                }
            },
            DynamicRule(Regex("^Parametri fizici invalizi: Rp=(.+?), R\\*=(.+?), Teq=(.+?), J=(.+?), Mp=(.+)$")) { m, l ->
                val rp = m.groupValues[1]
                val rs = m.groupValues[2]
                val teq = m.groupValues[3]
                val j = m.groupValues[4]
                val mp = m.groupValues[5]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Parametri fisici non validi: Rp=$rp, R*=$rs, Teq=$teq, J=$j, Mp=$mp"
                    AppLanguage.GERMAN -> "Ungültige physikalische Parameter: Rp=$rp, R*=$rs, Teq=$teq, J=$j, Mp=$mp"
                    else -> "Invalid physical parameters: Rp=$rp, R*=$rs, Teq=$teq, J=$j, Mp=$mp"
                }
            },
            DynamicRule(Regex("^Proveniență masă: (.+)$")) { m, l ->
                val prov = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "Proveniență masă: $prov"
                    AppLanguage.ITALIAN -> "Provenienza massa: $prov"
                    AppLanguage.GERMAN -> "Massenherkunft: $prov"
                    else -> "Mass provenance: $prov"
                }
            },
            DynamicRule(Regex("^(ESTIMAT_M_R|MASA_MINIMA_MSINI|MASURATA) \\((.+)\\)$")) { m, l ->
                val tag = m.groupValues[1]
                val detail = m.groupValues[2]
                val label = when (tag) {
                    "ESTIMAT_M_R" -> when (l) {
                        AppLanguage.ROMANIAN -> "ESTIMAT_M_R"
                        AppLanguage.ITALIAN -> "STIMATO_M_R"
                        AppLanguage.GERMAN -> "GESCHÄTZT_M_R"
                        else -> "ESTIMATED_M_R"
                    }
                    "MASA_MINIMA_MSINI" -> when (l) {
                        AppLanguage.ROMANIAN -> "MASA_MINIMA_MSINI"
                        AppLanguage.ITALIAN -> "MASSA_MINIMA_MSINI"
                        AppLanguage.GERMAN -> "MINDESTMASSE_MSINI"
                        else -> "MINIMUM_MASS_MSINI"
                    }
                    else -> when (l) {
                        AppLanguage.ROMANIAN -> "MASURATA"
                        AppLanguage.ITALIAN -> "MISURATA"
                        AppLanguage.GERMAN -> "GEMESSEN"
                        else -> "MEASURED"
                    }
                }
                "$label ($detail)"
            },
            DynamicRule(Regex("^μ scenariu = (.+?) amu$")) { m, l ->
                val mu = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "μ scenario = $mu amu"
                    AppLanguage.GERMAN -> "Szenario-μ = $mu amu"
                    else -> "Scenario μ = $mu amu"
                }
            },
            DynamicRule(Regex("^ATENȚIE H/Rp=(.+?) \\(≥ 0\\.10\\): aproximația atmosferei subțiri \\(2·Rp·H/R\\*²\\) își pierde acuratețea pentru atmosfere foarte extinse\\.$")) { m, l ->
                val ratio = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "ATTENZIONE H/Rp=$ratio (≥ 0.10): l'approssimazione di atmosfera sottile (2·Rp·H/R*²) perde accuratezza per atmosfere molto estese."
                    AppLanguage.GERMAN -> "ACHTUNG H/Rp=$ratio (≥ 0.10): Die Dünnschichtnäherung (2·Rp·H/R*²) verliert bei stark ausgedehnten Atmosphären an Genauigkeit."
                    else -> "WARNING H/Rp=$ratio (≥ 0.10): the thin-atmosphere approximation (2·Rp·H/R*²) loses accuracy for heavily extended atmospheres."
                }
            },
            DynamicRule(Regex("^(\\d+) fără adâncime$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "$n senza profondità"
                    AppLanguage.GERMAN -> "$n ohne Tiefe"
                    else -> "$n missing depth"
                }
            }
        )
    }
}
