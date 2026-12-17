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
        publicationDoi = "10.1038/s41586-022-05591-3",
        equilibriumTempK = 1166.0,
        verifiedMolecules = listOf("H2O", "CO2", "SO2", "CO"),
        spectrumPoints = listOf(
            SpectralDataPoint(0.85, 21250.0, 25.0),
            SpectralDataPoint(1.15, 21230.0, 26.0),
            SpectralDataPoint(1.4, 21560.0, 28.0, candidateMolecule = "H2O"),
            SpectralDataPoint(2.0, 21210.0, 30.0),
            SpectralDataPoint(2.7, 21790.0, 32.0, candidateMolecule = "H2O + CO2"),
            SpectralDataPoint(4.05, 21630.0, 35.0, candidateMolecule = "SO2"),
            SpectralDataPoint(4.3, 22100.0, 38.0, candidateMolecule = "CO2"),
            SpectralDataPoint(4.67, 21520.0, 40.0, candidateMolecule = "CO")
        ),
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
        spectrumPoints = listOf(
            SpectralDataPoint(0.95, 2840.0, 32.0),
            SpectralDataPoint(1.15, 2910.0, 30.0, candidateMolecule = "CH4"),
            SpectralDataPoint(1.40, 2870.0, 30.0, candidateMolecule = "CH4"),
            SpectralDataPoint(1.70, 2930.0, 32.0, candidateMolecule = "CH4"),
            SpectralDataPoint(2.30, 2980.0, 35.0, candidateMolecule = "CH4"),
            SpectralDataPoint(3.30, 3040.0, 38.0, candidateMolecule = "CH4"),
            SpectralDataPoint(4.30, 3010.0, 42.0, candidateMolecule = "CO2"),
            SpectralDataPoint(4.90, 2850.0, 48.0)
        ),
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
        spectrumPoints = listOf(
            SpectralDataPoint(0.70, 14180.0, 45.0),
            SpectralDataPoint(0.95, 14290.0, 38.0, candidateMolecule = "H2O"),
            SpectralDataPoint(1.15, 14410.0, 35.0, candidateMolecule = "H2O"),
            SpectralDataPoint(1.40, 14680.0, 35.0, candidateMolecule = "H2O"),
            SpectralDataPoint(1.85, 14590.0, 38.0, candidateMolecule = "H2O"),
            SpectralDataPoint(2.20, 14210.0, 40.0),
            SpectralDataPoint(2.65, 14620.0, 45.0, candidateMolecule = "H2O")
        ),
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
        spectrumPoints = listOf(
            SpectralDataPoint(2.90, 1020.0, 28.0),
            SpectralDataPoint(3.30, 1012.0, 26.0),
            SpectralDataPoint(3.70, 1028.0, 25.0),
            SpectralDataPoint(4.10, 1015.0, 27.0),
            SpectralDataPoint(4.30, 1024.0, 28.0),
            SpectralDataPoint(4.70, 1018.0, 32.0),
            SpectralDataPoint(5.05, 1022.0, 36.0)
        ),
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
