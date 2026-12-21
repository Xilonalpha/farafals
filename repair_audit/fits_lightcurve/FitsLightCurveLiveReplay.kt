package com.synthesis.engine.xilon

import com.synthesis.data.remote.api.MastPortalApi
import java.io.File
import java.lang.reflect.Proxy
import java.security.MessageDigest
import okhttp3.OkHttpClient
import kotlin.math.abs

private data class Observed(
    val file: String, val sha: String, val tic: String, val sector: Int,
    val flux: String, val fluxUnit: TessFluxUnit, val nativeS: Int,
    val rawCount: Int, val validCount: Int, val firstBtjd: Double, val firstId: Long,
    val errorStatus: String
)

fun main(args: Array<String>) {
    val directory = File(args.single())
    val api = Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,
        arrayOf(MastPortalApi::class.java)) { _, _, _ -> error("offline parser replay") } as MastPortalApi
    val engine = TessFitsLightCurveEngine(api, OkHttpClient())
    fun file(name: String, sha: String): ByteArray = File(directory, name).readBytes().also {
        check(MessageDigest.getInstance("SHA-256").digest(it).joinToString("") { b ->
            "%02x".format(b.toInt() and 0xff)
        } == sha)
    }
    val products = listOf(
        Observed("s27-fast-lc.fits", "fdf46524be35944ca2537b38f2f676e75300e9f8c0bed6bf0f6bcef84e7139ae",
            "261136679", 27, "PDCSAP_FLUX", TessFluxUnit.ELECTRONS_PER_SECOND, 20,
            105285, 96294, 2036.2795621017335, 3494118, "COMPLETE"),
        Observed("s46-lc.fits", "939adcf57af0bd9b8ca1a1e4adbf5f467e871138d4bf19e74142c8d0e32072f0",
            "110996418", 46, "PDCSAP_FLUX", TessFluxUnit.ELECTRONS_PER_SECOND, 120,
            19542, 15617, 2553.9702807351696, 955093, "COMPLETE"),
        Observed("qlp-s46.fits", "de10cc5d3ddd27980fed807b37a7593e0b732baf7142d12e730ad02e3c670e71",
            "110996418", 46, "KSPSAP_FLUX", TessFluxUnit.RELATIVE_FLUX, 600,
            3707, 3065, 2553.354971744679, 190929, "COMPLETE"),
        Observed("qlp-s94.fits", "b51cc879947d8017bc27808a554b516d962e8be9fce5ed363b8d62cd4f7c0cd1",
            "2211313", 94, "DET_FLUX", TessFluxUnit.RELATIVE_FLUX, 200,
            5298, 4679, 3856.5281748378397, 1135755, "NO_POSITIVE_FINITE_ERRORS"),
    )
    for (p in products) {
        val bytes = file(p.file, p.sha)
        val start = System.nanoTime()
        val t = requireNotNull(engine.parseTessFitsLightCurve(bytes)) { p.file }
        check(t.headerTicId == p.tic && t.sector == p.sector)
        check(t.fluxColumnName == p.flux && t.fluxUnit == p.fluxUnit)
        check(t.qualityFlagStatus == "FILTERED_QUALITY_ZERO")
        check(t.totalRows == p.rawCount && t.times.size == p.validCount)
        check(matchesTessCadence(t.nativeCadenceSeconds, p.nativeS))
        check(abs(t.times.first() - p.firstBtjd) < 1e-10)
        check(requireNotNull(t.cadenceNumbers).first() == p.firstId)
        check(t.fluxUncertaintyStatus == p.errorStatus)
        check(if (p.errorStatus == "COMPLETE") requireNotNull(t.fluxErrors).all { it.isFinite() && it > 0.0 }
            else t.fluxErrors == null)
        println("${p.file}\t${p.tic}\t${p.sector}\t${p.flux}\t${p.nativeS}\t${p.validCount}/${p.rawCount}\t${t.times.first()}\t${p.errorStatus}\t${(System.nanoTime() - start) / 1000000.0} ms parse")
    }
    val dvt = file("s46-dvt.fits", "f092f6a0cbccdca1ae578d6528798f22d4dd230885d22abf99b13c919db7d60c")
    check(engine.parseTessFitsLightCurve(dvt) == null)
    println("s46-dvt.fits\tREJECTED_AS_INDEPENDENT_LC")
}
