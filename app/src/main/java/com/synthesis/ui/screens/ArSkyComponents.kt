package com.synthesis.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.hardware.camera2.*
import android.os.Handler
import android.os.HandlerThread
import android.util.Size
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.synthesis.service.*
import com.synthesis.ui.theme.*
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.*

data class ObservatoryLocationPreset(
    val name: String,
    val lat: Double,
    val lon: Double
)

val DEFAULT_OBSERVATORY_PRESETS = listOf(
    ObservatoryLocationPreset("București, RO", 44.4268, 26.1025),
    ObservatoryLocationPreset("Cluj-Napoca, RO", 46.7712, 23.6236),
    ObservatoryLocationPreset("Iași, RO", 47.1585, 27.6014),
    ObservatoryLocationPreset("Timișoara, RO", 45.7489, 21.2087),
    ObservatoryLocationPreset("Brașov, RO", 45.6579, 25.6012),
    ObservatoryLocationPreset("Constanța, RO", 44.1598, 28.6348),
    ObservatoryLocationPreset("Observatorul Greenwich, UK", 51.4769, -0.0005),
    ObservatoryLocationPreset("Roque de los Muchachos, ES", 28.7636, -17.8947),
    ObservatoryLocationPreset("Paranal ESO, Chile", -24.6272, -70.4042)
)

internal fun computeCalibratedCameraFov(
    sensorWidthMm: Float?,
    sensorHeightMm: Float?,
    focalLengthMm: Float?,
    sensorOrientationDeg: Int,
    scaleX: Float,
    scaleY: Float,
    isFrontFacing: Boolean
): ArCameraCalibration {
    if (sensorWidthMm == null || sensorHeightMm == null || focalLengthMm == null ||
        sensorWidthMm <= 0f || sensorHeightMm <= 0f || focalLengthMm <= 0f
    ) {
        return ArCameraCalibration(
            fovHorizontalDeg = 60.0,
            fovVerticalDeg = 45.0,
            isCalibratedFromHardware = false,
            isFrontFacing = isFrontFacing,
            calibrationNote = if (isFrontFacing) {
                "Cameră frontală fără intrinseci — orientare opusă, folosește Planetariu"
            } else {
                "FOV aproximativ (~60°×45°), intrinseci Camera2 indisponibile"
            }
        )
    }
    val uncroppedBufFovW = 2.0 * Math.toDegrees(atan((sensorWidthMm / (2.0 * focalLengthMm))))
    val uncroppedBufFovH = 2.0 * Math.toDegrees(atan((sensorHeightMm / (2.0 * focalLengthMm))))
    val rotated = sensorOrientationDeg == 90 || sensorOrientationDeg == 270
    val previewFovH = if (rotated) uncroppedBufFovH else uncroppedBufFovW
    val previewFovV = if (rotated) uncroppedBufFovW else uncroppedBufFovH

    val cropFactorX = scaleX.coerceAtLeast(1f).toDouble()
    val cropFactorY = scaleY.coerceAtLeast(1f).toDouble()
    val effectiveFovH = (2.0 * Math.toDegrees(atan(tan(Math.toRadians(previewFovH / 2.0)) / cropFactorX))).coerceIn(10.0, 130.0)
    val effectiveFovV = (2.0 * Math.toDegrees(atan(tan(Math.toRadians(previewFovV / 2.0)) / cropFactorY))).coerceIn(10.0, 130.0)

    return ArCameraCalibration(
        fovHorizontalDeg = effectiveFovH,
        fovVerticalDeg = effectiveFovV,
        isCalibratedFromHardware = true,
        isFrontFacing = isFrontFacing,
        calibrationNote = if (isFrontFacing) {
            "Cameră frontală (${effectiveFovH.toInt()}°×${effectiveFovV.toInt()}°) — orientare opusă observatorului"
        } else {
            "FOV calibrat Camera2 (${effectiveFovH.toInt()}°×${effectiveFovV.toInt()}°)"
        }
    )
}

/**
 * Camera2 Hardware Preview with proper aspect-ratio center-crop Matrix transform,
 * Camera2 optical FOV calculation, and leak-free lifecycle cleanup.
 */
