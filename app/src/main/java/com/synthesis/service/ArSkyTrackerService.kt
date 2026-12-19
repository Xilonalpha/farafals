package com.synthesis.service

import androidx.core.content.edit

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.*

enum class ArTargetCategory(val labelRo: String) {
    ALL("Toate"),
    ASTROBIOLOGY("🧬 Astrobiologie & Marte"),
    HABITABLE("🌿 Zonă Habitabilă"),
    CLOSE_PROXIMITY("⭐ Apropiate (<50 AL)"),
    SPACE_TELESCOPES("🔭 JWST & TESS"),
    VISIBLE_NOW("👁️ Vizibile Acum")
}

data class ArExoplanetTarget(
    val id: String,
    val name: String,
    val hostStar: String,
    val constellation: String,
    val raDeg: Double,
    val decDeg: Double,
    val distanceLightYears: Double,
    val planetType: String,
    val isHabitableZone: Boolean,
    val transitDurationHours: Double,
    val discoveryMethod: String,
    val category: ArTargetCategory = ArTargetCategory.HABITABLE,
    val missionLabel: String = "NASA Archive",
    val coldScaleLevel: Int = 1,
    val keyBiomarkers: List<String> = emptyList(),
    val abioticCounterExplanation: String = "",
    // Dynamically calculated horizontal coords (only valid when hasHorizontalCoords == true)
    val hasHorizontalCoords: Boolean = false,
    val altitudeDeg: Double = 0.0,
    val azimuthDeg: Double = 0.0,
    val isVisibleAboveHorizon: Boolean = false,
    val screenXFraction: Float = 0.5f,
    val screenYFraction: Float = 0.5f,
    val isInsideCameraFov: Boolean = false,
    val deltaAzDeg: Double = 0.0,
    val deltaAltDeg: Double = 0.0,
    val angularSeparationFromCrosshairDeg: Double = 999.0,
    val horizonsEpochMillis: Long? = null
)

enum class ObserverLocationSource {
    NONE,
    GPS_LIVE,
    GPS_CACHED,
    MANUAL_USER
}

data class DeviceSkyOrientation(
    val compassAzimuthDeg: Double = 180.0,
    val altitudePitchDeg: Double = 35.0,
    val rollDeg: Double = 0.0,
    val sensorActive: Boolean = false,
    val hasHardwareSensors: Boolean = true,
    val isManualOverride: Boolean = false,
    val isSlewing: Boolean = false,
    val slewingTargetName: String? = null,
    val observerLatitude: Double? = null,
    val observerLongitude: Double? = null,
    val hasObserverLocation: Boolean = false,
    val locationSource: ObserverLocationSource = ObserverLocationSource.NONE,
    val locationLabel: String = "",
    val locationFixAgeMs: Long? = null,
    val locationAccuracyMeters: Float? = null,
    val magneticDeclinationDeg: Double = Double.NaN,
    val sensorAccuracy: Int = SensorManager.SENSOR_STATUS_UNRELIABLE,
    val isTrueNorthCalibrated: Boolean = false
)

data class ArCameraCalibration(
    val fovHorizontalDeg: Double = 60.0,
    val fovVerticalDeg: Double = 45.0,
    val isCalibratedFromHardware: Boolean = false,
    val isFrontFacing: Boolean = false,
    val calibrationNote: String = "Proiecție planetariu / FOV implicit (~60°×45°)"
)

data class SkyProjectionResult(
    val screenX: Float,
    val screenY: Float,
    val isInsideFov: Boolean,
    val isInFrontHemisphere: Boolean,
    val deltaAzDeg: Double,
    val deltaAltDeg: Double,
    val angularSeparationDeg: Double
)

data class ArStar(
    val name: String,
    val raDeg: Double,
    val decDeg: Double,
    val magnitude: Double = 2.0,
    val spectralColorHex: Long = 0xFFFFFFFF
)

data class ProjectedStar(
    val name: String,
    val magnitude: Double,
    val spectralColorHex: Long,
    val screenX: Float,
    val screenY: Float,
    val altitudeDeg: Double,
    val isAboveHorizon: Boolean
)

data class ArConstellationDefinition(
    val id: String,
    val nameRo: String,
    val nameEn: String,
    val stars: List<ArStar>,
    val connections: List<Pair<Int, Int>>
)

data class ProjectedConstellationLine(
    val constellationId: String,
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
    val isVisible: Boolean,
    val isAboveHorizon: Boolean = true
)

data class ProjectedCardinalPoint(
    val label: String,
    val azimuthDeg: Double,
    val screenX: Float,
    val screenY: Float,
    val isInsideFov: Boolean
)

