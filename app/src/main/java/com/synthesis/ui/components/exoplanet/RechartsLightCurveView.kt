package com.synthesis.ui.components.exoplanet

import android.annotation.SuppressLint
import android.view.View
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import com.synthesis.ui.i18n.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.synthesis.domain.model.exoplanet.TransitDipScanReport
import com.synthesis.domain.model.xilon.XilonDetectionResult
import com.synthesis.ui.i18n.AppLanguage
import com.synthesis.ui.i18n.AppLanguageManager
import com.synthesis.ui.i18n.LocalAppLanguage
import com.synthesis.ui.theme.DarkBorder
import com.synthesis.ui.theme.DarkSurface
import java.util.Locale

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun XilonDetectionRechartsView(
    res: XilonDetectionResult,
    dipScanReport: TransitDipScanReport?,
    modifier: Modifier = Modifier
) {
    val selectedLang = LocalAppLanguage.current
    val effectiveLang = AppLanguageManager.resolveEffective(selectedLang)
    val html = remember(res, dipScanReport, effectiveLang) {
        buildHtmlFromXilonDetection(res, dipScanReport, effectiveLang)
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .height(310.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        border = BorderStroke(1.dp, DarkBorder)
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
            var rendererUnavailable by remember(html) { mutableStateOf(false) }
            if (rendererUnavailable) {
                OutlinedButton(onClick = { rendererUnavailable = false }) { Text("Reload chart") }
            } else AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                        settings.apply {
                            javaScriptEnabled = true
                            blockNetworkLoads = true
                            allowFileAccess = false
                            allowContentAccess = false
                            domStorageEnabled = false
                            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            loadWithOverviewMode = true
                            useWideViewPort = true
                            cacheMode = WebSettings.LOAD_NO_CACHE
                        }
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView, request: WebResourceRequest
                            ): Boolean = true

                            override fun onRenderProcessGone(
                                view: WebView, detail: RenderProcessGoneDetail
                            ): Boolean {
                                rendererUnavailable = true
                                return true
                            }
                        }
                    }
                },
                update = { webView ->
                    if (!rendererUnavailable && webView.tag != html) {
                        webView.tag = html
                        webView.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
                    }
                },
                onRelease = WebView::destroy,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

