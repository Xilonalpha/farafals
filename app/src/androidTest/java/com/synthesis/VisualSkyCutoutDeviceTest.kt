package com.synthesis

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.synthesis.service.RealSkyCutoutService
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VisualSkyCutoutDeviceTest {
    @Test fun platformDecodesOnlyTheRequestedJpegDimensions() = runBlocking {
        // Synthetic image used only to exercise Android BitmapFactory, not astronomical data.
        fun jpeg(width: Int): ByteArray = ByteArrayOutputStream().use { out ->
            Bitmap.createBitmap(width, 32, Bitmap.Config.ARGB_8888).let { bitmap ->
                try { assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)) }
                finally { bitmap.recycle() }
            }
            out.toByteArray()
        }
        fun service(bytes: ByteArray): RealSkyCutoutService = RealSkyCutoutService(
            OkHttpClient.Builder().addInterceptor { chain ->
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(200).message("Fixture")
                    .body(bytes.toResponseBody("image/jpeg".toMediaType())).build()
            }.build()
        )
        val preview = service(jpeg(32)).fetchSkyCutout(188.69,-10.31,sizePx=32).getOrThrow()
        try {
            assertEquals(32,preview.bitmap.width)
            assertEquals(32,preview.bitmap.height)
            assertFalse(preview.isPhotometricallyCalibratedWcs)
        } finally {
            preview.bitmap.recycle()
        }
        assertTrue(service(jpeg(64)).fetchSkyCutout(188.69,-10.31,sizePx=32).isFailure)
    }
}