@Composable
internal fun CameraHardwarePreview(
    modifier: Modifier = Modifier,
    onCameraCalibrationChanged: (ArCameraCalibration) -> Unit = {},
    onCameraUnavailable: (String) -> Unit = {}
) {
    var cameraError by remember { mutableStateOf<String?>(null) }

    Box(modifier = modifier.background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val isClosed = AtomicBoolean(false)
                var cameraDevice: CameraDevice? = null
                var captureSession: CameraCaptureSession? = null
                var previewSurface: Surface? = null
                val resourceLock = Any()
                var bgThread: HandlerThread? = null
                var bgHandler: Handler? = null
                var chosenPreviewSize = Size(1280, 720)
                var sensorOrientation = 90
                var lastSensorWidthMm: Float? = null
                var lastSensorHeightMm: Float? = null
                var lastFocalLengthMm: Float? = null
                var lastIsFrontFacing = false

                fun closeCameraResources() {
                    synchronized(resourceLock) {
                        if (isClosed.compareAndSet(false, true)) {
                            runCatching { captureSession?.close() }
                            runCatching { cameraDevice?.close() }
                            previewSurface?.release()
                            bgThread?.quitSafely()
                            captureSession = null
                            cameraDevice = null
                            previewSurface = null
                            bgThread = null
                            bgHandler = null
                        }
                    }
                }

                fun reportUnavailable(view: TextureView, message: String) {
                    android.util.Log.w("ArSkyCamera2", message)
                    // The Camera2 listener is on its own thread; Compose state is delivered on UI.
                    view.post {
                        if (!isClosed.get() && view.isAttachedToWindow) {
                            closeCameraResources()
                            cameraError = message
                            onCameraUnavailable(message)
                        }
                    }
                }

                fun applyCenterCropTransform(view: TextureView, viewWidth: Int, viewHeight: Int) {
                    if (viewWidth <= 0 || viewHeight <= 0) return
                    val matrix = Matrix()
                    val viewRect = RectF(0f, 0f, viewWidth.toFloat(), viewHeight.toFloat())
                    val centerX = viewRect.centerX()
                    val centerY = viewRect.centerY()

                    // On portrait phones sensorOrientation is usually 90 or 270 -> preview buffer is landscape
                    val isSensorRotated = sensorOrientation == 90 || sensorOrientation == 270
                    val previewW = if (isSensorRotated) chosenPreviewSize.height.toFloat() else chosenPreviewSize.width.toFloat()
                    val previewH = if (isSensorRotated) chosenPreviewSize.width.toFloat() else chosenPreviewSize.height.toFloat()

                    val viewRatio = viewWidth.toFloat() / viewHeight.toFloat()
                    val previewRatio = previewW / previewH

                    val scaleX: Float
                    val scaleY: Float
                    if (previewRatio > viewRatio) {
                        scaleX = previewRatio / viewRatio
                        scaleY = 1f
                    } else {
                        scaleX = 1f
                        scaleY = viewRatio / previewRatio
                    }
                    matrix.setScale(scaleX, scaleY, centerX, centerY)
                    val calibration = computeCalibratedCameraFov(
                        sensorWidthMm = lastSensorWidthMm,
                        sensorHeightMm = lastSensorHeightMm,
                        focalLengthMm = lastFocalLengthMm,
                        sensorOrientationDeg = sensorOrientation,
                        scaleX = scaleX,
                        scaleY = scaleY,
                        isFrontFacing = lastIsFrontFacing
                    )
                    view.post {
                        if (!isClosed.get() && view.isAttachedToWindow) {
                            view.setTransform(matrix)
                            onCameraCalibrationChanged(calibration)
                        }
                    }
                }

                @SuppressLint("MissingPermission")
                fun openCameraForTexture(view: TextureView, surfaceTexture: SurfaceTexture, width: Int, height: Int) {
                    isClosed.set(false)
                    try {
                        bgThread = HandlerThread("ArCamera2Thread").apply { start() }
                        bgHandler = Handler(bgThread!!.looper)

                        val cameraManager = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                        val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                            cameraManager.getCameraCharacteristics(id)
                                .get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                        } ?: cameraManager.cameraIdList.firstOrNull()

                        if (cameraId == null) {
                            val msg = "Nicio cameră hardware detectată pe dispozitiv."
                            reportUnavailable(view, msg)
                            return
                        }

                        val characteristics = cameraManager.getCameraCharacteristics(cameraId)
                        lastIsFrontFacing = characteristics.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
                        sensorOrientation = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
                        val physSize = characteristics.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
                        val focalLengths = characteristics.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                        lastSensorWidthMm = physSize?.width
                        lastSensorHeightMm = physSize?.height
                        lastFocalLengthMm = focalLengths?.firstOrNull()

                        val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                        val outputSizes = map?.getOutputSizes(SurfaceTexture::class.java)?.toList().orEmpty()
                        if (outputSizes.isNotEmpty()) {
                            val targetRatio = max(width, height).toDouble() / min(width, height).coerceAtLeast(1).toDouble()
                            chosenPreviewSize = outputSizes
                                .filter { it.width <= 1920 && it.height <= 1080 }
                                .minByOrNull { sz ->
                                    val r = sz.width.toDouble() / sz.height.coerceAtLeast(1).toDouble()
                                    abs(r - targetRatio) + abs(sz.width - 1280) * 0.0001
                                } ?: outputSizes.first()
                        }

                        surfaceTexture.setDefaultBufferSize(chosenPreviewSize.width, chosenPreviewSize.height)
                        applyCenterCropTransform(view, width, height)

                        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                            val msg = "Permisiunea CAMERA nu este acordată."
                            reportUnavailable(view, msg)
                            return
                        }

                        cameraManager.openCamera(
                            cameraId,
                            object : CameraDevice.StateCallback() {
                                override fun onOpened(camera: CameraDevice) {
                                    val surface = synchronized(resourceLock) {
                                        if (isClosed.get()) {
                                            camera.close()
                                            return
                                        }
                                        cameraDevice = camera
                                        Surface(surfaceTexture).also { previewSurface = it }
                                    }
                                    try {
                                        val requestBuilder = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                                            addTarget(surface)
                                            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                                            set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                                        }
                                        @Suppress("DEPRECATION")
                                        camera.createCaptureSession(
                                            listOf(surface),
                                            object : CameraCaptureSession.StateCallback() {
                                                override fun onConfigured(session: CameraCaptureSession) {
                                                    synchronized(resourceLock) {
                                                        if (isClosed.get()) {
                                                            session.close()
                                                            return
                                                        }
                                                        captureSession = session
                                                        try {
                                                            session.setRepeatingRequest(requestBuilder.build(), null, bgHandler)
                                                        } catch (e: Exception) {
                                                            reportUnavailable(view, "Fluxul camerei nu a pornit: ${e.localizedMessage ?: "indisponibil"}")
                                                        }
                                                    }
                                                }

                                                override fun onConfigureFailed(session: CameraCaptureSession) {
                                                    session.close()
                                                    reportUnavailable(view, "Sesiunea camerei nu a putut fi configurată.")
                                                }
                                            },
                                            bgHandler
                                        )
                                    } catch (e: Exception) {
                                        reportUnavailable(view, "Eroare cameră: ${e.localizedMessage ?: "indisponibilă"}")
                                    }
                                }

                                override fun onDisconnected(camera: CameraDevice) {
                                    camera.close()
                                    reportUnavailable(view, "Camera s-a deconectat.")
                                }

                                override fun onError(camera: CameraDevice, error: Int) {
                                    camera.close()
                                    reportUnavailable(view, "Camera ocupată sau indisponibilă (cod $error).")
                                }
                            },
                            bgHandler
                        )
                    } catch (e: Exception) {
                        val msg = "Nu s-a putut porni camera: ${e.localizedMessage ?: "eroare"}"
                        reportUnavailable(view, msg)
                    }
                }

                TextureView(ctx).apply {
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
                            tag = null
                            android.util.Log.d("ArSkyCamera2", "Surface ready: ${width}x$height")
                            openCameraForTexture(this@apply, surfaceTexture, width, height)
                        }

                        override fun onSurfaceTextureSizeChanged(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
                            applyCenterCropTransform(this@apply, width, height)
                        }

                        override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
                            closeCameraResources()
                            return true
                        }

                        override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) {
                            // A consumed frame, not camera open/session request, proves preview delivery.
                            if (!isClosed.get() && tag != "ar-camera-frame-ready") tag = "ar-camera-frame-ready"
                        }
                    }
                }
            }
        )

        cameraError?.let { err ->
            Surface(
                color = Color(0xFF0F172A).copy(alpha = 0.92f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, AccentAmber),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = AccentAmber, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(err, color = Color.White, fontSize = 12.sp)
                }
            }
        }
    }
}

