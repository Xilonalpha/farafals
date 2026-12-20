package com.synthesis.ui.i18n

import androidx.core.content.edit

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.synthesis.ui.theme.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class AppLanguage(
    val code: String,
    val nativeName: String,
    val shortBadge: String,
    val flag: String
) {
    SYSTEM("system", "System", "AUTO", "🌐"),
    ENGLISH("en", "English", "EN", "🇬🇧"),
    ROMANIAN("ro", "Română", "RO", "🇷🇴"),
    ITALIAN("it", "Italiano", "IT", "🇮🇹"),
    GERMAN("de", "Deutsch", "DE", "🇩🇪");

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.find { it.code.equals(code, ignoreCase = true) } ?: SYSTEM
    }
}

val LocalAppLanguage = compositionLocalOf { AppLanguage.ENGLISH }

object AppLanguageManager {
    private const val PREFS_NAME = "synthesis_language_prefs"
    private const val KEY_LANGUAGE = "key_selected_language"


    @Volatile
    internal var systemLocaleOverrideForTest: Locale? = null

    private val _selectedLanguage = MutableStateFlow(AppLanguage.SYSTEM)
    val selectedLanguage: StateFlow<AppLanguage> = _selectedLanguage.asStateFlow()

    private val _effectiveLanguage = MutableStateFlow(resolveEffective(AppLanguage.SYSTEM))
    val effectiveLanguage: StateFlow<AppLanguage> = _effectiveLanguage.asStateFlow()

    internal fun resolveSystemLocale(context: Context? = null): Locale {
        systemLocaleOverrideForTest?.let { return it }
        val osLocale = runCatching {
            val locales = Resources.getSystem().configuration.locales
            if (!locales.isEmpty) locales[0] else null
        }.getOrNull()
        if (osLocale != null) return osLocale
        val ctxLocale = context?.let {
            runCatching {
                val locales = it.resources.configuration.locales
                if (!locales.isEmpty) locales[0] else null
            }.getOrNull()
        }
        return ctxLocale ?: Locale.getDefault()
    }

    fun init(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = AppLanguage.fromCode(prefs.getString(KEY_LANGUAGE, AppLanguage.SYSTEM.code))
        _selectedLanguage.value = saved
        _effectiveLanguage.value = resolveEffective(saved, context)
    }

    fun setLanguage(context: Context, language: AppLanguage) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit {
            putString(KEY_LANGUAGE, language.code)
        }
        _selectedLanguage.value = language
        _effectiveLanguage.value = resolveEffective(language, context)
    }

    fun getCurrentEffectiveLanguage(): AppLanguage = _effectiveLanguage.value

    /** Workers and services need the saved in-app choice even after a cold process start. */
    fun readEffectiveLanguage(context: Context): AppLanguage {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = AppLanguage.fromCode(prefs.getString(KEY_LANGUAGE, AppLanguage.SYSTEM.code))
        return resolveEffective(saved, context)
    }


    fun resolveEffective(selection: AppLanguage, context: Context? = null): AppLanguage {
        if (selection != AppLanguage.SYSTEM) return selection
        val systemLocale = resolveSystemLocale(context)
        return when (systemLocale.language.lowercase(Locale.ROOT)) {
            "ro" -> AppLanguage.ROMANIAN
            "it" -> AppLanguage.ITALIAN
            "de" -> AppLanguage.GERMAN
            else -> AppLanguage.ENGLISH
        }
    }

    fun wrapContext(base: Context): Context {
        val prefs = base.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = AppLanguage.fromCode(prefs.getString(KEY_LANGUAGE, AppLanguage.SYSTEM.code))
        _selectedLanguage.value = saved
        val effective = resolveEffective(saved, base)
        _effectiveLanguage.value = effective

        if (saved == AppLanguage.SYSTEM) {
            return base
        }

        val locale = Locale(effective.code)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }
}

@Composable
fun LanguagePickerDialog(
    selectedLanguage: AppLanguage,
    effectiveLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit,
    onDismiss: () -> Unit
) {
    val dialogTitle = when (effectiveLanguage) {
        AppLanguage.ROMANIAN -> "Selectează Limba Aplicației"
        AppLanguage.ITALIAN -> "Seleziona Lingua dell'App"
        AppLanguage.GERMAN -> "App-Sprache auswählen"
        else -> "Select App Language"
    }
    val systemSubtitle = when (effectiveLanguage) {
        AppLanguage.ROMANIAN -> "Automat (Limba telefonului)"
        AppLanguage.ITALIAN -> "Automatica (Lingua del dispositivo)"
        AppLanguage.GERMAN -> "Automatisch (Gerätesprache)"
        else -> "Automatic (Device language)"
    }
    val closeLabel = when (effectiveLanguage) {
        AppLanguage.ROMANIAN -> "Închide"
        AppLanguage.ITALIAN -> "Chiudi"
        AppLanguage.GERMAN -> "Schließen"
        else -> "Close"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurface,
        icon = {
            Icon(
                imageVector = Icons.Default.Language,
                contentDescription = null,
                tint = AccentCyan,
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            androidx.compose.material3.Text(
                text = dialogTitle,
                color = AccentCyan,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val options = listOf(
                    AppLanguage.ENGLISH,
                    AppLanguage.ITALIAN,
                    AppLanguage.GERMAN,
                    AppLanguage.ROMANIAN,
                    AppLanguage.SYSTEM
                )
                options.forEach { lang ->
                    val isSelected = selectedLanguage == lang
                    Surface(
                        color = if (isSelected) AccentCyan.copy(alpha = 0.16f) else Color(0xFF0A1628),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) AccentCyan else DarkBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { onSelectLanguage(lang) }
                            .testTag("language_option_${lang.code}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                androidx.compose.material3.Text(text = lang.flag, fontSize = 18.sp)
                                Column {
                                    androidx.compose.material3.Text(
                                        text = if (lang == AppLanguage.SYSTEM) systemSubtitle else lang.nativeName,
                                        color = Color.White,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 14.sp
                                    )
                                }
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = AccentCyan,
                                    modifier = Modifier.size(20.dp)
                                )
                            } else {
                                androidx.compose.material3.Text(
                                    text = lang.shortBadge,
                                    color = TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("language_dialog_close")
            ) {
                androidx.compose.material3.Text(closeLabel, color = AccentCyan, fontWeight = FontWeight.Bold)
            }
        }
    )
}
