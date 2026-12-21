package com.synthesis.data.repository.exoplanet

import com.synthesis.domain.model.exoplanet.*
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PublicSpectralDatasetRegistry @Inject constructor() {

    private val benchmarkWasp39b = RegisteredSpectralBenchmark(
        benchmarkId = "wasp39b_jwst_ers",
        targetName = "WASP-39 b",
        benchmarkType = SpectralBenchmarkType.PUBLISHED_SPACE_TELESCOPE,
        facilityOrPaper = "JWST ERS Transiting Exoplanet Community (Rustamkulov et al. 2023, Nature 614, 659)",
        publicationDoi = "10.1038/s41586-022-05677-y",
        equilibriumTempK = 1166.0,
        verifiedMolecules = listOf("H2O", "CO2", "SO2", "CO"),
        spectrumPoints = emptyList(),
        description = "Referință bibliografică; valorile numerice locale nu au proveniență primară verificată.",
        aliases = listOf("WASP-39 b", "WASP-39b", "WASP 39 b", "WASP 39b", "wasp39b_jwst_ers"),
        digitizationMethodNote = "Referință bibliografică; valorile numerice locale nu au proveniență primară verificată.",
        uncertaintyMethodNote = "Referință bibliografică; valorile numerice locale nu au proveniență primară verificată."
    )

    private val benchmarkK218b = RegisteredSpectralBenchmark(
        benchmarkId = "k218b_jwst_2023",
        targetName = "K2-18 b",
        benchmarkType = SpectralBenchmarkType.PUBLISHED_SPACE_TELESCOPE,
        facilityOrPaper = "JWST NIRISS SOSS + NIRSpec G395H (Madhusudhan et al. 2023, ApJL 956, L13)",
        publicationDoi = "10.3847/2041-8213/acf577",
        equilibriumTempK = 255.0,
        verifiedMolecules = listOf("CH4", "CO2"),
        spectrumPoints = emptyList(),
        description = "Referință bibliografică; valorile numerice locale nu au proveniență primară verificată.",
        aliases = listOf("K2-18 b", "K2-18b", "K2 18 b", "K2 18b", "EPIC 201912552 b", "TIC 388804061 b", "k218b_jwst_2023"),
        digitizationMethodNote = "Referință bibliografică; valorile numerice locale nu au proveniență primară verificată.",
        uncertaintyMethodNote = "Referință bibliografică; valorile numerice locale nu au proveniență primară verificată."
    )

    private val benchmarkWasp96b = RegisteredSpectralBenchmark(
        benchmarkId = "wasp96b_jwst_ero",
        targetName = "WASP-96 b",
        benchmarkType = SpectralBenchmarkType.PUBLISHED_SPACE_TELESCOPE,
        facilityOrPaper = "JWST NIRISS SOSS ERO (Radica et al. 2023, MNRAS 524, 835)",
        publicationDoi = "10.1093/mnras/stad1762",
        equilibriumTempK = 1285.0,
        verifiedMolecules = listOf("H2O"),
        spectrumPoints = emptyList(),
        description = "Referință bibliografică; valorile numerice locale nu au proveniență primară verificată.",
        aliases = listOf("WASP-96 b", "WASP-96b", "WASP 96 b", "WASP 96b", "wasp96b_jwst_ero"),
        digitizationMethodNote = "Referință bibliografică; valorile numerice locale nu au proveniență primară verificată.",
        uncertaintyMethodNote = "Referință bibliografică; valorile numerice locale nu au proveniență primară verificată."
    )

    private val benchmarkLhs475b = RegisteredSpectralBenchmark(
        benchmarkId = "lhs475b_jwst_2023",
        targetName = "LHS 475 b",
        benchmarkType = SpectralBenchmarkType.PUBLISHED_SPACE_TELESCOPE,
        facilityOrPaper = "JWST NIRSpec G395H (Lustig-Yaeger et al. 2023, Nature Astronomy 7, 1317)",
        publicationDoi = "10.1038/s41550-023-02064-z",
        equilibriumTempK = 586.0,
        verifiedMolecules = emptyList(),
        spectrumPoints = emptyList(),
        description = "Referință bibliografică; valorile numerice locale nu au proveniență primară verificată.",
        aliases = listOf("LHS 475 b", "LHS 475b", "LHS-475 b", "LHS-475b", "TOI-910.01", "TIC 369327947 b", "lhs475b_jwst_2023"),
        digitizationMethodNote = "Referință bibliografică; valorile numerice locale nu au proveniență primară verificată.",
        uncertaintyMethodNote = "Referință bibliografică; valorile numerice locale nu au proveniență primară verificată."
    )

    private val publishedBenchmarks = listOf(
        benchmarkWasp39b,
        benchmarkK218b,
        benchmarkWasp96b,
        benchmarkLhs475b
    )

    fun getAllBenchmarks(): List<RegisteredSpectralBenchmark> = publishedBenchmarks

    fun getRegistryData(): List<String> = publishedBenchmarks.map { it.targetName }

    fun findBenchmarkById(id: String): RegisteredSpectralBenchmark? {
        return publishedBenchmarks.firstOrNull { it.benchmarkId.equals(id.trim(), ignoreCase = true) }
    }

    fun findBestMatchingBaseline(targetName: String): RegisteredSpectralBenchmark? {
        return findBenchmarkByTargetName(targetName)
    }

    /**
     * SYN-333: Exact canonical ID & explicit alias lookup (never substring `contains` which falsely
     * matches e.g. "WASP-39 bb" against "WASP-39 b"). Parenthetical descriptive suffixes such as
     * "WASP-39 b (JWST ERS • Rustamkulov et al. 2023)" are stripped strictly before exact comparison.
     */
    fun findBenchmarkByTargetName(targetName: String): RegisteredSpectralBenchmark? {
        val raw = targetName.trim()
        if (raw.isEmpty()) return null
        val baseName = raw.substringBefore("(").trim()
        val normalizedCandidates = listOf(raw, baseName).map { normalizeTargetKey(it) }.distinct()

        return publishedBenchmarks.firstOrNull { bench ->
            val benchKeys = (listOf(bench.benchmarkId, bench.targetName) + bench.aliases)
                .map { normalizeTargetKey(it) }
                .toSet()
            normalizedCandidates.any { it in benchKeys }
        }
    }

    private fun normalizeTargetKey(input: String): String {
        return input.lowercase()
            .replace(Regex("[\\s_-]+"), "")
            .trim()
    }
}
