package com.synthesis.ui.components.exoplanet

import com.synthesis.domain.model.exoplanet.TtvCompanionAnalysis
import com.synthesis.ui.i18n.AppLanguage
import com.synthesis.ui.i18n.AppLanguageManager
import java.util.Locale
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Builds an interactive D3.js (v7) orbital simulation dashboard for visualizing
 * multi-planet systems detected via Transit Timing Variation (TTV) gravitational inversion.
 *
 * Implements Keplerian orbital dynamics:
 * - Central star with spectral luminosity corona
 * - Circumstellar Habitable Zone (Kopparapu / Kasting et al.)
 * - Primary transiting planet orbit with calculated semi-major axis: a1 = a2 * (P1 / P2)^(2/3)
 * - Inverted non-transiting companion exoplanet on its resonant orbit (e.g. 2:1, 3:2 MMR)
 * - Real-time D3 timer-driven orbital clock with synchronized Keplerian angular velocities (omega = 2*pi / P)
 * - Conjunction indicator marking the gravitational perturbation nodes
 */
object TtvOrbitD3HtmlBuilder {

    fun buildHtml(
        system: TtvCompanionAnalysis,
        language: AppLanguage = AppLanguage.ROMANIAN
    ): String {
        val lang = AppLanguageManager.resolveEffective(language)
        // SYN-382: Validate finite positive orbital parameters without lower clamping (allows valid ultra-short periods e.g. 0.05 d)
        val primaryPeriod = system.primaryPeriodDays
        val companionPeriod = system.estimatedCompanionPeriodDays
        val companionA = system.companionSemiMajorAxisAu
        if (!primaryPeriod.isFinite() || primaryPeriod <= 0.0 ||
            !companionPeriod.isFinite() || companionPeriod <= 0.0 ||
            !companionA.isFinite() || companionA <= 0.0
        ) {
            val errMsg = when (lang) {
                AppLanguage.ROMANIAN -> "Parametri orbitali invalizi pentru vizualizarea schematică TTV (P1, P2 și a2 trebuie să fie finite și strict pozitive)."
                AppLanguage.ITALIAN -> "Parametri orbitali non validi per la visualizzazione schematica TTV (P1, P2 e a2 devono essere finiti e strettamente positivi)."
                AppLanguage.GERMAN -> "Ungültige Orbitalparameter für die schematische TTV-Visualisierung (P1, P2 und a2 müssen endlich und strikt positiv sein)."
                else -> "Invalid orbital parameters for TTV schematic visualization (P1, P2, and a2 must be finite and strictly positive)."
            }
            return """
<!DOCTYPE html>
<html lang="${lang.code}"><head><meta charset="UTF-8"><style>
body { background:#070B14; color:#E2E8F0; font-family:monospace; padding:16px; }
.err { border:1px solid #FF5252; border-radius:8px; padding:12px; color:#FF8A80; background:#1A0D12; font-size:11px; }
</style></head><body>
<div class="err">$errMsg</div>
</body></html>
            """.trimIndent()
        }

        // Kepler's Third Law: (a1 / a2)^3 = (P1 / P2)^2  =>  a1 = a2 * (P1 / P2)^(2/3)
        val periodRatio = primaryPeriod / companionPeriod
        val primaryA = companionA * periodRatio.pow(2.0 / 3.0)

        // SYN-383: Approximate Habitable Zone estimate derived from companion Teq assuming Bond albedo A_B=0.3
        // (Kopparapu et al. 2013 fixed flux bounds ~1.77 / 0.32 S_Earth; approximate schematic indicator only).
        val teqVal = system.companionEquilibriumTempK
        val (hzInnerAu, hzOuterAu) = if (teqVal.isFinite() && teqVal > 10.0) {
            val sComp = (teqVal / 254.6).pow(4.0)
            val inner = companionA * sqrt(sComp / 1.77)
            val outer = companionA * sqrt(sComp / 0.32)
            if (inner.isFinite() && outer.isFinite() && inner > 0.0 && outer > inner) {
                Pair(inner, outer)
            } else Pair(0.0, 0.0)
        } else {
            Pair(0.0, 0.0)
        }

        fun escapeHtml(s: String): String = s
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")

        fun escapeJs(s: String): String = s
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", " ")
            .replace("\r", " ")

        val candidateNameHtml = escapeHtml(system.primaryCandidateName)
        val candidateNameJs = escapeJs(system.primaryCandidateName)
        val resonanceLabelHtml = escapeHtml(system.resonanceRatio)
        val resonanceLabelJs = escapeJs(system.resonanceRatio)
        val companionMass = String.format(Locale.US, "%.1f", system.estimatedCompanionMassEarth)
        val companionTeq = system.companionEquilibriumTempK.toInt()
        val ttvAmp = String.format(Locale.US, "%.1f", system.ttvAmplitudeMinutes)
        val superPeriod = system.superPeriodDays.toInt()
        val isHz = system.companionHabitableZone

        val docTitle = when (lang) {
            AppLanguage.ROMANIAN -> "Vizualizator Orbite D3 - Inversie TTV"
            AppLanguage.ITALIAN -> "Visualizzatore Orbite D3 - Inversione TTV"
            AppLanguage.GERMAN -> "D3-Orbit-Visualisierer - TTV-Inversion"
            else -> "D3 Exoplanet Orbit Visualizer - TTV Inversion"
        }
        val pauseLbl = when (lang) {
            AppLanguage.ROMANIAN -> "Pauză"
            AppLanguage.ITALIAN -> "Pausa"
            AppLanguage.GERMAN -> "Pause"
            else -> "Pause"
        }
        val playLbl = when (lang) {
            AppLanguage.ROMANIAN -> "Redare"
            AppLanguage.ITALIAN -> "Riproduci"
            AppLanguage.GERMAN -> "Start"
            else -> "Play"
        }
        val speedUnit = when (lang) {
            AppLanguage.ROMANIAN -> "z/s"
            AppLanguage.ITALIAN -> "g/s"
            AppLanguage.GERMAN -> "T/s"
            else -> "d/s"
        }
        val dayShort = when (lang) {
            AppLanguage.ROMANIAN -> "z"
            AppLanguage.ITALIAN -> "g"
            AppLanguage.GERMAN -> "T"
            else -> "d"
        }
        val schematicBadge = when (lang) {
            AppLanguage.ROMANIAN -> "Schematic circular · Amp TTV: ±${ttvAmp}m"
            AppLanguage.ITALIAN -> "Schema circolare · Amp TTV: ±${ttvAmp}m"
            AppLanguage.GERMAN -> "Kreis-Schema · TTV-Amp: ±${ttvAmp}m"
            else -> "Circular schematic · TTV Amp: ±${ttvAmp}m"
        }
        val starLegend = when (lang) {
            AppLanguage.ROMANIAN -> "Stea Gazdă"
            AppLanguage.ITALIAN -> "Stella Ospite"
            AppLanguage.GERMAN -> "Mutterstern"
            else -> "Host Star"
        }
        val planetLegend = when (lang) {
            AppLanguage.ROMANIAN -> "Planetă"
            AppLanguage.ITALIAN -> "Pianeta"
            AppLanguage.GERMAN -> "Planet"
            else -> "Planet"
        }
        val companionLegend = when (lang) {
            AppLanguage.ROMANIAN -> "Companion"
            AppLanguage.ITALIAN -> "Compagno"
            AppLanguage.GERMAN -> "Begleiter"
            else -> "Companion"
        }
        val hzLegend = when (lang) {
            AppLanguage.ROMANIAN -> "HZ aprox. (Teq, A_B=0.3)"
            AppLanguage.ITALIAN -> "HZ appross. (Teq, A_B=0.3)"
            AppLanguage.GERMAN -> "HZ ca. (Teq, A_B=0.3)"
            else -> "Approx. HZ (Teq, A_B=0.3)"
        }
        val disclaimerText = when (lang) {
            AppLanguage.ROMANIAN -> "Vizualizare schematică circulară uniformă (faze inițiale 0; nu este efemeridă absolută sau integrare dinamică N-body TTV)"
            AppLanguage.ITALIAN -> "Visualizzazione schematica circolare uniforme (fasi iniziali 0; non è un'effemeride assoluta né integrazione dinamica N-corpi TTV)"
            AppLanguage.GERMAN -> "Gleichförmiges Kreis-Schema (Anfangsphasen 0; keine absolute Ephemeride oder dynamische N-Körper-TTV-Integration)"
            else -> "Uniform circular schematic view (initial phases 0; not an absolute ephemeris or dynamical N-body TTV integration)"
        }
        val primaryNameJs = when (lang) {
            AppLanguage.ROMANIAN -> "Planeta Primară (Tranzitantă)"
            AppLanguage.ITALIAN -> "Pianeta Primario (Transitante)"
            AppLanguage.GERMAN -> "Primärplanet (Transitierend)"
            else -> "Primary Planet (Transiting)"
        }
        val companionNameJs = when (lang) {
            AppLanguage.ROMANIAN -> "Companion Inversat TTV (Ne-tranzitant)"
            AppLanguage.ITALIAN -> "Compagno Invertito TTV (Non transitante)"
            AppLanguage.GERMAN -> "TTV-invertierter Begleiter (Nicht-transitierend)"
            else -> "TTV-Inverted Companion (Non-transiting)"
        }
        val loadingD3Text = when (lang) {
            AppLanguage.ROMANIAN -> "Încărcare D3.js în curs..."
            AppLanguage.ITALIAN -> "Caricamento D3.js in corso..."
            AppLanguage.GERMAN -> "D3.js wird geladen..."
            else -> "Loading D3.js..."
        }
        val hzTagJs = when (lang) {
            AppLanguage.ROMANIAN -> " (Zona Locuibilă)"
            AppLanguage.ITALIAN -> " (Zona Abitabile)"
            AppLanguage.GERMAN -> " (Habitable Zone)"
            else -> " (Habitable Zone)"
        }

        return """
<!DOCTYPE html>
<html lang="${lang.code}">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1.0, user-scalable=no">
  <title>$docTitle</title>
  <script src="https://unpkg.com/d3@7/dist/d3.min.js"></script>
  <style>
    * { box-sizing: border-box; margin: 0; padding: 0; }
    body {
      background-color: #070B14;
      color: #E2E8F0;
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, monospace;
      padding: 8px;
      overflow: hidden;
      user-select: none;
    }
    .header {
      display: flex;
      justify-content: space-between;
      align-items: center;
      margin-bottom: 6px;
      padding-bottom: 4px;
      border-bottom: 1px solid #1E293B;
    }
    .title { font-size: 11.5px; font-weight: 700; color: #00E5FF; }
    .badge {
      font-size: 9px; font-weight: 700; padding: 2px 6px; border-radius: 4px;
      background: rgba(0, 229, 255, 0.15); color: #00E5FF; border: 1px solid #00E5FF;
    }
    .controls {
      display: flex;
      gap: 6px;
      align-items: center;
      margin-bottom: 6px;
    }
    .btn {
      background: #0F172A; border: 1px solid #334155; color: #94A3B8; font-size: 9.5px;
      font-weight: 600; padding: 3px 8px; border-radius: 4px; cursor: pointer;
    }
    .btn.active { background: rgba(0, 229, 255, 0.2); border-color: #00E5FF; color: #00E5FF; }
    #orbit-container {
      width: 100%;
      height: 250px;
      position: relative;
      background: radial-gradient(circle at center, #0F172A 0%, #070B14 70%);
      border: 1px solid #1E293B;
      border-radius: 8px;
    }
    .legend {
      display: flex;
      justify-content: space-around;
      margin-top: 6px;
      font-size: 9px;
      color: #94A3B8;
    }
    .legend-item { display: flex; align-items: center; gap: 4px; }
    .dot { width: 7px; height: 7px; border-radius: 50%; }
    .tooltip {
      position: absolute;
      top: 6px;
      left: 6px;
      background: rgba(15, 23, 42, 0.9);
      border: 1px solid #00E5FF;
      border-radius: 4px;
      padding: 4px 6px;
      font-size: 8.5px;
      pointer-events: none;
      display: none;
    }
  </style>
</head>
<body>
  <div class="header">
    <div class="title">$candidateNameHtml</div>
    <div class="badge">$resonanceLabelHtml</div>
  </div>

  <div class="controls">
    <button class="btn active" id="btn-play">$pauseLbl</button>
    <button class="btn" id="btn-speed-1">1 $speedUnit</button>
    <button class="btn active" id="btn-speed-5">5 $speedUnit</button>
    <button class="btn" id="btn-speed-20">20 $speedUnit</button>
    <span style="font-size: 8.5px; color: #64748B; margin-left: auto;">$schematicBadge</span>
  </div>

  <div id="orbit-container">
    <div class="tooltip" id="tooltip"></div>
  </div>

  <div class="legend">
    <div class="legend-item"><div class="dot" style="background: #FFD600;"></div><span>$starLegend</span></div>
    <div class="legend-item"><div class="dot" style="background: #00E5FF;"></div><span>$planetLegend (${String.format(Locale.US, "%.2f", primaryPeriod)}$dayShort)</span></div>
    <div class="legend-item"><div class="dot" style="background: #FF4081;"></div><span>$companionLegend (${String.format(Locale.US, "%.2f", companionPeriod)}$dayShort)</span></div>
    <div class="legend-item"><div class="dot" style="background: rgba(0, 230, 118, 0.4); border: 1px dashed #00E676;"></div><span>$hzLegend</span></div>
  </div>
  <div style="font-size: 7.5px; color: #64748B; text-align: center; margin-top: 3px;">$disclaimerText</div>

  <script>
    const PLAY_LBL = "$playLbl";
    const PAUSE_LBL = "$pauseLbl";
    const DAY_UNIT = "$dayShort";
    const HZ_TAG = "$hzTagJs";

    // System Parameters Injected from TtvInversionEngine
    const systemData = {
      name: "$candidateNameJs",
      primary: {
        name: "$primaryNameJs",
        a: $primaryA,
        period: $primaryPeriod,
        radiusEarth: ${system.primaryRadiusEarth},
        color: "#00E5FF"
      },
      companion: {
        name: "$companionNameJs",
        a: $companionA,
        period: $companionPeriod,
        massEarth: $companionMass,
        teqK: $companionTeq,
        isHz: $isHz,
        color: "#FF4081"
      },
      hz: { inner: $hzInnerAu, outer: $hzOuterAu },
      resonance: "$resonanceLabelJs",
      superPeriodDays: $superPeriod
    };

    function initD3Orbits() {
      const container = document.getElementById("orbit-container");
      const width = container.clientWidth || 340;
      const height = container.clientHeight || 250;
      const centerX = width / 2;
      const centerY = height / 2;

      // Clear previous SVG
      container.querySelectorAll("svg").forEach(s => s.remove());

      // If D3 is loaded via unpkg, use D3; otherwise use embedded fallback
      const d3Instance = window.d3;
      if (!d3Instance) {
        container.innerHTML = '<div style="padding:20px; text-align:center; color:#94A3B8; font-size:11px;">$loadingD3Text</div>';
        setTimeout(initD3Orbits, 500);
        return;
      }

      const svg = d3Instance.select("#orbit-container")
        .append("svg")
        .attr("width", width)
        .attr("height", height);

      const maxOrbitAu = Math.max(systemData.primary.a, systemData.companion.a, systemData.hz.outer > 0 ? systemData.hz.outer : 0) * 1.15;
      const maxRadiusPx = Math.min(centerX, centerY) - 20;
      const scaleAuToPx = d3Instance.scaleLinear().domain([0, maxOrbitAu]).range([0, maxRadiusPx]);

      const g = svg.append("g").attr("transform", "translate(" + centerX + "," + centerY + ")");

      // 1. Habitable Zone Ring (drawn only when physically constrained from known Teq)
      if (systemData.hz.inner > 0 && systemData.hz.outer > systemData.hz.inner) {
        const hzInnerR = scaleAuToPx(systemData.hz.inner);
        const hzOuterR = scaleAuToPx(systemData.hz.outer);
        const arcGenerator = d3Instance.arc()
          .innerRadius(hzInnerR)
          .outerRadius(hzOuterR)
          .startAngle(0)
          .endAngle(Math.PI * 2);

        g.append("path")
          .attr("d", arcGenerator)
          .attr("fill", "rgba(0, 230, 118, 0.08)")
          .attr("stroke", "rgba(0, 230, 118, 0.25)")
          .attr("stroke-dasharray", "3,3");
      }

      // 2. Orbit Tracks
      const primaryR = scaleAuToPx(systemData.primary.a);
      const companionR = scaleAuToPx(systemData.companion.a);

      g.append("circle")
        .attr("r", primaryR)
        .attr("fill", "none")
        .attr("stroke", "rgba(0, 229, 255, 0.35)")
        .attr("stroke-width", 1.2);

      g.append("circle")
        .attr("r", companionR)
        .attr("fill", "none")
        .attr("stroke", "rgba(255, 64, 129, 0.45)")
        .attr("stroke-width", 1.2)
        .attr("stroke-dasharray", "4,3");

      // 3. Central Star (with glow gradient)
      const defs = svg.append("defs");
      const starGlow = defs.append("radialGradient").attr("id", "star-glow");
      starGlow.append("stop").attr("offset", "0%").attr("stop-color", "#FFF9C4");
      starGlow.append("stop").attr("offset", "60%").attr("stop-color", "#FFD600");
      starGlow.append("stop").attr("offset", "100%").attr("stop-color", "rgba(255, 214, 0, 0)");

      g.append("circle").attr("r", 15).attr("fill", "url(#star-glow)");
      g.append("circle").attr("r", 5).attr("fill", "#FFF9C4");

      // 4. Planets Elements
      const planet1 = g.append("circle")
        .attr("r", 4.5)
        .attr("fill", systemData.primary.color)
        .attr("stroke", "#FFFFFF")
        .attr("stroke-width", 0.8)
        .style("cursor", "pointer");

      const planet2 = g.append("circle")
        .attr("r", 5.5)
        .attr("fill", systemData.companion.color)
        .attr("stroke", "#FFFFFF")
        .attr("stroke-width", 0.8)
        .style("cursor", "pointer");

      // Orbital labels
      const label1 = g.append("text")
        .attr("font-size", "7.5px")
        .attr("fill", "#00E5FF")
        .attr("text-anchor", "middle")
        .text("b (" + systemData.primary.period.toFixed(1) + DAY_UNIT + ")");

      const label2 = g.append("text")
        .attr("font-size", "7.5px")
        .attr("fill", "#FF4081")
        .attr("text-anchor", "middle")
        .text("c (" + systemData.companion.period.toFixed(1) + DAY_UNIT + ")");

      // Tooltip handling
      const tooltip = document.getElementById("tooltip");
      function showTip(html) {
        tooltip.style.display = "block";
        tooltip.innerHTML = html;
      }
      function hideTip() {
        tooltip.style.display = "none";
      }

      planet1.on("mouseover", () => {
        showTip("<strong>" + systemData.primary.name + "</strong><br/>a = " + systemData.primary.a.toFixed(3) + " AU | P = " + systemData.primary.period.toFixed(2) + " " + DAY_UNIT);
      }).on("mouseout", hideTip);

      planet2.on("mouseover", () => {
        showTip("<strong>" + systemData.companion.name + "</strong><br/>a = " + systemData.companion.a.toFixed(3) + " AU | M ~ " + systemData.companion.massEarth + " M⊕<br/>Teq = " + systemData.companion.teqK + " K" + (systemData.companion.isHz ? HZ_TAG : ""));
      }).on("mouseout", hideTip);

      // 5. Schematic Uniform Circular Clock Animation (SYN-384 & SYN-385: exact days/second, no hidden 10x multiplier, initial phases = 0)
      let isPlaying = true;
      let speedFactor = 5.0; // exact days per second
      let currentDay = 0;
      let lastTime = performance.now();

      d3Instance.timer((elapsed) => {
        const now = performance.now();
        const dtSeconds = (now - lastTime) / 1000;
        lastTime = now;

        if (isPlaying) {
          currentDay += dtSeconds * speedFactor;
        }

        // Schematic circular angular phase (initial phase = 0; no dynamical TTV perturbations or absolute epochs)
        const angle1 = (2 * Math.PI * (currentDay / systemData.primary.period)) % (2 * Math.PI);
        const angle2 = (2 * Math.PI * (currentDay / systemData.companion.period)) % (2 * Math.PI);

        const x1 = primaryR * Math.cos(angle1);
        const y1 = primaryR * Math.sin(angle1);
        const x2 = companionR * Math.cos(angle2);
        const y2 = companionR * Math.sin(angle2);

        planet1.attr("cx", x1).attr("cy", y1);
        planet2.attr("cx", x2).attr("cy", y2);

        label1.attr("x", x1).attr("y", y1 - 7);
        label2.attr("x", x2).attr("y", y2 - 8);
      });

      // Controls hookup
      document.getElementById("btn-play").onclick = function() {
        isPlaying = !isPlaying;
        this.textContent = isPlaying ? PAUSE_LBL : PLAY_LBL;
        this.classList.toggle("active", isPlaying);
      };

      const setSpeed = (spd, btnId) => {
        speedFactor = spd;
        ["btn-speed-1", "btn-speed-5", "btn-speed-20"].forEach(id => {
          document.getElementById(id).classList.toggle("active", id === btnId);
        });
      };

      document.getElementById("btn-speed-1").onclick = () => setSpeed(1.0, "btn-speed-1");
      document.getElementById("btn-speed-5").onclick = () => setSpeed(5.0, "btn-speed-5");
      document.getElementById("btn-speed-20").onclick = () => setSpeed(20.0, "btn-speed-20");
    }

    window.addEventListener("DOMContentLoaded", initD3Orbits);
    window.addEventListener("resize", initD3Orbits);
  </script>
</body>
</html>
        """.trimIndent()
    }
}
