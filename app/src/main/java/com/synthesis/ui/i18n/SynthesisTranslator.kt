package com.synthesis.ui.i18n

import androidx.compose.ui.text.AnnotatedString

data class QuadText(
    val en: String,
    val ro: String,
    val it: String,
    val de: String
) {
    fun forLanguage(lang: AppLanguage): String = when (lang) {
        AppLanguage.ROMANIAN -> ro
        AppLanguage.ITALIAN -> it
        AppLanguage.GERMAN -> de
        else -> en
    }
}

internal data class DynamicRule(
    val regex: Regex,
    val formatter: (MatchResult, AppLanguage) -> String
)

object SynthesisTranslator {

    private val allEntriesList: List<QuadText> by lazy {
        buildList {
            addAll(TranslationsCore.entries)
            addAll(TranslationsExoplanets.entries)
            addAll(TranslationsObservatory.entries)
            addAll(TranslationsLabAndCosmology.entries)
            addAll(TranslationsEnumsAndDialogs.entries)
            addAll(TranslationsDiscoveryAndObservatory.entries)
            addAll(TranslationsXilonAndVetting.entries)
            addAll(TranslationsScienceAndTerra.entries)
            addAll(TranslationsModuleAudit.entries)
        }
    }

    private val exactByKey: Map<String, QuadText> by lazy {
        val map = LinkedHashMap<String, QuadText>(4096)
        for (entry in allEntriesList) {
            map.putIfAbsent(entry.ro, entry)
            map.putIfAbsent(entry.en, entry)
            map.putIfAbsent(entry.it, entry)
            map.putIfAbsent(entry.de, entry)
            map.putIfAbsent(entry.ro.lowercase(), entry)
            map.putIfAbsent(entry.en.lowercase(), entry)
            map.putIfAbsent(entry.it.lowercase(), entry)
            map.putIfAbsent(entry.de.lowercase(), entry)
        }
        map
    }

    /**
     * SYN-605: Detects key collisions where identical normalized strings across EN/RO/IT/DE
     * map to distinct translation entries.
     */
    fun detectSemanticCollisions(): List<String> {
        val seen = LinkedHashMap<String, QuadText>(4096)
        val collisions = mutableListOf<String>()
        for (entry in allEntriesList) {
            val keys = listOf(entry.en, entry.ro, entry.it, entry.de)
            for (k in keys) {
                val norm = k.trim().lowercase()
                if (norm.isBlank()) continue
                val existing = seen[norm]
                if (existing == null) {
                    seen[norm] = entry
                } else if (existing != entry) {
                    collisions.add("Collision on '$norm': $existing vs $entry")
                }
            }
        }
        return collisions.distinct()
    }

    private val dynamicRules: List<DynamicRule> by lazy {
        buildList {
            addAll(SynthesisDynamicRulesCoreAndExo.rules)
            addAll(SynthesisDynamicRulesLabAndXilon.rules)
        }
    }

    private val leadingDecoratorRegex = Regex("^([\\p{So}\\p{Sk}\\uFE0F\\u200D\\u20E3•>★]+\\s+)(.+)$")

