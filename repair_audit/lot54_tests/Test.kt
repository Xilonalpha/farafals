import com.synthesis.service.*
import com.synthesis.engine.exoplanet.PeriodicTransitAnalysisEngine
fun main() {
 val p=FitsImageParser(); val e=TelescopeVisionPhotometryEngine(PeriodicTransitAnalysisEngine())
 val w=64; val a=FloatArray(w*w){10f}; a[32*w+32]=100f
 val im=FitsImageData(FitsMetadata(width=w,height=w),a)
 check(p.computeAperturePhotometry(im,32f,32f).netSourceFlux==90.0)
 check(p.computeAperturePhotometry(im,32f,32f).signalToNoiseRatio.isNaN())
 check(p.computeAperturePhotometry(im,59.5f,32f).isEdgeClipped)
 check(p.computeAperturePhotometry(im,20f,20f).signalToNoiseRatio.isNaN())
 val star=e.computeStarDetails(1,32,32,a,w,w,10f,0f)!!
 check(star.netFlux==90.0 && star.snr.isNaN() && !star.isSnrCalibrated)
 check(!e.computeStarDetails(1,32,32,a,w,w,10f,0f,gainElectronsPerAdu=2.0)!!.isSnrCalibrated)
 check(e.computeStarDetails(1,32,32,a,w,w,10f,0f,gainElectronsPerAdu=2.0,readNoiseElectrons=3.0)!!.snr.isFinite())
 a[32*w+33]=Float.NaN
 check(e.computeStarDetails(1,32,32,a,w,w,10f,0f)==null)
 println("8 checks PASS")
}
