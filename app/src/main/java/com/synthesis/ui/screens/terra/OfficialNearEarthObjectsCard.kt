package com.synthesis.ui.screens.terra

import android.net.Uri
import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.synthesis.BuildConfig
import com.synthesis.data.neo.OfficialNeoFeeds
import com.synthesis.data.neo.OfficialNeoFeeds.Feed
import com.synthesis.data.neo.OfficialNeoFeeds.Snapshot
import androidx.compose.material3.Text as MaterialText
import com.synthesis.ui.i18n.LocalAppLanguage
import com.synthesis.ui.i18n.NeoModuleText
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.localizedModuleFormat
import com.synthesis.ui.i18n.tr
import com.synthesis.ui.components.ScientificExportButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun OfficialNearEarthObjectsCard() {
    var open by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var lastAttempt by remember { mutableLongStateOf(-60_000L) }
    var results by remember { mutableStateOf(emptyMap<Feed, Result<Snapshot>>()) }
    var selected by remember { mutableStateOf(Feed.JPL_CLOSE) }
    var notice by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    OutlinedButton(
        modifier = Modifier.fillMaxWidth().testTag("official_neo_open"),
        onClick = { open = true }
    ) { Text("Asteroizi apropiați de Pământ · NASA/JPL și ESA") }
    if (!open) return
    AlertDialog(
        modifier = Modifier.testTag("official_neo_dialog"),
        onDismissRequest = { open = false },
        title = { Text("Asteroizi · date oficiale") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Apropierea de Pământ nu înseamnă impact. Probabilitățile sunt cele publicate pentru soluțiile de impact virtuale, nu estimări proprii și nu alerte.")
                Feed.entries.forEach { feed ->
                    OutlinedButton(onClick = { selected = feed }, modifier = Modifier
                        .fillMaxWidth().testTag("official_neo_feed_${feed.name}")) {
                        val status = when {
                            results[feed]?.isSuccess == true -> "verificat la preluare"
                            results[feed]?.isFailure == true -> "indisponibil la furnizor"
                            busy -> "în așteptarea furnizorului"
                            else -> "neinterogat"
                        }
                        MaterialText("${if (selected == feed) "› " else ""}${tr(feed.title)} · ${tr(status)}")
                    }
                }
                TextButton(onClick = {
                    try {
                        uriHandler.openUri(if (selected == Feed.ESA_RISK || selected == Feed.JPL_RISK)
                            "https://neo.ssa.esa.int/risk-list" else "https://neo.ssa.esa.int/close-approaches")
                    } catch (_: IllegalArgumentException) {
                        notice = "Nu s-a putut deschide legătura externă."
                    }
                }) { Text("Lista oficială ESA · extern") }
                notice?.let { Text(it) }
                val result = results[selected]
                if (result?.isFailure == true) {
                    Text("Sursa nu a putut fi verificată. Nu există un rezultat pe care să îl afișăm.",
                        modifier = Modifier.testTag("official_neo_unavailable"))
                }
                result?.getOrNull()?.let { snap ->
                    val language = LocalAppLanguage.current
                    MaterialText(NeoModuleText.display(snap.scope, language))
                    if (snap.originalText != null) {
                        val exportedFeed = selected
                        ScientificExportButton(
                            "Exportă instantaneul oficial", "sintesys-neo-${exportedFeed.name.lowercase()}.json",
                            "application/json", modifier = Modifier.testTag("official_neo_export")
                        ) { OfficialNeoFeeds.export(exportedFeed, snap) }
                    }
                    MaterialText(localizedModuleFormat("Retrieved: %1\$s UTC", snap.receivedUtc))
                    snap.providerUpdated?.let { MaterialText(localizedModuleFormat("Updated by source: %1\$s", it)) }
                    MaterialText(localizedModuleFormat("Preview: %1\$s of %2\$s returned entries. Not a hazard ranking.",
                        minOf(12, snap.rows.size), snap.rows.size))
                    snap.rows.take(12).forEach { row ->
                        HorizontalDivider()
                        MaterialText(row.name)
                        MaterialText(NeoModuleText.display(row.text, language))
                        TextButton(onClick = {
                            try {
                                uriHandler.openUri("https://ssd.jpl.nasa.gov/tools/sbdb_lookup.html#/?sstr=${Uri.encode(row.designation)}")
                            } catch (_: IllegalArgumentException) {
                                notice = "Nu s-a putut deschide legătura externă."
                            }
                        }) { Text("Orbită oficială JPL · extern") }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy, modifier = Modifier.testTag("official_neo_refresh"),
                onClick = {
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastAttempt < 60_000L) {
                        notice = "Așteaptă un minut între actualizări."
                    } else {
                        notice = null
                        busy = true
                        lastAttempt = now
                        results = emptyMap()
                        scope.launch {
                            try {
                                // Sequential, and each feed fails independently.
                                for (feed in Feed.entries) {
                                    val result = try {
                                        Result.success(withContext(Dispatchers.IO) {
                                            OfficialNeoFeeds.fetch(feed, BuildConfig.VERSION_NAME)
                                        })
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        Result.failure(e)
                                    }
                                    results = results + (feed to result)
                                }
                            } finally { busy = false }
                        }
                    }
                }
            ) { Text(if (busy) "Actualizare…" else "Preia datele oficiale") }
        },
        dismissButton = { TextButton(onClick = { open = false },
            modifier = Modifier.testTag("official_neo_close")) { Text("Închide") } },
    )
}
