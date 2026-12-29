package com.synthesis.ui.components.exoplanet

import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test

class XilonChartHtmlTextTest {
    @Test fun ordinaryCatalogTextRoundTripsAsOneTextNode() {
        val parser = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        val random = kotlin.random.Random(2026)
        val alphabet = "TIC123 ROÜé & < > \" ' αβ.A–/()"
        repeat(128) {
            val label = (1..random.nextInt(1, 120)).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
            val xml = "<label>" + xilonChartHtmlText(label) + "</label>"
            val node = parser.parse(xml.byteInputStream()).documentElement
            assertEquals(1, node.childNodes.length)
            assertEquals(label, node.textContent)
        }
    }
}
