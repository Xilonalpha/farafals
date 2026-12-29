import com.synthesis.service.*
import com.synthesis.engine.exoplanet.PeriodicTransitAnalysisEngine
fun main(){
 val p=FitsImageParser(); val e=TelescopeVisionPhotometryEngine(PeriodicTransitAnalysisEngine()); val w=64; val a=FloatArray(w*w){10f}; a[32*w+32]=100f
 val im=FitsImageData(FitsMetadata(width=w,height=w),a)
 check(p.computeAperturePhotometry(im,32f,32f,linearityLimit=100.0).netSourceFlux.isNaN())
 check(p.computeAperturePhotometry(im,32f,32f,linearityLimit=101.0).netSourceFlux==90.0)
 check(p.computeAperturePhotometry(im,32f,32f).qualityWarning!!.contains("linearity limit unknown"))
 val s=e.computeStarDetails(1,32,32,a,w,w,10f,0f)!!
 check(!s.isLinearityLimitKnown && !s.isSaturated)
 check(e.computeStarDetails(1,32,32,a,w,w,10f,0f,saturationLimitAdu=100f)!!.isSaturated)
 check(e.processFramePhotometry(1,1,0.0,Double.NaN,s,emptyList(),Double.NaN,32f,32f).normalizedFlux.isNaN())
 println("6 checks PASS")
}
