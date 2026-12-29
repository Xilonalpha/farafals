package com.synthesis.ui.screens

import com.synthesis.domain.model.ExoplanetCandidate
import com.synthesis.domain.model.archivePopulationFlags
import com.synthesis.domain.model.archiveChartRadius
import com.synthesis.ui.i18n.AppLanguage
import com.synthesis.ui.i18n.AppLanguageManager
import org.json.JSONArray
import org.json.JSONObject

object RechartsDashboardHtmlBuilder {
    internal enum class ArchiveOrigin(val labelKey: String) {
        BUNDLED("bundled"), SAVED_NASA("savedNasa"), SESSION_NASA("sessionNasa"), UNVERIFIED("unverifiedOrigin")
    }

    internal fun archiveOrigin(candidate: ExoplanetCandidate): ArchiveOrigin = when {
        candidate.archiveRetrievedAtMillis?.let { it > 0L } == true && candidate.isLocalSnapshot -> ArchiveOrigin.SAVED_NASA
        candidate.archiveRetrievedAtMillis?.let { it > 0L } == true -> ArchiveOrigin.SESSION_NASA
        candidate.isLocalSnapshot && candidate.isBundledArchiveRecord -> ArchiveOrigin.BUNDLED
        else -> ArchiveOrigin.UNVERIFIED
    }

    internal data class PopulationChartScope(
        val inputRows: Int,
        val bundledRows: Int,
        val originCounts: Map<ArchiveOrigin, Int>,
        val confirmedRows: Int,
        val screeningRows: Int,
        val habitableZoneRows: Int,
        val unvettedRows: Int,
        val chartEligibleRows: Int,
        val radiusEligibleRows: Int,
        val massEligibleRows: Int,
        val chartSample: List<ExoplanetCandidate>
    )

    /** Counts every entry in the supplied, already bounded detail page. */
    internal fun chartScope(candidates: List<ExoplanetCandidate>): PopulationChartScope {
        val eligible = candidates.filter { c ->
            c.orbitalPeriodDays?.let { it.isFinite() && it > 0.0 } == true &&
                (archiveChartRadius(c) != null || archiveChartMass(c) != null)
        }
        val flags = candidates.map(::archivePopulationFlagsForChart)
        val origins = candidates.groupingBy(::archiveOrigin).eachCount()
        return PopulationChartScope(candidates.size, origins[ArchiveOrigin.BUNDLED] ?: 0, origins,
            flags.count { it.confirmed }, flags.count { it.hasScreeningFlag },
            flags.count { it.inHabitableZone }, flags.count { it.unvetted },
            eligible.size, eligible.count { archiveChartRadius(it) != null },
            eligible.count { archiveChartMass(it) != null }, eligible)
    }

    private fun archivePopulationFlagsForChart(c: ExoplanetCandidate) = archivePopulationFlags(c)