/**
 * Astronomically accurate Planetarium background canvas rendered strictly from real
 * Hipparcos/Yale J2000 bright stars + Alt/Az coordinate grid + exact horizon alignment.
 */
@Composable
internal fun CosmicPlanetariumCanvas(
    orientation: DeviceSkyOrientation,
    brightStars: List<ProjectedStar>,
    showHorizonGrid: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        // Deep night sky gradient
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF030712), Color(0xFF0A1226), Color(0xFF020617))
            )
        )

        // Exact horizon Y matching cameraFovVerticalDeg = 45.0 (halfFovV = 22.5 deg)
        val halfFovV = 22.5f
        val halfFovH = 30.0f
        val horizonY = h * 0.5f + (orientation.altitudePitchDeg.toFloat() / halfFovV) * (h * 0.5f)

        // Subtle Alt/Az astronomical grid lines (+30°, +60° altitude & every 45° azimuth)
        if (showHorizonGrid) {
            val gridColor = AccentCyan.copy(alpha = 0.14f)
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 10f), 0f)

            listOf(-30f, 30f, 60f).forEach { altLine ->
                val deltaAlt = altLine - orientation.altitudePitchDeg.toFloat()
                val y = h * 0.5f - (deltaAlt / halfFovV) * (h * 0.5f)
                if (y in 0f..h) {
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1f,
                        pathEffect = dashEffect
                    )
                }
            }

            for (azDeg in 0 until 360 step 45) {
                var dAz = azDeg.toDouble() - orientation.compassAzimuthDeg
                while (dAz > 180.0) dAz -= 360.0
                while (dAz < -180.0) dAz += 360.0
                if (abs(dAz) <= halfFovH * 1.1) {
                    val x = w * (0.5f + (dAz.toFloat() / halfFovH) * 0.5f)
                    drawLine(
                        color = gridColor,
                        start = Offset(x, 0f),
                        end = Offset(x, h),
                        strokeWidth = 1f,
                        pathEffect = dashEffect
                    )
                }
            }
        }

        // Real projected Hipparcos / Yale J2000 bright stars
        brightStars.forEach { star ->
            val sx = star.screenX * w
            val sy = star.screenY * h
            if (sx in -20f..(w + 20f) && sy in -20f..(h + 20f)) {
                val baseColor = Color(star.spectralColorHex)
                val alpha = if (star.isAboveHorizon) 0.95f else 0.25f
                val radius = ((3.4 - star.magnitude) * 1.15).coerceIn(1.2, 5.2).toFloat()

                if (star.magnitude < 1.3 && star.isAboveHorizon) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(baseColor.copy(alpha = 0.45f), Color.Transparent),
                            center = Offset(sx, sy),
                            radius = radius * 3.2f
                        ),
                        radius = radius * 3.2f,
                        center = Offset(sx, sy)
                    )
                }

                drawCircle(
                    color = baseColor.copy(alpha = alpha),
                    radius = radius,
                    center = Offset(sx, sy)
                )
            }
        }

        // Shaded ground plane below exact horizon
        if (showHorizonGrid && horizonY < h) {
            val topY = horizonY.coerceAtLeast(0f)
            drawRect(
                color = Color(0xFF020617).copy(alpha = 0.68f),
                topLeft = Offset(0f, topY),
                size = androidx.compose.ui.geometry.Size(w, h - topY)
            )
        }
    }
}

