import com.synthesis.data.repository.exoplanet.PublicSpectralDatasetRegistry
import com.synthesis.data.remote.api.ExoplanetArchiveApi
import com.synthesis.domain.model.exoplanet.*
import com.synthesis.service.PlanetarySpectralAnomalyService
fun main() {
 val registry = PublicSpectralDatasetRegistry()
 val service = PlanetarySpectralAnomalyService(registry, ExoplanetArchiveApi())
 check(registry.getAllBenchmarks().size == 4)
 check(registry.getAllBenchmarks().sumOf { it.spectrumPoints.size } == 30)
 for (b in registry.getAllBenchmarks()) {
  check(!b.primaryTableVerified)
  val r = service.compareAgainstPublicRegistry(RetrievedPlanetarySpectrum("test", b.targetName, hostStar="test", spectralPoints=b.spectrumPoints, dataOrigin=SpectralDataOrigin.OBSERVATION, observableType=b.observableType, provenanceSource="test"))
  check(!r.comparisonPerformed && r.identifiedAnomalies.isEmpty() && r.reducedChiSquaredNullable == null)
 }
 check(service.getCuratedRetrievedSpectra().all { it.dataOrigin == SpectralDataOrigin.UNSPECIFIED })
 println("PASS: registry count, point count, four unverified references rejected, curated provenance")
}