internal fun buildHtmlFromXilonDetection(
    res: XilonDetectionResult,
    dipScanReport: TransitDipScanReport?,
    language: AppLanguage = AppLanguage.ROMANIAN
): String {
    val lang = AppLanguageManager.resolveEffective(language)
    val htmlLang = lang.code
    val titlePrefix = when (lang) {
        AppLanguage.ROMANIAN -> "CURBĂ DE LUMINĂ RECHARTS"
        AppLanguage.ITALIAN -> "CURVA DI LUCE RECHARTS"
        AppLanguage.GERMAN -> "RECHARTS LICHTKURVE"
        else -> "RECHARTS LIGHT CURVE"
    }
    val dipsWord = when (lang) {
        AppLanguage.ROMANIAN -> "Dip-uri"
        AppLanguage.ITALIAN -> "Calate"
        AppLanguage.GERMAN -> "Einbrüche"
        else -> "Dips"
    }
    val periodLbl = when (lang) {
        AppLanguage.ROMANIAN -> "PERIOADĂ"
        AppLanguage.ITALIAN -> "PERIODO"
        AppLanguage.GERMAN -> "PERIODE"
        else -> "PERIOD"
    }
    val depthLbl = when (lang) {
        AppLanguage.ROMANIAN -> "ADÂNCIME"
        AppLanguage.ITALIAN -> "PROFONDITÀ"
        AppLanguage.GERMAN -> "TIEFE"
        else -> "DEPTH"
    }
    val radiusLbl = when (lang) {
        AppLanguage.ROMANIAN -> "RAZĂ Rp"
        AppLanguage.ITALIAN -> "RAGGIO Rp"
        AppLanguage.GERMAN -> "RADIUS Rp"
        else -> "RADIUS Rp"
    }
    val dayUnit = when (lang) {
        AppLanguage.ROMANIAN -> "d"
        AppLanguage.ITALIAN -> "g"
        AppLanguage.GERMAN -> "T"
        else -> "d"
    }
    val sorted = res.lightCurveSample
        .filter { it.phase.isFinite() && it.detrendedFlux.isFinite() }
        .sortedBy { it.phase }
    // SYN-377 & SYN-379: Keep missing modelFlux as JSON null (never coerce to 1.0) and avoid premature rounding
    val pointsJson = sorted.joinToString(prefix = "[", postfix = "]") { pt ->
        val normFlux = 1.0 + pt.detrendedFlux
        val modelFluxStr = pt.modelFlux
            ?.takeIf { it.isFinite() }
            ?.let { (1.0 + it).toString() }
            ?: "null"
        """{"phase":${pt.phase},"flux":$normFlux,"modelFlux":$modelFluxStr}"""
    }
    val depthStr = if (res.transitDepthPpm.isFinite() && res.transitDepthPpm > 0.0) String.format(Locale.US, "%.0f", res.transitDepthPpm) else "--"
    val periodStr = if (res.orbitalPeriodDays.isFinite() && res.orbitalPeriodDays > 0.0) String.format(Locale.US, "%.3f", res.orbitalPeriodDays) else "--"
    val snrStr = if (res.signalToNoiseRatio.isFinite() && res.signalToNoiseRatio > 0.0) String.format(Locale.US, "%.1f", res.signalToNoiseRatio) else "--"
    val radStr = res.derivedPlanetRadiusEarth?.takeIf { it.isFinite() && it > 0.0 }?.let { String.format(Locale.US, "%.2f", it) } ?: "--"
    val primaryDip = dipScanReport?.primaryDip
    val dipStartJs = primaryDip?.phaseRangeStart?.takeIf { it.isFinite() }?.toString() ?: "null"
    val dipEndJs = primaryDip?.phaseRangeEnd?.takeIf { it.isFinite() }?.toString() ?: "null"
    val dipsCount = dipScanReport?.allDips?.size ?: 0

    return """
<!DOCTYPE html>
<html lang="$htmlLang">
<head>
  <meta charset="UTF-8" />
  <meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
  <style>
    * { box-sizing: border-box; margin: 0; padding: 0; }
    body {
      background: #0B111E;
      color: #E2E8F0;
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
      padding: 10px;
    }
    .hdr { display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px; }
    .title { font-size: 12px; font-weight: 800; color: #00E5FF; }
    .sub { font-size: 10px; color: #94A3B8; }
    .pill { font-size: 9px; font-weight: 700; padding: 2px 6px; border-radius: 4px; background: rgba(0,230,118,0.18); color: #00E676; border: 1px solid #00E676; }
    .metrics { display: grid; grid-template-columns: repeat(4, 1fr); gap: 6px; margin-bottom: 8px; }
    .m-card { background: #131C2E; border: 1px solid #1E293B; border-radius: 6px; padding: 5px; }
    .m-lbl { font-size: 8px; color: #94A3B8; }
    .m-val { font-size: 11px; font-weight: 800; color: #00E5FF; font-family: monospace; }
    svg { width: 100%; height: 195px; background: #070B14; border: 1px solid #1E293B; border-radius: 8px; display: block; }
  </style>
</head>
<body>
  <div class="hdr">
    <div>
      <div class="title">$titlePrefix • TIC ${xilonChartHtmlText(res.star.ticId)}</div>
      <div class="sub">${xilonChartHtmlText(res.archivalCrossMatch.canonicalName)} • $dipsWord: $dipsCount</div>
    </div>
    <span class="pill">SNR ${snrStr}</span>
  </div>
  <div class="metrics">
    <div class="m-card"><div class="m-lbl">$periodLbl</div><div class="m-val">${periodStr} $dayUnit</div></div>
    <div class="m-card"><div class="m-lbl">$depthLbl</div><div class="m-val">${depthStr} ppm</div></div>
    <div class="m-card"><div class="m-lbl">$radiusLbl</div><div class="m-val">${radStr} R⊕</div></div>
    <div class="m-card"><div class="m-lbl">SNR</div><div class="m-val">${snrStr}</div></div>
  </div>
  <svg id="chart" viewBox="0 0 500 190" preserveAspectRatio="none"></svg>
  <script>
    const data = $pointsJson;
    const svg = document.getElementById('chart');
    if (data.length > 0) {
      // SYN-378: Compute both lower and upper Y bounds across all finite flux AND non-null modelFlux values
      let minF = Infinity, maxF = -Infinity;
      data.forEach(p => {
        if (Number.isFinite(p.flux)) {
          if (p.flux < minF) minF = p.flux;
          if (p.flux > maxF) maxF = p.flux;
        }
        if (p.modelFlux !== null && Number.isFinite(p.modelFlux)) {
          if (p.modelFlux < minF) minF = p.modelFlux;
          if (p.modelFlux > maxF) maxF = p.modelFlux;
        }
      });
      if (!Number.isFinite(minF) || !Number.isFinite(maxF)) { minF = 0.999; maxF = 1.001; }
      const pad = Math.max((maxF - minF) * 0.15, 0.0005);
      minF -= pad; maxF += pad;
      const minPh = Math.min(-0.5, ...data.map(p => p.phase));
      const maxPh = Math.max(0.5, ...data.map(p => p.phase));
      const phSpan = Math.max(maxPh - minPh, 1e-6);
      const W = 500, H = 190;
      const toX = ph => (((ph - minPh) / phSpan) * W);
      const toY = fl => H - (((fl - minF) / (maxF - minF)) * (H - 20) + 10);

      // Grid lines
      for (let i = 1; i <= 3; i++) {
        const y = (H / 4) * i;
        const ln = document.createElementNS('http://www.w3.org/2000/svg', 'line');
        ln.setAttribute('x1', 0); ln.setAttribute('x2', W);
        ln.setAttribute('y1', y); ln.setAttribute('y2', y);
        ln.setAttribute('stroke', '#1E293B'); ln.setAttribute('stroke-width', '1');
        svg.appendChild(ln);
      }

      const dipStart = $dipStartJs;
      const dipEnd = $dipEndJs;
      if (dipStart !== null && dipEnd !== null && dipEnd > dipStart) {
        const rect = document.createElementNS('http://www.w3.org/2000/svg', 'rect');
        rect.setAttribute('x', toX(dipStart));
        rect.setAttribute('y', 4);
        rect.setAttribute('width', toX(dipEnd) - toX(dipStart));
        rect.setAttribute('height', H - 8);
        rect.setAttribute('fill', 'rgba(255, 214, 0, 0.10)');
        rect.setAttribute('stroke', 'rgba(255, 214, 0, 0.35)');
        svg.appendChild(rect);
      }

      // Scatter points
      data.forEach(p => {
        const c = document.createElementNS('http://www.w3.org/2000/svg', 'circle');
        c.setAttribute('cx', toX(p.phase));
        c.setAttribute('cy', toY(p.flux));
        const inTr = (dipStart !== null && dipEnd !== null)
          ? (p.phase >= dipStart && p.phase <= dipEnd)
          : (p.modelFlux !== null && p.modelFlux < 0.999999);
        c.setAttribute('r', inTr ? '3.0' : '2.2');
        c.setAttribute('fill', inTr ? '#FFD600' : '#00E5FF');
        c.setAttribute('fill-opacity', inTr ? '0.95' : '0.7');
        svg.appendChild(c);
      });

      // SYN-377: Draw model path only across non-null modelFlux points, breaking across nulls
      let dStr = '';
      let inSegment = false;
      data.forEach(p => {
        if (p.modelFlux === null || !Number.isFinite(p.modelFlux)) {
          inSegment = false;
          return;
        }
        const x = toX(p.phase).toFixed(2);
        const y = toY(p.modelFlux).toFixed(2);
        dStr += (inSegment ? 'L' : 'M') + x + ',' + y + ' ';
        inSegment = true;
      });
      if (dStr.length > 0) {
        const path = document.createElementNS('http://www.w3.org/2000/svg', 'path');
        path.setAttribute('d', dStr.trim());
        path.setAttribute('fill', 'none');
        path.setAttribute('stroke', '#FF1744');
        path.setAttribute('stroke-width', '2.5');
        svg.appendChild(path);
      }
    }
  </script>
</body>
</html>
    """.trimIndent()
}
