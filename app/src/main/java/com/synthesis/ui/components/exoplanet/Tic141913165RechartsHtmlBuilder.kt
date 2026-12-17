package com.synthesis.ui.components.exoplanet

import com.google.gson.Gson
import com.synthesis.domain.model.xilon.Tic141913165PhotometryGenerator
import com.synthesis.domain.model.xilon.Tic141913165ReportData
import com.synthesis.ui.i18n.AppLanguage
import com.synthesis.ui.i18n.AppLanguageManager
import java.util.Locale

import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Builds a responsive, 100% self-contained offline HTML5/SVG dashboard for TIC 141913165
 * strictly bound to parameters in [Tic141913165ReportData].
 *
 * - SYN-540: Separates absent/blank status ("UNKNOWN_ARCHIVE_STATUS") from negative archive result.
 * - SYN-541: Computes a documented cadence-dependent TESS photonic noise floor estimate (NOT a measurement).
 * - SYN-542: Validates physical domains of stellar properties (zero/negative/NaN -> N/A).
 * - SYN-543: Zero external CDN script dependencies (100% offline self-contained SVG).
 * - No hardcoded or synthetic transit dips are rendered when real MAST photometry is absent.
 */
object Tic141913165RechartsHtmlBuilder {

    /**
     * SYN-541: Documented TESS photonic noise floor estimate (Sullivan et al. 2015 scaling)
     * parameterized by Tmag and exposure cadence in seconds (e.g. 120s 2-min vs 1800s 30-min FFI).
     * Explicitly an analytical model estimate — NOT an empirical light-curve measurement.
     */
    fun estimateTessNoiseFloorPpm(tmag: Double, cadenceSeconds: Double = 120.0): Double? {
        if (!tmag.isFinite() || tmag < -5.0 || tmag > 30.0) return null
        if (!cadenceSeconds.isFinite() || cadenceSeconds <= 0.0) return null
        // Reference 1-hour TESS noise approximation scaled by sqrt(3600 / cadenceSeconds)
        // Photon + sky-background dominant regime for faint targets (Tmag > 12)
        val sigma1HrPpm = 60.0 + 10.0.pow(0.2 * (tmag - 10.0)) * 210.0 + 10.0.pow(0.4 * (tmag - 12.0)) * 35.0
        val cadenceFactor = sqrt(3600.0 / cadenceSeconds)
        val estimate = sigma1HrPpm * cadenceFactor
        return estimate.takeIf { it.isFinite() && it > 0.0 }
    }

    private fun formatPositiveMetric(value: Double?, pattern: String): String {
        if (value == null || !value.isFinite() || value <= 0.0) return "N/A"
        return String.format(Locale.US, pattern, value)
    }

    private fun formatMagnitude(value: Double?): String {
        if (value == null || !value.isFinite() || value < -5.0 || value > 30.0) return "N/A"
        return String.format(Locale.US, "%.3f", value)
    }