    fun translate(
        input: String,
        language: AppLanguage,
        allowGlossaryFallback: Boolean = true
    ): String {
        val target = if (language == AppLanguage.SYSTEM) AppLanguageManager.resolveEffective(language) else language
        if (input.isBlank() || input.length == 1) return input

        // 1. Direct exact dictionary match
        exactByKey[input]?.let { return it.forLanguage(target) }
        val trimmed = input.trim()
        if (trimmed != input) {
            exactByKey[trimmed]?.let { return input.replace(trimmed, it.forLanguage(target)) }
        }
        exactByKey[trimmed.lowercase()]?.let { return matchCase(trimmed, it.forLanguage(target)) }

        // 2. Parameterized regex match
        for (rule in dynamicRules) {
            val match = rule.regex.matchEntire(trimmed)
            if (match != null) {
                return rule.formatter(match, target)
            }
        }

        // 3. Preserve leading emoji/bullet/symbol decorator and translate inner text
        leadingDecoratorRegex.matchEntire(trimmed)?.let { m ->
            val prefix = m.groupValues[1]
            val body = m.groupValues[2]
            val translatedBody = translate(body, target, allowGlossaryFallback)
            if (translatedBody != body) {
                return prefix + translatedBody
            }
        }

        // 4. Multi-line translation
        if (input.contains('\n')) {
            val lines = input.split('\n')
            val translatedLines = lines.map { line -> translate(line, target, allowGlossaryFallback) }
            if (translatedLines != lines) {
                return translatedLines.joinToString("\n")
            }
        }

        // 5. Bullet / pipe separated segments
        if (trimmed.contains(" • ")) {
            val parts = trimmed.split(" • ")
            val translatedParts = parts.map { translateSingleSegment(it, target, allowGlossaryFallback) }
            if (translatedParts != parts) {
                return translatedParts.joinToString(" • ")
            }
        }
        if (trimmed.contains(" | ")) {
            val parts = trimmed.split(" | ")
            val translatedParts = parts.map { translateSingleSegment(it, target, allowGlossaryFallback) }
            if (translatedParts != parts) {
                return translatedParts.joinToString(" | ")
            }
        }

        // 6. Rich phrase glossary substitution for dynamic sentences/logs
        return if (allowGlossaryFallback) applyPhraseGlossary(input, target) else input
    }

    /**
     * SYN-606: Translates AnnotatedString while preserving SpanStyles, ParagraphStyles,
     * and StringAnnotations (including URL/clickable tags) across remapped spans.
     */
    fun translateAnnotated(
        input: AnnotatedString,
        language: AppLanguage,
        allowGlossaryFallback: Boolean = true
    ): AnnotatedString {
        val raw = input.text
        if (raw.isBlank()) return input
        val target = if (language == AppLanguage.SYSTEM) AppLanguageManager.resolveEffective(language) else language

        val stringAnnotations = input.getStringAnnotations(0, raw.length)
        if (input.spanStyles.isEmpty() && input.paragraphStyles.isEmpty() && stringAnnotations.isEmpty()) {
            return AnnotatedString(translate(raw, target, allowGlossaryFallback))
        }

        val boundaries = sortedSetOf(0, raw.length)
        input.spanStyles.forEach {
            boundaries.add(it.start.coerceIn(0, raw.length))
            boundaries.add(it.end.coerceIn(0, raw.length))
        }
        input.paragraphStyles.forEach {
            boundaries.add(it.start.coerceIn(0, raw.length))
            boundaries.add(it.end.coerceIn(0, raw.length))
        }
        stringAnnotations.forEach {
            boundaries.add(it.start.coerceIn(0, raw.length))
            boundaries.add(it.end.coerceIn(0, raw.length))
        }

        val cutPoints = boundaries.toList()
        val mappedOffset = HashMap<Int, Int>(cutPoints.size)
        val outText = StringBuilder()

        for (i in 0 until cutPoints.size - 1) {
            val start = cutPoints[i]
            val end = cutPoints[i + 1]
            mappedOffset[start] = outText.length
            val slice = raw.substring(start, end)
            val isProtectedTag = stringAnnotations.any { ann ->
                ann.start <= start && ann.end >= end &&
                    (ann.tag.equals("URL", ignoreCase = true) || ann.tag.equals("NO_TRANSLATE", ignoreCase = true))
            }
            val translatedSlice = if (isProtectedTag || slice.isBlank() || slice.startsWith("http", ignoreCase = true)) {
                slice
            } else {
                val lead = slice.takeWhile { it.isWhitespace() }
                val trail = slice.drop(lead.length).takeLastWhile { it.isWhitespace() }
                val core = slice.substring(lead.length, slice.length - trail.length)
                if (core.isEmpty()) slice else lead + translate(core, target, allowGlossaryFallback) + trail
            }
            outText.append(translatedSlice)
        }
        mappedOffset[raw.length] = outText.length

        val builder = AnnotatedString.Builder(outText.toString())
        for (span in input.spanStyles) {
            val s = mappedOffset[span.start.coerceIn(0, raw.length)] ?: continue
            val e = mappedOffset[span.end.coerceIn(0, raw.length)] ?: continue
            if (e > s) builder.addStyle(span.item, s, e)
        }
        for (para in input.paragraphStyles) {
            val s = mappedOffset[para.start.coerceIn(0, raw.length)] ?: continue
            val e = mappedOffset[para.end.coerceIn(0, raw.length)] ?: continue
            if (e > s) builder.addStyle(para.item, s, e)
        }
        for (ann in stringAnnotations) {
            val s = mappedOffset[ann.start.coerceIn(0, raw.length)] ?: continue
            val e = mappedOffset[ann.end.coerceIn(0, raw.length)] ?: continue
            if (e > s) builder.addStringAnnotation(ann.tag, ann.item, s, e)
        }
        return builder.toAnnotatedString()
    }