/**
 * Observer GPS & Manual Coordinates Dialog so users indoors without GPS fix can calibrate
 * SkyAR cleanly with real GPS refresh OR explicit manual city/coordinates.
 */
@Composable
internal fun ObserverLocationDialog(
    orientation: DeviceSkyOrientation,
    hasLocationPermission: Boolean,
    onRequestGpsRefresh: () -> Unit,
    onSelectManualLocation: (Double, Double, String) -> Unit,
    onDismiss: () -> Unit
) {
    var latInput by remember {
        mutableStateOf(orientation.observerLatitude?.let { String.format(java.util.Locale.US, "%.4f", it) } ?: "")
    }
    var lonInput by remember {
        mutableStateOf(orientation.observerLongitude?.let { String.format(java.util.Locale.US, "%.4f", it) } ?: "")
    }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0F172A),
        icon = {
            Icon(Icons.Default.LocationOn, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(30.dp))
        },
        title = {
            Text(
                "Locație Observator SkyAR",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val statusText = when (orientation.locationSource) {
                    ObserverLocationSource.GPS_LIVE -> "Activ (Live): ${orientation.locationLabel}"
                    ObserverLocationSource.GPS_CACHED -> "Cache sistem (posibil vechi): ${orientation.locationLabel}"
                    ObserverLocationSource.MANUAL_USER -> "Manual: ${orientation.locationLabel} (${String.format(java.util.Locale.US, "%.2f°, %.2f°", orientation.observerLatitude ?: 0.0, orientation.observerLongitude ?: 0.0)})"
                    ObserverLocationSource.NONE -> "Nicio locație activă. Cerul Alt/Az necesită latitudine și longitudine."
                }
                Text(
                    statusText,
                    color = if (orientation.hasObserverLocation) AccentGreen else AccentAmber,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )

                Button(
                    onClick = onRequestGpsRefresh,
                    colors = ButtonDefaults.buttonColors(containerColor = AccentCyan),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("skyar_refresh_gps_button")
                ) {
                    Icon(Icons.Default.GpsFixed, contentDescription = null, tint = DarkBackground, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        if (hasLocationPermission) "Preia Locația GPS / Rețea Acum" else "Acordă Permisiune GPS",
                        color = DarkBackground,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }

                HorizontalDivider(color = DarkBorder)

                Text(
                    "Sau alege manual un oraș / observator (pentru interior fără semnal GPS):",
                    color = TextSecondary,
                    fontSize = 11.sp
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DEFAULT_OBSERVATORY_PRESETS.chunked(2).forEach { rowPresets ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rowPresets.forEach { preset ->
                                OutlinedButton(
                                    onClick = {
                                        onSelectManualLocation(preset.lat, preset.lon, preset.name)
                                        onDismiss()
                                    },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.45f))
                                ) {
                                    Text(
                                        preset.name,
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (rowPresets.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                HorizontalDivider(color = DarkBorder)

                Text("Coordonate personalizate (Lat / Lon):", color = TextSecondary, fontSize = 11.sp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = latInput,
                        onValueChange = {
                            latInput = it
                            validationError = null
                        },
                        label = { Text("Lat (-90..90)", fontSize = 10.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = lonInput,
                        onValueChange = {
                            lonInput = it
                            validationError = null
                        },
                        label = { Text("Lon (-180..180)", fontSize = 10.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                }

                validationError?.let { err ->
                    Text(err, color = AccentAmber, fontSize = 11.sp)
                }

                OutlinedButton(
                    onClick = {
                        val lat = latInput.trim().replace(',', '.').toDoubleOrNull()
                        val lon = lonInput.trim().replace(',', '.').toDoubleOrNull()
                        if (lat == null || lon == null || lat !in -90.0..90.0 || lon !in -180.0..180.0) {
                            validationError = "Introdu coordonate valide (ex: 44.43 și 26.10)."
                        } else {
                            onSelectManualLocation(lat, lon, String.format(java.util.Locale.US, "Manual %.2f°, %.2f°", lat, lon))
                            onDismiss()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, AccentGreen)
                ) {
                    Text("Aplică Coordonate Manuale", color = AccentGreen, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Închide", color = TextSecondary)
            }
        }
    )
}

/**
 * Central targeting HUD reticle with animated lock-on states.
 */
@Composable
internal fun CentralTargetingCrosshair(
    lockedTarget: ArExoplanetTarget?,
    modifier: Modifier = Modifier
) {
    val isLocked = lockedTarget != null
    val infiniteTransition = rememberInfiniteTransition(label = "LockPulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = if (isLocked) 1.12f else 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "PulseScale"
    )

    Box(
        modifier = modifier
            .size((84f * pulseScale).dp)
            .border(
                width = if (isLocked) 2.dp else 1.dp,
                color = if (isLocked) AccentGreen else AccentCyan.copy(alpha = 0.45f),
                shape = CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val crosshairLen = 10.dp.toPx()
            val reticleColor = if (isLocked) AccentGreen else AccentCyan.copy(alpha = 0.6f)

            drawLine(reticleColor, Offset(cx - crosshairLen - 12f, cy), Offset(cx - 12f, cy), strokeWidth = 2f)
            drawLine(reticleColor, Offset(cx + 12f, cy), Offset(cx + crosshairLen + 12f, cy), strokeWidth = 2f)
            drawLine(reticleColor, Offset(cx, cy - crosshairLen - 12f), Offset(cx, cy - 12f), strokeWidth = 2f)
            drawLine(reticleColor, Offset(cx, cy + 12f), Offset(cx, cy + crosshairLen + 12f), strokeWidth = 2f)
        }

        if (isLocked) {
            Surface(
                color = AccentGreen.copy(alpha = 0.22f),
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(1.dp, AccentGreen),
                modifier = Modifier.offset(y = 54.dp)
            ) {
                Text(
                    "🔒 LOCK-ON: ${lockedTarget?.name}",
                    color = AccentGreen,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}

internal data class RadarBlipCoord(
    val xPx: Float,
    val yPx: Float,
    val isSubHorizon: Boolean
)

internal fun computeRadarBlipCoord(
    altitudeDeg: Double,
    azimuthDeg: Double,
    radiusPx: Float,
    centerX: Float,
    centerY: Float
): RadarBlipCoord? {
    if (!altitudeDeg.isFinite() || !azimuthDeg.isFinite() || altitudeDeg <= -10.0) return null
    val horizonRadiusPx = (radiusPx - 8f).coerceAtLeast(4f)
    val isSubHorizon = altitudeDeg < 0.0
    val targetDist = if (isSubHorizon) {
        // SYN-570: Do NOT clamp (-10..0) to 0; render sub-horizon targets strictly beyond the horizon ring
        val subDepthFraction = ((-altitudeDeg) / 10.0).toFloat().coerceIn(0.05f, 1.0f)
        horizonRadiusPx + subDepthFraction * 6f
    } else {
        val altFraction = ((90.0 - altitudeDeg.coerceIn(0.0, 90.0)) / 90.0).toFloat()
        horizonRadiusPx * altFraction
    }
    val targetAngleRad = Math.toRadians(azimuthDeg - 90.0)
    val px = centerX + targetDist * cos(targetAngleRad).toFloat()
    val py = centerY + targetDist * sin(targetAngleRad).toFloat()
    return RadarBlipCoord(xPx = px, yPx = py, isSubHorizon = isSubHorizon)
}

internal fun resolveRadarTapTarget(
    tapX: Float,
    tapY: Float,
    targets: List<ArExoplanetTarget>,
    radiusPx: Float,
    centerX: Float,
    centerY: Float,
    maxHitDistancePx: Float
): ArExoplanetTarget? {
    var closest: ArExoplanetTarget? = null
    var minDist = Float.MAX_VALUE
    targets.forEach { target ->
        if (target.hasHorizontalCoords && target.altitudeDeg > -10.0) {
            val blip = computeRadarBlipCoord(target.altitudeDeg, target.azimuthDeg, radiusPx, centerX, centerY)
                ?: return@forEach
            val d = hypot(tapX - blip.xPx, tapY - blip.yPx)
            if (d <= maxHitDistancePx && d < minDist) {
                minDist = d
                closest = target
            }
        }
    }
    return closest
}

/**
 * Polar mini-radar HUD showing all targets, observer orientation, and camera FOV wedge.
 */
@Composable
internal fun ArMiniSkyRadar(
    deviceOrientation: DeviceSkyOrientation,
    targets: List<ArExoplanetTarget>,
    selectedTarget: ArExoplanetTarget?,
    modifier: Modifier = Modifier,
    fovHorizontalDeg: Double = 60.0,
    onSelectTarget: (ArExoplanetTarget) -> Unit,
) {
    val density = LocalDensity.current
    val maxHitDistancePx = remember(density) { with(density) { 24.dp.toPx() } }
    Surface(
        color = Color(0xFF0F172A).copy(alpha = 0.85f),
        shape = CircleShape,
        border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.45f)),
        modifier = modifier
            .size(92.dp)
            .pointerInput(targets, maxHitDistancePx) {
                detectTapGestures { tapOffset ->
                    val r = size.width / 2f
                    val hitTarget = resolveRadarTapTarget(
                        tapX = tapOffset.x,
                        tapY = tapOffset.y,
                        targets = targets,
                        radiusPx = r,
                        centerX = r,
                        centerY = r,
                        maxHitDistancePx = maxHitDistancePx
                    )
                    hitTarget?.let { onSelectTarget(it) }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.width / 2f
            val cx = r
            val cy = r
            val horizonR = (r - 8f).coerceAtLeast(4f)

            drawCircle(color = DarkBorder, radius = horizonR, center = Offset(cx, cy), style = Stroke(1.5f))
            drawCircle(color = DarkBorder.copy(alpha = 0.5f), radius = horizonR * 0.5f, center = Offset(cx, cy), style = Stroke(1f))
            drawCircle(color = AccentCyan.copy(alpha = 0.6f), radius = 2.5f, center = Offset(cx, cy))

            val headingRad = Math.toRadians(deviceOrientation.compassAzimuthDeg - 90.0)
            val halfFovRad = Math.toRadians((fovHorizontalDeg / 2.0).coerceIn(5.0, 70.0))
            val path = Path().apply {
                moveTo(cx, cy)
                lineTo(
                    cx + horizonR * cos(headingRad - halfFovRad).toFloat(),
                    cy + horizonR * sin(headingRad - halfFovRad).toFloat()
                )
                lineTo(
                    cx + horizonR * cos(headingRad + halfFovRad).toFloat(),
                    cy + horizonR * sin(headingRad + halfFovRad).toFloat()
                )
                close()
            }
            drawPath(path, color = AccentCyan.copy(alpha = 0.16f))

            targets.forEach { target ->
                if (target.hasHorizontalCoords && target.altitudeDeg > -10.0) {
                    val blip = computeRadarBlipCoord(target.altitudeDeg, target.azimuthDeg, r, cx, cy)
                        ?: return@forEach

                    val isSelected = target.id == selectedTarget?.id
                    val blipColor = when {
                        blip.isSubHorizon -> AccentAmber.copy(alpha = 0.45f)
                        target.category == ArTargetCategory.ASTROBIOLOGY -> AccentAmber
                        target.isHabitableZone -> AccentGreen
                        else -> AccentCyan
                    }

                    drawCircle(
                        color = if (isSelected) Color.White else blipColor,
                        radius = if (isSelected) 3.8f else if (blip.isSubHorizon) 1.7f else 2.2f,
                        center = Offset(blip.xPx, blip.yPx)
                    )
                }
            }
        }
    }
}

@Composable
internal fun TargetStatCard(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color(0xFF070B14),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, Color(0xFF1E293B)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(label, color = TextSecondary, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(2.dp))
            Text(value, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

internal fun compassHeading(deg: Double): String {
    val d = (deg + 360.0) % 360.0
    return when {
        d >= 337.5 || d < 22.5 -> "N"
        d < 67.5 -> "NE"
        d < 112.5 -> "E"
        d < 157.5 -> "SE"
        d < 202.5 -> "S"
        d < 247.5 -> "SV"
        d < 292.5 -> "V"
        else -> "NV"
    }
}
