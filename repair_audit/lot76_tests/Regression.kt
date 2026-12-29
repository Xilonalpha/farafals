import com.synthesis.data.remote.dto.*
fun main() {
 check(StellarHostDto(stLum=0.0).luminositySolar == 1.0)
 check(StellarHostDto(stLum=-1.0).luminositySolar == 0.1)
 check(StellarHostDto(stLum=400.0).luminositySolar == null)
 check(ConfirmedExoplanetDto(plBmassE=2.0,plBmassProv="Mass").physicalMassEarth == 2.0)
 check(ConfirmedExoplanetDto(plBmassE=2.0,plBmassProv="Msini").physicalMassEarth == null)
 check(ConfirmedExoplanetDto(plBmassE=2.0).physicalMassEarth == null)
 check(ConfirmedExoplanetDto(plBmassE=Double.NaN,plBmassProv="Mass").physicalMassEarth == null)
 println("7/7 PASS")
}