    /**
     * SYN-487, SYN-488, SYN-489: Builds validated JSON payload for log-log plotting.
     * - Rejects non-finite or non-positive orbital periods (P <= 0, NaN, Infinity).
     * - Sanitizes all numeric fields so NaN/Infinity never throw in JSONObject.put or break log axes.
     * - Separates orthogonal flags (isConfirmed, inHz, unvetted, hasScreeningFlag) so confirmed planets
     *   in the HZ or with anomalies are never dropped by the Confirmed filter.
     */
    internal fun buildPlottableJsonArray(candidates: List<ExoplanetCandidate>): JSONArray {
        val jsonArray = JSONArray()

        candidates.forEach { c ->
            val p = c.orbitalPeriodDays?.takeIf { it.isFinite() && it > 0.0 } ?: return@forEach
            val r = archiveChartRadius(c)
            val m = archiveChartMass(c)

            // Require at least valid positive period and either valid positive mass or radius
            if (r == null && m == null) return@forEach

            val safeTemp = c.equilibriumTempK?.takeIf { it.isFinite() && it > 0.0 }
            val flags = archivePopulationFlags(c, applySingleStarHabitableZone = !c.isCircumbinary)

            val obj = JSONObject()
            obj.put("id", c.toiId)
            obj.put("key", c.archiveObjectKey ?: "${c.catalogSource.name}|${c.toiId}|${c.ticId}")
            obj.put("tic", c.ticId)
            obj.put("kic", c.kicId.orEmpty())
            obj.put("period", p)
            if (m != null) obj.put("mass", m) else obj.put("mass", JSONObject.NULL)
            if (r != null) obj.put("radius", r) else obj.put("radius", JSONObject.NULL)
            if (safeTemp != null) obj.put("temp", safeTemp) else obj.put("temp", JSONObject.NULL)
            obj.put("inHz", flags.inHabitableZone)
            obj.put("isConfirmed", flags.confirmed)
            obj.put("unvetted", flags.unvetted)
            obj.put("hasScreeningFlag", flags.hasScreeningFlag)
            obj.put("screeningFlag", flags.screeningFlag.orEmpty())
            obj.put("source", c.catalogSource.displayName)
            val origin = archiveOrigin(c)
            obj.put("bundled", origin == ArchiveOrigin.BUNDLED)
            obj.put("origin", origin.labelKey)
            obj.put("table", c.archiveTable.orEmpty())
            obj.put("radiusReference", (c.parameterReferences["pl_rade"] ?: c.parameterReferences["koi_prad"]).orEmpty())
            obj.put("massReference", c.parameterReferences["pl_bmasse"].orEmpty())
            obj.put("massProvenance", c.nasaMassProvenance.orEmpty())
            obj.put("retrieved", c.archiveRetrievedAtMillis?.takeIf { it > 0L }?.let { java.time.Instant.ofEpochMilli(it).toString() }.orEmpty())
            obj.put("badgeColor", String.format(java.util.Locale.US, "#%06X", (0xFFFFFF and c.catalogSource.badgeColorHex.toInt())))

            // Display styling category only (never used to exclude confirmed objects from Confirmed filter)
            val category = when {
                flags.hasScreeningFlag -> "SCREENING_FLAG"
                flags.unvetted -> "UNVETTED"
                flags.inHabitableZone -> "IN_HZ"
                flags.confirmed -> "CONFIRMED"
                else -> "CANDIDATE"
            }
            obj.put("category", category)

            jsonArray.put(obj)
        }
        return jsonArray
    }

    internal fun archiveOriginLabel(origin: ArchiveOrigin, language: AppLanguage): String =
        scopeTranslations(language).getValue(origin.labelKey)

    private fun scopeTranslations(language: AppLanguage): Map<String, String> {
        val keys = listOf("loadedScope", "bundled", "sessionNasa", "savedNasa", "unverifiedOrigin", "sampleScope",
            "scopeNote", "chartShown", "axisEligible", "radiusReference", "massReference",
            "shortPeriod", "kpiAnom", "fAnom", "legAnom", "kpiPlot", "kpiConf", "retrieved")
        val values = when (language) {
            AppLanguage.ROMANIAN -> listOf(
                "Înregistrări încărcate", "Catalog inclus", "Import NASA din sesiune", "Import NASA salvat", "Proveniență neconfirmată", "Puncte pe pagina curentă",
                "Numărătorile se referă doar la pagina curentă. Folosește distribuția pentru întregul catalog combinat.",
                "Afișate pe axă în această pagină", "Eligibile pe axă", "Referința razei", "Referința masei",
                "Perioadă de catalog ultra-scurtă (<1 zi)", "Perioade sub o zi", "Sub o zi", "Perioadă de catalog sub o zi",
                "Eligibile pentru grafic / încărcate", "Confirmate în datele încărcate", "Descărcat la (UTC)"
            )
            AppLanguage.ITALIAN -> listOf(
                "Record caricati", "Catalogo incluso", "Import NASA della sessione", "Import NASA salvato", "Provenienza non verificata", "Punti della pagina corrente",
                "I totali riguardano solo la pagina corrente. Usa la distribuzione per il catalogo combinato.",
                "Mostrati sull’asse nella pagina", "Idonei per asse", "Riferimento del raggio", "Riferimento della massa",
                "Periodo catalogato ultra-corto (<1 giorno)", "Periodi sotto un giorno", "Sotto un giorno", "Periodo catalogato sotto un giorno",
                "Idonei al grafico / caricati", "Confermati nei dati caricati", "Recuperato il (UTC)"
            )
            AppLanguage.GERMAN -> listOf(
                "Geladene Datensätze", "Mitgelieferter Katalog", "NASA-Import dieser Sitzung", "Gespeicherter NASA-Import", "Herkunft nicht verifiziert", "Punkte der aktuellen Seite",
                "Die Summen gelten nur für diese Seite. Die Verteilung umfasst den kombinierten Katalog.",
                "Auf der Achse in dieser Seite angezeigt", "Für Achse geeignet", "Radiusreferenz", "Massenreferenz",
                "Ultrakurze Katalogperiode (<1 Tag)", "Perioden unter einem Tag", "Unter einem Tag", "Katalogperiode unter einem Tag",
                "Darstellbar / geladen", "Bestätigt in geladenen Daten", "Abgerufen am (UTC)"
            )
            else -> listOf(
                "Loaded records", "Bundled catalogue", "NASA import this session", "Saved NASA import", "Origin unverified", "Points on current page",
                "Counts cover this page only. Use distributions for the combined catalogue.",
                "Shown on axis on this page", "Axis-eligible records", "Radius reference", "Mass reference",
                "Ultra-short catalog period (<1 day)", "Periods under one day", "Under one day", "Catalog period under one day",
                "Chart-eligible / loaded", "Confirmed in loaded records", "Retrieved at (UTC)"
            )
        }
        check(keys.size == values.size)
        return keys.zip(values).toMap()
    }

