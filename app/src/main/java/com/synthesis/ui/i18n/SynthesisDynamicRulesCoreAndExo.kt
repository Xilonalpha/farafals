package com.synthesis.ui.i18n

/**
 * Parameterized dynamic UI string rules (Core, Billing, Investigations, Exoplanets, AR Sky, SmartScope, DeepHunt, Astro Modules).
 */
internal object SynthesisDynamicRulesCoreAndExo {

    private fun tr(s: String, l: AppLanguage): String = SynthesisTranslator.translate(s, l)

    val rules: List<DynamicRule> by lazy {
        listOf(
            // HomeScreen & Navigation status
            DynamicRule(Regex("^(\\d+) Module Active$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "$n Module Active"
                    AppLanguage.ITALIAN -> "$n Moduli Attivi"
                    AppLanguage.GERMAN -> "$n Aktive Module"
                    else -> "$n Active Modules"
                }
            },
            DynamicRule(Regex("^(\\d+)/(\\d+) Online$")) { m, l ->
                val a = m.groupValues[1]
                val b = m.groupValues[2]
                when (l) {
                    AppLanguage.ITALIAN -> "$a/$b Online"
                    else -> "$a/$b Online"
                }
            },
            DynamicRule(Regex("^(\\d+) Surse API$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "$n Surse API"
                    AppLanguage.ITALIAN -> "$n Fonti API"
                    AppLanguage.GERMAN -> "$n API-Quellen"
                    else -> "$n API Sources"
                }
            },
            DynamicRule(Regex("^PROIECTE & INVESTIGAȚII \\((\\d+)\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "PROIECTE & INVESTIGAȚII ($n)"
                    AppLanguage.ITALIAN -> "PROGETTI & INDAGINI ($n)"
                    AppLanguage.GERMAN -> "PROJEKTE & UNTERSUCHUNGEN ($n)"
                    else -> "PROJECTS & INVESTIGATIONS ($n)"
                }
            },
            DynamicRule(Regex("^Arhivă \\((\\d+)\\) →$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Arhivă ($n) →"
                    AppLanguage.ITALIAN -> "Archivio ($n) →"
                    AppLanguage.GERMAN -> "Archiv ($n) →"
                    else -> "Archive ($n) →"
                }
            },

            // LockScreenPaywall (combined multi-clause rules BEFORE standalone rules)
            DynamicRule(Regex("^Echivalentul a (.+?) / lună\\. Include (.+?) probă gratuită prin Google Play pentru conturile eligibile\\.$")) { m, l ->
                val eq = m.groupValues[1]
                val trial = tr(m.groupValues[2], l)
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Equivalente a $eq / mese. Include $trial di prova gratuita tramite Google Play per gli account idonei."
                    AppLanguage.GERMAN -> "Entspricht $eq / Monat. Enthält $trial kostenlose Testphase über Google Play für berechtigte Konten."
                    else -> "Equivalent to $eq / month. Includes $trial free trial via Google Play for eligible accounts."
                }
            },
            DynamicRule(Regex("^Echivalentul a (.+?) / lună\\. Detaliile de reînnoire sunt confirmate în fereastra Google Play\\.$")) { m, l ->
                val eq = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Equivalente a $eq / mese. I dettagli di rinnovo vengono confermati nella finestra di Google Play."
                    AppLanguage.GERMAN -> "Entspricht $eq / Monat. Verlängerungsdetails werden im Google Play-Fenster bestätigt."
                    else -> "Equivalent to $eq / month. Renewal details are confirmed in the Google Play dialog."
                }
            },
            DynamicRule(Regex("^Acces complet anual prin Google Play\\. Include (.+?) probă gratuită prin Google Play pentru conturile eligibile\\.$")) { m, l ->
                val trial = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Accesso annuale completo tramite Google Play. Include $trial di prova gratuita tramite Google Play per gli account idonei."
                    AppLanguage.GERMAN -> "Voller Jahreszugriff über Google Play. Enthält $trial kostenlose Testphase über Google Play für berechtigte Konten."
                    else -> "Full annual access via Google Play. Includes $trial free trial via Google Play for eligible accounts."
                }
            },
            DynamicRule(Regex("^Acces complet anual prin Google Play\\. Detaliile de reînnoire sunt confirmate în fereastra Google Play\\.$")) { _, l ->
                when (l) {
                    AppLanguage.ROMANIAN -> "Acces complet anual prin Google Play. Detaliile de reînnoire sunt confirmate în fereastra Google Play."
                    AppLanguage.ITALIAN -> "Accesso annuale completo tramite Google Play. I dettagli di rinnovo vengono confermati nella finestra di Google Play."
                    AppLanguage.GERMAN -> "Voller Jahreszugriff über Google Play. Verlängerungsdetails werden im Google Play-Fenster bestätigt."
                    else -> "Full annual access via Google Play. Renewal details are confirmed in the Google Play dialog."
                }
            },
            DynamicRule(Regex("^Include (.+?) probă gratuită prin Google Play pentru conturile eligibile, apoi (.+?) / lună\\.$")) { m, l ->
                val trial = tr(m.groupValues[1], l)
                val price = m.groupValues[2]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Include $trial di prova gratuita tramite Google Play per gli account idonei, poi $price / mese."
                    AppLanguage.GERMAN -> "Enthält $trial kostenlose Testphase über Google Play für berechtigte Konten, danach $price / Monat."
                    else -> "Includes $trial free trial via Google Play for eligible accounts, then $price / month."
                }
            },
            DynamicRule(Regex("^RECOMANDAT • -(\\d+)%$")) { m, l ->
                val pct = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "RECOMANDAT • -$pct%"
                    AppLanguage.ITALIAN -> "CONSIGLIATO • -$pct%"
                    AppLanguage.GERMAN -> "EMPFOHLEN • -$pct%"
                    else -> "RECOMMENDED • -$pct%"
                }
            },
            DynamicRule(Regex("^Probă Pro: (\\d+) (zi rămasă|zile rămase)$")) { m, l ->
                val n = m.groupValues[1].toIntOrNull() ?: 1
                when (l) {
                    AppLanguage.ROMANIAN -> "Probă Pro: $n ${if (n == 1) "zi rămasă" else "zile rămase"}"
                    AppLanguage.ITALIAN -> "Prova Pro: $n ${if (n == 1) "giorno rimasto" else "giorni rimasti"}"
                    AppLanguage.GERMAN -> "Pro-Testphase: noch $n ${if (n == 1) "Tag" else "Tage"}"
                    else -> "Pro Trial: $n ${if (n == 1) "day left" else "days left"}"
                }
            },
            DynamicRule(Regex("^PROBĂ PRO ACTIVĂ • (\\d+) (ZI RĂMASĂ|ZILE RĂMASE)$")) { m, l ->
                val n = m.groupValues[1].toIntOrNull() ?: 1
                when (l) {
                    AppLanguage.ROMANIAN -> "PROBĂ PRO ACTIVĂ • $n ${if (n == 1) "ZI RĂMASĂ" else "ZILE RĂMASE"}"
                    AppLanguage.ITALIAN -> "PROVA PRO ATTIVA • $n ${if (n == 1) "GIORNO RIMASTO" else "GIORNI RIMASTI"}"
                    AppLanguage.GERMAN -> "PRO-TESTPHASE AKTIV • NOCH $n ${if (n == 1) "TAG" else "TAGE"}"
                    else -> "PRO TRIAL ACTIVE • $n ${if (n == 1) "DAY LEFT" else "DAYS LEFT"}"
                }
            },
            DynamicRule(Regex("^PRO TRIAL: (\\d+)z$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "PRO TRIAL: ${n}z"
                    AppLanguage.ITALIAN -> "PROVA PRO: ${n}g"
                    AppLanguage.GERMAN -> "PRO-TEST: ${n}T"
                    else -> "PRO TRIAL: ${n}d"
                }
            },
            DynamicRule(Regex("^PRO TRIAL: (\\d+)(h|m)$")) { m, l ->
                val n = m.groupValues[1]
                val u = m.groupValues[2]
                when (l) {
                    AppLanguage.ROMANIAN -> "PRO TRIAL: $n$u"
                    AppLanguage.ITALIAN -> "PROVA PRO: $n$u"
                    AppLanguage.GERMAN -> "PRO-TEST: $n$u"
                    else -> "PRO TRIAL: $n$u"
                }
            },
            DynamicRule(Regex("^Deblochează (.+)$")) { m, l ->
                val feat = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "Deblochează $feat"
                    AppLanguage.ITALIAN -> "Sblocca $feat"
                    AppLanguage.GERMAN -> "$feat freischalten"
                    else -> "Unlock $feat"
                }
            },
            DynamicRule(Regex("^ACTIVEAZĂ ANUAL \\((.+)\\)$")) { m, l ->
                val p = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "ACTIVEAZĂ ANUAL ($p)"
                    AppLanguage.ITALIAN -> "ATTIVA ANNUALE ($p)"
                    AppLanguage.GERMAN -> "JAHRESABO AKTIVIEREN ($p)"
                    else -> "ACTIVATE ANNUAL ($p)"
                }
            },
            DynamicRule(Regex("^ACTIVEAZĂ LUNAR \\((.+)\\)$")) { m, l ->
                val p = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "ACTIVEAZĂ LUNAR ($p)"
                    AppLanguage.ITALIAN -> "ATTIVA MENSILE ($p)"
                    AppLanguage.GERMAN -> "MONATSABO AKTIVIEREN ($p)"
                    else -> "ACTIVATE MONTHLY ($p)"
                }
            },
            DynamicRule(Regex("^(.+) / an$")) { m, l ->
                val p = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "$p / an"
                    AppLanguage.ITALIAN -> "$p / anno"
                    AppLanguage.GERMAN -> "$p / Jahr"
                    else -> "$p / year"
                }
            },
            DynamicRule(Regex("^(.+) / lună$")) { m, l ->
                val p = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "$p / lună"
                    AppLanguage.ITALIAN -> "$p / mese"
                    AppLanguage.GERMAN -> "$p / Monat"
                    else -> "$p / month"
                }
            },
            DynamicRule(Regex("^Abonament activat cu succes! Comanda: (.+)$")) { m, l ->
                val id = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Abonament activat cu succes! Comanda: $id"
                    AppLanguage.ITALIAN -> "Abbonamento attivato con successo! Ordine: $id"
                    AppLanguage.GERMAN -> "Abonnement erfolgreich aktiviert! Bestellung: $id"
                    else -> "Subscription activated successfully! Order: $id"
                }
            },
            DynamicRule(Regex("^Eroare Google Play: (.+)$")) { m, l ->
                val err = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Eroare Google Play: $err"
                    AppLanguage.ITALIAN -> "Errore Google Play: $err"
                    AppLanguage.GERMAN -> "Google Play-Fehler: $err"
                    else -> "Google Play error: $err"
                }
            },

            // API Keys Settings Dialog
            DynamicRule(Regex("^Fiecare utilizator își introduce propriile chei API \\(salvate exclusiv local pe telefon, fără chei hardcodate în aplicație\\)\\. Status: (\\d+)/3 chei configurate local \\(neverificate extern\\)\\.$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Ogni utente inserisce le proprie chiavi API (salvate solo localmente sul dispositivo, nessuna chiave incorporata). Stato: $n/3 chiavi configurate localmente (non verificate esternamente)."
                    AppLanguage.GERMAN -> "Jeder Nutzer gibt seine eigenen API-Schlüssel ein (ausschließlich lokal auf dem Gerät gespeichert, keine fest codierten Schlüssel). Status: $n/3 lokal konfigurierte Schlüssel (extern ungeprüft)."
                    else -> "Each user enters their own API keys (stored locally on the device only, with no hardcoded keys in the app). Status: $n/3 locally configured keys (not externally verified)."
                }
            },
            DynamicRule(Regex("^Fiecare utilizator își introduce propriile chei API \\(salvate exclusiv local pe telefon, fără chei hardcodate în aplicație\\)\\. Status: (\\d+)/3 chei active\\.$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Ogni utente inserisce le proprie chiavi API (salvate solo localmente sul dispositivo, nessuna chiave incorporata). Stato: $n/3 chiavi attive."
                    AppLanguage.GERMAN -> "Jeder Nutzer gibt seine eigenen API-Schlüssel ein (ausschließlich lokal auf dem Gerät gespeichert, keine fest codierten Schlüssel). Status: $n/3 aktive Schlüssel."
                    else -> "Each user enters their own API keys (stored locally on the device only, with no hardcoded keys in the app). Status: $n/3 active keys."
                }
            },

            // Investigations, Anomalies, Hypotheses, Discoveries
            DynamicRule(Regex("^DATA SOURCE STATUS \\((\\d+/\\d+)\\)$")) { m, l ->
                val r = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "STATUS SURSE DE DATE ($r)"
                    AppLanguage.ITALIAN -> "STATO FONTI DATI ($r)"
                    AppLanguage.GERMAN -> "DATENQUELLENSTATUS ($r)"
                    else -> "DATA SOURCE STATUS ($r)"
                }
            },
            DynamicRule(Regex("^OBSERVATIONS \\((\\d+)\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "OBSERVAȚII ($n)"
                    AppLanguage.ITALIAN -> "OSSERVAZIONI ($n)"
                    AppLanguage.GERMAN -> "BEOBACHTUNGEN ($n)"
                    else -> "OBSERVATIONS ($n)"
                }
            },
            DynamicRule(Regex("^ANOMALIES \\((\\d+)\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "ANOMALII ($n)"
                    AppLanguage.ITALIAN -> "ANOMALIE ($n)"
                    AppLanguage.GERMAN -> "ANOMALIEN ($n)"
                    else -> "ANOMALIES ($n)"
                }
            },
            DynamicRule(Regex("^Deschide (.+)$")) { m, l ->
                val name = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "Deschide $name"
                    AppLanguage.ITALIAN -> "Apri $name"
                    AppLanguage.GERMAN -> "$name öffnen"
                    else -> "Open $name"
                }
            },
            DynamicRule(Regex("^ANOMALY #(.+)$")) { m, l ->
                val id = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "ANOMALIE #$id"
                    AppLanguage.ITALIAN -> "ANOMALIA #$id"
                    AppLanguage.GERMAN -> "ANOMALIE #$id"
                    else -> "ANOMALY #$id"
                }
            },
            DynamicRule(Regex("^SCOR ANOMALIE \\(0-100\\): (.+)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "SCOR ANOMALIE (0-100): $v"
                    AppLanguage.ITALIAN -> "PUNTEGGIO ANOMALIA (0-100): $v"
                    AppLanguage.GERMAN -> "ANOMALIE-WERT (0-100): $v"
                    else -> "ANOMALY SCORE (0-100): $v"
                }
            },
            DynamicRule(Regex("^Scor Anomalie: (.+)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Scor Anomalie: $v"
                    AppLanguage.ITALIAN -> "Punteggio Anomalia: $v"
                    AppLanguage.GERMAN -> "Anomalie-Wert: $v"
                    else -> "Anomaly Score: $v"
                }
            },
            DynamicRule(Regex("^Anomaly Score: (.+)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Scor Anomalie: $v"
                    AppLanguage.ITALIAN -> "Punteggio Anomalia: $v"
                    AppLanguage.GERMAN -> "Anomalie-Wert: $v"
                    else -> "Anomaly Score: $v"
                }
            },
            DynamicRule(Regex("^Expected: (.+) \\| Observed: (.+)$")) { m, l ->
                val e = m.groupValues[1]
                val o = m.groupValues[2]
                when (l) {
                    AppLanguage.ROMANIAN -> "Așteptat: $e | Observat: $o"
                    AppLanguage.ITALIAN -> "Atteso: $e | Osservato: $o"
                    AppLanguage.GERMAN -> "Erwartet: $e | Beobachtet: $o"
                    else -> "Expected: $e | Observed: $o"
                }
            },
            DynamicRule(Regex("^Deviation: (.+)%$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Deviație: $v%"
                    AppLanguage.ITALIAN -> "Deviazione: $v%"
                    AppLanguage.GERMAN -> "Abweichung: $v%"
                    else -> "Deviation: $v%"
                }
            },
            DynamicRule(Regex("^Uncertainty: ±(.+)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Incertitudine: ±$v"
                    AppLanguage.ITALIAN -> "Incertezza: ±$v"
                    AppLanguage.GERMAN -> "Unsicherheit: ±$v"
                    else -> "Uncertainty: ±$v"
                }
            },
            DynamicRule(Regex("^Dovezi: (.+)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Dovezi: $v"
                    AppLanguage.ITALIAN -> "Prove: $v"
                    AppLanguage.GERMAN -> "Belege: $v"
                    else -> "Evidence: $v"
                }
            },
            DynamicRule(Regex("^Evidence: (.+)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Dovezi: $v"
                    AppLanguage.ITALIAN -> "Prove: $v"
                    AppLanguage.GERMAN -> "Belege: $v"
                    else -> "Evidence: $v"
                }
            },
            DynamicRule(Regex("^Contradicții: (.+)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Contradicții: $v"
                    AppLanguage.ITALIAN -> "Contraddizioni: $v"
                    AppLanguage.GERMAN -> "Widersprüche: $v"
                    else -> "Contradictions: $v"
                }
            },
            DynamicRule(Regex("^Confidence: (.+)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Încredere: $v"
                    AppLanguage.ITALIAN -> "Affidabilità: $v"
                    AppLanguage.GERMAN -> "Konfidenz: $v"
                    else -> "Confidence: $v"
                }
            },
            DynamicRule(Regex("^Scor euristic: (.+)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Scor euristic: $v"
                    AppLanguage.ITALIAN -> "Punteggio euristico: $v"
                    AppLanguage.GERMAN -> "Heuristischer Score: $v"
                    else -> "Heuristic score: $v"
                }
            },
            DynamicRule(Regex("^Ascunde teste \\((\\d+)\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Ascunde teste ($n)"
                    AppLanguage.ITALIAN -> "Nascondi test ($n)"
                    AppLanguage.GERMAN -> "Tests ausblenden ($n)"
                    else -> "Hide tests ($n)"
                }
            },
            DynamicRule(Regex("^Teste discriminante \\((\\d+)\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Teste discriminante ($n)"
                    AppLanguage.ITALIAN -> "Test discriminanti ($n)"
                    AppLanguage.GERMAN -> "Diskriminierende Tests ($n)"
                    else -> "Discriminating tests ($n)"
                }
            },
            DynamicRule(Regex("^Rezultat așteptat: (.+)$")) { m, l ->
                val v = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "Rezultat așteptat: $v"
                    AppLanguage.ITALIAN -> "Risultato atteso: $v"
                    AppLanguage.GERMAN -> "Erwartetes Ergebnis: $v"
                    else -> "Expected outcome: $v"
                }
            },
            DynamicRule(Regex("^(\\d+) ipoteze evaluate prin scor euristic pe baza observațiilor$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "$n ipotesi valutate tramite punteggio euristico dalle osservazioni"
                    AppLanguage.GERMAN -> "$n Hypothesen per heuristische Bewertung aus Beobachtungen geprüft"
                    else -> "$n hypotheses evaluated via heuristic scoring from observations"
                }
            },
            DynamicRule(Regex("^(\\d+) descoperiri candidate ordonate după scor euristic \\(nevalidate\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "$n scoperte candidate ordinate per punteggio euristico (non validate)"
                    AppLanguage.GERMAN -> "$n Entdeckungskandidaten nach heuristischem Wert sortiert (unvalidiert)"
                    else -> "$n candidate discoveries ranked by heuristic score (unvalidated)"
                }
            },
            DynamicRule(Regex("^DOMAINS: (.+)$")) { m, l ->
                val doms = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "DOMENII: $doms"
                    AppLanguage.ITALIAN -> "DOMINI: $doms"
                    AppLanguage.GERMAN -> "DOMÄNEN: $doms"
                    else -> "DOMAINS: $doms"
                }
            },
            DynamicRule(Regex("^Status: (.+) • (\\d+) surse$")) { m, l ->
                val st = tr(m.groupValues[1], l)
                val n = m.groupValues[2]
                when (l) {
                    AppLanguage.ROMANIAN -> "Status: $st • $n surse"
                    AppLanguage.ITALIAN -> "Stato: $st • $n fonti"
                    AppLanguage.GERMAN -> "Status: $st • $n Quellen"
                    else -> "Status: $st • $n sources"
                }
            },
            DynamicRule(Regex("^Status: (.+)$")) { m, l ->
                val st = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "Status: $st"
                    AppLanguage.ITALIAN -> "Stato: $st"
                    AppLanguage.GERMAN -> "Status: $st"
                    else -> "Status: $st"
                }
            },

            // ExoplanetScreen
            DynamicRule(Regex("^Last Sync: (.+) • JPL Horizons & TAP$")) { m, l ->
                val d = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "Ultima sincr.: $d • JPL Horizons & TAP"
                    AppLanguage.ITALIAN -> "Ultima sincr.: $d • JPL Horizons & TAP"
                    AppLanguage.GERMAN -> "Letzte Synchr.: $d • JPL Horizons & TAP"
                    else -> "Last Sync: $d • JPL Horizons & TAP"
                }
            },
            DynamicRule(Regex("^(\\d+) candidates shown \\((\\d+) loaded\\)$")) { m, l ->
                val s = m.groupValues[1]
                val loaded = m.groupValues[2]
                when (l) {
                    AppLanguage.ROMANIAN -> "$s candidați afișați ($loaded încărcați)"
                    AppLanguage.ITALIAN -> "$s candidati mostrati ($loaded caricati)"
                    AppLanguage.GERMAN -> "$s Kandidaten angezeigt ($loaded geladen)"
                    else -> "$s candidates shown ($loaded loaded)"
                }
            },
            DynamicRule(Regex("^(\\d+) unvetted signals$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "$n semnale nevalidate"
                    AppLanguage.ITALIAN -> "$n segnali non validati"
                    AppLanguage.GERMAN -> "$n ungeprüfte Signale"
                    else -> "$n unvetted signals"
                }
            },
            DynamicRule(Regex("^Distance from Earth: (.+) parsecs \\(~(\\d+) light-years\\)$")) { m, l ->
                val pc = m.groupValues[1]
                val ly = m.groupValues[2]
                when (l) {
                    AppLanguage.ROMANIAN -> "Distanță de la Pământ: $pc parseci (~$ly ani-lumină)"
                    AppLanguage.ITALIAN -> "Distanza dalla Terra: $pc parsec (~$ly anni luce)"
                    AppLanguage.GERMAN -> "Entfernung von der Erde: $pc Parsec (~$ly Lichtjahre)"
                    else -> "Distance from Earth: $pc parsecs (~$ly light-years)"
                }
            },
            DynamicRule(Regex("^Host Star Teff: (.+?) \\(([^)]+(?:\\([^)]*\\))?)\\)$")) { m, l ->
                val teff = m.groupValues[1]
                val spec = translateSpectralType(m.groupValues[2], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "Teff Stea Gazdă: $teff ($spec)"
                    AppLanguage.ITALIAN -> "Teff Stella Ospite: $teff ($spec)"
                    AppLanguage.GERMAN -> "Mutterstern Teff: $teff ($spec)"
                    else -> "Host Star Teff: $teff ($spec)"
                }
            },
            DynamicRule(Regex("^Host Star Teff: (.+)$")) { m, l ->
                val rest = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Teff Stea Gazdă: $rest"
                    AppLanguage.ITALIAN -> "Teff Stella Ospite: $rest"
                    AppLanguage.GERMAN -> "Mutterstern Teff: $rest"
                    else -> "Host Star Teff: $rest"
                }
            },
            DynamicRule(Regex("^Transit Depth: (.+) ppm \\(dimming fraction: (.+)%\\)$")) { m, l ->
                val ppm = m.groupValues[1]
                val pct = m.groupValues[2]
                when (l) {
                    AppLanguage.ROMANIAN -> "Adâncime Tranzit: $ppm ppm (atenuare: $pct%)"
                    AppLanguage.ITALIAN -> "Profondità Transito: $ppm ppm (attenuazione: $pct%)"
                    AppLanguage.GERMAN -> "Transittiefe: $ppm ppm (Abschwächung: $pct%)"
                    else -> "Transit Depth: $ppm ppm (dimming fraction: $pct%)"
                }
            },
            DynamicRule(Regex("^Method: (.+)$")) { m, l ->
                val meth = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "Metodă: $meth"
                    AppLanguage.ITALIAN -> "Metodo: $meth"
                    AppLanguage.GERMAN -> "Methode: $meth"
                    else -> "Method: $meth"
                }
            },

            // AR Sky Camera & Components
            DynamicRule(Regex("^📍 Setează GPS sau locația manuală pentru orientare Alt/Az către (.+)$")) { m, l ->
                val target = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "📍 Imposta GPS o posizione manuale per puntamento Alt/Az verso $target"
                    AppLanguage.GERMAN -> "📍 GPS oder manuellen Standort für Alt/Az-Ausrichtung auf $target festlegen"
                    else -> "📍 Set GPS or manual location for Alt/Az pointing toward $target"
                }
            },
            DynamicRule(Regex("^📍 Locație observator setată: (.+)$")) { m, l ->
                val lbl = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "📍 Locație observator setată: $lbl"
                    AppLanguage.ITALIAN -> "📍 Posizione osservatorio impostata: $lbl"
                    AppLanguage.GERMAN -> "📍 Observatoriumsstandort festgelegt: $lbl"
                    else -> "📍 Observatory location set: $lbl"
                }
            },
            DynamicRule(Regex("^GoTo (.+?): (Stânga|Dreapta) (\\d+°) • Alt (-?\\d+°)$")) { m, l ->
                val target = m.groupValues[1]
                val dir = tr(m.groupValues[2], l)
                val daz = m.groupValues[3]
                val alt = m.groupValues[4]
                "GoTo $target: $dir $daz • Alt $alt"
            },
            DynamicRule(Regex("^Az (-?\\d+°) \\(([^)]+)\\) • Alt (-?\\d+°) \\((Vizibil|Sub Orizont)\\) • (.+)$")) { m, l ->
                val az = m.groupValues[1]
                val dir = m.groupValues[2]
                val alt = m.groupValues[3]
                val vis = tr(m.groupValues[4], l)
                val con = m.groupValues[5]
                "Az $az ($dir) • Alt $alt ($vis) • $con"
            },
            DynamicRule(Regex("^Constelația (.+?) • Setează locația 📍 pentru Alt/Az$")) { m, l ->
                val con = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Costellazione $con • Imposta posizione 📍 per Alt/Az"
                    AppLanguage.GERMAN -> "Sternbild $con • Standort 📍 für Alt/Az festlegen"
                    else -> "Constellation $con • Set location 📍 for Alt/Az"
                }
            },
            DynamicRule(Regex("^Biomarkeri: (.+)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Biomarkeri: $v"
                    AppLanguage.ITALIAN -> "Biomarcatori: $v"
                    AppLanguage.GERMAN -> "Biomarker: $v"
                    else -> "Biomarkers: $v"
                }
            },
            DynamicRule(Regex("^Alternativă Abiotică: (.+)$")) { m, l ->
                val v = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "Alternativă Abiotică: $v"
                    AppLanguage.ITALIAN -> "Alternativa Abiotica: $v"
                    AppLanguage.GERMAN -> "Abiotische Alternative: $v"
                    else -> "Abiotic Alternative: $v"
                }
            },
            DynamicRule(Regex("^⚡ Orientare către (.+?) \\(Az (.+?), Alt (.+?)\\)$")) { m, l ->
                val name = m.groupValues[1]
                val az = m.groupValues[2]
                val alt = m.groupValues[3]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "⚡ Puntamento verso $name (Az $az, Alt $alt)"
                    AppLanguage.GERMAN -> "⚡ Ausrichtung auf $name (Az $az, Alt $alt)"
                    else -> "⚡ Slewing toward $name (Az $az, Alt $alt)"
                }
            },
            DynamicRule(Regex("^⚠️ (.+?) este sub orizont \\(Alt (.+?)\\) — doar previzualizarea internă a fost orientată; comanda către montura fizică a fost blocată\\.$")) { m, l ->
                val name = m.groupValues[1]
                val alt = m.groupValues[2]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "⚠️ $name è sotto l'orizzonte (Alt $alt) — orientata solo l'anteprima interna; comando alla montatura fisica bloccato."
                    AppLanguage.GERMAN -> "⚠️ $name steht unter dem Horizont (Alt $alt) — nur interne Vorschau ausgerichtet; Befehl an physische Montierung blockiert."
                    else -> "⚠️ $name is below the horizon (Alt $alt) — internal preview oriented only; physical mount command blocked."
                }
            },
            DynamicRule(Regex("^Cameră frontală \\((.+)\\) — orientare opusă observatorului$")) { m, l ->
                val fov = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Fotocamera frontale ($fov) — orientamento opposto all'osservatore"
                    AppLanguage.GERMAN -> "Frontkamera ($fov) — entgegengesetzte Beobachterausrichtung"
                    else -> "Front camera ($fov) — opposite observer orientation"
                }
            },
            DynamicRule(Regex("^FOV calibrat Camera2 \\((.+)\\)$")) { m, l ->
                val fov = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "FOV calibrato Camera2 ($fov)"
                    AppLanguage.GERMAN -> "Kalibriertes Camera2-FOV ($fov)"
                    else -> "Camera2 calibrated FOV ($fov)"
                }
            },
            DynamicRule(Regex("^Eroare cameră: (.+)$")) { m, l ->
                val err = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Eroare cameră: $err"
                    AppLanguage.ITALIAN -> "Errore fotocamera: $err"
                    AppLanguage.GERMAN -> "Kamerafehler: $err"
                    else -> "Camera error: $err"
                }
            },
            DynamicRule(Regex("^Camera ocupată sau indisponibilă \\(cod (.+)\\)\\.$")) { m, l ->
                val code = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Fotocamera occupata o non disponibile (codice $code)."
                    AppLanguage.GERMAN -> "Kamera belegt oder nicht verfügbar (Code $code)."
                    else -> "Camera busy or unavailable (code $code)."
                }
            },
            DynamicRule(Regex("^Nu s-a putut porni camera: (.+)$")) { m, l ->
                val err = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Impossibile avviare la fotocamera: $err"
                    AppLanguage.GERMAN -> "Kamera konnte nicht gestartet werden: $err"
                    else -> "Could not start camera: $err"
                }
            },
            DynamicRule(Regex("^Activ \\(Live\\): (.+)$")) { m, l ->
                val loc = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Attivo (Live): $loc"
                    AppLanguage.GERMAN -> "Aktiv (Live): $loc"
                    else -> "Active (Live): $loc"
                }
            },
            DynamicRule(Regex("^Cache sistem \\(posibil vechi\\): (.+)$")) { m, l ->
                val loc = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Cache di sistema (forse obsoleta): $loc"
                    AppLanguage.GERMAN -> "System-Cache (evtl. veraltet): $loc"
                    else -> "System cache (possibly stale): $loc"
                }
            },
            DynamicRule(Regex("^Manual: (.+)$")) { m, l ->
                val loc = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Manuale: $loc"
                    AppLanguage.GERMAN -> "Manuell: $loc"
                    else -> "Manual: $loc"
                }
            },
            DynamicRule(Regex("^Manual (.+)$")) { m, l ->
                val coords = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Manuale $coords"
                    AppLanguage.GERMAN -> "Manuell $coords"
                    else -> "Manual $coords"
                }
            },

            // SmartScope & Optical Vision
            DynamicRule(Regex("^ȚINTE DE TRANZIT DISPONIBILE PENTRU GoTo \\((\\d+)\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "ȚINTE DE TRANZIT DISPONIBILE PENTRU GoTo ($n)"
                    AppLanguage.ITALIAN -> "BERSAGLI DI TRANSITO DISPONIBILI PER GoTo ($n)"
                    AppLanguage.GERMAN -> "VERFÜGBARE TRANSITZIELE FÜR GoTo ($n)"
                    else -> "AVAILABLE TRANSIT TARGETS FOR GoTo ($n)"
                }
            },
            DynamicRule(Regex("^Țintă comandată: (.+?) • RA (.+?) • Dec (.+)$")) { m, l ->
                val tgt = tr(m.groupValues[1], l)
                val ra = m.groupValues[2]
                val dec = m.groupValues[3]
                when (l) {
                    AppLanguage.ROMANIAN -> "Țintă comandată: $tgt • RA $ra • Dec $dec"
                    AppLanguage.ITALIAN -> "Bersaglio comandato: $tgt • RA $ra • Dec $dec"
                    AppLanguage.GERMAN -> "Befehligtes Ziel: $tgt • RA $ra • Dec $dec"
                    else -> "Commanded Target: $tgt • RA $ra • Dec $dec"
                }
            },
            DynamicRule(Regex("^Poziție montură măsurată: RA (.+?) • Dec (.+)$")) { m, l ->
                val ra = tr(m.groupValues[1], l)
                val dec = tr(m.groupValues[2], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "Poziție montură măsurată: RA $ra • Dec $dec"
                    AppLanguage.ITALIAN -> "Posizione montatura misurata: RA $ra • Dec $dec"
                    AppLanguage.GERMAN -> "Gemessene Montierungsposition: RA $ra • Dec $dec"
                    else -> "Measured Mount Position: RA $ra • Dec $dec"
                }
            },
            DynamicRule(Regex("^CANVAS OPTIC LIVE \\((.+)\\)$")) { m, l ->
                val dims = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "CANVAS OPTIC LIVE ($dims)"
                    AppLanguage.ITALIAN -> "CANVAS OTTICO LIVE ($dims)"
                    AppLanguage.GERMAN -> "OPTISCHES LIVE-CANVAS ($dims)"
                    else -> "LIVE OPTICAL CANVAS ($dims)"
                }
            },
            DynamicRule(Regex("^Rază Apertură: (\\d+) px$")) { m, l ->
                val px = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Rază Apertură: $px px"
                    AppLanguage.ITALIAN -> "Raggio Apertura: $px px"
                    AppLanguage.GERMAN -> "Aperturradius: $px px"
                    else -> "Aperture Radius: $px px"
                }
            },
            DynamicRule(Regex("^Inel Interior Cer: (\\d+) px \\| Inel Exterior: (\\d+) px$")) { m, l ->
                val inner = m.groupValues[1]
                val outer = m.groupValues[2]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Anello Interno Cielo: $inner px | Anello Esterno: $outer px"
                    AppLanguage.GERMAN -> "Innerer Himmelsring: $inner px | Äußerer Ring: $outer px"
                    else -> "Inner Sky Ring: $inner px | Outer Ring: $outer px"
                }
            },

            // AdvancedDiscoveryScreen & DeepHuntScreen
            DynamicRule(Regex("^⚡ Comandă GoTo trimisă: Orientare telescop către (.+)$")) { m, l ->
                val rest = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "⚡ Comando GoTo inviato: puntamento telescopio verso $rest"
                    AppLanguage.GERMAN -> "⚡ GoTo-Befehl gesendet: Teleskop auf $rest ausrichten"
                    else -> "⚡ GoTo command sent: slewing telescope toward $rest"
                }
            },
            DynamicRule(Regex("^Modulul '(.+)' a fost reîmprospătat!$")) { m, l ->
                val mod = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "Modulul '$mod' a fost reîmprospătat!"
                    AppLanguage.ITALIAN -> "Modulo '$mod' aggiornato!"
                    AppLanguage.GERMAN -> "Modul '$mod' aktualisiert!"
                    else -> "Module '$mod' refreshed!"
                }
            },
            DynamicRule(Regex("^Catalog Toate Modulele \\((\\d+)\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Catalogo Tutti i Moduli ($n)"
                    AppLanguage.GERMAN -> "Alle-Module-Katalog ($n)"
                    else -> "All Modules Catalog ($n)"
                }
            },
            DynamicRule(Regex("^MENIU TOATE MODULELE \\((\\d+)\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "MENIU TOATE MODULELE ($n)"
                    AppLanguage.ITALIAN -> "MENU TUTTI I MODULI ($n)"
                    AppLanguage.GERMAN -> "ALLE-MODULE-MENÜ ($n)"
                    else -> "ALL MODULES MENU ($n)"
                }
            },
            DynamicRule(Regex("^🔬 Toate \\((\\d+)\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "🔬 Toate ($n)"
                    AppLanguage.ITALIAN -> "🔬 Tutti ($n)"
                    AppLanguage.GERMAN -> "🔬 Alle ($n)"
                    else -> "🔬 All ($n)"
                }
            },
            DynamicRule(Regex("^Ținta '(.+)' nu are coordonate GoTo în catalog\\.$")) { m, l ->
                val q = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Il bersaglio '$q' non ha coordinate GoTo nel catalogo."
                    AppLanguage.GERMAN -> "Das Ziel '$q' besitzt keine GoTo-Koordinaten im Katalog."
                    else -> "Target '$q' has no GoTo coordinates in the catalog."
                }
            },
            DynamicRule(Regex("^⚡ Telescop & Vizor AR orientate GoTo către (.+)!$")) { m, l ->
                val name = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "⚡ Telescopio e Mirino AR orientati GoTo verso $name!"
                    AppLanguage.GERMAN -> "⚡ Teleskop & AR-Sucher per GoTo auf $name ausgerichtet!"
                    else -> "⚡ Telescope & AR Viewfinder slewed GoTo toward $name!"
                }
            },
            DynamicRule(Regex("^⚡ Vizor AR orientat către (.+)!$")) { m, l ->
                val name = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "⚡ Mirino AR orientato verso $name!"
                    AppLanguage.GERMAN -> "⚡ AR-Sucher auf $name ausgerichtet!"
                    else -> "⚡ AR Viewfinder oriented toward $name!"
                }
            },
            DynamicRule(Regex("^(\\d+) MODULE$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "$n MODULE"
                    AppLanguage.ITALIAN -> "$n MODULI"
                    AppLanguage.GERMAN -> "$n MODULE"
                    else -> "$n MODULES"
                }
            },
            DynamicRule(Regex("^Selectează direct oricare dintre cele (\\d+) instrumente științifice fără a mai naviga orizontal prin tab-uri:$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Seleziona direttamente uno qualsiasi dei $n strumenti scientifici senza scorrere le schede:"
                    AppLanguage.GERMAN -> "Wählen Sie direkt eines der $n wissenschaftlichen Werkzeuge ohne horizontales Scrollen:"
                    else -> "Select any of the $n scientific tools directly without scrolling horizontally through tabs:"
                }
            },
            DynamicRule(Regex("^Stellar Insolation: (.+)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Insolație Stelară: $v"
                    AppLanguage.ITALIAN -> "Insolazione Stellare: $v"
                    AppLanguage.GERMAN -> "Stellare Einstrahlung: $v"
                    else -> "Stellar Insolation: $v"
                }
            },
            DynamicRule(Regex("^Atmospheric CO2: (.+)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "CO2 Atmosferic: $v"
                    AppLanguage.ITALIAN -> "CO2 Atmosferica: $v"
                    AppLanguage.GERMAN -> "Atmosphärisches CO2: $v"
                    else -> "Atmospheric CO2: $v"
                }
            },
            DynamicRule(Regex("^Surface Pressure: (.+)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Presiune la Suprafață: $v"
                    AppLanguage.ITALIAN -> "Pressione Superficiale: $v"
                    AppLanguage.GERMAN -> "Oberflächendruck: $v"
                    else -> "Surface Pressure: $v"
                }
            },
            DynamicRule(Regex("^Host Star: (.+)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Stea Gazdă: $v"
                    AppLanguage.ITALIAN -> "Stella Ospite: $v"
                    AppLanguage.GERMAN -> "Mutterstern: $v"
                    else -> "Host Star: $v"
                }
            },
            DynamicRule(Regex("^Natural Hypothesis: (.+)$")) { m, l ->
                val v = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "Ipoteză Naturală: $v"
                    AppLanguage.ITALIAN -> "Ipotesi Naturale: $v"
                    AppLanguage.GERMAN -> "Natürliche Hypothese: $v"
                    else -> "Natural Hypothesis: $v"
                }
            },
            DynamicRule(Regex("^Constelație: (.+?) • V = (.+)$")) { m, l ->
                val c = m.groupValues[1]
                val v = m.groupValues[2]
                when (l) {
                    AppLanguage.ROMANIAN -> "Constelație: $c • V = $v"
                    AppLanguage.ITALIAN -> "Costellazione: $c • V = $v"
                    AppLanguage.GERMAN -> "Sternbild: $c • V = $v"
                    else -> "Constellation: $c • V = $v"
                }
            },
            DynamicRule(Regex("^Fezabilitate Telescop: (.+)$")) { m, l ->
                val v = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "Fezabilitate Telescop: $v"
                    AppLanguage.ITALIAN -> "Fattibilità Telescopio: $v"
                    AppLanguage.GERMAN -> "Teleskop-Machbarkeit: $v"
                    else -> "Telescope Feasibility: $v"
                }
            },
            DynamicRule(Regex("^Sinteza '(.+)' a fost salvată în Baza de Date Room!$")) { m, l ->
                val title = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Sintesi '$title' salvata nel database Room!"
                    AppLanguage.GERMAN -> "Synthese '$title' in der Room-Datenbank gespeichert!"
                    else -> "Synthesis '$title' saved to Room Database!"
                }
            },
            DynamicRule(Regex("^Ținta (.+) salvată în arhiva de cercetare!$")) { m, l ->
                val t = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Bersaglio $t salvato nell'archivio di ricerca!"
                    AppLanguage.GERMAN -> "Ziel $t im Forschungsarchiv gespeichert!"
                    else -> "Target $t saved to research archive!"
                }
            },
            DynamicRule(Regex("^Primary Planet: (.+)$")) { m, l ->
                val rest = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Planetă Primară: $rest"
                    AppLanguage.ITALIAN -> "Pianeta Primario: $rest"
                    AppLanguage.GERMAN -> "Primärer Planet: $rest"
                    else -> "Primary Planet: $rest"
                }
            },
            DynamicRule(Regex("^(.+?) YRS SINCE TOI$")) { m, l ->
                val y = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "$y ANI DE LA TOI"
                    AppLanguage.ITALIAN -> "$y ANNI DA TOI"
                    AppLanguage.GERMAN -> "$y J. SEIT TOI"
                    else -> "$y YRS SINCE TOI"
                }
            },
            DynamicRule(Regex("^Follow-up bottleneck: (.+)$")) { m, l ->
                val v = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "Blocaj follow-up: $v"
                    AppLanguage.ITALIAN -> "Collo di bottiglia follow-up: $v"
                    AppLanguage.GERMAN -> "Follow-up-Engpass: $v"
                    else -> "Follow-up bottleneck: $v"
                }
            },
            DynamicRule(Regex("^Validation Path: (.+)$")) { m, l ->
                val v = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "Cale de Validare: $v"
                    AppLanguage.ITALIAN -> "Percorso di Validazione: $v"
                    AppLanguage.GERMAN -> "Validierungspfad: $v"
                    else -> "Validation Path: $v"
                }
            },
            DynamicRule(Regex("^Ultimul semnal notificat: (.+)$")) { m, l ->
                val t = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Ultimo segnale notificato: $t"
                    AppLanguage.GERMAN -> "Zuletzt gemeldetes Signal: $t"
                    else -> "Last notified signal: $t"
                }
            },
            DynamicRule(Regex("^• Prag Strălucire: Tmag ≤ (.+?) \\(Stele luminoase pentru fotometrie curată\\)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "• Soglia Luminosità: Tmag ≤ $v (Stelle luminose per fotometria pulita)"
                    AppLanguage.GERMAN -> "• Helligkeitsschwelle: Tmag ≤ $v (Helle Sterne für saubere Photometrie)"
                    else -> "• Brightness Threshold: Tmag ≤ $v (Bright stars for clean photometry)"
                }
            },
            DynamicRule(Regex("^• Semnificație Statistică: SNR ≥ (.+?) \\(Standardul de aur NASA\\)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "• Significatività Statistica: SNR ≥ $v (Standard aureo NASA)"
                    AppLanguage.GERMAN -> "• Statistische Signifikanz: SNR ≥ $v (NASA-Goldstandard)"
                    else -> "• Statistical Significance: SNR ≥ $v (NASA gold standard)"
                }
            },
            DynamicRule(Regex("^• Adâncime Minimă Tranzit: ≥ (.+?) \\(Exoplanete superioare zgomotului\\)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "• Profondità Minima Transito: ≥ $v (Esopianeti sopra il rumore)"
                    AppLanguage.GERMAN -> "• Minimale Transittiefe: ≥ $v (Exoplaneten über dem Rauschen)"
                    else -> "• Minimum Transit Depth: ≥ $v (Exoplanets above noise floor)"
                }
            },
            DynamicRule(Regex("^• Tip Stelar: (.+)$")) { m, l ->
                val v = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "• Tip Stelar: $v"
                    AppLanguage.ITALIAN -> "• Tipo Stellare: $v"
                    AppLanguage.GERMAN -> "• Sterntyp: $v"
                    else -> "• Stellar Type: $v"
                }
            },
            DynamicRule(Regex("^• Ținte Prioritare: (.+)$")) { m, l ->
                val v = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "• Ținte Prioritare: $v"
                    AppLanguage.ITALIAN -> "• Bersagli Prioritari: $v"
                    AppLanguage.GERMAN -> "• Prioritätsziele: $v"
                    else -> "• Priority Targets: $v"
                }
            },
            DynamicRule(Regex("^• Cadență Scanare: (\\d+) stele per ciclu de fundal$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "• Cadenza Scansione: $n stelle per ciclo in background"
                    AppLanguage.GERMAN -> "• Scan-Kadenz: $n Sterne pro Hintergrundzyklus"
                    else -> "• Scan Cadence: $n stars per background cycle"
                }
            },

            // Atmospheric TSM, Extraterrestrial Life, MAST Batch, Periodic Transit, Microlensing, Space Weather, Baseline
            DynamicRule(Regex("^Rezultate: (\\d+) planete analizate$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Risultati: $n pianeti analizzati"
                    AppLanguage.GERMAN -> "Ergebnisse: $n analysierte Planeten"
                    else -> "Results: $n planets analyzed"
                }
            },
            DynamicRule(Regex("^Țintă: (.+)$")) { m, l ->
                val t = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "Țintă: $t"
                    AppLanguage.ITALIAN -> "Bersaglio: $t"
                    AppLanguage.GERMAN -> "Ziel: $t"
                    else -> "Target: $t"
                }
            },
            DynamicRule(Regex("^(\\d+) exoplanete$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "$n exoplanete"
                    AppLanguage.ITALIAN -> "$n esopianeti"
                    AppLanguage.GERMAN -> "$n Exoplaneten"
                    else -> "$n exoplanets"
                }
            },
            DynamicRule(Regex("^NIVEL CoLD (\\d+)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "NIVEL CoLD $n"
                    AppLanguage.ITALIAN -> "LIVELLO CoLD $n"
                    AppLanguage.GERMAN -> "CoLD-STUFE $n"
                    else -> "CoLD LEVEL $n"
                }
            },
            DynamicRule(Regex("^Semnal Primar: (.+)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Semnal Primar: $v"
                    AppLanguage.ITALIAN -> "Segnale Primario: $v"
                    AppLanguage.GERMAN -> "Primärsignal: $v"
                    else -> "Primary Signal: $v"
                }
            },
            DynamicRule(Regex("^Următorul Pas de Confirmare: (.+)$")) { m, l ->
                val v = tr(m.groupValues[1], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "Următorul Pas de Confirmare: $v"
                    AppLanguage.ITALIAN -> "Prossimo Passo di Conferma: $v"
                    AppLanguage.GERMAN -> "Nächster Bestätigungsschritt: $v"
                    else -> "Next Confirmation Step: $v"
                }
            },
            DynamicRule(Regex("^Profil Schematic de Referință \\((.+)\\):$")) { m, l ->
                val u = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Profilo Schematico di Riferimento ($u):"
                    AppLanguage.GERMAN -> "Schematisches Referenzprofil ($u):"
                    else -> "Schematic Reference Profile ($u):"
                }
            },
            DynamicRule(Regex("^Nivel (\\d+): (.+)$")) { m, l ->
                val n = m.groupValues[1]
                val rest = m.groupValues[2]
                when (l) {
                    AppLanguage.ROMANIAN -> "Nivel $n: $rest"
                    AppLanguage.ITALIAN -> "Livello $n: $rest"
                    AppLanguage.GERMAN -> "Stufe $n: $rest"
                    else -> "Level $n: $rest"
                }
            },
            DynamicRule(Regex("^Sursă Oficială: (.+)$")) { m, l ->
                val s = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Sursă Oficială: $s"
                    AppLanguage.ITALIAN -> "Fonte Ufficiale: $s"
                    AppLanguage.GERMAN -> "Offizielle Quelle: $s"
                    else -> "Official Source: $s"
                }
            },
            DynamicRule(Regex("^Viteză medie de analiză: (.+) ms / sistem stelar \\(BLS \\+ Bayesian \\+ Șabloane\\)$")) { m, l ->
                val ms = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Velocità media analisi: $ms ms / sistema stellare (BLS + Bayesiano + Modelli)"
                    AppLanguage.GERMAN -> "Mittlere Analysegeschwindigkeit: $ms ms / Sternsystem (BLS + Bayes + Vorlagen)"
                    else -> "Average analysis speed: $ms ms / stellar system (BLS + Bayesian + Templates)"
                }
            },
            DynamicRule(Regex("^Reîncearcă Eșuate \\((\\d+)\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Reîncearcă Eșuate ($n)"
                    AppLanguage.ITALIAN -> "Riprova Falliti ($n)"
                    AppLanguage.GERMAN -> "Fehlgeschlagene wiederholen ($n)"
                    else -> "Retry Failed ($n)"
                }
            },
            DynamicRule(Regex("^Toate \\((\\d+)\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Toate ($n)"
                    AppLanguage.ITALIAN -> "Tutti ($n)"
                    AppLanguage.GERMAN -> "Alle ($n)"
                    else -> "All ($n)"
                }
            },
            DynamicRule(Regex("^În Coadă \\((\\d+)\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "În Coadă ($n)"
                    AppLanguage.ITALIAN -> "In Coda ($n)"
                    AppLanguage.GERMAN -> "In Warteschlange ($n)"
                    else -> "Queued ($n)"
                }
            },
            DynamicRule(Regex("^Finalizate \\((\\d+)\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Finalizate ($n)"
                    AppLanguage.ITALIAN -> "Completati ($n)"
                    AppLanguage.GERMAN -> "Abgeschlossen ($n)"
                    else -> "Completed ($n)"
                }
            },
            DynamicRule(Regex("^★ Candidați \\((\\d+)\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "★ Candidați ($n)"
                    AppLanguage.ITALIAN -> "★ Candidati ($n)"
                    AppLanguage.GERMAN -> "★ Kandidaten ($n)"
                    else -> "★ Candidates ($n)"
                }
            },
            DynamicRule(Regex("^(\\d+) ȚINTE$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "$n ȚINTE"
                    AppLanguage.ITALIAN -> "$n BERSAGLI"
                    AppLanguage.GERMAN -> "$n ZIELE"
                    else -> "$n TARGETS"
                }
            },
            DynamicRule(Regex("^Șablon: (.+)$")) { m, l ->
                val rest = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Șablon: $rest"
                    AppLanguage.ITALIAN -> "Modello: $rest"
                    AppLanguage.GERMAN -> "Vorlage: $rest"
                    else -> "Template: $rest"
                }
            },
            DynamicRule(Regex("^Candidat periodic \\((\\d+) epoci\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Candidat periodic ($n epoci)"
                    AppLanguage.ITALIAN -> "Candidato periodico ($n epoche)"
                    AppLanguage.GERMAN -> "Periodischer Kandidat ($n Epochen)"
                    else -> "Periodic candidate ($n epochs)"
                }
            },
            DynamicRule(Regex("^(.+?) • Perioadă: (.+?) • Adâncime: (.+?) • Epocă: (.+)$")) { m, l ->
                val cls = tr(m.groupValues[1], l)
                val p = m.groupValues[2]
                val d = m.groupValues[3]
                val e = m.groupValues[4]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "$cls • Periodo: $p • Profondità: $d • Epoca: $e"
                    AppLanguage.GERMAN -> "$cls • Periode: $p • Tiefe: $d • Epoche: $e"
                    else -> "$cls • Period: $p • Depth: $d • Epoch: $e"
                }
            },
            DynamicRule(Regex("^t_E MODELAT \\((.+)\\)$")) { m, l ->
                val v = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "t_E MODELAT ($v)"
                    AppLanguage.ITALIAN -> "t_E MODELLATO ($v)"
                    AppLanguage.GERMAN -> "t_E MODELLIERT ($v)"
                    else -> "MODELED t_E ($v)"
                }
            },
            DynamicRule(Regex("^Vârf t₀ \\((.+)\\)$")) { m, l ->
                val a = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Vârf t₀ ($a)"
                    AppLanguage.ITALIAN -> "Picco t₀ ($a)"
                    AppLanguage.GERMAN -> "Spitze t₀ ($a)"
                    else -> "Peak t₀ ($a)"
                }
            },
            DynamicRule(Regex("^HTTP (\\d+) de la NASA Exoplanet Archive TAP$")) { m, l ->
                val code = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "HTTP $code da NASA Exoplanet Archive TAP"
                    AppLanguage.GERMAN -> "HTTP $code vom NASA Exoplanet Archive TAP"
                    else -> "HTTP $code from NASA Exoplanet Archive TAP"
                }
            },
            DynamicRule(Regex("^Eroare conexiune NASA TAP: (.+)$")) { m, l ->
                val msg = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Errore connessione NASA TAP: $msg"
                    AppLanguage.GERMAN -> "NASA TAP-Verbindungsfehler: $msg"
                    else -> "NASA TAP connection error: $msg"
                }
            },
            DynamicRule(Regex("^Alerte active NOAA SWPC: (\\d+)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Allerte attive NOAA SWPC: $n"
                    AppLanguage.GERMAN -> "Aktive NOAA-SWPC-Warnungen: $n"
                    else -> "Active NOAA SWPC alerts: $n"
                }
            },
            DynamicRule(Regex("^REZILIENȚA MAGNETOSFERELOR EXOPLANETARE \\((\\d+)\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "RESILIENZA MAGNETOSFERE ESOPLANETARIE ($n)"
                    AppLanguage.GERMAN -> "EXOPLANETARE MAGNETOSPHÄREN-RESILIENZ ($n)"
                    else -> "EXOPLANETARY MAGNETOSPHERE RESILIENCE ($n)"
                }
            },
            DynamicRule(Regex("^Afișate (\\d+) din (\\d+) modele$")) { m, l ->
                val a = m.groupValues[1]
                val b = m.groupValues[2]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Mostrati $a su $b modelli"
                    AppLanguage.GERMAN -> "$a von $b Modellen angezeigt"
                    else -> "Showing $a of $b models"
                }
            },
            DynamicRule(Regex("^Verdict: (.+?) — (.+)$")) { m, l ->
                val v = tr(m.groupValues[1], l)
                val n = tr(m.groupValues[2], l)
                when (l) {
                    AppLanguage.ROMANIAN -> "Verdict: $v — $n"
                    AppLanguage.ITALIAN -> "Verdetto: $v — $n"
                    AppLanguage.GERMAN -> "Urteil: $v — $n"
                    else -> "Verdict: $v — $n"
                }
            },
            DynamicRule(Regex("^Afișează toate \\((\\d+) modele\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> m.value
                    AppLanguage.ITALIAN -> "Mostra tutti ($n modelli)"
                    AppLanguage.GERMAN -> "Alle anzeigen ($n Modelle)"
                    else -> "Show all ($n models)"
                }
            },
            DynamicRule(Regex("^Afișează toate \\((\\d+)\\)$")) { m, l ->
                val n = m.groupValues[1]
                when (l) {
                    AppLanguage.ROMANIAN -> "Afișează toate ($n)"
                    AppLanguage.ITALIAN -> "Mostra tutto ($n)"
                    AppLanguage.GERMAN -> "Alle anzeigen ($n)"
                    else -> "Show all ($n)"
                }
            }
        )
    }

    private fun translateSpectralType(raw: String, l: AppLanguage): String = when (raw) {
        "A-type star" -> when (l) {
            AppLanguage.ROMANIAN -> "stea tip A"
            AppLanguage.ITALIAN -> "stella di tipo A"
            AppLanguage.GERMAN -> "Stern Typ A"
            else -> raw
        }
        "F-type star" -> when (l) {
            AppLanguage.ROMANIAN -> "stea tip F"
            AppLanguage.ITALIAN -> "stella di tipo F"
            AppLanguage.GERMAN -> "Stern Typ F"
            else -> raw
        }
        "G-type star (Sun-like)" -> when (l) {
            AppLanguage.ROMANIAN -> "stea tip G (solară)"
            AppLanguage.ITALIAN -> "stella di tipo G (solare)"
            AppLanguage.GERMAN -> "Stern Typ G (sonnenähnlich)"
            else -> raw
        }
        "K-type dwarf" -> when (l) {
            AppLanguage.ROMANIAN -> "pitică tip K"
            AppLanguage.ITALIAN -> "nana di tipo K"
            AppLanguage.GERMAN -> "K-Zwerg"
            else -> raw
        }
        "M-type red dwarf" -> when (l) {
            AppLanguage.ROMANIAN -> "pitică roșie tip M"
            AppLanguage.ITALIAN -> "nana rossa di tipo M"
            AppLanguage.GERMAN -> "Roter Zwerg Typ M"
            else -> raw
        }
        else -> tr(raw, l)
    }
}