    private fun translateSingleSegment(
        segment: String,
        target: AppLanguage,
        allowGlossaryFallback: Boolean
    ): String {
        val t = segment.trim()
        exactByKey[t]?.let { return it.forLanguage(target) }
        exactByKey[t.lowercase()]?.let { return matchCase(t, it.forLanguage(target)) }
        for (rule in dynamicRules) {
            val m = rule.regex.matchEntire(t)
            if (m != null) return rule.formatter(m, target)
        }
        leadingDecoratorRegex.matchEntire(t)?.let { m ->
            val prefix = m.groupValues[1]
            val body = m.groupValues[2]
            val translatedBody = translate(body, target, allowGlossaryFallback)
            if (translatedBody != body) {
                return prefix + translatedBody
            }
        }
        return if (allowGlossaryFallback) applyPhraseGlossary(segment, target) else segment
    }

    private val protectedSpanRegex = Regex(
        """"[^"]*"|https?://\S+|\b\d{4}-\d{2}-\d{2}\b|\b(?:TIC|TOI|KIC|GAIA|HD|HIP|WASP|TRAPPIST)[- ]?[A-Za-z0-9._-]+\b"""
    )

    private val compiledGlossary: List<Pair<Regex, QuadText>> by lazy {
        val pairs = mutableListOf<Pair<String, QuadText>>()
        for ((roPhrase, quad) in TranslationsLabAndCosmology.phraseGlossary) {
            pairs.add(roPhrase to quad)
            if (!quad.en.equals(roPhrase, ignoreCase = true)) {
                pairs.add(quad.en to quad)
            }
        }
        pairs.sortByDescending { it.first.length }
        pairs.map { (phrase, quad) ->
            val pattern = "(?<![\\p{L}\\p{N}])${Regex.escape(phrase)}(?![\\p{L}\\p{N}])"
            Regex(pattern, RegexOption.IGNORE_CASE) to quad
        }
    }

    private fun applyPhraseGlossary(text: String, target: AppLanguage): String {
        val protectedTokens = mutableListOf<String>()
        var masked = protectedSpanRegex.replace(text) { m ->
            val tokenIdx = protectedTokens.size
            protectedTokens.add(m.value)
            "\uE000${tokenIdx}\uE001"
        }

        for ((regex, quad) in compiledGlossary) {
            val replacement = quad.forLanguage(target)
            if (regex.containsMatchIn(masked)) {
                masked = regex.replace(masked) { match ->
                    if (match.value.equals(replacement, ignoreCase = true)) {
                        match.value
                    } else {
                        matchCase(match.value, replacement)
                    }
                }
            }
        }

        protectedTokens.forEachIndexed { idx, original ->
            masked = masked.replace("\uE000${idx}\uE001", original)
        }
        return masked
    }

    private fun matchCase(source: String, translated: String): String {
        val srcUnitIdx = source.indexOf(" (")
        val transUnitIdx = translated.indexOf(" (")
        if (srcUnitIdx > 2 && transUnitIdx > 2) {
            val srcPrefix = source.substring(0, srcUnitIdx)
            if (srcPrefix == srcPrefix.uppercase() && srcPrefix != srcPrefix.lowercase()) {
                return translated.substring(0, transUnitIdx).uppercase() + translated.substring(transUnitIdx)
            }
        }
        if (source.length > 2 && source == source.uppercase() && source != source.lowercase()) {
            return translated.uppercase()
        }
        if (source.isNotEmpty() && source[0].isUpperCase() && translated.isNotEmpty() && translated[0].isLowerCase()) {
            return translated.replaceFirstChar { it.uppercase() }
        }
        return translated
    }
}
