import com.synthesis.engine.exoplanet.*
fun main() {
 val h=MultiSectorHarmonicStitcherEngine()
 val r=h.stitchHarmonics("x","1",100.0,"s1",120.0,"s2",1.0,1.0,5800.0,listOf(100.0 to 120.0),5)
 check(r.candidateHarmonics.size==5)
 check(r.candidateHarmonics.none{it.isRuledOutBySurveyCoverage})
 check(h.getSectorCoverageWindows("s1x2").isEmpty())
 val b=BayesianUncertaintyEngine().estimatePosteriorUncertainty(snrSigma=5.0,dataPointsCount=100,inTransitPointsCount=10,planetRadiusEarth=2.0)
 check(b.radiusErrorEarth.isNaN()); check(b.timingErrorDays.isNaN()); check(b.plusError1Sigma.isNaN())
 println("6 checks PASS")
}
