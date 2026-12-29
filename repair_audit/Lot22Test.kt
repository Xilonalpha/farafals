package com.synthesis.domain.model.exoplanet
fun main() {
 check(TessSurveyCriteria().isValid())
 check(!TessSurveyCriteria(maxTmag=Double.NaN).isValid())
 check(!TessSurveyCriteria(minDepthPpm=1e6).isValid())
 check(!TessSurveyCriteria(scanBatchSize=0).isValid())
 check(!TessSurveyCriteria(minSnr=Double.POSITIVE_INFINITY).isValid())
 check(kotlin.math.abs(expectedTransitHours(274.0, 3.0)!! - 0.3)<1e-12)
 check(expectedTransitHours(0.0, 3.0)==null)
 check(expectedTransitHours(1.0, 24.0)==null)
 println("8/8 PASS")
}
