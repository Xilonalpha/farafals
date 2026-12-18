package com.synthesis.service

import com.synthesis.data.remote.api.GaiaApi
import kotlinx.coroutines.CancellationException
import kotlin.math.*

/** Gaia DR3 ICRS at J2016.0. pmra is mu_alpha*cos(delta), in mas/year. */
data class GaiaHost(val source: String, val ra: Double, val dec: Double, val pmRa: Double, val pmDec: Double) {
    // Mean equator/equinox of date for GMST projection. Linear tangential motion,
    // no perspective acceleration, annual aberration, parallax or atmospheric refraction.
    fun meanOfDate(epoch: Long): Pair<Double, Double> {
        val t = (epoch / 86400000.0 + 2440587.5 - 2451545.0) / 36525.0
        val dt = Math.toRadians((100*t - 16.0)/3600000.0)
        val a = Math.toRadians(ra)
        val d = Math.toRadians(dec)
        val xy = cos(d) - dt*pmDec*sin(d)
        val x = xy*cos(a) - dt*pmRa*sin(a)
        val y = xy*sin(a) + dt*pmRa*cos(a)
        val z = sin(d) + dt*pmDec*cos(d)
        // IAU 1976 precession from J2000, arcseconds.
        fun angle(c1: Double, c2: Double, c3: Double) =
            Math.toRadians(t*(c1+t*(c2+t*c3))/3600)
        val zeta = angle(2306.2181, 0.30188, 0.017998)
        val theta = angle(2004.3109, -0.42665, -0.041833)
        val zz = angle(2306.2181, 1.09468, 0.018203)
        val u = x*cos(zeta)-y*sin(zeta)
        val v = x*sin(zeta)+y*cos(zeta)
        val w = u*cos(theta)-z*sin(theta)
        return (Math.toDegrees(atan2(v,w)+zz)+360)%360 to
            Math.toDegrees(atan2(u*sin(theta)+z*cos(theta), hypot(w,v)))
    }

    /** Next upper culmination. Geometric only, no daylight or weather constraint. */
    fun nextMeridian(epoch: Long, lat: Double, lon: Double): Pair<Long, Double> {
        val d = epoch / 86400000.0 + 2440587.5 - 2451545.0
        val lst = (280.46061837 + 360.98564736629*d + lon) % 360.0
        val delta = (meanOfDate(epoch).first - lst + 720.0) % 360.0
        val next = epoch + (delta / 360.98564736629 * 86400000).roundToLong()
        return next to (90.0 - abs(lat - meanOfDate(next).second))
    }

    companion object {
        // NASA pscomppars hostname -> gaia_dr3_id, then ESA gaiadr3.gaia_source, 2026-12-18.
        val catalog = mapOf(
        "k2_18b" to GaiaHost("3910747531814692736", 172.5601297577743, 7.58781312214569, -80.47898512176958, -133.00683042964056),
        "ross128b" to GaiaHost("3796072592206250624", 176.93768799004127, 0.7991199702364985, 607.2990766811824, -1223.0283548879977),
        "kepler186f" to GaiaHost("2079000330051813504", 298.65273637846053, 43.9549878103226, 2.170508318509357, -4.362698198911616),
        "trappist1" to GaiaHost("2635476908753563008", 346.62652162764437, -5.043528319429532, 930.7875225817781, -479.0375409528857),
        "kepler452b" to GaiaHost("2079597124345617280", 296.0037539639907, 44.2775873685433, 9.986979479899572, 8.943087490898177),
        "wolf1069b" to GaiaHost("2188318517720321664", 306.5243172601894, 58.57537971545967, 261.0376475327252, 542.905592839083),
        "toi700d" to GaiaHost("5284517766615850752", 97.09568215455467, -65.57859235953504, -102.64102042240688, 161.74799808232683),
        "proxima_b" to GaiaHost("5853498713190525696", 217.39232147200883, -62.67607511676666, -3781.741008265163, 769.4650146478623),
        "lhs1140b" to GaiaHost("2371032916186181760", 11.2486779084442, -15.274191339893132, 318.1520629418195, -596.6229051027706),
        "barnard_b" to GaiaHost("4472832130942575872", 269.44850252543836, 4.739420051112412, -801.5509783684709, 10362.394206546573),
        "dimidium" to GaiaHost("2835207319109249920", 344.3675708158258, 20.769104345387106, 207.32768225871274, 61.16421533774069),
        "wasp12b" to GaiaHost("3435282862461427072", 97.6366447703347, 29.67226537027133, -1.5186396993361435, -6.760588775897211)
        )

        suspend fun refresh(api: GaiaApi): Map<String, GaiaHost> {
            val ids = catalog.values.joinToString(",") { it.source }
            return try {
                val json = api.queryGaiaTap(query =
                    "SELECT source_id,ra,dec,pmra,pmdec,ref_epoch FROM gaiadr3.gaia_source WHERE source_id IN ($ids)")
                val columns = json.getAsJsonArray("metadata").map { it.asJsonObject.get("name").asString }
                require(columns == listOf("source_id","ra","dec","pmra","pmdec","ref_epoch"))
                val rows = json.getAsJsonArray("data").map { it.asJsonArray }.groupBy { it[0].asString }
                catalog.mapValues { (_, saved) ->
                    val r = rows[saved.source]?.singleOrNull() ?: return@mapValues saved
                    val live = GaiaHost(saved.source, r[1].asDouble, r[2].asDouble, r[3].asDouble, r[4].asDouble)
                    // Same frozen DR3 release. Reject unit changes or a displaced cross-match.
                    if (r[5].asDouble == 2016.0 && abs(live.ra-saved.ra) < 1e-7 &&
                        abs(live.dec-saved.dec) < 1e-7 && abs(live.pmRa-saved.pmRa) < 1e-4 &&
                        abs(live.pmDec-saved.pmDec) < 1e-4) live else saved
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { catalog }
        }
    }
}