@Singleton
class ArSkyTrackerService @Inject constructor(
    @ApplicationContext private val context: Context
) : SensorEventListener {

    @Inject lateinit var gaia: com.synthesis.data.remote.api.GaiaApi
    @Volatile private var gaiaHosts = GaiaHost.catalog
    suspend fun refreshHosts() { gaiaHosts = GaiaHost.refresh(gaia) }
    @Inject lateinit var horizons: SkyHorizons
    private val positions = MutableStateFlow<Map<String, SkyPosition>>(emptyMap())
    val livePositions = positions.asStateFlow()
    suspend fun refreshPlanets() { positions.value = horizons.refresh() }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var slewJob: Job? = null

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

    // Modern rotation vector sensors (Android 14/15 primary)
    private val rotationVectorSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val geomagneticSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)

    // Hardware fallback sensors in case rotation vector hardware is missing
    private val accelerometerSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val magneticFieldSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

    private val _deviceOrientation = MutableStateFlow(DeviceSkyOrientation())
    val deviceOrientation: StateFlow<DeviceSkyOrientation> = _deviceOrientation.asStateFlow()

    // 9-element rotation matrices
    private val rotationMatrix = FloatArray(9)

    // Fallback sensor reading caches
    private val gravityValues = FloatArray(3)
    private val geomagneticValues = FloatArray(3)
    private var hasGravity = false
    private var hasGeomagnetic = false

    private val prefs = context.getSharedPreferences("ar_sky_observer_prefs", Context.MODE_PRIVATE)
    private val hasAnyOrientationSensor: Boolean
        get() = rotationVectorSensor != null ||
            geomagneticSensor != null ||
            (accelerometerSensor != null && magneticFieldSensor != null)

    // Exponential moving average smoothing filters (Jitter attenuation)
    private var smoothedAzimuth: Double = 180.0
    private var smoothedAltitude: Double = 35.0
    private var smoothedRoll: Double = 0.0
    private var isFirstOrientationReading: Boolean = true
    private val smoothingFactor = 0.12 // Smooth low-pass filter eliminating hand tremor & sensor noise
    private var cachedDeclinationDeg: Double? = null
    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    private val activeLocationListeners = mutableListOf<LocationListener>()

    init {
        restoreSavedManualLocationIfAny()
    }

    private fun restoreSavedManualLocationIfAny() {
        val hasSaved = prefs.getBoolean("has_manual_loc", false)
        if (hasSaved) {
            val lat = prefs.getFloat("manual_lat", Float.NaN).toDouble()
            val lon = prefs.getFloat("manual_lon", Float.NaN).toDouble()
            val label = prefs.getString("manual_label", "Manual") ?: "Manual"
            if (lat.isFinite() && lon.isFinite()) {
                setManualObserverCoordinates(lat, lon, label, persist = false)
            }
        }
    }

    fun startTracking() {
        val manager = sensorManager
        val sensorsAvailable = manager != null && hasAnyOrientationSensor
        isFirstOrientationReading = true
        _deviceOrientation.value = _deviceOrientation.value.copy(
            hasHardwareSensors = sensorsAvailable,
            isManualOverride = if (!sensorsAvailable) true else _deviceOrientation.value.isManualOverride,
            sensorActive = false,
            sensorAccuracy = SensorManager.SENSOR_STATUS_UNRELIABLE
        )
        refreshObserverLocationFromGps()
        if (manager == null) return
        when {
            rotationVectorSensor != null -> {
                manager.registerListener(this, rotationVectorSensor, SensorManager.SENSOR_DELAY_GAME)
            }
            geomagneticSensor != null -> {
                manager.registerListener(this, geomagneticSensor, SensorManager.SENSOR_DELAY_GAME)
            }
            accelerometerSensor != null && magneticFieldSensor != null -> {
                manager.registerListener(this, accelerometerSensor, SensorManager.SENSOR_DELAY_GAME)
                manager.registerListener(this, magneticFieldSensor, SensorManager.SENSOR_DELAY_GAME)
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshObserverLocationFromGps(): Boolean {
        val lm = locationManager ?: return false
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return false

        var foundFix = false
        try {
            val candidateProviders = buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    add(LocationManager.FUSED_PROVIDER)
                }
                if (hasFine) {
                    add(LocationManager.GPS_PROVIDER)
                }
                add(LocationManager.NETWORK_PROVIDER)
                add(LocationManager.PASSIVE_PROVIDER)
            }.distinct()

            // 1. Check all providers (including PASSIVE cached fix from system/Maps) for freshest last known fix
            val bestLastKnown: Location? = candidateProviders
                .mapNotNull { provider ->
                    runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
                }
                .filter { isValidGpsFix(it) }
                .maxByOrNull { it.time }

            if (bestLastKnown != null) {
                val nowMs = System.currentTimeMillis()
                val ageMs = if (bestLastKnown.time > 0L) (nowMs - bestLastKnown.time).takeIf { it >= 0L } ?: Long.MAX_VALUE else Long.MAX_VALUE
                val accM = if (bestLastKnown.hasAccuracy()) bestLastKnown.accuracy else null
                val source = if (ageMs <= MAX_LIVE_FIX_AGE_MS && (accM != null && accM.isFinite() && accM > 0f && accM <= MAX_LIVE_ACCURACY_M)) {
                    ObserverLocationSource.GPS_LIVE
                } else {
                    ObserverLocationSource.GPS_CACHED
                }
                setObserverCoordinates(
                    lat = bestLastKnown.latitude,
                    lon = bestLastKnown.longitude,
                    source = source,
                    fixAgeMs = if (bestLastKnown.time > 0L) ageMs else null,
                    accuracyMeters = accM
                )
                foundFix = true
            }

            // 2. Request immediate single-shot real fix on Android 11+ from Fused/Network/GPS
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val activeSingleProviders = buildList {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        runCatching { lm.isProviderEnabled(LocationManager.FUSED_PROVIDER) }.getOrDefault(false)
                    ) {
                        add(LocationManager.FUSED_PROVIDER)
                    }
                    if (runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)) {
                        add(LocationManager.NETWORK_PROVIDER)
                    }
                    if (hasFine && runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)) {
                        add(LocationManager.GPS_PROVIDER)
                    }
                }
                activeSingleProviders.forEach { provider ->
                    runCatching {
                        lm.getCurrentLocation(
                            provider,
                            null,
                            context.mainExecutor
                        ) { loc ->
                            if (loc != null && isValidGpsFix(loc)) {
                                val ageMs = if (loc.time > 0L) (System.currentTimeMillis() - loc.time).takeIf { it >= 0L } ?: Long.MAX_VALUE else Long.MAX_VALUE
                                val accM = if (loc.hasAccuracy()) loc.accuracy else null
                                setObserverCoordinates(
                                    lat = loc.latitude,
                                    lon = loc.longitude,
                                    source = if (ageMs <= MAX_LIVE_FIX_AGE_MS && accM != null && accM.isFinite() && accM > 0f && accM <= MAX_LIVE_ACCURACY_M) ObserverLocationSource.GPS_LIVE else ObserverLocationSource.GPS_CACHED,
                                    fixAgeMs = ageMs,
                                    accuracyMeters = accM
                                )
                            }
                        }
                    }
                }
            }

            // 3. Subscribe to BOTH Network and GPS live updates so indoors still locks quickly
            if (activeLocationListeners.isEmpty()) {
                val liveProviders = buildList {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        runCatching { lm.isProviderEnabled(LocationManager.FUSED_PROVIDER) }.getOrDefault(false)
                    ) {
                        add(LocationManager.FUSED_PROVIDER)
                    }
                    if (runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)) {
                        add(LocationManager.NETWORK_PROVIDER)
                    }
                    if (hasFine && runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)) {
                        add(LocationManager.GPS_PROVIDER)
                    }
                }
                liveProviders.forEach { provider ->
                    val listener = LocationListener { loc ->
                        if (isValidGpsFix(loc)) {
                            val ageMs = if (loc.time > 0L) (System.currentTimeMillis() - loc.time).takeIf { it >= 0L } ?: Long.MAX_VALUE else Long.MAX_VALUE
                            val accM = if (loc.hasAccuracy()) loc.accuracy else null
                            setObserverCoordinates(
                                lat = loc.latitude,
                                lon = loc.longitude,
                                source = if (ageMs <= MAX_LIVE_FIX_AGE_MS && accM != null && accM.isFinite() && accM > 0f && accM <= MAX_LIVE_ACCURACY_M) ObserverLocationSource.GPS_LIVE else ObserverLocationSource.GPS_CACHED,
                                fixAgeMs = ageMs,
                                accuracyMeters = accM
                            )
                        }
                    }
                    runCatching {
                        lm.requestLocationUpdates(provider, 10_000L, 25f, listener, Looper.getMainLooper())
                        activeLocationListeners.add(listener)
                    }
                }
            }
        } catch (_: Exception) {
            // Do not fabricate fallback coordinates if GPS provider is unavailable
        }
        return foundFix
    }

    private fun isValidGpsFix(loc: Location): Boolean {
        if (!loc.latitude.isFinite() || !loc.longitude.isFinite()) return false
        if (loc.latitude !in -90.0..90.0 || loc.longitude !in -180.0..180.0) return false
        // Accept genuine (0.0, 0.0) Null Island fixes only when metadata confirms a real fix
        if (loc.latitude == 0.0 && loc.longitude == 0.0) {
            return loc.hasAccuracy() && loc.accuracy > 0f && loc.time > 0L
        }
        return true
    }

    fun stopTracking() {
        slewJob?.cancel()
        sensorManager?.unregisterListener(this)
        activeLocationListeners.forEach { listener ->
            runCatching { locationManager?.removeUpdates(listener) }
        }
        activeLocationListeners.clear()
        _deviceOrientation.value = _deviceOrientation.value.copy(sensorActive = false, sensorAccuracy = SensorManager.SENSOR_STATUS_UNRELIABLE, isSlewing = false, slewingTargetName = null)
        hasGravity = false
        hasGeomagnetic = false
        isFirstOrientationReading = true
    }

    fun setManualMode(enabled: Boolean) {
        val effectiveManual = enabled || !hasAnyOrientationSensor
        if (!effectiveManual) {
            slewJob?.cancel()
            isFirstOrientationReading = true
        }
        _deviceOrientation.value = _deviceOrientation.value.copy(
            isManualOverride = effectiveManual,
            isSlewing = if (!effectiveManual) false else _deviceOrientation.value.isSlewing,
            slewingTargetName = if (!effectiveManual) null else _deviceOrientation.value.slewingTargetName,
            sensorActive = false,
            sensorAccuracy = SensorManager.SENSOR_STATUS_UNRELIABLE,
            hasHardwareSensors = hasAnyOrientationSensor
        )
    }

    fun setManualOrientation(azimuth: Double, altitude: Double) {
        slewJob?.cancel()
        val normAz = (azimuth % 360.0 + 360.0) % 360.0
        val clampedAlt = altitude.coerceIn(-90.0, 90.0)
        smoothedAzimuth = normAz
        smoothedAltitude = clampedAlt
        _deviceOrientation.value = _deviceOrientation.value.copy(
            compassAzimuthDeg = normAz,
            altitudePitchDeg = clampedAlt,
            sensorActive = false,
            isManualOverride = true,
            isSlewing = false,
            slewingTargetName = null
        )
    }

    /**
     * Smoothly rotates (slews) the AR Sky / Planetarium camera reticle directly onto the target's
     * real-time horizontal coordinates (Azimuth, Altitude) using shortest-path angular interpolation.
     */
    fun slewCameraToTarget(target: ArExoplanetTarget) {
        slewJob?.cancel()
        val current = _deviceOrientation.value
        val obsLat = current.observerLatitude ?: return
        val obsLon = current.observerLongitude ?: return
        val (liveAlt, liveAz) = computeHorizontalCoordinates(
            raDeg = target.raDeg,
            decDeg = target.decDeg,
            latDeg = obsLat,
            lonDeg = obsLon
        )
        if (!liveAlt.isFinite() || !liveAz.isFinite()) return
        val destAz = ((liveAz % 360.0) + 360.0) % 360.0
        val destAlt = liveAlt.coerceIn(-90.0, 90.0)

        val startAz = current.compassAzimuthDeg
        val startAlt = current.altitudePitchDeg

        var deltaAz = (destAz - startAz) % 360.0
        if (deltaAz > 180.0) deltaAz -= 360.0
        if (deltaAz < -180.0) deltaAz += 360.0
        val deltaAlt = destAlt - startAlt

        // If already almost centered (< 0.2 deg), snap immediately
        if (hypot(deltaAz, deltaAlt) < 0.2) {
            smoothedAzimuth = destAz
            smoothedAltitude = destAlt
            _deviceOrientation.value = current.copy(
                compassAzimuthDeg = destAz,
                altitudePitchDeg = destAlt,
                sensorActive = false,
                isManualOverride = true,
                isSlewing = false,
                slewingTargetName = target.name
            )
            return
        }

        slewJob = scope.launch {
            _deviceOrientation.value = _deviceOrientation.value.copy(
                sensorActive = false,
                isManualOverride = true,
                isSlewing = true,
                slewingTargetName = target.name
            )
            val steps = 24
            for (step in 1..steps) {
                delay(25)
                val t = step.toDouble() / steps.toDouble()
                // Smooth cubic ease-in-out
                val ease = t * t * (3.0 - 2.0 * t)
                val curAz = ((startAz + deltaAz * ease) % 360.0 + 360.0) % 360.0
                val curAlt = (startAlt + deltaAlt * ease).coerceIn(-90.0, 90.0)
                smoothedAzimuth = curAz
                smoothedAltitude = curAlt
                _deviceOrientation.value = _deviceOrientation.value.copy(
                    compassAzimuthDeg = curAz,
                    altitudePitchDeg = curAlt,
                    sensorActive = false,
                    isManualOverride = true,
                    isSlewing = step < steps,
                    slewingTargetName = target.name
                )
            }
        }
    }

    fun setObserverCoordinates(
        lat: Double,
        lon: Double,
        source: ObserverLocationSource = ObserverLocationSource.GPS_LIVE,
        fixAgeMs: Long? = null,
        accuracyMeters: Float? = null
    ): Boolean {
        if (!lat.isFinite() || !lon.isFinite()) return false
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return false
        val declination = computeMagneticDeclination(lat, lon)
        cachedDeclinationDeg = declination
        val prefix = if (source == ObserverLocationSource.GPS_CACHED) "GPS cache" else "GPS"
        _deviceOrientation.value = _deviceOrientation.value.copy(
            observerLatitude = lat,
            observerLongitude = lon,
            hasObserverLocation = true,
            locationSource = source,
            locationLabel = String.format(java.util.Locale.US, "%s %.2f°, %.2f°", prefix, lat, lon),
            locationFixAgeMs = fixAgeMs,
            locationAccuracyMeters = accuracyMeters,
            magneticDeclinationDeg = declination ?: Double.NaN,
            isTrueNorthCalibrated = declination != null
        )
        return true
    }

    fun setManualObserverCoordinates(
        lat: Double,
        lon: Double,
        label: String = "Manual",
        persist: Boolean = true
    ): Boolean {
        if (!lat.isFinite() || !lon.isFinite()) return false
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return false
        val declination = computeMagneticDeclination(lat, lon)
        cachedDeclinationDeg = declination
        if (persist) {
            prefs.edit {
                putBoolean("has_manual_loc", true)
                putFloat("manual_lat", lat.toFloat())
                putFloat("manual_lon", lon.toFloat())
                putString("manual_label", label)
            }
        }
        _deviceOrientation.value = _deviceOrientation.value.copy(
            observerLatitude = lat,
            observerLongitude = lon,
            hasObserverLocation = true,
            locationSource = ObserverLocationSource.MANUAL_USER,
            locationLabel = label,
            locationFixAgeMs = null,
            locationAccuracyMeters = null,
            magneticDeclinationDeg = declination ?: Double.NaN,
            isTrueNorthCalibrated = declination != null
        )
        return true
    }

    private fun computeMagneticDeclination(lat: Double, lon: Double): Double? {
        return try {
            val geo = GeomagneticField(
                lat.toFloat(),
                lon.toFloat(),
                0f,
                System.currentTimeMillis()
            )
            geo.declination.toDouble().takeIf { it.isFinite() }
        } catch (_: Exception) {
            null
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null) return
        // Do NOT overwrite orientation when user is in Manual / Planetarium mode or executing a GoTo slew
        val currentState = _deviceOrientation.value
        if (currentState.isManualOverride || currentState.isSlewing) return

        var hasValidMatrix = false

        if (event.sensor.type == Sensor.TYPE_ROTATION_VECTOR ||
            event.sensor.type == Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR
        ) {
            SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
            hasValidMatrix = true
        } else if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
            System.arraycopy(event.values, 0, gravityValues, 0, 3)
            hasGravity = true
            if (hasGeomagnetic) {
                hasValidMatrix = SensorManager.getRotationMatrix(rotationMatrix, null, gravityValues, geomagneticValues)
            }
        } else if (event.sensor.type == Sensor.TYPE_MAGNETIC_FIELD) {
            System.arraycopy(event.values, 0, geomagneticValues, 0, 3)
            hasGeomagnetic = true
            if (hasGravity) {
                hasValidMatrix = SensorManager.getRotationMatrix(rotationMatrix, null, gravityValues, geomagneticValues)
            }
        }

        if (hasValidMatrix && rotationMatrix.all { it.isFinite() }) {
            // Gimbal-lock-free 3D optical vector extraction:
            // Rear camera optical axis is -Z in device coordinates -> [-R[2], -R[5], -R[8]] in World (East, North, Up)
            val lookEast = -rotationMatrix[2].toDouble()
            val lookNorth = -rotationMatrix[5].toDouble()
            val lookUp = -rotationMatrix[8].toDouble().coerceIn(-1.0, 1.0)

            val rawAltitudePitchDeg = Math.toDegrees(asin(lookUp)).coerceIn(-90.0, 90.0)
            val horizontalMag = hypot(lookEast, lookNorth)

            // Avoid azimuth gimbal lock near exact zenith/nadir (horizontalMag <= 0.08)
            val declOffset = cachedDeclinationDeg ?: 0.0
            val trueAzimuthDeg = if (horizontalMag > 0.08) {
                val rawAzDeg = (Math.toDegrees(atan2(lookEast, lookNorth)) + 360.0) % 360.0
                ((rawAzDeg + declOffset) % 360.0 + 360.0) % 360.0
            } else {
                smoothedAzimuth
            }

            // Compute roll around optical axis from device X-axis Up component (R[6])
            val rawRollDeg = Math.toDegrees(asin(rotationMatrix[6].toDouble().coerceIn(-1.0, 1.0)))

            // Apply Exponential Moving Average Low-Pass Filter with micro-deadband
            if (isFirstOrientationReading) {
                smoothedAzimuth = trueAzimuthDeg
                smoothedAltitude = rawAltitudePitchDeg
                smoothedRoll = rawRollDeg
                isFirstOrientationReading = false
            } else {
                val azDiff = abs(shortestAngleDelta(smoothedAzimuth, trueAzimuthDeg))
                val altDiff = abs(rawAltitudePitchDeg - smoothedAltitude)
                if (azDiff > 0.12) {
                    smoothedAzimuth = smoothCircularAngle(smoothedAzimuth, trueAzimuthDeg, smoothingFactor)
                }
                if (altDiff > 0.10) {
                    smoothedAltitude = smoothedAltitude + (rawAltitudePitchDeg - smoothedAltitude) * smoothingFactor
                }
                val rollDiff = shortestAngleDelta(smoothedRoll, rawRollDeg)
                if (abs(rollDiff) > 0.10) smoothedRoll += rollDiff * smoothingFactor
            }

            _deviceOrientation.value = currentState.copy(
                compassAzimuthDeg = smoothedAzimuth,
                altitudePitchDeg = smoothedAltitude,
                rollDeg = smoothedRoll,
                sensorActive = true,
                magneticDeclinationDeg = cachedDeclinationDeg ?: Double.NaN,
                isTrueNorthCalibrated = currentState.hasObserverLocation && cachedDeclinationDeg != null
            )
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        _deviceOrientation.value = _deviceOrientation.value.copy(
            sensorAccuracy = accuracy
        )
    }

    private fun shortestAngleDelta(current: Double, target: Double): Double {
        var diff = (target - current) % 360.0
        if (diff > 180.0) diff -= 360.0
        if (diff < -180.0) diff += 360.0
        return diff
    }

    private fun smoothCircularAngle(current: Double, target: Double, factor: Double): Double {
        val diff = shortestAngleDelta(current, target)
        return ((current + diff * factor) % 360.0 + 360.0) % 360.0
    }

    fun getFamousTargets(): List<ArExoplanetTarget> = computeProjectedTargets(deviceOrientation.value)

    fun computeHorizontalCoordinates(
        raDeg: Double,
        decDeg: Double,
        latDeg: Double,
        lonDeg: Double,
        epochMillis: Long = System.currentTimeMillis()
    ): Pair<Double, Double> = Companion.computeHorizontalCoordinates(raDeg, decDeg, latDeg, lonDeg, epochMillis)

    fun computeProjectedTargets(
        device: DeviceSkyOrientation,
        cameraFovHorizontalDeg: Double = 60.0,
        cameraFovVerticalDeg: Double = 45.0,
        filterCategory: ArTargetCategory = ArTargetCategory.ALL,
        epochMillis: Long = System.currentTimeMillis()
    ): List<ArExoplanetTarget> = Companion.computeProjectedTargets(device, cameraFovHorizontalDeg, cameraFovVerticalDeg, filterCategory, epochMillis, positions.value, gaiaHosts)

    companion object {
        private const val MAX_LIVE_FIX_AGE_MS = 5 * 60 * 1000L
        private const val MAX_LIVE_ACCURACY_M = 500f

        /**
         * Computes dynamically calculated astronomical ephemeris for Solar System bodies
         * (Mars & Jupiter) at the observation timestamp.
         */
        fun computeSolarSystemPlanetCoords(planetName: String, epochMillis: Long): Pair<Double, Double> {
            val (ra, dec, _) = computeSolarSystemPlanetState(planetName, epochMillis)
            return Pair(ra, dec)
        }

        /**
         * Returns dynamically calculated (raDeg, decDeg, geocentricDistanceAu) for Solar System planets.
         * Returns Triple(Double.NaN, Double.NaN, Double.NaN) for unsupported bodies instead of (0,0,0).
         */
        fun computeSolarSystemPlanetState(planetName: String, epochMillis: Long): Triple<Double, Double, Double> {
            val jd = (epochMillis / 86400000.0) + 2440587.5
            val d = jd - 2451545.0
            val epsRad = Math.toRadians(23.4392911 - 0.0000003563 * d)

            // Apparent geocentric ecliptic longitude of the Sun (low-precision Meeus / USNO)
            val lSun = ((280.46646 + 0.98564736 * d) % 360.0 + 360.0) % 360.0
            val mSun = Math.toRadians(((357.52911 + 0.98560028 * d) % 360.0 + 360.0) % 360.0)
            val lambdaSun = lSun + 1.914602 * sin(mSun) + 0.019993 * sin(2.0 * mSun)
            val rSun = 1.00014 - 0.01671 * cos(mSun) - 0.00014 * cos(2.0 * mSun)

            // Earth's heliocentric ecliptic longitude is opposite the Sun's geocentric longitude (+180 deg)
            val lambdaEarthRad = Math.toRadians(lambdaSun + 180.0)
            val xEarth = rSun * cos(lambdaEarthRad)
            val yEarth = rSun * sin(lambdaEarthRad)
            val zEarth = 0.0

            return when (planetName.lowercase()) {
                "mars" -> {
                    val mMarsDeg = ((19.3730 + 0.52402068 * d) % 360.0 + 360.0) % 360.0
                    val mMars = Math.toRadians(mMarsDeg)
                    val lMars = ((355.4330 + 0.52403295 * d) % 360.0 + 360.0) % 360.0
                    val lambdaMars = lMars + 10.691 * sin(mMars) + 0.623 * sin(2.0 * mMars) + 0.050 * sin(3.0 * mMars)
                    val rMars = 1.52368 * (1.0 - 0.093405 * cos(mMars) - 0.00436 * cos(2.0 * mMars))
                    val incMarsRad = Math.toRadians(1.8497)
                    val nodeMarsRad = Math.toRadians(49.5581)
                    val uMars = Math.toRadians(lambdaMars) - nodeMarsRad

                    val xMars = rMars * (cos(nodeMarsRad) * cos(uMars) - sin(nodeMarsRad) * sin(uMars) * cos(incMarsRad))
                    val yMars = rMars * (sin(nodeMarsRad) * cos(uMars) + cos(nodeMarsRad) * sin(uMars) * cos(incMarsRad))
                    val zMars = rMars * (sin(uMars) * sin(incMarsRad))

                    eclipticVectorToEquatorialState(xMars - xEarth, yMars - yEarth, zMars - zEarth, epsRad)
                }
                "jupiter" -> {
                    val mJupDeg = ((20.0202 + 0.08308529 * d) % 360.0 + 360.0) % 360.0
                    val mJup = Math.toRadians(mJupDeg)
                    val lJup = ((34.3515 + 0.08309121 * d) % 360.0 + 360.0) % 360.0
                    val lambdaJup = lJup + 5.555 * sin(mJup) + 0.168 * sin(2.0 * mJup)
                    val rJup = 5.20260 * (1.0 - 0.048498 * cos(mJup) - 0.00118 * cos(2.0 * mJup))
                    val incJupRad = Math.toRadians(1.3033)
                    val nodeJupRad = Math.toRadians(100.4644)
                    val uJup = Math.toRadians(lambdaJup) - nodeJupRad

                    val xJup = rJup * (cos(nodeJupRad) * cos(uJup) - sin(nodeJupRad) * sin(uJup) * cos(incJupRad))
                    val yJup = rJup * (sin(nodeJupRad) * cos(uJup) + cos(nodeJupRad) * sin(uJup) * cos(incJupRad))
                    val zJup = rJup * (sin(uJup) * sin(incJupRad))

                    eclipticVectorToEquatorialState(xJup - xEarth, yJup - yEarth, zJup - zEarth, epsRad)
                }
                else -> Triple(Double.NaN, Double.NaN, Double.NaN)
            }
        }

        private fun eclipticVectorToEquatorialState(dx: Double, dy: Double, dz: Double, epsRad: Double): Triple<Double, Double, Double> {
            val xEq = dx
            val yEq = dy * cos(epsRad) - dz * sin(epsRad)
            val zEq = dy * sin(epsRad) + dz * cos(epsRad)
            val rAu = sqrt(xEq * xEq + yEq * yEq + zEq * zEq).coerceAtLeast(1e-12)
            val decDeg = Math.toDegrees(asin((zEq / rAu).coerceIn(-1.0, 1.0)))
            val raDeg = (Math.toDegrees(atan2(yEq, xEq)) + 360.0) % 360.0
            return Triple(raDeg, decDeg, rAu)
        }

        fun getFamousTargets(epochMillis: Long = System.currentTimeMillis()): List<ArExoplanetTarget> {
            val (marsRa, marsDec, marsDistAu) = computeSolarSystemPlanetState("mars", epochMillis)
            val (jupRa, jupDec, jupDistAu) = computeSolarSystemPlanetState("jupiter", epochMillis)
            val auPerLightYear = 63241.077

            return listOf(
                // 1. MARTE - Craterul Jezero & Cheyava Falls (Perseverance)
                ArExoplanetTarget(
                    id = "mars_perseverance",
                    name = "Marte (direcție planetară aproximativă)",
                    hostStar = "Soarele (Sistemul Solar)",
                    constellation = "Zodiacală / Dinamică",
                    raDeg = marsRa,
                    decDeg = marsDec,
                    distanceLightYears = marsDistAu / auPerLightYear,
                    planetType = "Planetă Terestră (Țintă Astrobiologică)",
                    isHabitableZone = true,
                    transitDurationHours = 0.0,
                    discoveryMethod = "Misiune In-Situ NASA (PIXL / SHERLOC)",
                    category = ArTargetCategory.ASTROBIOLOGY,
                    missionLabel = "NASA Mars 2020 (Perseverance)",
                    coldScaleLevel = 1,
                    keyBiomarkers = listOf("Vivianit (Fosfat Fe)", "Compuși Organici", "Structuri Redox (Cheyava Falls)"),
                    abioticCounterExplanation = "Reacții hidrotermale și diagenetice abiogene cu minerale de fier și sulfuri."
                ),
                // 2. JUPITER & EUROPA CLIPPER
                ArExoplanetTarget(
                    id = "jupiter_europa",
                    name = "Jupiter (direcție planetară aproximativă)",
                    hostStar = "Soarele (Sistemul Solar)",
                    constellation = "Zodiacală / Dinamică",
                    raDeg = jupRa,
                    decDeg = jupDec,
                    distanceLightYears = jupDistAu / auPerLightYear,
                    planetType = "Lună Oceanică Subglaciară (Încălzire Mareică, 5.2 UA)",
                    isHabitableZone = false,
                    transitDurationHours = 0.0,
                    discoveryMethod = "Sondă Spațială NASA (Europa Clipper)",
                    category = ArTargetCategory.ASTROBIOLOGY,
                    missionLabel = "NASA Europa Clipper",
                    coldScaleLevel = 1,
                    keyBiomarkers = listOf("Ocean Subglaciar Sărat", "Gheață H2O + Săruri Mg/Na"),
                    abioticCounterExplanation = "Dezintegrare radioactivă a nucleului și încălzire mareică fără biosferă activă."
                ),
                // 3. K2-18 b (JWST Biomarker Target)
                ArExoplanetTarget(
                    id = "k2_18b",
                    name = "K2-18 b (Candidat Hycean / Sub-Neptun)",
                    hostStar = "K2-18 (Pitica Roșie M2.5V)",
                    constellation = "Leo (Leul)",
                    raDeg = 172.564,
                    decDeg = 7.588,
                    distanceLightYears = 124.3,
                    planetType = "Sub-Neptun / Candidat Hycean",
                    isHabitableZone = true,
                    transitDurationHours = 2.68,
                    discoveryMethod = "Tranzit & JWST NIRISS/NIRSpec (CH4 + CO2)",
                    category = ArTargetCategory.ASTROBIOLOGY,
                    missionLabel = "JWST Cycle 1/2 GTO",
                    coldScaleLevel = 1,
                    keyBiomarkers = listOf("CH4 Metan (~1%)", "CO2 (~1%)", "Semnal DMS neconfirmat (sub dezbatere)"),
                    abioticCounterExplanation = "Atmosferă bogată în H2/He fără ocean lichid (mini-Neptun gazos) și fotochimie abiotică."
                ),
                // 4. TRAPPIST-1 e
                ArExoplanetTarget(
                    id = "trappist1",
                    name = "TRAPPIST-1 e (Lume Stâncoasă)",
                    hostStar = "2MASS J23062928-0502285",
                    constellation = "Aquarius (Vărsătorul)",
                    raDeg = 346.622,
                    decDeg = -5.041,
                    distanceLightYears = 40.7,
                    planetType = "Terestră Stâncoasă Densă (Zonă Habitabilă)",
                    isHabitableZone = true,
                    transitDurationHours = 0.93,
                    discoveryMethod = "Tranzit (Spitzer / TRAPPIST)",
                    category = ArTargetCategory.HABITABLE,
                    missionLabel = "JWST NIRSpec PRISM (DREAMS 2025–2026)",
                    coldScaleLevel = 1,
                    keyBiomarkers = listOf("Indice ESI 0.85", "Densitate Fier-Silicat", "Atmosferă primară H2 exclusă >3σ (JWST 2025–2026); secundară neconfirmată"),
                    abioticCounterExplanation = "Posibilă eroziune atmosferică indusă de erupțiile XUV ale piticei ultra-reci M8V."
                ),
                // 5. PROXIMA CENTAURI b (non-transiting RV planet)
                ArExoplanetTarget(
                    id = "proxima_b",
                    name = "Proxima Centauri b (Cea mai Apropiată)",
                    hostStar = "Alpha Centauri C",
                    constellation = "Centaurus (Centaurul)",
                    raDeg = 217.429,
                    decDeg = -62.679,
                    distanceLightYears = 4.24,
                    planetType = "Terestră (Cea mai apropiată exoplanetă)",
                    isHabitableZone = true,
                    transitDurationHours = 0.0,
                    discoveryMethod = "Viteze Radiale (ESO HARPS — fără tranzit)",
                    category = ArTargetCategory.CLOSE_PROXIMITY,
                    missionLabel = "ESO ESPRESSO / Breakthrough Listen",
                    coldScaleLevel = 1,
                    keyBiomarkers = listOf("Masă Minimă 1.07 M_Pământ", "Flux Stelar ~65% din cel Terestru"),
                    abioticCounterExplanation = "Blocare mareică sincronă și vânt stelar extrem de la steaua gazdă M5.5V."
                ),
                // 6. ROSS 128 b (non-transiting RV planet)
                ArExoplanetTarget(
                    id = "ross128b",
                    name = "Ross 128 b (Pitică Roșie Calmată)",
                    hostStar = "Ross 128 (M4V Calmată)",
                    constellation = "Virgo (Fecioara)",
                    raDeg = 176.935,
                    decDeg = 0.804,
                    distanceLightYears = 11.0,
                    planetType = "Terestră (Stea Gazdă Liniștită)",
                    isHabitableZone = true,
                    transitDurationHours = 0.0,
                    discoveryMethod = "Viteze Radiale (HARPS — fără tranzit)",
                    category = ArTargetCategory.CLOSE_PROXIMITY,
                    missionLabel = "ESO Observatories",
                    coldScaleLevel = 1,
                    keyBiomarkers = listOf("Flux de Iradiere 1.38x", "Activitate Magnetică Scăzută"),
                    abioticCounterExplanation = "Atmosferă densă de CO2 de tip Venusian sau pierdere de apă timpurie."
                ),
                // 7. LHS 1140 b
                ArExoplanetTarget(
                    id = "lhs1140b",
                    name = "LHS 1140 b (Candidat Lume Oceanică)",
                    hostStar = "LHS 1140 (M4.5V)",
                    constellation = "Cetus (Balena)",
                    raDeg = 11.248,
                    decDeg = -15.272,
                    distanceLightYears = 48.8,
                    planetType = "Super-Pământ / Candidat Bogat în Volatili",
                    isHabitableZone = true,
                    transitDurationHours = 2.1,
                    discoveryMethod = "Tranzit & JWST NIRISS",
                    category = ArTargetCategory.SPACE_TELESCOPES,
                    missionLabel = "JWST Cycle 2 / ESPRESSO",
                    coldScaleLevel = 1,
                    keyBiomarkers = listOf("Fracție de Masă H2O estimată 10-20%", "Fără anvelopă groasă de H2 (JWST 2024)"),
                    abioticCounterExplanation = "Mantie de gheață de înaltă presiune blocând schimburile minerale cu nucleul."
                ),
                // 8. TOI-700 d & e
                ArExoplanetTarget(
                    id = "toi700d",
                    name = "TOI-700 d & e (Multi-Planete Habitabile)",
                    hostStar = "TOI-700 (Pitică M2V)",
                    constellation = "Dorado (Peștele de Aur)",
                    raDeg = 97.098,
                    decDeg = -65.578,
                    distanceLightYears = 101.4,
                    planetType = "Planete Terestre în Zona Habitabilă",
                    isHabitableZone = true,
                    transitDurationHours = 3.22,
                    discoveryMethod = "Tranzit Fotometric (NASA TESS)",
                    category = ArTargetCategory.SPACE_TELESCOPES,
                    missionLabel = "NASA TESS Primary Survey",
                    coldScaleLevel = 1,
                    keyBiomarkers = listOf("Raza 1.07 R_Pământ (d)", "Perioadă 37.42 zile"),
                    abioticCounterExplanation = "Climă înghețată sau lipsa unei atmosfere dense (încă necaracterizată spectral)."
                ),
                // 9. KEPLER-452 b
                ArExoplanetTarget(
                    id = "kepler452b",
                    name = "Kepler-452 b (Analog Solar)",
                    hostStar = "Kepler-452 (Stea Solară G2V)",
                    constellation = "Cygnus (Lebăda)",
                    raDeg = 296.007,
                    decDeg = 44.277,
                    distanceLightYears = 1402.0,
                    planetType = "Super-Pământ (Orbită de 384.8 Zile)",
                    isHabitableZone = true,
                    transitDurationHours = 10.5,
                    discoveryMethod = "Tranzit Fotometric (NASA Kepler)",
                    category = ArTargetCategory.HABITABLE,
                    missionLabel = "NASA Kepler Mission",
                    coldScaleLevel = 1,
                    keyBiomarkers = listOf("Orbită 1.05 UA", "Stea Gazdă de Tip Solar G2V"),
                    abioticCounterExplanation = "Efect de seră accelerat din cauza vârstei înaintate a stelei (~6 Gyr); semnal cu SNR modest."
                ),
                // 10. KEPLER-186 f
                ArExoplanetTarget(
                    id = "kepler186f",
                    name = "Kepler-186 f (Prima de Mărime Terestră)",
                    hostStar = "Kepler-186 (Pitică M1V)",
                    constellation = "Cygnus (Lebăda)",
                    raDeg = 298.653,
                    decDeg = 43.955,
                    distanceLightYears = 582.0,
                    planetType = "Raza 1.17 R_Pământ (Marginea Exterioară ZH)",
                    isHabitableZone = true,
                    transitDurationHours = 6.2,
                    discoveryMethod = "Tranzit Fotometric (Kepler)",
                    category = ArTargetCategory.SPACE_TELESCOPES,
                    missionLabel = "NASA Kepler Discovery",
                    coldScaleLevel = 1,
                    keyBiomarkers = listOf("Raza Terestră 1.17 R_P", "Flux ~32% din cel terestru"),
                    abioticCounterExplanation = "Posibilă glaciațiune globală de tip Snowball Earth fără CO2 abundent."
                ),
                // 11. 51 PEGASI b (DIMIDIUM — non-transiting RV planet)
                ArExoplanetTarget(
                    id = "dimidium",
                    name = "51 Pegasi b (Dimidium)",
                    hostStar = "Helvetios (51 Peg)",
                    constellation = "Pegasus (Calul Înaripat)",
                    raDeg = 344.367,
                    decDeg = 20.769,
                    distanceLightYears = 50.45,
                    planetType = "Jupiter Fierbinte (Premiul Nobel 2019)",
                    isHabitableZone = false,
                    transitDurationHours = 0.0,
                    discoveryMethod = "Viteze Radiale (Mayor & Queloz 1995 — fără tranzit)",
                    category = ArTargetCategory.CLOSE_PROXIMITY,
                    missionLabel = "Observatoire de Haute-Provence",
                    coldScaleLevel = 0,
                    keyBiomarkers = emptyList(),
                    abioticCounterExplanation = "Temperatură de echilibru ~1280 K cu atmosferă gazoasă H2/He."
                ),
                // 12. WASP-12 b
                ArExoplanetTarget(
                    id = "wasp12b",
                    name = "WASP-12 b (Planeta Deformată)",
                    hostStar = "WASP-12",
                    constellation = "Auriga (Vizitiul)",
                    raDeg = 97.636,
                    decDeg = 29.672,
                    distanceLightYears = 1410.0,
                    planetType = "Ultra-Hot Jupiter în Decădere Orbitală",
                    isHabitableZone = false,
                    transitDurationHours = 3.0,
                    discoveryMethod = "Tranzit Fotometric (WASP)",
                    category = ArTargetCategory.ALL,
                    missionLabel = "WASP / Hubble STIS",
                    coldScaleLevel = 0,
                    keyBiomarkers = emptyList(),
                    abioticCounterExplanation = "Atmosferă evaporată mareic (~2580 K) cu orbită în spirală spre stea."
                ),
                // 13. WOLF 1069 b (non-transiting RV planet)
                ArExoplanetTarget(
                    id = "wolf1069b",
                    name = "Wolf 1069 b (Candidat Terestru)",
                    hostStar = "Wolf 1069 (Pitică M5V)",
                    constellation = "Cygnus (Lebăda)",
                    raDeg = 306.521,
                    decDeg = 58.583,
                    distanceLightYears = 31.2,
                    planetType = "Planetă Terestră (Masă Minimă 1.26 M_Pământ)",
                    isHabitableZone = true,
                    transitDurationHours = 0.0,
                    discoveryMethod = "Viteze Radiale (CARMENES 2023 — fără tranzit)",
                    category = ArTargetCategory.CLOSE_PROXIMITY,
                    missionLabel = "Calar Alto Observatory (CARMENES)",
                    coldScaleLevel = 1,
                    keyBiomarkers = listOf("Zonă Habitabilă Conservatoare", "Flux ~65% din cel terestru"),
                    abioticCounterExplanation = "Rotație sincronă și lipsa datelor spectrale atmosferice."
                ),
                // 14. BARNARD'S STAR SYSTEM (4 confirmed sub-Earth RV planets: b, c, d, e — Basant et al. 2025 ApJL)
                ArExoplanetTarget(
                    id = "barnard_b",
                    name = "Steaua lui Barnard (Sistem 4 Sub-Pământuri: b, c, d, e)",
                    hostStar = "Steaua lui Barnard (M4V)",
                    constellation = "Ophiuchus (Ofiucus)",
                    raDeg = 269.454,
                    decDeg = 4.693,
                    distanceLightYears = 5.96,
                    planetType = "4 Sub-Pământuri Confirmate (0.19–0.34 M_Pământ, P = 2.34–6.74 d)",
                    isHabitableZone = false,
                    transitDurationHours = 0.0,
                    discoveryMethod = "Viteze Radiale (MAROON-X & VLT ESPRESSO 2024–2025 — fără tranzit)",
                    category = ArTargetCategory.CLOSE_PROXIMITY,
                    missionLabel = "Gemini North MAROON-X + ESO VLT ESPRESSO",
                    coldScaleLevel = 0,
                    keyBiomarkers = emptyList(),
                    abioticCounterExplanation = "Toate cele 4 planete (b, c, d, e; Basant et al. 2025) orbitează prea aproape de stea (în interiorul zonei habitabile)."
                ),
                // 15. OGLE-2016-BLG-1928 (Rogue Planet — gravitational microlensing, not transit)
                ArExoplanetTarget(
                    id = "ogle_rogue",
                    name = "OGLE-2016-BLG-1928 (Planetă Liberă)",
                    hostStar = "Fără Stea Gazdă (Microlentilă Galactică)",
                    constellation = "Sagittarius (Săgetătorul)",
                    raDeg = 270.458,
                    decDeg = -28.125,
                    distanceLightYears = 14700.0,
                    planetType = "Planetă Terestră Liberă (FFP, t_E = 41.5 min)",
                    isHabitableZone = false,
                    transitDurationHours = 0.0,
                    discoveryMethod = "Microlentilă Gravitațională (fără tranzit)",
                    category = ArTargetCategory.ALL,
                    missionLabel = "OGLE & KMTNet",
                    coldScaleLevel = 0,
                    keyBiomarkers = emptyList(),
                    abioticCounterExplanation = "Obiect rece fără iradiere stelară detectat printr-un singur eveniment de microlentilă."
                )
            )
        }

        fun getMajorConstellations(): List<ArConstellationDefinition> {
            return listOf(
                ArConstellationDefinition(
                    id = "cygnus",
                    nameRo = "Lebăda (Zona Misiunilor Kepler)",
                    nameEn = "Cygnus",
                    stars = listOf(
                        ArStar("Deneb", 310.358, 45.280, 1.25),
                        ArStar("Sadr", 305.557, 40.257, 2.23),
                        ArStar("Gienah", 308.293, 33.970, 2.48),
                        ArStar("Delta Cyg", 296.244, 45.131, 2.86),
                        ArStar("Albireo", 292.680, 27.960, 3.05)
                    ),
                    connections = listOf(
                        Pair(0, 1),
                        Pair(1, 4),
                        Pair(1, 2),
                        Pair(1, 3)
                    )
                ),
                ArConstellationDefinition(
                    id = "orion",
                    nameRo = "Orion (Vânătorul)",
                    nameEn = "Orion",
                    stars = listOf(
                        ArStar("Betelgeuse", 88.793, 7.407, 0.50),
                        ArStar("Rigel", 78.634, -8.202, 0.18),
                        ArStar("Bellatrix", 81.283, 6.350, 1.64),
                        ArStar("Saiph", 86.939, -9.669, 2.07),
                        ArStar("Alnitak", 85.190, -1.943, 1.74),
                        ArStar("Alnilam", 84.053, -1.202, 1.69),
                        ArStar("Mintaka", 83.002, -0.299, 2.25)
                    ),
                    connections = listOf(
                        Pair(0, 2),
                        Pair(2, 6),
                        Pair(6, 5),
                        Pair(5, 4),
                        Pair(4, 1),
                        Pair(1, 3),
                        Pair(3, 4),
                        Pair(0, 4)
                    )
                ),
                ArConstellationDefinition(
                    id = "ursa_major",
                    nameRo = "Carul Mare (Ursa Major)",
                    nameEn = "Ursa Major",
                    stars = listOf(
                        ArStar("Dubhe", 165.932, 61.751, 1.79),
                        ArStar("Merak", 165.460, 56.382, 2.37),
                        ArStar("Phecda", 178.458, 53.695, 2.44),
                        ArStar("Megrez", 183.857, 57.033, 3.32),
                        ArStar("Alioth", 193.507, 55.960, 1.76),
                        ArStar("Mizar", 200.981, 54.925, 2.23),
                        ArStar("Alkaid", 206.885, 49.313, 1.85)
                    ),
                    connections = listOf(
                        Pair(0, 1),
                        Pair(1, 2),
                        Pair(2, 3),
                        Pair(3, 0),
                        Pair(3, 4),
                        Pair(4, 5),
                        Pair(5, 6)
                    )
                ),
                ArConstellationDefinition(
                    id = "leo",
                    nameRo = "Leul (Gazda K2-18 b)",
                    nameEn = "Leo",
                    stars = listOf(
                        ArStar("Regulus", 152.093, 11.967, 1.36),
                        ArStar("Denebola", 177.265, 14.572, 2.14),
                        ArStar("Algieba", 154.993, 19.842, 2.01),
                        ArStar("Zosma", 168.527, 20.524, 2.56)
                    ),
                    connections = listOf(
                        Pair(0, 2),
                        Pair(2, 3),
                        Pair(3, 1),
                        Pair(1, 0)
                    )
                ),
                ArConstellationDefinition(
                    id = "aquarius",
                    nameRo = "Vărsătorul (Sistemul TRAPPIST-1)",
                    nameEn = "Aquarius",
                    stars = listOf(
                        ArStar("Sadalmelik", 331.442, -0.320, 2.95),
                        ArStar("Sadalsuud", 322.885, -5.571, 2.90),
                        ArStar("Sadachbia", 335.412, -1.388, 3.86),
                        ArStar("Skat", 343.660, -15.820, 3.27)
                    ),
                    connections = listOf(
                        Pair(1, 0),
                        Pair(0, 2),
                        Pair(2, 3)
                    )
                )
            )
        }

        fun computeHorizontalCoordinates(
            raDeg: Double,
            decDeg: Double,
            latDeg: Double,
            lonDeg: Double,
            epochMillis: Long = System.currentTimeMillis()
        ): Pair<Double, Double> {
            val jd = (epochMillis / 86400000.0) + 2440587.5
            val d = jd - 2451545.0

            var gmst = 280.46061837 + 360.98564736629 * d
            gmst = (gmst % 360.0 + 360.0) % 360.0

            var lstDeg = gmst + lonDeg
            lstDeg = (lstDeg % 360.0 + 360.0) % 360.0

            var haDeg = lstDeg - raDeg
            haDeg = (haDeg % 360.0 + 360.0) % 360.0

            val haRad = Math.toRadians(haDeg)
            val decRad = Math.toRadians(decDeg)
            val latRad = Math.toRadians(latDeg)

            val sinAlt = sin(decRad) * sin(latRad) + cos(decRad) * cos(latRad) * cos(haRad)
            val altRad = asin(sinAlt.coerceIn(-1.0, 1.0))
            val altDeg = Math.toDegrees(altRad)

            val east = -cos(decRad) * sin(haRad)
            val north = sin(decRad) * cos(latRad) - cos(decRad) * sin(latRad) * cos(haRad)
            val azDeg = (Math.toDegrees(atan2(east, north)) + 360.0) % 360.0

            return Pair(altDeg, azDeg)
        }

        fun shouldDispatchExternalMountSlew(target: ArExoplanetTarget): Boolean =
            target.hasHorizontalCoords && target.isVisibleAboveHorizon && target.altitudeDeg > 0.0 &&
                target.altitudeDeg <= 90.0 && target.azimuthDeg >= 0.0 && target.azimuthDeg < 360.0

        /**
         * 3D tangent-plane (gnomonic / pinhole) spherical projection from horizontal (Alt, Az)
         * onto camera optical plane centered at (device.altitudePitchDeg, device.compassAzimuthDeg)
         * with optional roll around the optical axis.
         */
        fun projectSkyPointToScreen(
            targetAltDeg: Double,
            targetAzDeg: Double,
            device: DeviceSkyOrientation,
            cameraFovHorizontalDeg: Double = 60.0,
            cameraFovVerticalDeg: Double = 45.0
        ): SkyProjectionResult {
            var deltaAz = targetAzDeg - device.compassAzimuthDeg
            while (deltaAz > 180.0) deltaAz -= 360.0
            while (deltaAz < -180.0) deltaAz += 360.0
            val deltaAlt = targetAltDeg - device.altitudePitchDeg

            val altRad = Math.toRadians(targetAltDeg)
            val azRad = Math.toRadians(targetAzDeg)
            val camAltRad = Math.toRadians(device.altitudePitchDeg)
            val camAzRad = Math.toRadians(device.compassAzimuthDeg)
            val rollRad = Math.toRadians(device.rollDeg)

            // Target direction unit vector in local ENU (East, North, Up)
            val cosAlt = cos(altRad)
            val tE = cosAlt * sin(azRad)
            val tN = cosAlt * cos(azRad)
            val tU = sin(altRad)

            // Camera optical forward unit vector f in ENU
            val cosCamAlt = cos(camAltRad)
            val fE = cosCamAlt * sin(camAzRad)
            val fN = cosCamAlt * cos(camAzRad)
            val fU = sin(camAltRad)

            // Horizon-aligned camera basis (r0 = East-like right, u0 = sky up perpendicular to f; singularity-free at zenith)
            val r0E = cos(camAzRad)
            val r0N = -sin(camAzRad)
            val r0U = 0.0

            val u0E = -sin(camAltRad) * sin(camAzRad)
            val u0N = -sin(camAltRad) * cos(camAzRad)
            val u0U = cos(camAltRad)

            // Apply roll rotation around optical axis f
            val cosRoll = cos(rollRad)
            val sinRoll = sin(rollRad)
            val rE = cosRoll * r0E + sinRoll * u0E
            val rN = cosRoll * r0N + sinRoll * u0N
            val rU = cosRoll * r0U + sinRoll * u0U

            val uE = -sinRoll * r0E + cosRoll * u0E
            val uN = -sinRoll * r0N + cosRoll * u0N
            val uU = -sinRoll * r0U + cosRoll * u0U

            val xCam = tE * rE + tN * rN + tU * rU
            val yCam = tE * uE + tN * uN + tU * uU
            val zCam = tE * fE + tN * fN + tU * fU

            val angularSepDeg = Math.toDegrees(acos(zCam.coerceIn(-1.0, 1.0)))
            val safeFovH = cameraFovHorizontalDeg.coerceIn(5.0, 140.0)
            val safeFovV = cameraFovVerticalDeg.coerceIn(5.0, 140.0)
            val tanHalfH = tan(Math.toRadians(safeFovH / 2.0)).coerceAtLeast(1e-4)
            val tanHalfV = tan(Math.toRadians(safeFovV / 2.0)).coerceAtLeast(1e-4)

            return if (zCam > 1e-4) {
                val normX = (xCam / zCam) / tanHalfH
                val normY = (yCam / zCam) / tanHalfV
                val screenX = 0.5f + 0.5f * normX.toFloat()
                val screenY = 0.5f - 0.5f * normY.toFloat()
                val isInside = abs(normX) <= 1.0 && abs(normY) <= 1.0
                SkyProjectionResult(
                    screenX = screenX,
                    screenY = screenY,
                    isInsideFov = isInside,
                    isInFrontHemisphere = true,
                    deltaAzDeg = deltaAz,
                    deltaAltDeg = deltaAlt,
                    angularSeparationDeg = angularSepDeg
                )
            } else {
                val mag = hypot(xCam, yCam).coerceAtLeast(1e-6)
                SkyProjectionResult(
                    screenX = 0.5f + 2.0f * (xCam / mag).toFloat(),
                    screenY = 0.5f - 2.0f * (yCam / mag).toFloat(),
                    isInsideFov = false,
                    isInFrontHemisphere = false,
                    deltaAzDeg = deltaAz,
                    deltaAltDeg = deltaAlt,
                    angularSeparationDeg = angularSepDeg
                )
            }
        }

        fun computeHorizonLineNormalized(
            device: DeviceSkyOrientation,
            cameraFovHorizontalDeg: Double = 60.0,
            cameraFovVerticalDeg: Double = 45.0
        ): Pair<Pair<Float, Float>, Pair<Float, Float>>? {
            val spanHalf = (cameraFovHorizontalDeg * 0.45).coerceIn(10.0, 65.0)
            val left = projectSkyPointToScreen(
                targetAltDeg = 0.0,
                targetAzDeg = (device.compassAzimuthDeg - spanHalf + 360.0) % 360.0,
                device = device,
                cameraFovHorizontalDeg = cameraFovHorizontalDeg,
                cameraFovVerticalDeg = cameraFovVerticalDeg
            )
            val right = projectSkyPointToScreen(
                targetAltDeg = 0.0,
                targetAzDeg = (device.compassAzimuthDeg + spanHalf) % 360.0,
                device = device,
                cameraFovHorizontalDeg = cameraFovHorizontalDeg,
                cameraFovVerticalDeg = cameraFovVerticalDeg
            )
            if (!left.isInFrontHemisphere && !right.isInFrontHemisphere) return null
            if (left.screenY !in -0.5f..1.5f && right.screenY !in -0.5f..1.5f) return null
            return Pair(left.screenX to left.screenY, right.screenX to right.screenY)
        }

        fun computeProjectedTargets(
            device: DeviceSkyOrientation,
            cameraFovHorizontalDeg: Double = 60.0,
            cameraFovVerticalDeg: Double = 45.0,
            filterCategory: ArTargetCategory = ArTargetCategory.ALL,
            epochMillis: Long = System.currentTimeMillis(),
            ephemerides: Map<String, SkyPosition> = emptyMap(),
            hosts: Map<String, GaiaHost> = GaiaHost.catalog
        ): List<ArExoplanetTarget> {
            val allTargets = getFamousTargets(epochMillis).map { target ->
                hosts[target.id]?.let { host ->
                    val (ra, dec) = host.meanOfDate(epochMillis)
                    return@map target.copy(raDeg = ra, decDeg = dec)
                }
                val position = ephemerides[target.id]?.takeIf { it.current(epochMillis) }
                    ?: return@map target
                target.copy(name = target.name.substringBefore(" (") + " • JPL Horizons",
                    raDeg = position.ra, decDeg = position.dec,
                    distanceLightYears = position.au / 63241.077, horizonsEpochMillis = position.epoch)
            }
            val filtered = when (filterCategory) {
                ArTargetCategory.ALL -> allTargets
                ArTargetCategory.ASTROBIOLOGY -> allTargets.filter { it.category == ArTargetCategory.ASTROBIOLOGY }
                ArTargetCategory.HABITABLE -> allTargets.filter { it.isHabitableZone }
                ArTargetCategory.CLOSE_PROXIMITY -> allTargets.filter { it.distanceLightYears < 50.0 }
                ArTargetCategory.SPACE_TELESCOPES -> allTargets.filter { it.category == ArTargetCategory.SPACE_TELESCOPES }
                ArTargetCategory.VISIBLE_NOW -> allTargets // filtered later by alt > 0
            }

            val obsLat = device.observerLatitude
            val obsLon = device.observerLongitude
            if (obsLat == null || obsLon == null) {
                return if (filterCategory == ArTargetCategory.VISIBLE_NOW) {
                    emptyList()
                } else {
                    filtered.map { target ->
                        target.copy(
                            hasHorizontalCoords = false,
                            altitudeDeg = 0.0,
                            azimuthDeg = 0.0,
                            isVisibleAboveHorizon = false,
                            isInsideCameraFov = false
                        )
                    }
                }
            }

            return filtered.map { target ->
                val (alt, az) = computeHorizontalCoordinates(
                    target.raDeg,
                    target.decDeg,
                    obsLat,
                    obsLon,
                    epochMillis
                )
                val proj = projectSkyPointToScreen(
                    targetAltDeg = alt,
                    targetAzDeg = az,
                    device = device,
                    cameraFovHorizontalDeg = cameraFovHorizontalDeg,
                    cameraFovVerticalDeg = cameraFovVerticalDeg
                )

                target.copy(
                    hasHorizontalCoords = true,
                    altitudeDeg = (alt * 10.0).roundToLong() / 10.0,
                    azimuthDeg = (az * 10.0).roundToLong() / 10.0,
                    isVisibleAboveHorizon = alt > 0.0,
                    screenXFraction = proj.screenX.coerceIn(-0.2f, 1.2f),
                    screenYFraction = proj.screenY.coerceIn(-0.2f, 1.2f),
                    isInsideCameraFov = proj.isInsideFov,
                    deltaAzDeg = (proj.deltaAzDeg * 10.0).roundToLong() / 10.0,
                    deltaAltDeg = (proj.deltaAltDeg * 10.0).roundToLong() / 10.0,
                    angularSeparationFromCrosshairDeg = (proj.angularSeparationDeg * 10.0).roundToLong() / 10.0
                )
            }.let { list ->
                if (filterCategory == ArTargetCategory.VISIBLE_NOW) {
                    list.filter { it.isVisibleAboveHorizon }
                } else {
                    list
                }
            }
        }

        /**
         * Real J2000 Bright Star Catalog (Hipparcos / Yale Bright Star Catalog, visual mag <= 2.3 + Polaris).
         * Every star is projected to its true astronomical Alt/Az for the observer's coordinates & epoch.
         */
        fun getBrightNavigationStars(): List<ArStar> = listOf(
            ArStar("Sirius", 101.287, -16.716, -1.46, 0xFFCAE1FF),
            ArStar("Canopus", 95.988, -52.696, -0.74, 0xFFFFF5E1),
            ArStar("Rigil Kent", 219.902, -60.834, -0.27, 0xFFFFF2C6),
            ArStar("Arcturus", 213.915, 19.182, -0.05, 0xFFFFC58F),
            ArStar("Vega", 279.235, 38.784, 0.03, 0xFFCADCFF),
            ArStar("Capella", 79.172, 45.998, 0.08, 0xFFFFF0C8),
            ArStar("Rigel", 78.634, -8.202, 0.13, 0xFFB8D4FF),
            ArStar("Procyon", 114.825, 5.225, 0.34, 0xFFFFF6E0),
            ArStar("Achernar", 24.429, -57.237, 0.46, 0xFFB4D0FF),
            ArStar("Betelgeuse", 88.793, 7.407, 0.50, 0xFFFFA870),
            ArStar("Hadar", 210.956, -60.373, 0.61, 0xFFB4CEFF),
            ArStar("Altair", 297.696, 8.868, 0.76, 0xFFE6EEFF),
            ArStar("Acrux", 186.650, -63.099, 0.77, 0xFFB0CCFF),
            ArStar("Aldebaran", 68.980, 16.509, 0.86, 0xFFFFBC82),
            ArStar("Antares", 247.352, -26.432, 0.96, 0xFFFF9A68),
            ArStar("Spica", 201.298, -11.161, 0.97, 0xFFB2CEFF),
            ArStar("Pollux", 116.329, 28.026, 1.14, 0xFFFFD49C),
            ArStar("Fomalhaut", 344.413, -29.622, 1.16, 0xFFE0ECFF),
            ArStar("Deneb", 310.358, 45.280, 1.25, 0xFFDCEBFF),
            ArStar("Mimosa", 191.930, -59.689, 1.25, 0xFFB0CEFF),
            ArStar("Regulus", 152.093, 11.967, 1.35, 0xFFC2DCFF),
            ArStar("Adhara", 104.656, -28.972, 1.50, 0xFFB4D0FF),
            ArStar("Castor", 113.650, 31.888, 1.58, 0xFFDCEAFF),
            ArStar("Shaula", 263.402, -37.104, 1.62, 0xFFB6D2FF),
            ArStar("Bellatrix", 81.283, 6.350, 1.64, 0xFFB8D4FF),
            ArStar("Elnath", 81.573, 28.607, 1.65, 0xFFC0DCFF),
            ArStar("Alnilam", 84.053, -1.202, 1.69, 0xFFB4D0FF),
            ArStar("Alnair", 332.058, -46.961, 1.74, 0xFFC0DCFF),
            ArStar("Alnitak", 85.190, -1.943, 1.77, 0xFFB2CEFF),
            ArStar("Alioth", 193.507, 55.960, 1.77, 0xFFE0ECFF),
            ArStar("Dubhe", 165.932, 61.751, 1.79, 0xFFFFD8A4),
            ArStar("Mirfak", 51.081, 49.861, 1.80, 0xFFFFF5DC),
            ArStar("Alkaid", 206.885, 49.313, 1.86, 0xFFC0DAFF),
            ArStar("Kaus Australis", 276.043, -34.385, 1.85, 0xFFC8E0FF),
            ArStar("Polaris", 37.955, 89.264, 1.98, 0xFFFFF4D8),
            ArStar("Alphard", 141.897, -8.659, 1.98, 0xFFFFBE84),
            ArStar("Hamal", 31.793, 23.462, 2.00, 0xFFFFCFA0),
            ArStar("Algieba", 154.993, 19.842, 2.01, 0xFFFFD29E),
            ArStar("Diphda", 10.897, -17.987, 2.02, 0xFFFFD6A2),
            ArStar("Nunki", 283.816, -26.297, 2.05, 0xFFC0DCFF),
            ArStar("Mirach", 17.433, 35.621, 2.06, 0xFFFFAE78),
            ArStar("Alpheratz", 2.097, 29.091, 2.06, 0xFFC8E0FF),
            ArStar("Saiph", 86.939, -9.669, 2.07, 0xFFB4D0FF),
            ArStar("Kochab", 222.676, 74.156, 2.08, 0xFFFFC68E),
            ArStar("Rasalhague", 263.734, 12.560, 2.08, 0xFFE6EEFF),
            ArStar("Algol", 47.042, 40.956, 2.12, 0xFFC6DEFF),
            ArStar("Denebola", 177.265, 14.572, 2.14, 0xFFE4ECFF),
            ArStar("Mizar", 200.981, 54.925, 2.23, 0xFFE2EEFF),
            ArStar("Sadr", 305.557, 40.257, 2.23, 0xFFFFF4DC),
            ArStar("Shedir", 10.127, 56.537, 2.24, 0xFFFFD29C),
            ArStar("Mintaka", 83.002, -0.299, 2.25, 0xFFB6D2FF),
            ArStar("Caph", 2.295, 59.150, 2.28, 0xFFFFF6E4),
            ArStar("Merak", 165.460, 56.382, 2.37, 0xFFE0ECFF),
            ArStar("Enif", 326.046, 9.875, 2.39, 0xFFFFC086),
            ArStar("Markab", 346.190, 15.205, 2.49, 0xFFD6E8FF),
            ArStar("Scheat", 345.944, 28.083, 2.42, 0xFFFFAE78),
            ArStar("Algenib", 3.309, 15.184, 2.84, 0xFFC0DCFF)
        )

        fun computeProjectedBrightStars(
            device: DeviceSkyOrientation,
            cameraFovHorizontalDeg: Double = 60.0,
            cameraFovVerticalDeg: Double = 45.0,
            epochMillis: Long = System.currentTimeMillis()
        ): List<ProjectedStar> {
            val obsLat = device.observerLatitude ?: return emptyList()
            val obsLon = device.observerLongitude ?: return emptyList()

            return getBrightNavigationStars().mapNotNull { star ->
                val (alt, az) = computeHorizontalCoordinates(
                    star.raDeg,
                    star.decDeg,
                    obsLat,
                    obsLon,
                    epochMillis
                )
                val proj = projectSkyPointToScreen(
                    targetAltDeg = alt,
                    targetAzDeg = az,
                    device = device,
                    cameraFovHorizontalDeg = cameraFovHorizontalDeg,
                    cameraFovVerticalDeg = cameraFovVerticalDeg
                )

                if (!proj.isInFrontHemisphere || proj.screenX !in -0.15f..1.15f || proj.screenY !in -0.15f..1.15f) {
                    return@mapNotNull null
                }

                ProjectedStar(
                    name = star.name,
                    magnitude = star.magnitude,
                    spectralColorHex = star.spectralColorHex,
                    screenX = proj.screenX,
                    screenY = proj.screenY,
                    altitudeDeg = alt,
                    isAboveHorizon = alt >= 0.0
                )
            }
        }

        fun computeProjectedConstellations(
            device: DeviceSkyOrientation,
            cameraFovHorizontalDeg: Double = 60.0,
            cameraFovVerticalDeg: Double = 45.0,
            epochMillis: Long = System.currentTimeMillis()
        ): List<ProjectedConstellationLine> {
            val obsLat = device.observerLatitude ?: return emptyList()
            val obsLon = device.observerLongitude ?: return emptyList()
            val constellations = getMajorConstellations()
            val result = mutableListOf<ProjectedConstellationLine>()

            for (const in constellations) {
                val projectedStars = const.stars.map { star ->
                    val (alt, az) = computeHorizontalCoordinates(
                        star.raDeg,
                        star.decDeg,
                        obsLat,
                        obsLon,
                        epochMillis
                    )
                    val proj = projectSkyPointToScreen(
                        targetAltDeg = alt,
                        targetAzDeg = az,
                        device = device,
                        cameraFovHorizontalDeg = cameraFovHorizontalDeg,
                        cameraFovVerticalDeg = cameraFovVerticalDeg
                    )
                    val isNear = proj.isInFrontHemisphere && proj.screenX in -0.5f..1.5f && proj.screenY in -0.5f..1.5f
                    listOf(proj.screenX, proj.screenY, if (isNear) 1f else 0f, if (alt >= 0.0) 1f else 0f)
                }

                for ((idx1, idx2) in const.connections) {
                    if (idx1 in projectedStars.indices && idx2 in projectedStars.indices) {
                        val s1 = projectedStars[idx1]
                        val s2 = projectedStars[idx2]
                        val near1 = s1[2] > 0.5f
                        val near2 = s2[2] > 0.5f
                        val above1 = s1[3] > 0.5f
                        val above2 = s2[3] > 0.5f

                        if (near1 || near2) {
                            result.add(
                                ProjectedConstellationLine(
                                    constellationId = const.id,
                                    startX = s1[0],
                                    startY = s1[1],
                                    endX = s2[0],
                                    endY = s2[1],
                                    isVisible = near1 && near2,
                                    isAboveHorizon = above1 || above2
                                )
                            )
                        }
                    }
                }
            }
            return result
        }

        fun computeProjectedCardinalPoints(
            device: DeviceSkyOrientation,
            cameraFovHorizontalDeg: Double = 60.0,
            cameraFovVerticalDeg: Double = 45.0
        ): List<ProjectedCardinalPoint> {
            val cardinals = listOf(
                Pair("NORD", 0.0),
                Pair("NE", 45.0),
                Pair("EST", 90.0),
                Pair("SE", 135.0),
                Pair("SUD", 180.0),
                Pair("SV", 225.0),
                Pair("VEST", 270.0),
                Pair("NV", 315.0)
            )

            return cardinals.map { (label, az) ->
                val proj = projectSkyPointToScreen(
                    targetAltDeg = 0.0,
                    targetAzDeg = az,
                    device = device,
                    cameraFovHorizontalDeg = cameraFovHorizontalDeg,
                    cameraFovVerticalDeg = cameraFovVerticalDeg
                )

                ProjectedCardinalPoint(
                    label = label,
                    azimuthDeg = az,
                    screenX = proj.screenX,
                    screenY = proj.screenY,
                    isInsideFov = proj.isInsideFov
                )
            }
        }
    }
}