    fun buildHtml(
        candidates: List<ExoplanetCandidate>,
        language: AppLanguage = AppLanguage.ROMANIAN
    ): String {
        val lang = AppLanguageManager.resolveEffective(language)
        val scope = chartScope(candidates)
        val jsonArray = buildPlottableJsonArray(scope.chartSample)
        // Escape </script> sequence defensively before embedding JSON in <script>
        val rawDataJson = jsonArray.toString().replace("</", "<\\/")

        val i18nMap = when (lang) {
            AppLanguage.ROMANIAN -> mapOf(
                "docTitle" to "SYNTHESIS Tablou Exoplanete",
                "hint" to "Atinge orice punct din grafic pentru a inspecta parametrii fizici ai exoplanetei.",
                "rowPeriod" to "Perioadă Orbitală:",
                "daysUnit" to "zile",
                "dayTick" to "z",
                "rowMass" to "Masă:",
                "rowRadius" to "Rază:",
                "rowTemp" to "Temperatură:",
                "hzTag" to "★ În Zona Locuibilă Circumstelară (HZ — nu confirmă locuibilitatea)",
                "kpiPlot" to "Plottable/Total",
                "kpiAnom" to "Anomalii",
                "kpiHz" to "În HZ (Zonă)",
                "kpiConf" to "Confirmate",
                "btnMass" to "Perioadă vs. Masă (M⊕)",
                "btnRadius" to "Perioadă vs. Rază (R⊕)",
                "fAll" to "Plottable",
                "fConf" to "Confirmate",
                "fAnom" to "Anomalii",
                "fHz" to "În HZ",
                "fUnv" to "Neverificate",
                "titleMass" to "PERIOADĂ vs. MASĂ (log-log)",
                "titleRadius" to "PERIOADĂ vs. RAZĂ (log-log)",
                "shownMid" to " afișate din ",
                "legAnom" to "Anomalie (Deșert / USP)",
                "legUnv" to "Candidat Neverificat",
                "legHz" to "În Zona Locuibilă (HZ)",
                "legConf" to "Confirmare în catalog"
            )
            AppLanguage.ITALIAN -> mapOf(
                "docTitle" to "SYNTHESIS Dashboard Esopianeti",
                "hint" to "Tocca qualsiasi punto nel grafico per ispezionare i parametri fisici dell'esopianeta.",
                "rowPeriod" to "Periodo Orbitale:",
                "daysUnit" to "giorni",
                "dayTick" to "g",
                "rowMass" to "Massa:",
                "rowRadius" to "Raggio:",
                "rowTemp" to "Temperatura:",
                "hzTag" to "★ Nella Zona Abitabile Circumstellare (HZ — non conferma l'abitabilità)",
                "kpiPlot" to "Tracciabili/Totale",
                "kpiAnom" to "Anomalie",
                "kpiHz" to "In HZ (Zona)",
                "kpiConf" to "Confermati",
                "btnMass" to "Periodo vs. Massa (M⊕)",
                "btnRadius" to "Periodo vs. Raggio (R⊕)",
                "fAll" to "Tracciabili",
                "fConf" to "Confermati",
                "fAnom" to "Anomalie",
                "fHz" to "In HZ",
                "fUnv" to "Non Verificati",
                "titleMass" to "PERIODO vs. MASSA (log-log)",
                "titleRadius" to "PERIODO vs. RAGGIO (log-log)",
                "shownMid" to " mostrati su ",
                "legAnom" to "Anomalia (Deserto / USP)",
                "legUnv" to "Candidato Non Verificato",
                "legHz" to "Nella Zona Abitabile (HZ)",
                "legConf" to "Conferma da catalogo"
            )
            AppLanguage.GERMAN -> mapOf(
                "docTitle" to "SYNTHESIS Exoplaneten-Dashboard",
                "hint" to "Tippe auf einen Punkt im Diagramm, um die physikalischen Parameter des Exoplaneten zu prüfen.",
                "rowPeriod" to "Umlaufzeit:",
                "daysUnit" to "Tage",
                "dayTick" to "T",
                "rowMass" to "Masse:",
                "rowRadius" to "Radius:",
                "rowTemp" to "Temperatur:",
                "hzTag" to "★ In der zirkumstellaren habitablen Zone (HZ — bestätigt keine Bewohnbarkeit)",
                "kpiPlot" to "Darstellbar/Gesamt",
                "kpiAnom" to "Anomalien",
                "kpiHz" to "In HZ (Zone)",
                "kpiConf" to "Bestätigt",
                "btnMass" to "Periode vs. Masse (M⊕)",
                "btnRadius" to "Periode vs. Radius (R⊕)",
                "fAll" to "Darstellbar",
                "fConf" to "Bestätigt",
                "fAnom" to "Anomalien",
                "fHz" to "In HZ",
                "fUnv" to "Ungeprüft",
                "titleMass" to "PERIODE vs. MASSE (log-log)",
                "titleRadius" to "PERIODE vs. RADIUS (log-log)",
                "shownMid" to " angezeigt von ",
                "legAnom" to "Anomalie (Wüste / USP)",
                "legUnv" to "Ungeprüfter Kandidat",
                "legHz" to "In der Habitablen Zone (HZ)",
                "legConf" to "Im Katalog bestätigt"
            )
            else -> mapOf(
                "docTitle" to "SYNTHESIS Exoplanet Dashboard",
                "hint" to "Tap any point on the chart to inspect the exoplanet's physical parameters.",
                "rowPeriod" to "Orbital Period:",
                "daysUnit" to "days",
                "dayTick" to "d",
                "rowMass" to "Mass:",
                "rowRadius" to "Radius:",
                "rowTemp" to "Temperature:",
                "hzTag" to "★ In Circumstellar Habitable Zone (HZ — does not confirm habitability)",
                "kpiPlot" to "Plottable/Total",
                "kpiAnom" to "Anomalies",
                "kpiHz" to "In HZ (Zone)",
                "kpiConf" to "Confirmed",
                "btnMass" to "Period vs. Mass (M⊕)",
                "btnRadius" to "Period vs. Radius (R⊕)",
                "fAll" to "Plottable",
                "fConf" to "Confirmed",
                "fAnom" to "Anomalies",
                "fHz" to "In HZ",
                "fUnv" to "Unvetted",
                "titleMass" to "PERIOD vs. MASS (log-log)",
                "titleRadius" to "PERIOD vs. RADIUS (log-log)",
                "shownMid" to " shown of ",
                "legAnom" to "Anomaly (Desert / USP)",
                "legUnv" to "Unvetted Candidate",
                "legHz" to "In Habitable Zone (HZ)",
                "legConf" to "Confirmed catalog disposition"
            )
        }
        val i18nJson = JSONObject(i18nMap + scopeTranslations(lang)).toString().replace("</", "<\\/")

        return """
<!DOCTYPE html>
<html lang="${lang.code}">
<head>
  <meta charset="UTF-8" />
  <meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>${i18nMap["docTitle"]}</title>
  
  <style>
    * { box-sizing: border-box; margin: 0; padding: 0; }
    body {
      background-color: #0A0E17;
      color: #E2E8F0;
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
      padding: 12px;
      overflow-x: hidden;
    }
    .header-bar {
      display: flex;
      flex-direction: column;
      gap: 8px;
      margin-bottom: 12px;
    }
    .badge-bar {
      display: flex;
      gap: 6px;
      overflow-x: auto;
      padding-bottom: 4px;
    }
    .pill {
      background: #151D2C;
      border: 1px solid #233044;
      color: #94A3B8;
      font-size: 11px;
      padding: 4px 10px;
      border-radius: 999px;
      cursor: pointer;
      white-space: nowrap;
      transition: all 0.2s;
    }
    .pill.active {
      background: #00E5FF;
      color: #0A0E17;
      border-color: #00E5FF;
      font-weight: 700;
    }
    .kpi-row {
      display: grid;
      grid-template-columns: repeat(4, minmax(0, 1fr));
      gap: 6px;
      margin-bottom: 12px;
    }
    .kpi-card {
      background: #111827;
      border: 1px solid #1F2937;
      border-radius: 8px;
      padding: 6px 8px;
      text-align: center;
    }
    .kpi-val { font-size: 14px; font-weight: bold; }
    .kpi-label { font-size: 9px; color: #94A3B8; text-transform: uppercase; overflow-wrap: anywhere; }
    @media (max-width: 430px) {
      .kpi-row { grid-template-columns: repeat(2, minmax(0, 1fr)); }
    }
    
    .chart-container {
      background: #111827;
      border: 1px solid #1F2937;
      border-radius: 12px;
      padding: 12px;
      margin-bottom: 12px;
      position: relative;
    }
    .chart-title {
      font-size: 13px;
      font-weight: bold;
      color: #00E5FF;
      margin-bottom: 8px;
      display: flex;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 4px 8px;
      align-items: baseline;
      overflow-wrap: anywhere;
    }
    .custom-tooltip {
      background: rgba(10, 14, 23, 0.95);
      border: 1px solid #00E5FF;
      border-radius: 8px;
      padding: 8px 12px;
      font-size: 11px;
      box-shadow: 0 4px 14px rgba(0,0,0,0.6);
      max-width: 100%;
      margin-bottom: 10px;
    }
    .tooltip-title { font-weight: bold; color: #00E5FF; font-size: 13px; }
    .tooltip-tic { color: #94A3B8; margin-bottom: 4px; font-size: 10px; }
    .tooltip-row { display: flex; flex-wrap: wrap; overflow-wrap: anywhere; justify-content: space-between; gap: 4px 8px; margin: 2px 0; }
    .anomaly-tag {
      background: rgba(255, 23, 68, 0.2);
      color: #FF1744;
      border: 1px solid #FF1744;
      padding: 2px 6px;
      border-radius: 4px;
      margin-top: 6px;
      font-weight: bold;
      font-size: 10px;
    }
    .legend-row {
      display: flex;
      flex-wrap: wrap;
      gap: 10px;
      margin: 8px 4px;
      font-size: 10px;
      color: #94A3B8;
    }
    .legend-item { display: flex; align-items: center; gap: 4px; }
    .legend-dot { width: 8px; height: 8px; border-radius: 50%; }
  </style>
</head>
<body>
  <div id="root"></div>

  <script>
    const TOTAL_INPUT_COUNT = ${scope.inputRows};
    const TOTAL_BUNDLED = ${scope.bundledRows};
    const TOTAL_SAVED_NASA = ${scope.originCounts[ArchiveOrigin.SAVED_NASA] ?: 0};
    const TOTAL_SESSION_NASA = ${scope.originCounts[ArchiveOrigin.SESSION_NASA] ?: 0};
    const TOTAL_UNVERIFIED = ${scope.originCounts[ArchiveOrigin.UNVERIFIED] ?: 0};
    const TOTAL_CONFIRMED = ${scope.confirmedRows};
    const TOTAL_SCREENING = ${scope.screeningRows};
    const TOTAL_HZ = ${scope.habitableZoneRows};
    const TOTAL_CHART_ELIGIBLE = ${scope.chartEligibleRows};
    const MASS_ELIGIBLE = ${scope.massEligibleRows};
    const RADIUS_ELIGIBLE = ${scope.radiusEligibleRows};
    const RAW_EXOPLANETS = $rawDataJson;
    const I18N = $i18nJson;

    function logBounds(values, defaultMin, defaultMax) {
      let lo = Math.log10(defaultMin), hi = Math.log10(defaultMax);
      for (const v of values) {
        if (!Number.isFinite(v) || v <= 0) continue;
        const l = Math.log10(v);
        lo = Math.min(lo, l + Math.log10(0.8));
        hi = Math.max(hi, l + Math.log10(1.25));
      }
      return [lo, hi];
    }

    function buildLogTicks(minV, maxV) {
      const ticks = [];
      const minPow = Math.floor(Math.log10(minV));
      const maxPow = Math.ceil(Math.log10(maxV));
      for (let p = minPow; p <= maxPow; p++) {
        const base = Math.pow(10, p);
        if (Number.isFinite(base) && base > 0 && base >= minV * 0.99 && base <= maxV * 1.01) ticks.push(base);
        const half = base * 3;
        if (Number.isFinite(half) && half > 0 && ticks.length < 7 && half >= minV * 0.99 && half <= maxV * 1.01) ticks.push(half);
      }
      return ticks.sort((a, b) => a - b);
    }

    function formatTick(v) {
      if (v >= 1000) return (v / 1000).toFixed(v % 1000 === 0 ? 0 : 1) + "k";
      if (v >= 1) return String(Math.round(v));
      return v.toFixed(1);
    }

    // SYN-492: Build detail panel strictly via safe DOM textContent (never raw innerHTML concatenation)
    function renderDetailNode(container, item) {
      container.textContent = "";
      if (!item) {
        const hint = document.createElement("div");
        hint.style.cssText = "font-size:11px;color:#94A3B8;margin:4px 4px 10px 4px;";
        hint.textContent = I18N.hint;
        container.appendChild(hint);
        return;
      }
      const box = document.createElement("div");
      box.className = "custom-tooltip";

      const title = document.createElement("div");
      title.className = "tooltip-title";
      title.textContent = String(item.id || "");
      box.appendChild(title);

      const sub = document.createElement("div");
      sub.className = "tooltip-tic";
      sub.textContent = [item.tic, item.kic, item.source, item.table, I18N[item.origin]].filter(Boolean).join(" • ");
      box.appendChild(sub);

      function addRow(label, value, color) {
        const row = document.createElement("div");
        row.className = "tooltip-row";
        const sp = document.createElement("span");
        sp.textContent = label;
        const b = document.createElement("b");
        if (color) b.style.color = color;
        b.textContent = value;
        row.appendChild(sp);
        row.appendChild(b);
        box.appendChild(row);
      }

      addRow(I18N.rowPeriod, Number.isFinite(item.period) && item.period > 0 ? item.period.toFixed(2) + " " + I18N.daysUnit : "N/A");
      addRow(I18N.rowMass, item.mass !== null && Number.isFinite(item.mass) ? item.mass.toFixed(2) + " M⊕" : "N/A", "#FF9100");
      addRow(I18N.rowRadius, item.radius !== null && Number.isFinite(item.radius) ? item.radius.toFixed(2) + " R⊕" : "N/A", "#00E5FF");
      addRow(I18N.rowTemp, item.temp !== null && Number.isFinite(item.temp) ? Math.round(item.temp) + " K" : "N/A");
      if (item.inHz) {
        const hz = document.createElement("div");
        hz.style.cssText = "color:#00E5FF;margin-top:3px;font-weight:bold;";
        hz.textContent = I18N.hzTag;
        box.appendChild(hz);
      }
      if (item.retrieved) addRow(I18N.retrieved, item.retrieved);
      if (item.radiusReference) addRow(I18N.radiusReference, item.radiusReference);
      if (item.massReference) addRow(I18N.massReference, item.massReference);
      if (item.screeningFlag) {
        const tag = document.createElement("div");
        tag.className = "anomaly-tag";
        tag.textContent = "⚠ " + I18N.shortPeriod;
        box.appendChild(tag);
      }
      container.appendChild(box);
    }

    function renderStandaloneSvgDashboard() {
      const root = document.getElementById("root");
      let filter = "ALL";
      let yAxisType = MASS_ELIGIBLE > 0 ? "MASS" : "RADIUS";
      let selectedItem = null;

      function getColor(item) {
        if (item.hasScreeningFlag) return "#FF1744";
        if (item.unvetted) return "#00E676";
        if (item.inHz) return "#00E5FF";
        if (item.isConfirmed) return "#7C4DFF";
        return "#FF9100";
      }

      function render() {
        const axisRows = RAW_EXOPLANETS.filter(item => {
          if (!Number.isFinite(item.period) || item.period <= 0) return false;
          const value = yAxisType === "MASS" ? item.mass : item.radius;
          return Number.isFinite(value) && value > 0;
        });
        const screeningCount = axisRows.filter(x => x.hasScreeningFlag).length;
        const hzCount = axisRows.filter(x => x.inHz).length;
        const confirmedCount = axisRows.filter(x => x.isConfirmed).length;
        const unvettedCount = axisRows.filter(x => x.unvetted).length;
        const axisEligible = yAxisType === "MASS" ? MASS_ELIGIBLE : RADIUS_ELIGIBLE;
        const filtered = axisRows.filter(item => {
          if (filter === "SCREENING") return item.hasScreeningFlag;
          if (filter === "IN_HZ") return item.inHz;
          if (filter === "CONFIRMED") return item.isConfirmed;
          if (filter === "UNVETTED") return item.unvetted;
          return true;
        });

        if (selectedItem && !filtered.some(item => item.key === selectedItem.key)) selectedItem = null;
        const W = 360, H = 290, pL = 44, pR = 14, pT = 14, pB = 34;
        const plotW = W - pL - pR, plotH = H - pT - pB;

        // SYN-490: Dynamic log-axis bounds covering extreme periods (e.g. P=3000, 5000d) & masses/radii without clipping
        const periods = filtered.map(i => i.period);
        const yVals = filtered.map(i => yAxisType === "MASS" ? i.mass : i.radius);
        const [minX, maxX] = logBounds(periods, 0.1, 1500);
        const defaultMinY = yAxisType === "MASS" ? 0.2 : 0.4;
        const defaultMaxY = yAxisType === "MASS" ? 4000 : 25;
        const [minY, maxY] = logBounds(yVals, defaultMinY, defaultMaxY);
        const minXVal = Math.max(Number.MIN_VALUE, Math.pow(10, minX));
        const maxXVal = Math.min(Number.MAX_VALUE, Math.pow(10, maxX));
        const minYVal = Math.max(Number.MIN_VALUE, Math.pow(10, minY));
        const maxYVal = Math.min(Number.MAX_VALUE, Math.pow(10, maxY));

        const toX = v => pL + ((Math.log10(v) - minX) / (maxX - minX)) * plotW;
        const toY = v => pT + (1 - ((Math.log10(v) - minY) / (maxY - minY))) * plotH;

        const xTicks = buildLogTicks(minXVal, maxXVal);
        const yTicks = buildLogTicks(minYVal, maxYVal);

        let gridSvg = "";
        xTicks.forEach(t => {
          const x = toX(t);
          gridSvg += '<line x1="'+x.toFixed(1)+'" y1="'+pT+'" x2="'+x.toFixed(1)+'" y2="'+(H-pB)+'" stroke="#1F2937" stroke-dasharray="3,3" />';
          gridSvg += '<text x="'+x.toFixed(1)+'" y="'+(H-pB+13)+'" fill="#94A3B8" font-size="9" text-anchor="middle">'+formatTick(t)+I18N.dayTick+'</text>';
        });
        yTicks.forEach(t => {
          const y = toY(t);
          gridSvg += '<line x1="'+pL+'" y1="'+y.toFixed(1)+'" x2="'+(W-pR)+'" y2="'+y.toFixed(1)+'" stroke="#1F2937" stroke-dasharray="3,3" />';
          gridSvg += '<text x="'+(pL-6)+'" y="'+(y+3).toFixed(1)+'" fill="#94A3B8" font-size="9" text-anchor="end">'+formatTick(t)+'</text>';
        });

        // Neptunian desert highlight
        const dX1 = toX(0.2), dX2 = toX(4.0);
        const dY1 = yAxisType === "MASS" ? toY(100) : toY(7.0);
        const dY2 = yAxisType === "MASS" ? toY(10) : toY(2.0);
        gridSvg += '<rect x="'+dX1.toFixed(1)+'" y="'+dY1.toFixed(1)+'" width="'+(dX2-dX1).toFixed(1)+'" height="'+(dY2-dY1).toFixed(1)+'" fill="#FF1744" fill-opacity="0.14" stroke="#FF1744" stroke-dasharray="2,2" />';

        let dotsSvg = "";
        filtered.forEach((item, idx) => {
          const valY = yAxisType === "MASS" ? item.mass : item.radius;
          const cx = toX(item.period);
          const cy = toY(valY);
          const r = item.hasScreeningFlag ? 5.5 : (item.inHz ? 4.8 : 3.8);
          const isSel = selectedItem && selectedItem.key === item.key;
          dotsSvg += '<circle data-idx="'+idx+'" cx="'+cx.toFixed(1)+'" cy="'+cy.toFixed(1)+'" r="'+(isSel ? r+2 : r)+'" fill="'+getColor(item)+'" fill-opacity="0.88" stroke="'+(isSel ? '#FFFFFF' : (item.hasScreeningFlag ? '#FFFFFF' : 'none'))+'" stroke-width="'+(isSel ? 2 : 1)+'" style="cursor:pointer;" />';
        });

        // SYN-491: Explicitly distinguish total input catalog vs plottable subset, and label HZ (not Habitable)
        root.innerHTML =
          '<div class="kpi-row">' +
            '<div class="kpi-card"><div class="kpi-val" style="color:#00E5FF">' + TOTAL_CHART_ELIGIBLE + '/' + TOTAL_INPUT_COUNT + '</div><div class="kpi-label">' + I18N.kpiPlot + '</div></div>' +
            '<div class="kpi-card"><div class="kpi-val" style="color:#FF1744">' + TOTAL_SCREENING + '</div><div class="kpi-label">' + I18N.kpiAnom + '</div></div>' +
            '<div class="kpi-card"><div class="kpi-val" style="color:#00E676">' + TOTAL_HZ + '</div><div class="kpi-label">' + I18N.kpiHz + '</div></div>' +
            '<div class="kpi-card"><div class="kpi-val" style="color:#7C4DFF">' + TOTAL_CONFIRMED + '</div><div class="kpi-label">' + I18N.kpiConf + '</div></div>' +
          '</div>' +
          '<div class="chart-container" style="font-size:10px;color:#94A3B8">' +
            I18N.loadedScope + ': ' + TOTAL_INPUT_COUNT + ' · ' + I18N.bundled + ': ' + TOTAL_BUNDLED + ' · ' +
            I18N.sessionNasa + ': ' + TOTAL_SESSION_NASA + ' · ' + I18N.savedNasa + ': ' + TOTAL_SAVED_NASA + ' · ' +
            I18N.unverifiedOrigin + ': ' + TOTAL_UNVERIFIED + '<br>' +
            I18N.sampleScope + ': ' + RAW_EXOPLANETS.length + ' / ' + TOTAL_CHART_ELIGIBLE + '. ' + I18N.scopeNote +
          '</div>' +
          '<div class="header-bar">' +
            '<div class="badge-bar">' +
              '<button id="btn-mass" class="pill '+(yAxisType==="MASS"?"active":"")+'">' + I18N.btnMass + '</button>' +
              '<button id="btn-radius" class="pill '+(yAxisType==="RADIUS"?"active":"")+'">' + I18N.btnRadius + '</button>' +
            '</div>' +
            '<div class="badge-bar">' +
              '<button id="f-all" class="pill '+(filter==="ALL"?"active":"")+'">' + I18N.fAll + ' ('+axisRows.length+')</button>' +
              '<button id="f-conf" class="pill '+(filter==="CONFIRMED"?"active":"")+'">' + I18N.fConf + ' ('+confirmedCount+')</button>' +
              '<button id="f-anom" class="pill '+(filter==="SCREENING"?"active":"")+'">' + I18N.fAnom + ' ('+screeningCount+')</button>' +
              '<button id="f-hz" class="pill '+(filter==="IN_HZ"?"active":"")+'">' + I18N.fHz + ' ('+hzCount+')</button>' +
              '<button id="f-unv" class="pill '+(filter==="UNVETTED"?"active":"")+'">' + I18N.fUnv + ' ('+unvettedCount+')</button>' +
            '</div>' +
          '</div>' +
          '<div class="chart-container">' +
            '<div class="chart-title">' +
              '<span>' + (yAxisType==="MASS" ? I18N.titleMass : I18N.titleRadius) + '</span>' +
              '<span style="font-size:10px;color:#94A3B8">' + I18N.chartShown + ': ' + filtered.length + ' / ' + axisRows.length + ' · ' + I18N.axisEligible + ': ' + axisEligible + '</span>' +
            '</div>' +
            '<svg viewBox="0 0 '+W+' '+H+'" style="width:100%;height:auto;display:block;">' + gridSvg + dotsSvg + '</svg>' +
          '</div>' +
          '<div id="detail-panel"></div>' +
          '<div class="legend-row">' +
            '<div class="legend-item"><div class="legend-dot" style="background:#FF1744"></div><span>' + I18N.legAnom + '</span></div>' +
            '<div class="legend-item"><div class="legend-dot" style="background:#00E676"></div><span>' + I18N.legUnv + '</span></div>' +
            '<div class="legend-item"><div class="legend-dot" style="background:#00E5FF"></div><span>' + I18N.legHz + '</span></div>' +
            '<div class="legend-item"><div class="legend-dot" style="background:#7C4DFF"></div><span>' + I18N.legConf + '</span></div>' +
          '</div>';

        renderDetailNode(document.getElementById("detail-panel"), selectedItem);

        document.getElementById("btn-mass").onclick = () => { yAxisType = "MASS"; render(); };
        document.getElementById("btn-radius").onclick = () => { yAxisType = "RADIUS"; render(); };
        document.getElementById("f-all").onclick = () => { filter = "ALL"; render(); };
        document.getElementById("f-conf").onclick = () => { filter = "CONFIRMED"; render(); };
        document.getElementById("f-anom").onclick = () => { filter = "SCREENING"; render(); };
        document.getElementById("f-hz").onclick = () => { filter = "IN_HZ"; render(); };
        document.getElementById("f-unv").onclick = () => { filter = "UNVETTED"; render(); };
        root.querySelectorAll("circle[data-idx]").forEach(el => {
          el.onclick = () => {
            const idx = parseInt(el.getAttribute("data-idx"), 10);
            selectedItem = filtered[idx] || null;
            render();
          };
        });
      }

      render();
    }

    renderStandaloneSvgDashboard();
  </script>
</body>
</html>
        """.trimIndent()
    }
}
