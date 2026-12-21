package com.synthesis.service

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

enum class SkySurveyLayer(val hipsId: String, val label: String) {
    DSS2_COLOR("CDS/P/DSS2/color", "DSS2 Optic"),
    TWOMASS_COLOR("CDS/P/2MASS/color", "2MASS IR")
}

data class RealSkyCutout(
    val raDeg: Double,
    val decDeg: Double,
    val fovDeg: Double,
    val survey: SkySurveyLayer,
    val bitmap: Bitmap,
    val sourceUrl: String,
    val isPhotometricallyCalibratedWcs: Boolean = false,
    val productTypeNote: String = "Imagine vizuală JPEG HiPS2FITS la coordonatele cerute (nu produs FITS fotometric cu WCS verificat)."
)

/**
 * Fetches genuine archival astronomical sky images from CDS Strasbourg Aladin HiPS2FITS
 * (DSS2 optical and 2MASS near-infrared surveys) at requested ICRS (RA, Dec) coordinates.
 * Outputs are visual JPEG cutouts for inspection, not calibrated FITS WCS photometric products.
 */
@Singleton
class RealSkyCutoutService @Inject constructor(
    private val okHttpClient: OkHttpClient
) {
    suspend fun fetchSkyCutout(
        raDeg: Double,
        decDeg: Double,
        fovDeg: Double = 0.045, // 162 arcsec (~7.7 TESS pixels across)
        survey: SkySurveyLayer = SkySurveyLayer.DSS2_COLOR,
        sizePx: Int = 420
    ): Result<RealSkyCutout> = withContext(Dispatchers.IO) {
        try {
            // SYN-277: Validate coordinates, FOV, and image dimensions before requesting
            if (!raDeg.isFinite() || raDeg < 0.0 || raDeg >= 360.0) {
                return@withContext Result.failure(
                    IllegalArgumentException("RA invalidă ($raDeg°): trebuie să fie finită în [0, 360).")
                )
            }
            if (!decDeg.isFinite() || decDeg < -90.0 || decDeg > 90.0) {
                return@withContext Result.failure(
                    IllegalArgumentException("DEC invalidă ($decDeg°): trebuie să fie finită în [-90, +90].")
                )
            }
            if (!fovDeg.isFinite() || fovDeg <= 0.0 || fovDeg > 30.0) {
                return@withContext Result.failure(
                    IllegalArgumentException("FOV invalid ($fovDeg°): trebuie să fie finit în (0, 30].")
                )
            }
            if (sizePx !in VisualSkyJpeg.MIN_DIMENSION..VisualSkyJpeg.MAX_DIMENSION) {
                return@withContext Result.failure(
                    IllegalArgumentException("Dimensiune imagine invalidă ($sizePx px): interval permis 32..2048.")
                )
            }

            val encodedHips = URLEncoder.encode(survey.hipsId, "UTF-8")
            val raStr = String.format(Locale.US, "%.6f", raDeg)
            val decStr = String.format(Locale.US, "%.6f", decDeg)
            val fovStr = String.format(Locale.US, "%.5f", fovDeg)
            val url = "https://alasky.cds.unistra.fr/hips-image-services/hips2fits" +
                "?hips=$encodedHips&width=$sizePx&height=$sizePx&fov=$fovStr" +
                "&projection=TAN&coordsys=icrs&ra=$raStr&dec=$decStr&format=jpg"

            val request = Request.Builder().url(url).get().build()
            okHttpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("CDS HiPS2FITS HTTP ${resp.code}")
                    )
                }
                val body = resp.body
                    ?: return@withContext Result.failure(IllegalStateException("Răspuns imagine gol de la CDS HiPS2FITS."))
                val bytes = body.byteStream().use { input ->
                    VisualSkyJpeg.readPayload(input, body.contentLength()) { coroutineContext.ensureActive() }
                }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                if (!VisualSkyJpeg.matchesBounds(sizePx, bounds.outWidth, bounds.outHeight, bounds.outMimeType))
                    return@withContext Result.failure(IllegalStateException("Format sau dimensiuni JPEG neconforme în răspunsul CDS."))
                coroutineContext.ensureActive()
                val decodeOptions = BitmapFactory.Options().apply {
                    inScaled = false
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions)
                    ?: return@withContext Result.failure(IllegalStateException("Nu s-a putut decoda imaginea JPEG din HiPS2FITS."))
                if (bmp.width != sizePx || bmp.height != sizePx) {
                    bmp.recycle()
                    return@withContext Result.failure(IllegalStateException("Dimensiuni neconforme după decodarea JPEG."))
                }
                Result.success(
                    RealSkyCutout(
                        raDeg = raDeg,
                        decDeg = decDeg,
                        fovDeg = fovDeg,
                        survey = survey,
                        bitmap = bmp,
                        sourceUrl = url,
                        isPhotometricallyCalibratedWcs = false
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
