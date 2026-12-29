package com.synthesis.ui.components

import androidx.core.content.edit

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.synthesis.data.local.UserApiKeysState
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.tr
import com.synthesis.ui.theme.*

@Composable
fun ApiKeysSettingsDialog(
    currentState: UserApiKeysState,
    onSaveKeys: (groq: String, mistral: String, nasa: String, onResult: (Boolean) -> Unit) -> Unit,
    onClearAll: (onResult: (Boolean) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val choices = remember(context) { context.getSharedPreferences("synthesis_ai_choice", android.content.Context.MODE_PRIVATE) }
    var onlineAi by remember { mutableStateOf(choices.getBoolean("allow_external_ai",false)) }
    var showPolicy by remember { mutableStateOf(false) }
    val notice = remember(context) {
        context.resources.openRawResource(com.synthesis.R.raw.privacy_notice).bufferedReader().use { it.readText() }
    }
    var groqInput by remember(currentState.groqApiKey) { mutableStateOf(currentState.groqApiKey) }
    var mistralInput by remember(currentState.mistralApiKey) { mutableStateOf(currentState.mistralApiKey) }
    var nasaInput by remember(currentState.nasaApiKey) { mutableStateOf(currentState.nasaApiKey) }

    var showGroq by remember { mutableStateOf(false) }
    var showMistral by remember { mutableStateOf(false) }
    var showNasa by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        containerColor = DarkSurface,
        icon = {
            Icon(Icons.Default.Key, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(28.dp))
        },
        title = {
            Text(
                "SETĂRI CHEI API PERSONALE",
                color = AccentCyan,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 15.sp
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TextButton(onClick = { showPolicy = !showPolicy }) {
                    Text(context.getString(com.synthesis.R.string.privacy_button),color = AccentCyan)
                }
                if (showPolicy) Text(notice, color = TextPrimary, fontSize = 12.sp)
                Text(context.getString(com.synthesis.R.string.external_ai_notice), color = TextPrimary, fontSize = 12.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = onlineAi, onCheckedChange = { enabled ->
                        choices.edit {
                            putBoolean("allow_external_ai",enabled)
                        }
                        onlineAi = enabled
                    })
                    Text(context.getString(com.synthesis.R.string.external_ai_switch), modifier = Modifier.padding(start=8.dp), color = TextPrimary)
                }
                Surface(
                    color = Color(0xFF0A1628),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Fiecare utilizator își introduce propriile chei API (salvate exclusiv local pe telefon, fără chei hardcodate în aplicație). Status: ${currentState.configuredCount}/3 chei configurate local (neverificate extern).",
                        color = TextPrimary,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                // 1. GROQ API KEY
                ApiKeyFieldSection(
                    title = "Groq API Key",
                    statusConfigured = currentState.isGroqConfigured,
                    hintUrl = "Obține gratuit de la: console.groq.com/keys",
                    placeholder = "gsk_...",
                    value = groqInput,
                    onValueChange = { groqInput = it },
                    visible = showGroq,
                    readOnly = isSaving,
                    onToggleVisible = { showGroq = !showGroq },
                    fieldTestTag = "settings_groq_key_input"
                )

                // 2. MISTRAL API KEY
                ApiKeyFieldSection(
                    title = "Mistral API Key",
                    statusConfigured = currentState.isMistralConfigured,
                    hintUrl = "Obține de la: console.mistral.ai/api-keys",
                    placeholder = "Cheie Mistral API",
                    value = mistralInput,
                    onValueChange = { mistralInput = it },
                    visible = showMistral,
                    readOnly = isSaving,
                    onToggleVisible = { showMistral = !showMistral },
                    fieldTestTag = "settings_mistral_key_input"
                )

                // 3. NASA API KEY
                ApiKeyFieldSection(
                    title = "NASA Open API Key (NEO & DONKI)",
                    statusConfigured = currentState.isNasaConfigured,
                    hintUrl = "Obține gratuit instant: api.nasa.gov",
                    placeholder = "Cheie NASA API (fără DEMO_KEY)",
                    value = nasaInput,
                    onValueChange = { nasaInput = it },
                    visible = showNasa,
                    readOnly = isSaving,
                    onToggleVisible = { showNasa = !showNasa },
                    fieldTestTag = "settings_nasa_key_input"
                )

                if (currentState.configuredCount > 0) {
                    TextButton(
                        enabled = !isSaving,
                        onClick = {
                            isSaving = true
                            saveError = null
                            onClearAll { ok ->
                                isSaving = false
                                if (ok) {
                                    groqInput = ""
                                    mistralInput = ""
                                    nasaInput = ""
                                } else {
                                    saveError = "Ștergerea cheilor locale a eșuat."
                                }
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.End)
                            .testTag("settings_clear_keys_button")
                    ) {
                        Text("Șterge toate cheile salvate", color = AccentAmber, fontSize = 11.sp)
                    }
                }

                if (saveError != null) {
                    Text(
                        text = saveError!!,
                        color = AccentRed,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSaving,
                modifier = Modifier.testTag("settings_cancel_keys_button")
            ) {
                Text("Anulează", color = TextSecondary)
            }
        },
        confirmButton = {
            Button(
                enabled = !isSaving,
                onClick = {
                    isSaving = true
                    saveError = null
                    onSaveKeys(groqInput, mistralInput, nasaInput) { ok ->
                        isSaving = false
                        if (ok) {
                            onDismiss()
                        } else {
                            saveError = "Salvarea cheilor locale a eșuat. Verifică stocarea dispozitivului."
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black),
                modifier = Modifier.testTag("settings_save_keys_button")
            ) {
                Text(if (isSaving) "SE SALVEAZĂ..." else "SALVEAZĂ CHEILE", fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun ApiKeyFieldSection(
    title: String,
    statusConfigured: Boolean,
    hintUrl: String,
    placeholder: String,
    value: String,
    onValueChange: (String) -> Unit,
    visible: Boolean,
    readOnly: Boolean,
    onToggleVisible: () -> Unit,
    fieldTestTag: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Surface(
                color = (if (statusConfigured) AccentGreen else AccentAmber).copy(alpha = 0.2f),
                shape = RoundedCornerShape(4.dp)
            ) {
                Text(
                    if (statusConfigured) "CONFIGURATĂ" else "NECONFIGURATĂ",
                    color = if (statusConfigured) AccentGreen else AccentAmber,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
        Text(hintUrl, color = TextSecondary, fontSize = 10.sp)
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            readOnly = readOnly,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrect = false),
            placeholder = { Text(placeholder, color = TextSecondary.copy(alpha = 0.6f), fontSize = 12.sp) },
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = onToggleVisible) {
                    Icon(
                        if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        contentDescription = tr(if (visible) "Ascunde cheia" else "Arată cheia"),
                        tint = AccentCyan
                    )
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag(fieldTestTag)
        )
    }
}
