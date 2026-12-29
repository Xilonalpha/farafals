import com.synthesis.engine.cosmology.BlackHoleRelativityEngine
import com.synthesis.domain.model.cosmology.BlackHoleTarget
fun main() {
 val e=BlackHoleRelativityEngine()
 val t=BlackHoleTarget(massSolar=10.0,spinParameterAStar=0.0)
 check(e.computeRelativisticProfile(t).gravitationalWaveChirpFrequencyHz==null)
 check(e.computeRelativisticProfile(t.copy(isBinaryMergerContext=true)).gravitationalWaveChirpFrequencyHz==null)
 check(e.computeRelativisticProfile(t.copy(isBinaryMergerContext=true,binaryTotalMassSolar=20.0)).gravitationalWaveChirpFrequencyHz==4397.0/20)
 check(runCatching { e.computeRelativisticProfile(t.copy(binaryTotalMassSolar=Double.NaN,isBinaryMergerContext=true)) }.isFailure)
 check(runCatching { e.computeRelativisticProfile(t,binaryTotalMassOverrideSolar=5.0) }.isFailure)
 check(runCatching { e.computeRelativisticProfile(t.copy(massSolar=1e200)) }.isFailure)
 println("6/6 PASS")
}
