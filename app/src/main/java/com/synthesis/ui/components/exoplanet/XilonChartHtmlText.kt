package com.synthesis.ui.components.exoplanet

/** Serialize catalogue text into an HTML text node; never use for JavaScript. */
internal fun xilonChartHtmlText(value: String): String = buildString {
    for (c in value) append(when (c) {
        '&' -> "&amp;"
        '<' -> "&lt;"
        '>' -> "&gt;"
        '"' -> "&quot;"
        '\'' -> "&#39;"
        else -> c.toString()
    })
}
