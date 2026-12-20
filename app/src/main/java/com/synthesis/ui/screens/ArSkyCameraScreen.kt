package com.synthesis.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.tr
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.synthesis.R
import java.util.Locale
import com.synthesis.service.*
import com.synthesis.ui.theme.*
import kotlinx.coroutines.delay
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArSkyCameraScreen(
    arService: ArSkyTrackerService,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    onSlewTelescope: ((String) -> String)? = null
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    fun checkCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    fun checkLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    var hasCameraPermission by remember { mutableStateOf(checkCameraPermission()) }
    var hasLocationPermission by remember { mutableStateOf(checkLocationPermission()) }
    var showPermissionDialog by remember { mutableStateOf(!hasCameraPermission) }
    var showLocationDialog by remember { mutableStateOf(false) }

    val deviceOrientation by arService.deviceOrientation.collectAsState()

    // HUD Display States
    var selectedCategory by remember { mutableStateOf(ArTargetCategory.ALL) }
    var showConstellations by remember { mutableStateOf(true) }
    var showHorizonGrid by remember { mutableStateOf(true) }
    var useLiveCameraFeed by remember { mutableStateOf(hasCameraPermission) }
    var manualMode by remember { mutableStateOf(!deviceOrientation.hasHardwareSensors || deviceOrientation.isManualOverride) }
    var showMiniRadar by remember { mutableStateOf(true) }
    var isTargetDossierExpanded by remember { mutableStateOf(false) }
    var gotoFeedbackMessage by remember { mutableStateOf<String?>(null) }
    var cameraCalibration by remember { mutableStateOf(ArCameraCalibration()) }

    fun synchronizeHardwarePermissions(cameraGrantedByResult: Boolean = false) {
        val camNow = cameraGrantedByResult || checkCameraPermission()
        val locNow = checkLocationPermission()
        val camJustGranted = camNow && !hasCameraPermission
        hasCameraPermission = camNow
        hasLocationPermission = locNow
        if (camNow) showPermissionDialog = false
        if (camJustGranted) {
            useLiveCameraFeed = true
            if (arService.deviceOrientation.value.hasHardwareSensors) {
                manualMode = false
                arService.setManualMode(false)
            }
        } else if (!camNow) {
            useLiveCameraFeed = false
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        synchronizeHardwarePermissions(granted[Manifest.permission.CAMERA] == true)
        android.util.Log.d("ArSkyCamera2", "Permission result camera=$hasCameraPermission location=$hasLocationPermission")
        if (hasLocationPermission) {
            val immediateFix = arService.refreshObserverLocationFromGps()
            if (!immediateFix && !arService.deviceOrientation.value.hasObserverLocation) {
                gotoFeedbackMessage = "🛰️ Căutare semnal GPS/Rețea... Poți alege și o locație manuală din 📍"
            }
        }
        showPermissionDialog = false
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var lifecycleStarted by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
    val blockingCameraConsent = showPermissionDialog && !hasCameraPermission
    DisposableEffect(arService, lifecycle, blockingCameraConsent) {
        var tracking = false
        fun startTracking() {
            if (tracking || blockingCameraConsent) return
            tracking = true
            arService.startTracking()
            if (!arService.deviceOrientation.value.hasHardwareSensors) manualMode = true
            arService.setManualMode(manualMode)
        }
        fun stopTracking() {
            if (!tracking) return
            tracking = false
            arService.stopTracking()
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> { lifecycleStarted = true; startTracking() }
                Lifecycle.Event.ON_RESUME -> synchronizeHardwarePermissions()
                Lifecycle.Event.ON_STOP, Lifecycle.Event.ON_DESTROY -> { lifecycleStarted = false; stopTracking() }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) startTracking()
        onDispose {
            lifecycle.removeObserver(observer)
            stopTracking()
        }
    }

    // Location is optional for the preview. Only the GPS/manual-location
    // controls request it, so their dialog cannot block Camera2 startup.

    // Periodic 15-second sky clock tick so Alt/Az stays live as Earth rotates
    var skyEpochMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000L)
            skyEpochMillis = System.currentTimeMillis()
        }
    }

    LaunchedEffect(gotoFeedbackMessage) {
        if (gotoFeedbackMessage != null) {
            delay(4000)
            gotoFeedbackMessage = null
        }
    }

    val activeFovH = if (useLiveCameraFeed && hasCameraPermission) cameraCalibration.fovHorizontalDeg else 60.0
    val activeFovV = if (useLiveCameraFeed && hasCameraPermission) cameraCalibration.fovVerticalDeg else 45.0

    LaunchedEffect(arService) { arService.refreshHosts() }
    val livePositions by arService.livePositions.collectAsState()
    LaunchedEffect(arService) {
        while (true) {
            arService.refreshPlanets()
            skyEpochMillis = System.currentTimeMillis()
            delay(120_000L)
        }
    }
    val targets = remember(livePositions, deviceOrientation, selectedCategory, skyEpochMillis, activeFovH, activeFovV) {
        arService.computeProjectedTargets(
            device = deviceOrientation,
            cameraFovHorizontalDeg = activeFovH,
            cameraFovVerticalDeg = activeFovV,
            filterCategory = selectedCategory,
            epochMillis = skyEpochMillis
        )
    }

    val brightStars = remember(deviceOrientation, skyEpochMillis, activeFovH, activeFovV) {
        ArSkyTrackerService.computeProjectedBrightStars(
            device = deviceOrientation,
            cameraFovHorizontalDeg = activeFovH,
            cameraFovVerticalDeg = activeFovV,
            epochMillis = skyEpochMillis
        )
    }

    val constellationLines = remember(deviceOrientation, showConstellations, skyEpochMillis, activeFovH, activeFovV) {
        if (showConstellations) {
            ArSkyTrackerService.computeProjectedConstellations(
                device = deviceOrientation,
                cameraFovHorizontalDeg = activeFovH,
                cameraFovVerticalDeg = activeFovV,
                epochMillis = skyEpochMillis
            )
        } else {
            emptyList()
        }
    }

    val cardinalPoints = remember(deviceOrientation, showHorizonGrid, activeFovH, activeFovV) {
        if (showHorizonGrid) {
            ArSkyTrackerService.computeProjectedCardinalPoints(
                device = deviceOrientation,
                cameraFovHorizontalDeg = activeFovH,
                cameraFovVerticalDeg = activeFovV
            )
        } else {
            emptyList()
        }
    }

    var selectedTargetId by remember { mutableStateOf<String?>(targets.firstOrNull()?.id) }
    val selectedTarget = remember(targets, selectedTargetId) {
        targets.find { it.id == selectedTargetId }
    }

    LaunchedEffect(selectedCategory, targets.size) {
        if (selectedTargetId == null || !targets.any { it.id == selectedTargetId }) {
            selectedTargetId = targets.firstOrNull()?.id
        }
    }

    val lockedTarget = remember(targets, deviceOrientation, manualMode) {
        if (manualMode || deviceOrientation.isManualOverride || deviceOrientation.isSlewing ||
            !deviceOrientation.sensorActive || !deviceOrientation.isTrueNorthCalibrated ||
            deviceOrientation.sensorAccuracy < android.hardware.SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM) null
        else targets.filter { it.hasHorizontalCoords && it.isVisibleAboveHorizon && it.isInsideCameraFov &&
            it.angularSeparationFromCrosshairDeg <= 3.5 }.minByOrNull { it.angularSeparationFromCrosshairDeg }
    }

    var lastLockedId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(lockedTarget?.id) {
        if (lockedTarget != null && lockedTarget.id != lastLockedId) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            lastLockedId = lockedTarget.id
            selectedTargetId = lockedTarget.id
        } else if (lockedTarget == null) {
            lastLockedId = null
        }
    }

    fun triggerSlewTo(target: ArExoplanetTarget) {
        selectedTargetId = target.id
        if (!target.hasHorizontalCoords) {
            showLocationDialog = true
            gotoFeedbackMessage = "📍 Setează GPS sau locația manuală pentru orientare Alt/Az către ${target.name}"
            return
        }
        manualMode = true
        var response: String? = null
        val preview = dispatchSkyTargetSlew(
            target = target,
            onSlewPreview = { arService.slewCameraToTarget(it) },
            onSlewExternalMount = { _, _, _ -> response = onSlewTelescope?.invoke(target.id) }
        )
        gotoFeedbackMessage = response ?: preview
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    // Camera + Location Permission Dialog
    if (showPermissionDialog && !hasCameraPermission) {
        val dismissConsent = {
            showPermissionDialog = false
            useLiveCameraFeed = false
        }
        Dialog(
            onDismissRequest = dismissConsent,
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            Box(
                modifier = Modifier.fillMaxSize().windowInsetsPadding(
                    // Some edge-to-edge dialog windows briefly deliver no navigation-bar inset.
                    // Reserve a small floor and use the actual inset whenever it is larger.
                    WindowInsets.safeDrawing.union(WindowInsets(top = 24.dp, bottom = 32.dp))
                ).padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth()
                            .testTag("ar_camera_permission_dialog"),
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0xFF0F172A)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        // The explanation may scroll; neither action can overlap it.
                        Column(
                            modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Videocam, contentDescription = null, tint = AccentCyan)
                                Text(
                                    stringResource(R.string.perm_camera_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                            Text(
                                stringResource(R.string.perm_camera_desc),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = { permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA)) },
                                colors = ButtonDefaults.buttonColors(containerColor = AccentCyan),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                    .testTag("grant_camera_permission_button")
                            ) {
                                Text(
                                    stringResource(R.string.perm_btn_grant_camera),
                                    color = DarkBackground,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            TextButton(
                                onClick = dismissConsent,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                    .testTag("use_stellar_sim_button")
                            ) {
                                Text(
                                    stringResource(R.string.perm_btn_stellar_sim),
                                    color = AccentAmber,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Observer Location / GPS Dialog
    if (showLocationDialog) {
        ObserverLocationDialog(
            orientation = deviceOrientation,
            hasLocationPermission = hasLocationPermission,
            onRequestGpsRefresh = {
                if (hasLocationPermission) {
                    val gotFix = arService.refreshObserverLocationFromGps()
                    gotoFeedbackMessage = if (gotFix) {
                        "🛰️ Coordonate GPS/Rețea actualizate!"
                    } else {
                        "🛰️ Se caută semnal GPS/Rețea... Dacă ești în interior, alege un oraș din listă."
                    }
                    if (gotFix) showLocationDialog = false
                } else {
                    permissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                    )
                }
            },
            onSelectManualLocation = { lat, lon, label ->
                arService.setManualObserverCoordinates(lat, lon, label)
                gotoFeedbackMessage = "📍 Locație observator setată: $label"
            },
            onDismiss = { showLocationDialog = false }
        )
    }

    BackHandler {
        onNavigateBack()
    }

    // Full-screen immersive AR Sky layout (no nested double Scaffold / TopAppBar!)
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    manualMode = true
                    val cur = arService.deviceOrientation.value
                    val newAz = cur.compassAzimuthDeg - (dragAmount.x * 0.18)
                    val newAlt = cur.altitudePitchDeg + (dragAmount.y * 0.18)
                    arService.setManualOrientation(newAz, newAlt)
                }
            }
    ) {
        // LAYER 1: Live Camera2 Preview OR Real Hipparcos Planetarium Canvas
        if (useLiveCameraFeed && hasCameraPermission && lifecycleStarted) {
            CameraHardwarePreview(
                modifier = Modifier.fillMaxSize(),
                onCameraCalibrationChanged = { cal -> cameraCalibration = cal },
                onCameraUnavailable = { err ->
                    cameraCalibration = ArCameraCalibration()
                    gotoFeedbackMessage = "$err Comutare în modul Planetariu."
                    useLiveCameraFeed = false
                }
            )
        } else {
            CosmicPlanetariumCanvas(
                orientation = deviceOrientation,
                brightStars = brightStars,
                showHorizonGrid = showHorizonGrid,
                modifier = Modifier.fillMaxSize()
            )
        }

        // LAYER 2: CELESTIAL OVERLAYS (Constellation Lines + Exact Horizon Line)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            if (showConstellations) {
                constellationLines.forEach { line ->
                    val start = Offset(line.startX * w, line.startY * h)
                    val end = Offset(line.endX * w, line.endY * h)
                    val lineAlpha = when {
                        !line.isAboveHorizon -> 0.16f
                        line.isVisible -> 0.6f
                        else -> 0.28f
                    }
                    drawLine(
                        color = AccentCyan.copy(alpha = lineAlpha),
                        start = start,
                        end = end,
                        strokeWidth = if (line.isVisible && line.isAboveHorizon) 2f else 1.2f,
                        pathEffect = if (!line.isAboveHorizon) PathEffect.dashPathEffect(floatArrayOf(6f, 6f)) else null
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = if (line.isAboveHorizon) 0.9f else 0.35f),
                        radius = 3.2f,
                        center = start
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = if (line.isAboveHorizon) 0.9f else 0.35f),
                        radius = 3.2f,
                        center = end
                    )
                }
            }

            // 3D Horizon projection matched to active optical FOV
            if (showHorizonGrid) {
                ArSkyTrackerService.computeHorizonLineNormalized(
                    device = deviceOrientation,
                    cameraFovHorizontalDeg = activeFovH,
                    cameraFovVerticalDeg = activeFovV
                )?.let { (startPt, endPt) ->
                    drawLine(
                        color = AccentCyan.copy(alpha = 0.55f),
                        start = Offset(startPt.first * w, startPt.second * h),
                        end = Offset(endPt.first * w, endPt.second * h),
                        strokeWidth = 2f
                    )
                }
            }
        }

        // LAYER 3: INTERACTIVE TARGETS, BRIGHT STAR LABELS, CARDINALS & FLOATING HUD
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val boxWidth = maxWidth
            val boxHeight = maxHeight

            // Brightest real star labels (mag <= 1.35 & above horizon) in Planetarium mode
            if (!useLiveCameraFeed || !hasCameraPermission) {
                brightStars.forEach { star ->
                    if (star.magnitude <= 1.35 && star.isAboveHorizon && star.screenX in 0.05f..0.95f && star.screenY in 0.12f..0.85f) {
                        Text(
                            text = star.name,
                            color = Color(star.spectralColorHex).copy(alpha = 0.72f),
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.offset(
                                x = boxWidth * star.screenX + 6.dp,
                                y = boxHeight * star.screenY - 6.dp
                            )
                        )
                    }
                }
            }

            // Prioritize selected/locked labels; suppress nearby secondary labels without moving markers.
            val occupiedLabels = mutableListOf<Pair<Float, Float>>()
            val labelIds = targets.filter { it.isInsideCameraFov }
                .sortedByDescending { if (it.id == lockedTarget?.id) 2 else if (it.id == selectedTarget?.id) 1 else 0 }
                .filter { target ->
                    val x = boxWidth.value * target.screenXFraction
                    val y = boxHeight.value * target.screenYFraction
                    val free = occupiedLabels.none { (px, py) ->
                        kotlin.math.abs(px - x) < 100f && kotlin.math.abs(py - y) < 32f
                    }
                    if (free) occupiedLabels.add(x to y)
                    free
                }.map { it.id }.toSet()
            targets.forEach { target ->
                if (target.isInsideCameraFov) {
                    val posX = boxWidth * target.screenXFraction
                    val posY = boxHeight * target.screenYFraction
                    val isSelected = target.id == selectedTarget?.id
                    val isLocked = target.id == lockedTarget?.id
                    val alphaMult = if (target.isVisibleAboveHorizon) 1f else 0.55f

                    Box(
                        modifier = Modifier
                            .offset(x = posX - 36.dp, y = posY - 36.dp)
                            .size(72.dp)
                            .clickable { triggerSlewTo(target) },
                        contentAlignment = Alignment.Center
                    ) {
                        val targetColor = when {
                            target.category == ArTargetCategory.ASTROBIOLOGY -> AccentAmber
                            target.isHabitableZone -> AccentGreen
                            else -> AccentCyan
                        }.copy(alpha = alphaMult)

                        Box(
                            modifier = Modifier
                                .size(if (isLocked) 56.dp else if (isSelected) 46.dp else 34.dp)
                                .border(
                                    width = if (isLocked) 2.5.dp else if (isSelected) 2.dp else 1.2.dp,
                                    color = if (isLocked) AccentGreen else targetColor,
                                    shape = CircleShape
                                )
                                .background(
                                    targetColor.copy(alpha = if (isLocked) 0.3f else if (isSelected) 0.18f else 0.08f),
                                    CircleShape
                                )
                        )

                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(Color.White.copy(alpha = alphaMult), CircleShape)
                        )

                        if (target.id in labelIds && !isLocked) Surface(
                            color = Color.Black.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(0.6.dp, targetColor.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .offset(y = 22.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    target.name.substringBefore(" ("),
                                    color = targetColor,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                                if (!target.isVisibleAboveHorizon) {
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        "SUB ORIZ.",
                                        color = AccentAmber,
                                        fontSize = 7.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Projected Cardinal Points directly on the Horizon line
            cardinalPoints.forEach { cp ->
                if (cp.isInsideFov) {
                    val posX = boxWidth * cp.screenX
                    val posY = boxHeight * cp.screenY
                    Surface(
                        color = Color(0xFF0F172A).copy(alpha = 0.88f),
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .offset(x = posX - 28.dp, y = posY - 12.dp)
                            .size(56.dp, 24.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                cp.label,
                                color = AccentCyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Central Reticle
            CentralTargetingCrosshair(
                lockedTarget = lockedTarget,
                modifier = Modifier.align(Alignment.Center)
            )

            // TOP FLOATING BAR + TELEMETRY + TARGET STRIP (status bar safe)
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Compact Floating Top Control Bar
                Surface(
                    color = Color(0xFF070B14).copy(alpha = 0.88f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testTag("skyar_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("Înapoi"), tint = Color.White)
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "SKY AR",
                                    color = AccentCyan,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                val badgeColor = when (deviceOrientation.locationSource) {
                                    ObserverLocationSource.GPS_LIVE -> AccentGreen
                                    ObserverLocationSource.GPS_CACHED -> AccentAmber
                                    ObserverLocationSource.MANUAL_USER -> AccentCyan
                                    ObserverLocationSource.NONE -> AccentAmber
                                }
                                val badgeText = when (deviceOrientation.locationSource) {
                                    ObserverLocationSource.GPS_LIVE -> if (deviceOrientation.isTrueNorthCalibrated) "GPS • N" else "GPS • N?"
                                    ObserverLocationSource.GPS_CACHED -> "GPS CACHE"
                                    ObserverLocationSource.MANUAL_USER -> deviceOrientation.locationLabel.take(18)
                                    ObserverLocationSource.NONE -> "SETEAZĂ LOCAȚIA 📍"
                                }
                                Surface(
                                    color = badgeColor.copy(alpha = 0.2f),
                                    shape = RoundedCornerShape(4.dp),
                                    modifier = Modifier
                                        .clickable { showLocationDialog = true }
                                        .testTag("skyar_location_badge")
                                ) {
                                    Text(
                                        badgeText,
                                        color = badgeColor,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            val fovLabel = if (useLiveCameraFeed && hasCameraPermission) {
                                val srcTag = if (cameraCalibration.isFrontFacing) "Frontală" else if (cameraCalibration.isCalibratedFromHardware) "FOV cal." else "FOV aprox."
                                " • ${activeFovH.toInt()}×${activeFovV.toInt()}° ($srcTag)"
                            } else ""
                            Text(
                                "Az ${deviceOrientation.compassAzimuthDeg.toInt()}° (${compassHeading(deviceOrientation.compassAzimuthDeg)}) • Alt ${deviceOrientation.altitudePitchDeg.toInt()}° • ${
                                    when {
                                        deviceOrientation.isSlewing -> "GoTo Activ"
                                        manualMode || deviceOrientation.isManualOverride -> "Virtual preview"
                                        else -> "Giroscop"
                                    }
                                }$fovLabel",
                                color = if (useLiveCameraFeed && hasCameraPermission && cameraCalibration.isFrontFacing) AccentAmber else TextSecondary,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Location / GPS button
                        IconButton(
                            onClick = { showLocationDialog = true },
                            modifier = Modifier.testTag("skyar_location_button")
                        ) {
                            Icon(
                                Icons.Default.LocationOn,
                                contentDescription = tr("Locație GPS / Manuală"),
                                tint = if (deviceOrientation.hasObserverLocation) AccentGreen else AccentAmber
                            )
                        }

                        // Toggle Live Camera vs Planetarium
                        IconButton(
                            onClick = {
                                if (hasCameraPermission) {
                                    useLiveCameraFeed = !useLiveCameraFeed
                                } else {
                                    permissionLauncher.launch(
                                        arrayOf(Manifest.permission.CAMERA)
                                    )
                                }
                            },
                            modifier = Modifier.testTag("skyar_camera_toggle")
                        ) {
                            Icon(
                                if (useLiveCameraFeed && hasCameraPermission) Icons.Default.CameraAlt else Icons.Default.AutoAwesome,
                                contentDescription = tr("Comută Cameră / Planetariu"),
                                tint = if (useLiveCameraFeed && hasCameraPermission) AccentCyan else AccentAmber
                            )
                        }

                        // Toggle Constellations
                        IconButton(onClick = { showConstellations = !showConstellations }) {
                            Icon(
                                Icons.Default.Share,
                                contentDescription = tr("Constelații"),
                                tint = if (showConstellations) AccentCyan else TextSecondary
                            )
                        }

                        // Toggle Gyroscope vs Manual Panning
                        IconButton(
                            onClick = {
                                if (!deviceOrientation.hasHardwareSensors) {
                                    gotoFeedbackMessage = "Dispozitivul nu are giroscop/busolă hardware — folosește glisarea tactilă sau GoTo."
                                } else {
                                    val nextManual = !manualMode
                                    manualMode = nextManual
                                    arService.setManualMode(nextManual)
                                }
                            },
                            modifier = Modifier.testTag("skyar_sensor_toggle")
                        ) {
                            Icon(
                                if (manualMode || deviceOrientation.isManualOverride) Icons.Default.TouchApp else Icons.Default.ScreenRotation,
                                contentDescription = tr("Giroscop / Manual"),
                                tint = if (manualMode || deviceOrientation.isManualOverride) AccentAmber else AccentGreen
                            )
                        }
                    }
                }

                // Actionable Location Missing Banner (impossible to miss, 1 tap to fix!)
                if (!deviceOrientation.hasObserverLocation) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        color = Color(0xFF451A03).copy(alpha = 0.94f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, AccentAmber),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp)
                            .clickable { showLocationDialog = true }
                            .testTag("skyar_missing_location_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.GpsFixed, contentDescription = null, tint = AccentAmber, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                "Cerul Alt/Az așteaptă locația ta. Apasă aici pentru GPS live sau oraș manual.",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Category Chips Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ArTargetCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat.labelRo, fontSize = 10.sp, fontWeight = FontWeight.SemiBold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentCyan.copy(alpha = 0.28f),
                                selectedLabelColor = Color.White,
                                containerColor = Color.Black.copy(alpha = 0.65f),
                                labelColor = TextSecondary
                            ),
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (selectedCategory == cat) AccentCyan else DarkBorder
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Direct Target Selector Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    targets.forEach { tItem ->
                        val isSel = tItem.id == selectedTarget?.id
                        Surface(
                            color = if (isSel) AccentGreen.copy(alpha = 0.28f) else Color(0xFF0F172A).copy(alpha = 0.85f),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, if (isSel) AccentGreen else AccentCyan.copy(alpha = 0.4f)),
                            modifier = Modifier.clickable { triggerSlewTo(tItem) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.MyLocation,
                                    contentDescription = null,
                                    tint = if (isSel) AccentGreen else AccentCyan,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    tItem.name.substringBefore(" ("),
                                    color = if (isSel) Color.White else TextSecondary,
                                    fontSize = 10.sp,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }

            // Mini Sky Radar (Top Right, cleanly below chips)
            if (showMiniRadar) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(top = if (deviceOrientation.hasObserverLocation) 150.dp else 206.dp, end = 10.dp)
                ) {
                    ArMiniSkyRadar(
                        deviceOrientation = deviceOrientation,
                        targets = targets,
                        selectedTarget = selectedTarget,
                        fovHorizontalDeg = activeFovH,
                        onSelectTarget = { triggerSlewTo(it) }
                    )
                }
            }

            // 360° Directional Guidance Pill if selected target is outside FOV
            selectedTarget?.let { target ->
                if (target.hasHorizontalCoords && !target.isInsideCameraFov) {
                    Surface(
                        color = Color(0xFF0F172A).copy(alpha = 0.92f),
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, AccentAmber),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .offset(y = (-84).dp)
                            .padding(horizontal = 16.dp)
                            .clickable { triggerSlewTo(target) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (target.deltaAzDeg < 0) Icons.AutoMirrored.Filled.ArrowBack else Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                tint = AccentAmber,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                "GoTo ${target.name.substringBefore(" (")}: ${if (target.deltaAzDeg < 0) "Stânga" else "Dreapta"} ${abs(target.deltaAzDeg).toInt()}° • Alt ${target.altitudeDeg.toInt()}°",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // GoTo Feedback Banner
            gotoFeedbackMessage?.let { msg ->
                Surface(
                    color = Color(0xFF064E3B).copy(alpha = 0.95f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, AccentGreen),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset(y = 84.dp)
                        .padding(horizontal = 20.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = AccentGreen, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(msg, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // COLLAPSIBLE BOTTOM TARGET SHEET (compact by default so the sky stays wide open!)
            selectedTarget?.let { target ->
                Surface(
                    color = Color(0xFF0F172A).copy(alpha = 0.94f),
                    shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
                    border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                ) {
                    Column(
                        modifier = Modifier
                            .heightIn(max = if (isTargetDossierExpanded) minOf(340.dp, boxHeight * 0.72f)
                                else minOf(152.dp, boxHeight * 0.48f))
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f, fill = false)
                                .verticalScroll(rememberScrollState())
                        ) {
                            // Compact Header Row (tap to expand/collapse full scientific dossier)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { isTargetDossierExpanded = !isTargetDossierExpanded },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        target.name,
                                        color = AccentCyan,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        if (target.hasHorizontalCoords) {
                                            "Az ${target.azimuthDeg.toInt()}° (${compassHeading(target.azimuthDeg)}) • Alt ${target.altitudeDeg.toInt()}° (${if (target.isVisibleAboveHorizon) "Vizibil" else "Sub Orizont"}) • ${target.constellation}"
                                        } else {
                                            "Constelația ${target.constellation} • Setează locația 📍 pentru Alt/Az"
                                        },
                                        color = if (target.hasHorizontalCoords && target.isVisibleAboveHorizon) AccentGreen else TextSecondary,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { isTargetDossierExpanded = !isTargetDossierExpanded }
                                ) {
                                    Icon(
                                        if (isTargetDossierExpanded) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp,
                                        contentDescription = tr(if (isTargetDossierExpanded) "Restrânge detalii" else "Extinde detalii"),
                                        tint = AccentCyan
                                    )
                                }
                            }

                            AnimatedVisibility(visible = isTargetDossierExpanded) {
                                Column {
                                    val host = GaiaHost.catalog[target.id]
                                    val lat = deviceOrientation.observerLatitude
                                    val lon = deviceOrientation.observerLongitude
                                    if (host != null && lat != null && lon != null) {
                                        val transit = remember(host, lat, lon, skyEpochMillis) {
                                            host.nextMeridian(skyEpochMillis, lat, lon)
                                        }
                                        val utc = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply {
                                            timeZone = java.util.TimeZone.getTimeZone("UTC")
                                        }.format(java.util.Date(transit.first))
                                        Text("Gaia DR3 ${host.source}", color = AccentCyan, fontSize = 11.sp)
                                        Text(String.format(Locale.US, "RA %.5f° • Dec %+.5f°", target.raDeg, target.decDeg),
                                            color = Color.White, fontSize = 11.sp)
                                        Text(String.format(Locale.US, "HA = 0 • %s UTC • Alt %+.1f°", utc, transit.second),
                                            color = if (transit.second > 0) AccentGreen else AccentAmber, fontSize = 11.sp)
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        TargetStatCard(
                                            label = "DISTANȚĂ",
                                            value = if (target.distanceLightYears < 0.001) {
                                                "${String.format(Locale.US, "%.1f", target.distanceLightYears * 525600.0)} min-lum."
                                            } else {
                                                "${String.format(Locale.US, "%.1f", target.distanceLightYears)} ani-lumină"
                                            },
                                            color = AccentAmber,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TargetStatCard(
                                            label = "ALTITUDINE CER",
                                            value = if (target.hasHorizontalCoords) {
                                                "${target.altitudeDeg.toInt()}° (${if (target.isVisibleAboveHorizon) "Vizibil" else "Sub Orizont"})"
                                            } else {
                                                "Setează locația 📍"
                                            },
                                            color = if (target.hasHorizontalCoords && target.isVisibleAboveHorizon) AccentGreen else TextSecondary,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(6.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        TargetStatCard(
                                            label = "AZIMUT",
                                            value = if (target.hasHorizontalCoords) {
                                                "${target.azimuthDeg.toInt()}° (${compassHeading(target.azimuthDeg)})"
                                            } else {
                                                "N/A"
                                            },
                                            color = AccentCyan,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TargetStatCard(
                                            label = "SEPARARE RETICUL",
                                            value = if (target.hasHorizontalCoords) "${target.angularSeparationFromCrosshairDeg}°" else "N/A",
                                            color = if (target.hasHorizontalCoords && target.angularSeparationFromCrosshairDeg <= 3.5) AccentGreen else AccentAmber,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    if (target.keyBiomarkers.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            "Biomarkeri: ${target.keyBiomarkers.joinToString(" • ")}",
                                            color = Color.White,
                                            fontSize = 11.sp
                                        )
                                    }

                                    if (target.abioticCounterExplanation.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            "Alternativă Abiotică: ${target.abioticCounterExplanation}",
                                            color = TextSecondary,
                                            fontSize = 10.sp,
                                            fontStyle = FontStyle.Italic
                                        )
                                    }
                                }
                            }

                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        // Keep the action row outside the target details scroll.
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val idx = targets.indexOfFirst { it.id == target.id }
                                    val prevTarget = if (idx > 0) targets[idx - 1] else targets.lastOrNull()
                                    if (prevTarget != null) triggerSlewTo(prevTarget)
                                },
                                modifier = Modifier.size(48.dp),
                                contentPadding = PaddingValues(0.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                                border = BorderStroke(1.dp, DarkBorder)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("Ținta anterioară"), modifier = Modifier.size(16.dp))
                            }

                            Button(
                                onClick = { triggerSlewTo(target) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (target.hasHorizontalCoords) AccentCyan else AccentAmber
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("skyar_goto_button")
                            ) {
                                Icon(
                                    if (target.hasHorizontalCoords) Icons.Default.Navigation else Icons.Default.LocationOn,
                                    contentDescription = null,
                                    tint = DarkBackground,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    if (target.hasHorizontalCoords) "ORIENTEAZĂ GOTO" else "SETEAZĂ LOCAȚIA",
                                    color = DarkBackground,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    val idx = targets.indexOfFirst { it.id == target.id }
                                    val nextTarget = if (idx in 0 until targets.lastIndex) targets[idx + 1] else targets.firstOrNull()
                                    if (nextTarget != null) triggerSlewTo(nextTarget)
                                },
                                modifier = Modifier.size(48.dp),
                                contentPadding = PaddingValues(0.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                                border = BorderStroke(1.dp, DarkBorder)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = tr("Ținta următoare"), modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun dispatchSkyTargetSlew(
    target: ArExoplanetTarget,
    onSlewPreview: (ArExoplanetTarget) -> Unit,
    onSlewExternalMount: ((Double, Double, String) -> Unit)?
): String {
    if (!target.hasHorizontalCoords) {
        return "📍 Setează GPS sau locația manuală pentru orientare Alt/Az către ${target.name}"
    }
    onSlewPreview(target)
    return if (ArSkyTrackerService.shouldDispatchExternalMountSlew(target)) {
        onSlewExternalMount?.invoke(target.altitudeDeg, target.azimuthDeg, target.name)
        "⚡ Orientare către ${target.name} (Az ${target.azimuthDeg.toInt()}°, Alt ${target.altitudeDeg.toInt()}°)"
    } else {
        "⚠️ ${target.name} este sub orizont (Alt ${target.altitudeDeg.toInt()}°) — doar previzualizarea internă a fost orientată; comanda către montura fizică a fost blocată."
    }
}