    private fun escapeHtml(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")

    fun buildHtml(
        data: Tic141913165ReportData = Tic141913165ReportData.DEFAULT,
        cadenceSeconds: Double = 120.0,
        language: AppLanguage = AppLanguage.ROMANIAN
    ): String {
        val lang = AppLanguageManager.resolveEffective(language)
        val transitPoints = Tic141913165PhotometryGenerator.generateTransitPoints(data)
        val symmetryPoints = Tic141913165PhotometryGenerator.generateSymmetryPoints(data)

        val transitPointsJson = Gson().toJson(transitPoints)
        val symmetryPointsJson = Gson().toJson(symmetryPoints)
        val reportDataPrettyJson = escapeHtml(com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(data))

        val depthPpm = data.transitObservationalParameters.depthPpm
        val snrSigma = data.transitObservationalParameters.transitSnrSigma
        val symmetrySigma = data.transitObservationalParameters.profileSymmetryDeltaSigma
        val planetRadius = data.derivedPlanetaryCharacteristics.planetRadiusEarth

        val hasTransit = transitPoints.isNotEmpty() && depthPpm != null && depthPpm.isFinite() && depthPpm > 0.0
        val depthLabel = if (depthPpm != null && depthPpm.isFinite() && depthPpm > 0.0) "${depthPpm.toInt()} ppm" else "N/A"
        val symmetryLabel = if (symmetrySigma != null && symmetrySigma.isFinite() && symmetrySigma >= 0.0) String.format(Locale.US, "%.3fσ", symmetrySigma) else "N/A"
        val snrLabel = if (snrSigma != null && snrSigma.isFinite() && snrSigma > 0.0) String.format(Locale.US, "%.1fσ", snrSigma) else "N/A"
        val radiusLabel = if (planetRadius != null && planetRadius.isFinite() && planetRadius > 0.0) {
            String.format(Locale.US, "%.2f R⊕", planetRadius)
        } else {
            "N/A"
        }

        // SYN-542: Domain-validated stellar properties
        val tmagStr = formatMagnitude(data.targetIdentifiers.tessMag)
        val starRadiusStr = formatPositiveMetric(data.hostStellarProperties.starRadiusSolar, "%.3f")
        val starMassStr = formatPositiveMetric(data.hostStellarProperties.starMassSolar, "%.3f")
        val starTeffStr = formatPositiveMetric(data.hostStellarProperties.starTeffKelvin, "%.0f")
        val starDistStr = formatPositiveMetric(data.hostStellarProperties.starDistancePc, "%.1f")

        // SYN-540: Never turn missing/blank status into NO_SPOC_TCE
        val rawStatus = data.targetIdentifiers.status.trim()
        val isStaticUnverified = data.vettingAndArchivalCrossMatch.isStaticSnapshot &&
            data.vettingAndArchivalCrossMatch.requiresLiveVerification
        val resolvedStatusBadge = when {
            rawStatus.isBlank() -> when (lang) {
                AppLanguage.ROMANIAN -> "NECUNOSCUT (FĂRĂ STATUS ARHIVĂ)"
                AppLanguage.ITALIAN -> "SCONOSCIUTO (NESSUNO STATO ARCHIVIO)"
                AppLanguage.GERMAN -> "UNBEKANNT (KEIN ARCHIVSTATUS)"
                else -> "UNKNOWN (NO ARCHIVE STATUS)"
            }
            isStaticUnverified -> when (lang) {
                AppLanguage.ROMANIAN -> "SNAPSHOT STATIC (NECUNOSCUT LIVE)"
                AppLanguage.ITALIAN -> "SNAPSHOT STATICO (SCONOSCIUTO LIVE)"
                AppLanguage.GERMAN -> "STATISCHER SNAPSHOT (LIVE UNBEKANNT)"
                else -> "STATIC SNAPSHOT (UNKNOWN LIVE)"
            }
            else -> rawStatus
        }

        // SYN-541: Documented cadence-dependent model estimate (NOT a measurement)
        val estimatedNoisePpm = estimateTessNoiseFloorPpm(data.targetIdentifiers.tessMag, cadenceSeconds)
        val noiseEstimateText = if (estimatedNoisePpm != null) {
            when (lang) {
                AppLanguage.ROMANIAN -> "Estimare model analitic TESS (Sullivan 2015, NU măsurătoare directă) la cadența de ${cadenceSeconds.toInt()} s și Tmag = $tmagStr: ~${estimatedNoisePpm.toInt()} ppm per cadență (incertitudine dependentă de fondul de cer și contaminare)."
                AppLanguage.ITALIAN -> "Stima analitica del modello TESS (Sullivan 2015, NON una misura diretta) a cadenza di ${cadenceSeconds.toInt()} s e Tmag = $tmagStr: ~${estimatedNoisePpm.toInt()} ppm per cadenza (incertezza dipendente da fondo cielo e contaminazione)."
                AppLanguage.GERMAN -> "Analytische TESS-Modellschätzung (Sullivan 2015, KEINE direkte Messung) bei ${cadenceSeconds.toInt()} s Kadenz und Tmag = $tmagStr: ~${estimatedNoisePpm.toInt()} ppm pro Kadenz (Unsicherheit abhängig von Himmelshintergrund und Kontamination)."
                else -> "TESS analytical noise model estimate (Sullivan 2015, NOT a direct measurement) at ${cadenceSeconds.toInt()} s cadence and Tmag = $tmagStr: ~${estimatedNoisePpm.toInt()} ppm per cadence (uncertainty depends on sky background and crowding)."
            }
        } else {
            when (lang) {
                AppLanguage.ROMANIAN -> "Estimarea zgomotului fotonic TESS este indisponibilă (Tmag sau cadență invalidă)."
                AppLanguage.ITALIAN -> "Stima del rumore fotonico TESS non disponibile (Tmag o cadenza non valida)."
                AppLanguage.GERMAN -> "TESS-Photonenrauschen-Schätzung nicht verfügbar (ungültige Tmag oder Kadenz)."
                else -> "TESS photon noise estimate unavailable (invalid Tmag or cadence)."
            }
        }

        val noVettingText = when (lang) {
            AppLanguage.ROMANIAN -> "Fără note de vetting disponibile."
            AppLanguage.ITALIAN -> "Nessuna nota di vetting disponibile."
            AppLanguage.GERMAN -> "Keine Vetting-Notizen verfügbar."
            else -> "No vetting notes available."
        }
        val unknownDispText = when (lang) {
            AppLanguage.ROMANIAN -> "Necunoscut"
            AppLanguage.ITALIAN -> "Sconosciuto"
            AppLanguage.GERMAN -> "Unbekannt"
            else -> "Unknown"
        }
        val unspecifiedSrcText = when (lang) {
            AppLanguage.ROMANIAN -> "Nespecificat"
            AppLanguage.ITALIAN -> "Non specificato"
            AppLanguage.GERMAN -> "Nicht angegeben"
            else -> "Unspecified"
        }

        val safeTicId = escapeHtml(data.targetIdentifiers.ticId.ifBlank { "N/A" })
        val safeSector = escapeHtml(data.targetIdentifiers.sector)
        val safeStatusBadge = escapeHtml(resolvedStatusBadge)
        val safeVettingNotes = escapeHtml(data.vettingAndArchivalCrossMatch.vettingNotes.ifBlank { noVettingText })
        val safeDisposition = escapeHtml(data.vettingAndArchivalCrossMatch.officialDisposition.ifBlank { unknownDispText })
        val safeDataSource = escapeHtml(data.vettingAndArchivalCrossMatch.dataSource.ifBlank { unspecifiedSrcText })
        val safeRaSex = escapeHtml(data.targetIdentifiers.raSexagesimal.ifBlank { "N/A" })
        val safeDecSex = escapeHtml(data.targetIdentifiers.decSexagesimal.ifBlank { "N/A" })
        val safeComp = escapeHtml(data.derivedPlanetaryCharacteristics.compositionArchetype.ifBlank { "N/A" })
        val safeHz = escapeHtml(data.derivedPlanetaryCharacteristics.habitableZoneStatus.ifBlank { "UNKNOWN" })
        val safeNoise = escapeHtml(noiseEstimateText)
        val safeAdsUrl = escapeHtml(data.literatureAndCrossReference.nasaAdsUrl.ifBlank { "#" })
        val safeArxivUrl = escapeHtml(data.literatureAndCrossReference.arxivUrl.ifBlank { "#" })
        val safeSimbadUrl = escapeHtml(data.literatureAndCrossReference.cdsSimbadUrl.ifBlank { "#" })

        val docTitle = when (lang) {
            AppLanguage.ROMANIAN -> "TIC $safeTicId • Dosar Fotometric &amp; Catalog TIC v8.2"
            AppLanguage.ITALIAN -> "TIC $safeTicId • Dossier Fotometrico &amp; Catalogo TIC v8.2"
            AppLanguage.GERMAN -> "TIC $safeTicId • Photometrie-Dossier &amp; TIC-v8.2-Katalog"
            else -> "TIC $safeTicId • Photometric Dossier &amp; TIC v8.2 Catalog"
        }
        val hdrTitle = when (lang) {
            AppLanguage.ROMANIAN -> "TIC $safeTicId • ANALIZOR CATALOG TIC v8.2"
            AppLanguage.ITALIAN -> "TIC $safeTicId • ANALIZZATORE CATALOGO TIC v8.2"
            AppLanguage.GERMAN -> "TIC $safeTicId • TIC-v8.2-KATALOGANALYSATOR"
            else -> "TIC $safeTicId • TIC v8.2 CATALOG ANALYZER"
        }
        val tabTransitLbl = when (lang) {
            AppLanguage.ROMANIAN -> "📉 Fotometrie"
            AppLanguage.ITALIAN -> "📉 Fotometria"
            AppLanguage.GERMAN -> "📉 Photometrie"
            else -> "📉 Photometry"
        }
        val tabSymmetryLbl = when (lang) {
            AppLanguage.ROMANIAN -> "⚖️ Simetrie"
            AppLanguage.ITALIAN -> "⚖️ Simmetria"
            AppLanguage.GERMAN -> "⚖️ Symmetrie"
            else -> "⚖️ Symmetry"
        }
        val tabAstroLbl = when (lang) {
            AppLanguage.ROMANIAN -> "☀️ Stea &amp; Parametri"
            AppLanguage.ITALIAN -> "☀️ Stella e Parametri"
            AppLanguage.GERMAN -> "☀️ Stern &amp; Parameter"
            else -> "☀️ Star &amp; Params"
        }
        val tabJsonLbl = when (lang) {
            AppLanguage.ROMANIAN -> "📋 JSON &amp; Arhivă"
            AppLanguage.ITALIAN -> "📋 JSON e Archivio"
            AppLanguage.GERMAN -> "📋 JSON &amp; Archiv"
            else -> "📋 JSON &amp; Archive"
        }
        val depthTitle = when (lang) {
            AppLanguage.ROMANIAN -> "Adâncime (δ)"
            AppLanguage.ITALIAN -> "Profondità (δ)"
            AppLanguage.GERMAN -> "Tiefe (δ)"
            else -> "Depth (δ)"
        }
        val symTitle = when (lang) {
            AppLanguage.ROMANIAN -> "Simetrie Δσ"
            AppLanguage.ITALIAN -> "Simmetria Δσ"
            AppLanguage.GERMAN -> "Symmetrie Δσ"
            else -> "Symmetry Δσ"
        }
        val snrTitle = when (lang) {
            AppLanguage.ROMANIAN -> "SNR Tranzit"
            AppLanguage.ITALIAN -> "SNR Transito"
            AppLanguage.GERMAN -> "Transit-SNR"
            else -> "Transit SNR"
        }
        val radTitle = when (lang) {
            AppLanguage.ROMANIAN -> "Rază R⊕"
            AppLanguage.ITALIAN -> "Raggio R⊕"
            AppLanguage.GERMAN -> "Radius R⊕"
            else -> "Radius R⊕"
        }
        val emptyTransitTitle = when (lang) {
            AppLanguage.ROMANIAN -> "Fără curbă de lumină locală încărcată"
            AppLanguage.ITALIAN -> "Nessuna curva di luce locale caricata"
            AppLanguage.GERMAN -> "Keine lokale Lichtkurve geladen"
            else -> "No local light curve loaded"
        }
        val emptyTransitNote = when (lang) {
            AppLanguage.ROMANIAN -> "Nu se generează curbe sintetice în absența datelor MAST reale."
            AppLanguage.ITALIAN -> "Nessuna curva sintetica generata in assenza di dati MAST reali."
            AppLanguage.GERMAN -> "Ohne echte MAST-Daten werden keine synthetischen Kurven erzeugt."
            else -> "No synthetic curves are generated in the absence of real MAST data."
        }
        val emptySymTitle = when (lang) {
            AppLanguage.ROMANIAN -> "Analiză simetrie indisponibilă (fără tranzit măsurat)"
            AppLanguage.ITALIAN -> "Analisi di simmetria non disponibile (nessun transito misurato)"
            AppLanguage.GERMAN -> "Symmetrieanalyse nicht verfügbar (kein gemessener Transit)"
            else -> "Symmetry analysis unavailable (no measured transit)"
        }
        val hostHdr = when (lang) {
            AppLanguage.ROMANIAN -> "☀️ STEAUA GAZDĂ ($safeDataSource)"
            AppLanguage.ITALIAN -> "☀️ STELLA OSPITE ($safeDataSource)"
            AppLanguage.GERMAN -> "☀️ MUTTERSTERN ($safeDataSource)"
            else -> "☀️ HOST STAR ($safeDataSource)"
        }
        val coordLine = when (lang) {
            AppLanguage.ROMANIAN -> "• Coordonate: RA $safeRaSex / Dec $safeDecSex"
            AppLanguage.ITALIAN -> "• Coordinate: RA $safeRaSex / Dec $safeDecSex"
            AppLanguage.GERMAN -> "• Koordinaten: RA $safeRaSex / Dec $safeDecSex"
            else -> "• Coordinates: RA $safeRaSex / Dec $safeDecSex"
        }
        val tmagLine = when (lang) {
            AppLanguage.ROMANIAN -> "• Magnitudine TESS (Tmag): $tmagStr"
            AppLanguage.ITALIAN -> "• Magnitudine TESS (Tmag): $tmagStr"
            AppLanguage.GERMAN -> "• TESS-Helligkeit (Tmag): $tmagStr"
            else -> "• TESS Magnitude (Tmag): $tmagStr"
        }
        val starParamsLine = when (lang) {
            AppLanguage.ROMANIAN -> "• Teff: $starTeffStr K | Rază: $starRadiusStr R☉ | Masă: $starMassStr M☉"
            AppLanguage.ITALIAN -> "• Teff: $starTeffStr K | Raggio: $starRadiusStr R☉ | Massa: $starMassStr M☉"
            AppLanguage.GERMAN -> "• Teff: $starTeffStr K | Radius: $starRadiusStr R☉ | Masse: $starMassStr M☉"
            else -> "• Teff: $starTeffStr K | Radius: $starRadiusStr R☉ | Mass: $starMassStr M☉"
        }
        val distLine = when (lang) {
            AppLanguage.ROMANIAN -> "• Distanță Catalog: $starDistStr pc"
            AppLanguage.ITALIAN -> "• Distanza Catalogo: $starDistStr pc"
            AppLanguage.GERMAN -> "• Katalog-Entfernung: $starDistStr pc"
            else -> "• Catalog Distance: $starDistStr pc"
        }
        val planStatLine = when (lang) {
            AppLanguage.ROMANIAN -> "• Statut Planetar: $safeComp ($safeHz)"
            AppLanguage.ITALIAN -> "• Stato Planetario: $safeComp ($safeHz)"
            AppLanguage.GERMAN -> "• Planetenstatus: $safeComp ($safeHz)"
            else -> "• Planetary Status: $safeComp ($safeHz)"
        }
        val dispLine = when (lang) {
            AppLanguage.ROMANIAN -> "• Dispoziție Arhivă: $safeDisposition"
            AppLanguage.ITALIAN -> "• Disposizione Archivio: $safeDisposition"
            AppLanguage.GERMAN -> "• Archiv-Klassifikation: $safeDisposition"
            else -> "• Archive Disposition: $safeDisposition"
        }
        val footerTag = when (lang) {
            AppLanguage.ROMANIAN -> "Verificare Arhivă (Offline Self-Contained): "
            AppLanguage.ITALIAN -> "Verifica Archivio (Offline Autonomo): "
            AppLanguage.GERMAN -> "Archivprüfung (Offline Eigenständig): "
            else -> "Archive Verification (Offline Self-Contained): "
        }
        val footerSuffix = when (lang) {
            AppLanguage.ROMANIAN -> " • Fără dependențe CDN externe."
            AppLanguage.ITALIAN -> " • Nessuna dipendenza CDN esterna."
            AppLanguage.GERMAN -> " • Keine externen CDN-Abhängigkeiten."
            else -> " • Zero external CDN dependencies."
        }

        return """
<!DOCTYPE html>
<html lang="${lang.code}">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
  <title>$docTitle</title>
  <style>
    * { box-sizing: border-box; margin: 0; padding: 0; }
    body {
      background-color: #070B14; color: #E2E8F0;
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
      padding: 10px; overflow-x: hidden; user-select: none;
    }
    .header { display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px; border-bottom: 1px solid #1E293B; padding-bottom: 8px; gap: 8px; }
    .main-title { font-size: 13px; font-weight: 800; letter-spacing: 0.4px; color: #38BDF8; }
    .sub-title { font-size: 10px; color: #94A3B8; margin-top: 2px; }
    .badge-status { background: rgba(56, 189, 248, 0.14); border: 1px solid #38BDF8; color: #38BDF8; font-size: 9px; font-weight: 800; padding: 2px 6px; border-radius: 4px; text-transform: uppercase; white-space: nowrap; }
    .tabs { display: flex; gap: 6px; margin-bottom: 10px; overflow-x: auto; padding-bottom: 2px; }
    .tab-btn { background: #0F172A; border: 1px solid #334155; color: #94A3B8; font-size: 10px; font-weight: 600; padding: 5px 9px; border-radius: 6px; cursor: pointer; white-space: nowrap; }
    .tab-btn.active { background: #0284C7; color: #FFFFFF; border-color: #38BDF8; }
    .metrics-grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 6px; margin-bottom: 10px; }
    .metric-card { background: #0B132B; border: 1px solid #1E293B; border-radius: 6px; padding: 6px 8px; text-align: center; }
    .metric-title { font-size: 8px; color: #64748B; text-transform: uppercase; font-weight: 700; }
    .metric-value { font-size: 11px; font-weight: 800; margin-top: 2px; font-family: monospace; }
    .chart-container { background: #0B132B; border: 1px solid #1E293B; border-radius: 8px; padding: 10px; min-height: 150px; position: relative; }
    .empty-state { display: flex; flex-direction: column; justify-content: center; align-items: center; text-align: center; min-height: 130px; gap: 6px; padding: 8px; }
    .empty-title { color: #FDE68A; font-size: 11px; font-weight: 700; }
    .empty-desc { color: #94A3B8; font-size: 10px; line-height: 1.45; }
    .info-box { margin-top: 8px; background: rgba(2, 132, 199, 0.08); border: 1px solid rgba(56, 189, 248, 0.3); border-radius: 6px; padding: 8px 10px; font-size: 10px; color: #CBD5E1; line-height: 1.45; }
    .info-tag { font-weight: 700; color: #38BDF8; }
    .json-code { background: #030712; border: 1px solid #1F2937; border-radius: 6px; padding: 8px; font-family: monospace; font-size: 9px; color: #A7F3D0; max-height: 170px; overflow-y: auto; white-space: pre-wrap; }
    .panel-hidden { display: none; }
    svg.chart-svg { width: 100%; height: 175px; display: block; }
  </style>
</head>
<body>
  <div id="root">
    <div class="header">
      <div>
        <div class="main-title">$hdrTitle</div>
        <div class="sub-title">$safeSector • Tmag = $tmagStr • d = $starDistStr pc</div>
      </div>
      <span class="badge-status">$safeStatusBadge</span>
    </div>
    <div class="tabs">
      <button type="button" class="tab-btn active" data-tab="transit">$tabTransitLbl</button>
      <button type="button" class="tab-btn" data-tab="symmetry">$tabSymmetryLbl</button>
      <button type="button" class="tab-btn" data-tab="astro">$tabAstroLbl</button>
      <button type="button" class="tab-btn" data-tab="json">$tabJsonLbl</button>
    </div>
    <div class="metrics-grid">
      <div class="metric-card"><div class="metric-title">$depthTitle</div><div class="metric-value" style="color:#00E5FF;">$depthLabel</div></div>
      <div class="metric-card"><div class="metric-title">$symTitle</div><div class="metric-value" style="color:#00E676;">$symmetryLabel</div></div>
      <div class="metric-card"><div class="metric-title">$snrTitle</div><div class="metric-value" style="color:#38BDF8;">$snrLabel</div></div>
      <div class="metric-card"><div class="metric-title">$radTitle</div><div class="metric-value" style="color:#FFD600;">$radiusLabel</div></div>
    </div>

    <div class="chart-container" id="panel-transit">
      <div id="transit-chart-host">
        <div class="empty-state">
          <div class="empty-title">$emptyTransitTitle</div>
          <div class="empty-desc">$safeVettingNotes</div>
          <div class="empty-desc" style="color:#38BDF8;">$emptyTransitNote</div>
        </div>
      </div>
    </div>

    <div class="chart-container panel-hidden" id="panel-symmetry">
      <div id="symmetry-chart-host">
        <div class="empty-state">
          <div class="empty-title">$emptySymTitle</div>
          <div class="empty-desc">$safeNoise</div>
        </div>
      </div>
    </div>

    <div class="chart-container panel-hidden" id="panel-astro" style="font-size:10px; line-height:1.65;">
      <div style="color:#FDE68A; font-weight:bold; margin-bottom:4px;">$hostHdr</div>
      <div>$coordLine</div>
      <div>$tmagLine</div>
      <div>$starParamsLine</div>
      <div>$distLine</div>
      <div>$planStatLine</div>
      <div>$dispLine</div>
    </div>

    <div class="chart-container panel-hidden" id="panel-json">
      <div class="json-code">$reportDataPrettyJson</div>
      <div style="margin-top:6px; display:flex; gap:8px; font-size:10px;">
        <a href="$safeAdsUrl" target="_blank" style="color:#38BDF8;">NASA ADS</a>
        <a href="$safeArxivUrl" target="_blank" style="color:#38BDF8;">arXiv astro-ph</a>
        <a href="$safeSimbadUrl" target="_blank" style="color:#38BDF8;">CDS SIMBAD</a>
      </div>
    </div>

    <div class="info-box">
      <span class="info-tag">$footerTag</span>$safeDisposition ($safeDataSource)$footerSuffix
    </div>
  </div>
  <script>
    (function() {
      var transitData = $transitPointsJson;
      var symmetryData = $symmetryPointsJson;

      function switchTab(tab) {
        var btns = document.querySelectorAll('.tab-btn');
        for (var i = 0; i < btns.length; i++) {
          btns[i].classList.toggle('active', btns[i].getAttribute('data-tab') === tab);
        }
        ['transit', 'symmetry', 'astro', 'json'].forEach(function(id) {
          var el = document.getElementById('panel-' + id);
          if (el) el.classList.toggle('panel-hidden', id !== tab);
        });
      }

      var tabButtons = document.querySelectorAll('.tab-btn');
      for (var b = 0; b < tabButtons.length; b++) {
        (function(btn) {
          btn.addEventListener('click', function() { switchTab(btn.getAttribute('data-tab')); });
        })(tabButtons[b]);
      }

      function renderSeriesSvg(hostId, points, xKey, yKey, lineKey) {
        if (!Array.isArray(points) || points.length === 0) return;
        var host = document.getElementById(hostId);
        if (!host) return;
        var xs = points.map(function(p) { return Number(p[xKey]); }).filter(isFinite);
        var ys = points.map(function(p) { return Number(p[yKey]); }).filter(isFinite);
        if (xs.length === 0 || ys.length === 0) return;
        var minX = Math.min.apply(null, xs), maxX = Math.max.apply(null, xs);
        var minY = Math.min.apply(null, ys), maxY = Math.max.apply(null, ys);
        if (maxX === minX) { minX -= 1; maxX += 1; }
        if (maxY === minY) { minY -= 0.001; maxY += 0.001; }
        var W = 340, H = 165, pad = 26;
        function sx(v) { return pad + ((v - minX) / (maxX - minX)) * (W - 2 * pad); }
        function sy(v) { return H - pad - ((v - minY) / (maxY - minY)) * (H - 2 * pad); }
        var ns = 'http://www.w3.org/2000/svg';
        var svg = document.createElementNS(ns, 'svg');
        svg.setAttribute('viewBox', '0 0 ' + W + ' ' + H);
        svg.setAttribute('class', 'chart-svg');
        points.forEach(function(p) {
          var xv = Number(p[xKey]), yv = Number(p[yKey]);
          if (!isFinite(xv) || !isFinite(yv)) return;
          var c = document.createElementNS(ns, 'circle');
          c.setAttribute('cx', sx(xv).toFixed(1));
          c.setAttribute('cy', sy(yv).toFixed(1));
          c.setAttribute('r', '2.2');
          c.setAttribute('fill', '#38BDF8');
          svg.appendChild(c);
        });
        if (lineKey) {
          var d = '';
          points.forEach(function(p) {
            var xv = Number(p[xKey]), mv = Number(p[lineKey]);
            if (!isFinite(xv) || !isFinite(mv)) return;
            d += (d ? 'L' : 'M') + sx(xv).toFixed(1) + ',' + sy(mv).toFixed(1);
          });
          if (d) {
            var path = document.createElementNS(ns, 'path');
            path.setAttribute('d', d);
            path.setAttribute('fill', 'none');
            path.setAttribute('stroke', '#FFD600');
            path.setAttribute('stroke-width', '1.8');
            svg.appendChild(path);
          }
        }
        host.textContent = '';
        host.appendChild(svg);
      }

      renderSeriesSvg('transit-chart-host', transitData, 'phaseHours', 'normalizedFlux', 'modelFlux');
      renderSeriesSvg('symmetry-chart-host', symmetryData, 'timeFromMidTransitHours', 'ingressFlux', 'egressMirroredFlux');
    })();
  </script>
</body>
</html>
""".trimIndent()
    }
}
