package com.synthesis.ui.components.exoplanet

import com.google.gson.Gson
import com.synthesis.domain.model.xilon.Tic167418703PhotometryGenerator
import com.synthesis.domain.model.xilon.Tic167418703ReportData
import com.synthesis.ui.i18n.AppLanguage
import com.synthesis.ui.i18n.AppLanguageManager
import java.util.Locale

/**
 * Builds a responsive, 100% self-contained offline HTML5/SVG dashboard for TIC 167418703
 * strictly bound to parameters in [Tic167418703ReportData].
 *
 * - SYN-538: Uses dynamic Tmag and provenance from [data] (never hardcoded 16.695).
 * - SYN-539: Displays UNKNOWN archive status unless a dated archive query result is supplied.
 * - SYN-542: Validates physical domains of stellar properties (zero/negative/NaN -> N/A).
 * - SYN-543: Zero external CDN script dependencies (100% offline self-contained SVG).
 * - No synthetic transit curves are rendered when real MAST photometry is absent.
 */
object Tic167418703RechartsHtmlBuilder {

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
        data: Tic167418703ReportData = Tic167418703ReportData.DEFAULT,
        language: AppLanguage = AppLanguage.ROMANIAN
    ): String {
        val lang = AppLanguageManager.resolveEffective(language)
        val transitPoints = Tic167418703PhotometryGenerator.generateTransitPoints(data)
        val symmetryPoints = Tic167418703PhotometryGenerator.generateSymmetryPoints(data)

        val transitPointsJson = Gson().toJson(transitPoints)
        val symmetryPointsJson = Gson().toJson(symmetryPoints)

        val depthPpm = data.transitObservationalParameters.depthPpm
        val snrSigma = data.transitObservationalParameters.transitSnrSigma
        val symmetrySigma = data.transitObservationalParameters.profileSymmetryDeltaSigma
        val periodDays = data.transitObservationalParameters.periodDays
        val durationHours = data.transitObservationalParameters.durationHours
        val planetRadius = data.derivedPlanetaryCharacteristics.planetRadiusEarth

        val daysUnit = when (lang) {
            AppLanguage.ROMANIAN -> "zile"
            AppLanguage.ITALIAN -> "giorni"
            AppLanguage.GERMAN -> "Tage"
            else -> "days"
        }
        val hoursUnit = when (lang) {
            AppLanguage.ROMANIAN -> "ore"
            AppLanguage.ITALIAN -> "ore"
            AppLanguage.GERMAN -> "Std."
            else -> "h"
        }

        val hasTransit = transitPoints.isNotEmpty() && depthPpm.isFinite() && depthPpm > 0.0
        val depthLabel = if (depthPpm.isFinite() && depthPpm > 0.0) "${depthPpm.toInt()} ppm" else "N/A"
        val symmetryLabel = if (symmetrySigma != null && symmetrySigma.isFinite() && symmetrySigma >= 0.0) String.format(Locale.US, "%.2fσ", symmetrySigma) else "N/A"
        val snrLabel = if (snrSigma.isFinite() && snrSigma > 0.0) String.format(Locale.US, "%.1fσ", snrSigma) else "N/A"
        val radiusLabel = if (planetRadius.isFinite() && planetRadius > 0.0) String.format(Locale.US, "%.2f R⊕", planetRadius) else "N/A"
        val periodLabel = if (periodDays.isFinite() && periodDays > 0.0) String.format(Locale.US, "%.2f $daysUnit", periodDays) else "N/A"
        val durationLabel = if (durationHours.isFinite() && durationHours > 0.0) String.format(Locale.US, "%.2f $hoursUnit", durationHours) else "N/A"

        // SYN-538 & SYN-542: Dynamic Tmag and domain-validated stellar properties
        val tmagStr = formatMagnitude(data.tessMag)
        val starRadiusStr = formatPositiveMetric(data.hostStellarProperties.starRadiusSolar, "%.3f")
        val starMassStr = formatPositiveMetric(data.hostStellarProperties.starMassSolar, "%.2f")
        val starTeffStr = formatPositiveMetric(data.hostStellarProperties.starTeffKelvin, "%.0f")

        // SYN-539: Never assert absence of TOI/TCE in MAST without a dated archive query
        val verifiedStatus = data.archiveQueryStatus?.trim()?.takeIf { it.isNotBlank() }
        val verifiedDate = data.archiveVerifiedAtIso?.trim()?.takeIf { it.isNotBlank() }
        val hasDatedArchiveQuery = verifiedStatus != null && verifiedDate != null
        val badgeText = when {
            hasTransit -> when (lang) {
                AppLanguage.ROMANIAN -> "TRANZIT DETECTAT"
                AppLanguage.ITALIAN -> "TRANSITO RILEVATO"
                AppLanguage.GERMAN -> "TRANSIT ERKANNT"
                else -> "TRANSIT DETECTED"
            }
            hasDatedArchiveQuery -> verifiedStatus!!
            else -> when (lang) {
                AppLanguage.ROMANIAN -> "NECUNOSCUT (OFFLINE)"
                AppLanguage.ITALIAN -> "SCONOSCIUTO (OFFLINE)"
                AppLanguage.GERMAN -> "UNBEKANNT (OFFLINE)"
                else -> "UNKNOWN (OFFLINE)"
            }
        }
        val archiveSummaryText = when {
            hasDatedArchiveQuery -> when (lang) {
                AppLanguage.ROMANIAN -> "Interogare arhivă ($verifiedDate): $verifiedStatus"
                AppLanguage.ITALIAN -> "Interrogazione archivio ($verifiedDate): $verifiedStatus"
                AppLanguage.GERMAN -> "Archivabfrage ($verifiedDate): $verifiedStatus"
                else -> "Archive query ($verifiedDate): $verifiedStatus"
            }
            else -> when (lang) {
                AppLanguage.ROMANIAN -> "Statut MAST/TOI: NECUNOSCUT (fără interogare arhivă datată; lipsa curbei locale nu demonstrează absența TCE/TOI)"
                AppLanguage.ITALIAN -> "Stato MAST/TOI: SCONOSCIUTO (nessuna query d'archivio datata; l'assenza locale non dimostra l'assenza di TCE/TOI)"
                AppLanguage.GERMAN -> "MAST/TOI-Status: UNBEKANNT (keine datierte Archivabfrage; fehlende lokale Kurve beweist kein Fehlen von TCE/TOI)"
                else -> "MAST/TOI Status: UNKNOWN (no dated archive query; missing local light curve does not prove absence of TCE/TOI)"
            }
        }
        val sourceFallback = when (lang) {
            AppLanguage.ROMANIAN -> "Sursă nespecificată"
            AppLanguage.ITALIAN -> "Fonte non specificata"
            AppLanguage.GERMAN -> "Quelle nicht angegeben"
            else -> "Unspecified source"
        }
        val sourceProvenance = data.dataSource.ifBlank { sourceFallback }

        val safeTicId = escapeHtml(data.ticId)
        val safeBadge = escapeHtml(badgeText)
        val safeArchiveSummary = escapeHtml(archiveSummaryText)
        val safeSource = escapeHtml(sourceProvenance)

        val docTitle = when (lang) {
            AppLanguage.ROMANIAN -> "TIC $safeTicId • Dosar TIC v8.2 &amp; Fotometrie"
            AppLanguage.ITALIAN -> "TIC $safeTicId • Dossier TIC v8.2 e Fotometria"
            AppLanguage.GERMAN -> "TIC $safeTicId • TIC-v8.2-Dossier &amp; Photometrie"
            else -> "TIC $safeTicId • TIC v8.2 Dossier &amp; Photometry"
        }
        val hdrTitle = when (lang) {
            AppLanguage.ROMANIAN -> "TIC $safeTicId • DOSAR CATALOG TIC v8.2"
            AppLanguage.ITALIAN -> "TIC $safeTicId • DOSSIER CATALOGO TIC v8.2"
            AppLanguage.GERMAN -> "TIC $safeTicId • KATALOG-DOSSIER TIC v8.2"
            else -> "TIC $safeTicId • TIC v8.2 CATALOG DOSSIER"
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
        val tabTransitLbl = when (lang) {
            AppLanguage.ROMANIAN -> "📉 Fotometrie"
            AppLanguage.ITALIAN -> "📉 Fotometria"
            AppLanguage.GERMAN -> "📉 Photometrie"
            else -> "📉 Photometry"
        }
        val tabSymLbl = when (lang) {
            AppLanguage.ROMANIAN -> "⚖️ Simetrie"
            AppLanguage.ITALIAN -> "⚖️ Simmetria"
            AppLanguage.GERMAN -> "⚖️ Symmetrie"
            else -> "⚖️ Symmetry"
        }
        val tabCtoiLbl = when (lang) {
            AppLanguage.ROMANIAN -> "📋 Catalog TIC v8.2"
            AppLanguage.ITALIAN -> "📋 Catalogo TIC v8.2"
            AppLanguage.GERMAN -> "📋 Katalog TIC v8.2"
            else -> "📋 TIC v8.2 Catalog"
        }
        val emptyTransitTitle = when (lang) {
            AppLanguage.ROMANIAN -> "Fără curbă de lumină locală încărcată pentru TIC $safeTicId"
            AppLanguage.ITALIAN -> "Nessuna curva di luce locale caricata per TIC $safeTicId"
            AppLanguage.GERMAN -> "Keine lokale Lichtkurve für TIC $safeTicId geladen"
            else -> "No local light curve loaded for TIC $safeTicId"
        }
        val reportedTmagLine = when (lang) {
            AppLanguage.ROMANIAN -> "Tmag raportat: $tmagStr (Sursă: $safeSource). Nu se generează date sintetice."
            AppLanguage.ITALIAN -> "Tmag riportato: $tmagStr (Fonte: $safeSource). Nessun dato sintetico generato."
            AppLanguage.GERMAN -> "Gemeldeter Tmag: $tmagStr (Quelle: $safeSource). Keine synthetischen Daten erzeugt."
            else -> "Reported Tmag: $tmagStr (Source: $safeSource). No synthetic data is generated."
        }
        val emptySymTitle = when (lang) {
            AppLanguage.ROMANIAN -> "Simetrie Ingress/Egress nedisponibilă"
            AppLanguage.ITALIAN -> "Simmetria Ingress/Egress non disponibile"
            AppLanguage.GERMAN -> "Ingress/Egress-Symmetrie nicht verfügbar"
            else -> "Ingress/Egress symmetry unavailable"
        }
        val emptySymDesc = when (lang) {
            AppLanguage.ROMANIAN -> "Analiza de simetrie necesită o curbă de lumină reală cu tranzit detectat."
            AppLanguage.ITALIAN -> "L'analisi di simmetria richiede una curva di luce reale con transito rilevato."
            AppLanguage.GERMAN -> "Die Symmetrieanalyse erfordert eine echte Lichtkurve mit erkanntem Transit."
            else -> "Symmetry analysis requires a real light curve with a detected transit."
        }
        val catProvHdr = when (lang) {
            AppLanguage.ROMANIAN -> "DATE CATALOG &amp; PROVENIENȚĂ"
            AppLanguage.ITALIAN -> "DATI CATALOGO E PROVENIENZA"
            AppLanguage.GERMAN -> "KATALOGDATEN &amp; HERKUNFT"
            else -> "CATALOG DATA &amp; PROVENANCE"
        }
        val tmagBullet = when (lang) {
            AppLanguage.ROMANIAN -> "• Magnitudine TESS (Tmag): $tmagStr"
            AppLanguage.ITALIAN -> "• Magnitudine TESS (Tmag): $tmagStr"
            AppLanguage.GERMAN -> "• TESS-Helligkeit (Tmag): $tmagStr"
            else -> "• TESS Magnitude (Tmag): $tmagStr"
        }
        val starBullet = when (lang) {
            AppLanguage.ROMANIAN -> "• Rază Stea: $starRadiusStr R☉ | Masă Stea: $starMassStr M☉ | Teff: $starTeffStr K"
            AppLanguage.ITALIAN -> "• Raggio Stella: $starRadiusStr R☉ | Massa Stella: $starMassStr M☉ | Teff: $starTeffStr K"
            AppLanguage.GERMAN -> "• Sternradius: $starRadiusStr R☉ | Sternmasse: $starMassStr M☉ | Teff: $starTeffStr K"
            else -> "• Star Radius: $starRadiusStr R☉ | Star Mass: $starMassStr M☉ | Teff: $starTeffStr K"
        }
        val perDurBullet = when (lang) {
            AppLanguage.ROMANIAN -> "• Perioadă / Durată Tranzit: $periodLabel / $durationLabel"
            AppLanguage.ITALIAN -> "• Periodo / Durata Transito: $periodLabel / $durationLabel"
            AppLanguage.GERMAN -> "• Transitperiode / -dauer: $periodLabel / $durationLabel"
            else -> "• Transit Period / Duration: $periodLabel / $durationLabel"
        }
        val provBullet = when (lang) {
            AppLanguage.ROMANIAN -> "• Proveniență: $safeSource"
            AppLanguage.ITALIAN -> "• Provenienza: $safeSource"
            AppLanguage.GERMAN -> "• Herkunft: $safeSource"
            else -> "• Provenance: $safeSource"
        }
        val footerTag = when (lang) {
            AppLanguage.ROMANIAN -> "ℹ️ Statut Audit (Offline Self-Contained): "
            AppLanguage.ITALIAN -> "ℹ️ Stato Audit (Offline Autonomo): "
            AppLanguage.GERMAN -> "ℹ️ Audit-Status (Offline Eigenständig): "
            else -> "ℹ️ Audit Status (Offline Self-Contained): "
        }
        val footerText = when (lang) {
            AppLanguage.ROMANIAN -> "Valorile provin din raportul transmis ($safeSource). Nicio curbă fotometrică sintetică nu este inventată; fără dependențe CDN externe."
            AppLanguage.ITALIAN -> "I valori provengono dal report fornito ($safeSource). Nessuna curva fotometrica sintetica inventata; nessuna dipendenza CDN esterna."
            AppLanguage.GERMAN -> "Die Werte stammen aus dem übermittelten Bericht ($safeSource). Keine synthetische Lichtkurve erfunden; keine externen CDN-Abhängigkeiten."
            else -> "Values originate from the supplied report ($safeSource). No synthetic photometric curves are invented; zero external CDN dependencies."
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
      background-color: #070B14;
      color: #E2E8F0;
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
      padding: 10px;
      overflow-x: hidden;
      user-select: none;
    }
    .header {
      display: flex;
      justify-content: space-between;
      align-items: center;
      margin-bottom: 8px;
      padding-bottom: 8px;
      border-bottom: 1px solid #1E293B;
      gap: 8px;
    }
    .main-title { font-size: 13px; font-weight: 800; color: #00E5FF; letter-spacing: 0.4px; }
    .sub-title { font-size: 10px; color: #94A3B8; margin-top: 2px; }
    .badge-status {
      font-size: 9px;
      font-weight: 800;
      padding: 3px 8px;
      border-radius: 4px;
      background: rgba(56, 189, 248, 0.14);
      color: #38BDF8;
      border: 1px solid #38BDF8;
      text-transform: uppercase;
      white-space: nowrap;
    }
    .metrics-grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 6px; margin-bottom: 8px; }
    .metric-card { background: #0B1120; border: 1px solid #1E293B; border-radius: 6px; padding: 6px 4px; text-align: center; }
    .metric-title { font-size: 8px; color: #64748B; text-transform: uppercase; font-weight: 700; }
    .metric-value { font-size: 11px; font-weight: 800; font-family: monospace; margin-top: 2px; }
    .tabs-bar { display: flex; gap: 4px; margin-bottom: 8px; }
    .tab-btn {
      flex: 1; background: #0F172A; border: 1px solid #1E293B; color: #94A3B8;
      font-size: 9.5px; font-weight: 700; padding: 6px 2px; border-radius: 6px;
      cursor: pointer; text-align: center;
    }
    .tab-btn.active { background: rgba(0, 229, 255, 0.15); border-color: #00E5FF; color: #00E5FF; }
    .chart-container { background: #090E1A; border: 1px solid #1E293B; border-radius: 8px; padding: 10px; min-height: 150px; }
    .empty-state { display: flex; flex-direction: column; justify-content: center; align-items: center; text-align: center; min-height: 130px; gap: 6px; padding: 6px; }
    .empty-title { color: #FDE68A; font-size: 11px; font-weight: 700; }
    .empty-desc { color: #94A3B8; font-size: 10px; line-height: 1.45; }
    .info-box {
      margin-top: 8px; background: #0B132B; border: 1px solid rgba(0, 229, 255, 0.3);
      border-radius: 6px; padding: 8px; font-size: 9.5px; line-height: 1.45; color: #CBD5E1;
    }
    .info-tag { font-weight: 700; color: #38BDF8; }
    .panel-hidden { display: none; }
    svg.chart-svg { width: 100%; height: 170px; display: block; }
  </style>
</head>
<body>
  <div id="root">
    <div class="header">
      <div>
        <div class="main-title">$hdrTitle</div>
        <div class="sub-title">Tmag = $tmagStr • Teff = $starTeffStr K • R★ = $starRadiusStr R☉ • M★ = $starMassStr M☉</div>
      </div>
      <span class="badge-status">$safeBadge</span>
    </div>
    <div class="metrics-grid">
      <div class="metric-card"><div class="metric-title">$depthTitle</div><div class="metric-value" style="color:#00E5FF;">$depthLabel</div></div>
      <div class="metric-card"><div class="metric-title">$symTitle</div><div class="metric-value" style="color:#00E676;">$symmetryLabel</div></div>
      <div class="metric-card"><div class="metric-title">$snrTitle</div><div class="metric-value" style="color:#38BDF8;">$snrLabel</div></div>
      <div class="metric-card"><div class="metric-title">$radTitle</div><div class="metric-value" style="color:#FFD600;">$radiusLabel</div></div>
    </div>
    <div class="tabs-bar">
      <button type="button" class="tab-btn active" data-tab="transit">$tabTransitLbl</button>
      <button type="button" class="tab-btn" data-tab="symmetry">$tabSymLbl</button>
      <button type="button" class="tab-btn" data-tab="ctoi">$tabCtoiLbl</button>
    </div>
    <div class="chart-container" id="panel-transit">
      <div id="transit-chart-host">
        <div class="empty-state">
          <div class="empty-title">$emptyTransitTitle</div>
          <div class="empty-desc">$safeArchiveSummary</div>
          <div class="empty-desc">$reportedTmagLine</div>
        </div>
      </div>
    </div>
    <div class="chart-container panel-hidden" id="panel-symmetry">
      <div id="symmetry-chart-host">
        <div class="empty-state">
          <div class="empty-title">$emptySymTitle</div>
          <div class="empty-desc">$emptySymDesc</div>
        </div>
      </div>
    </div>
    <div class="chart-container panel-hidden" id="panel-ctoi" style="font-size:10px; line-height:1.65;">
      <div style="color:#00E5FF; font-weight:bold; margin-bottom:4px;">$catProvHdr</div>
      <div>• TIC ID: $safeTicId</div>
      <div>$tmagBullet</div>
      <div>$starBullet</div>
      <div>$perDurBullet</div>
      <div>$provBullet</div>
      <div>• $safeArchiveSummary</div>
    </div>
    <div class="info-box">
      <span class="info-tag">$footerTag</span>
      $footerText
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
        document.getElementById('panel-transit').classList.toggle('panel-hidden', tab !== 'transit');
        document.getElementById('panel-symmetry').classList.toggle('panel-hidden', tab !== 'symmetry');
        document.getElementById('panel-ctoi').classList.toggle('panel-hidden', tab !== 'ctoi');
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
        var W = 340, H = 160, pad = 26;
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
