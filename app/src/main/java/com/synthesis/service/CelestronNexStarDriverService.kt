package com.synthesis.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.synthesis.MainActivity
import com.synthesis.ui.i18n.localizedAppContext
import com.synthesis.R
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.*

enum class NexStarConnectionMode(val label: String) {
    DISCONNECTED("Neconectat"),
    USB_SERIAL("USB-OTG Serial (NexStar+ 9600 8N1)"),
    WIFI_SKYPORTAL("WiFi SkyPortal / SkyQ Link (TCP 4030)"),
    SIMULATION("NexStar 6SE Hardware Simulator")
}

enum class NexStarTrackingMode(val code: Byte, val label: String) {
    OFF(0x00, "Off (Motoare oprite)"),
    ALT_AZ(0x01, "Alt-Az (Montură standard 6SE)"),
    EQ_NORTH(0x02, "Ecuatorial Nord (Cu pană ecuatorială / Wedge)"),
    EQ_SOUTH(0x03, "Ecuatorial Sud")
}

enum class NexStarTrackRate(val label: String) {
    SIDEREAL("Sideral (Stele, Exoplanete, Deep-Sky)"),
    SOLAR("Solar (Observare Soare)"),
    LUNAR("Lunar (Observare Lună)")
}

enum class NexStarGuideDirection { NORTH, SOUTH, EAST, WEST }

data class NexStarTelemetry(
    val isConnected: Boolean = false,
    val connectionMode: NexStarConnectionMode = NexStarConnectionMode.DISCONNECTED,
    val mountModel: String = "Celestron NexStar 6SE (Neconectat)",
    val firmwareVersion: String = "Neinterogat",
    val isAligned: Boolean = false,
    val isAlignmentVerified: Boolean = false,
    val isSlewing: Boolean = false,
    val trackingMode: NexStarTrackingMode = NexStarTrackingMode.OFF,
    val trackingModeConfirmed: Boolean = false,
    val emergencyStopConfirmed: Boolean = false,
    val lastSlewStatus: String = "IDLE",
    val trackRate: NexStarTrackRate = NexStarTrackRate.SIDEREAL,
    val currentRaHours: Double = 0.0,
    val currentDecDegrees: Double = 0.0,
    val currentRaFormatted: String = "N/A",
    val currentDecFormatted: String = "N/A",
    val targetName: String? = null,
    val targetRaHours: Double? = null,
    val targetDecDegrees: Double? = null,
    val pointingErrorArcmin: Double = Double.NaN,
    val lastCommandTx: String = "Standby",
    val lastResponseRx: String = "None",
    val statusLog: List<String> = listOf("Driver Celestron NexStar 6SE inițializat. Conectează USB-OTG, WiFi SkyPortal sau activează explicit Simulatorul.")
)

/**
 * Dedicated hardware driver service for Celestron NexStar 6SE Schmidt-Cassegrain GoTo Mount.
 * Implements native Celestron Serial Communication Protocol over USB-OTG (FTDI/PL2303/CP2102/CH340)
 * and WiFi (Celestron SkyPortal / SkyQ Link TCP socket).
 */
@Singleton
class CelestronNexStarDriverService @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        const val USB_NOTIFICATION_CHANNEL_ID = "synthesis_telescope_hardware_channel"
        const val USB_DISCONNECT_NOTIFICATION_ID = 4203
        const val ACTION_USB_PERMISSION = "com.synthesis.mount.NEXSTAR_USB_PERMISSION"

        /**
         * Strictly parses NexStar 'e' (8-char 32-bit hex) or 'E' (4-char 16-bit hex) coordinate response.
         * Rejects malformed hex, wrong field count, or unphysical Dec outside [-90, +90] degrees.
         */
        fun parsePreciseCoordinatesResponse(response: String): Pair<Double, Double>? {
            val clean = response.trim().removeSuffix("#").trim()
            val parts = clean.split(",")
            if (parts.size != 2) return null
            val raHex = parts[0].trim()
            val decHex = parts[1].trim()
            if (raHex.length != decHex.length) return null
            if (raHex.length != 4 && raHex.length != 8) return null
            val hexRegex = Regex("^[0-9A-Fa-f]+$")
            if (!hexRegex.matches(raHex) || !hexRegex.matches(decHex)) return null

            val raRaw = raHex.toLongOrNull(16) ?: return null
            val decRaw = decHex.toLongOrNull(16) ?: return null
            val fullScale = if (raHex.length == 4) 65536.0 else 4294967296.0

            val raHours = ((raRaw.toDouble() / fullScale) * 24.0) % 24.0
            var decDeg = (decRaw.toDouble() / fullScale) * 360.0
            if (decDeg > 180.0) decDeg -= 360.0
            if (!raHours.isFinite() || !decDeg.isFinite()) return null
            if (decDeg < -90.001 || decDeg > 90.001) return null
            return Pair(raHours, decDeg.coerceIn(-90.0, 90.0))
        }
    }

    interface NexStarTransport {
        /** Writes bytes; returns actual bytes written (must equal bytes.size for success) or <0 on error. */
        fun write(bytes: ByteArray, timeoutMs: Int): Int
        /** Reads available chunk into buffer; returns bytes read (>0), 0 on timeout/no data, or <0 on EOF/error. */
        fun read(buffer: ByteArray, timeoutMs: Int): Int
    }

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val transportLock = Any()

    internal var injectedTransport: NexStarTransport? = null
    internal var slewPollDelayMs: Long = 1000L
    internal var maxSlewPollAttempts: Int = 90
    internal var responseTimeoutMs: Long = 1200L

    private val _telemetry = MutableStateFlow(NexStarTelemetry())
    val telemetry: StateFlow<NexStarTelemetry> = _telemetry.asStateFlow()

    internal fun attachMockHardwareForTest(
        transport: NexStarTransport,
        mode: NexStarConnectionMode = NexStarConnectionMode.USB_SERIAL,
        initialTrackingMode: NexStarTrackingMode = NexStarTrackingMode.OFF,
        initialSlewing: Boolean = false
    ) {
        injectedTransport = transport
        slewPollDelayMs = 0L
        responseTimeoutMs = 200L
        _telemetry.value = _telemetry.value.copy(
            isConnected = true,
            connectionMode = mode,
            trackingMode = initialTrackingMode,
            trackingModeConfirmed = false,
            isSlewing = initialSlewing,
            emergencyStopConfirmed = false,
            lastSlewStatus = "IDLE"
        )
    }

    @Volatile private var activeUsbDeviceName: String? = null
    private var usbConnection: UsbDeviceConnection? = null
    private var usbEndpointOut: UsbEndpoint? = null
    private var usbEndpointIn: UsbEndpoint? = null

    private var wifiSocket: Socket? = null
    private var wifiOutputStream: OutputStream? = null
    private var wifiInputStream: InputStream? = null

    private var pollingJob: Job? = null
    private var slewJob: Job? = null

    private val usbReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            when (action) {
                ACTION_USB_PERMISSION -> {
                    val device: UsbDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                    }
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    if (granted && device != null) {
                        addLog("✓ Permisiune USB aprobată pentru ${device.deviceName}! Conectare NexStar+...")
                        connectUsbOtg()
                    }
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    @Suppress("DEPRECATION")
                    val detached = intent.getParcelableExtra<UsbDevice>(UsbManager.EXTRA_DEVICE)
                    if (_telemetry.value.connectionMode == NexStarConnectionMode.USB_SERIAL &&
                        detached?.deviceName != null && detached.deviceName == activeUsbDeviceName) {
                        pollingJob?.cancel()
                        slewJob?.cancel()
                        disconnect()
                        val alertMessage = "ALERTA HARDWARE: Cablul USB NexStar+ s-a deconectat. Oprirea mecanică nu este confirmată; folosește telecomanda fizică dacă montura se mișcă."
                        addLog(alertMessage)
                        triggerUsbDetachedNotification()
                    }
                }
            }
        }
    }

    init {
        createNotificationChannel()
        try {
            val filter = android.content.IntentFilter().apply {
                addAction(ACTION_USB_PERMISSION)
                addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
                addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            }
            ContextCompat.registerReceiver(
                context,
                usbReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
        } catch (_: Exception) {}
    }

    private fun createNotificationChannel(strings: Context = localizedAppContext(context)) {
        val name = strings.getString(R.string.notif_mount_channel)
        val descriptionText = strings.getString(R.string.notif_mount_channel_description)
        val importance = NotificationManager.IMPORTANCE_HIGH
        val channel = NotificationChannel(USB_NOTIFICATION_CHANNEL_ID, name, importance).apply {
            description = descriptionText
            enableVibration(true)
        }
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        notificationManager?.createNotificationChannel(channel)
    }

    private fun triggerUsbDetachedNotification() {
        try {
            val strings = localizedAppContext(context)
            createNotificationChannel(strings)
            val title = strings.getString(R.string.notif_usb_detached_title)
            val desc = strings.getString(R.string.notif_usb_detached_desc)

            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val builder = NotificationCompat.Builder(context, USB_NOTIFICATION_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_notify_error)
                .setContentTitle(title)
                .setContentText(desc)
                .setStyle(NotificationCompat.BigTextStyle().bigText(desc))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)

            val notificationManager = NotificationManagerCompat.from(context)
            notificationManager.notify(USB_DISCONNECT_NOTIFICATION_ID, builder.build())
        } catch (_: SecurityException) {
            // Android 13+ permission POST_NOTIFICATIONS may not be granted by user yet
        } catch (_: Exception) {}
    }

    // -------------------------------------------------------------
    // Connection Management
    // -------------------------------------------------------------

    fun connectSimulation() {
        disconnect()
        addLog("Conectat la Simulatorul Celestron NexStar 6SE (Protocol NexStar+ simulat).")
        _telemetry.value = _telemetry.value.copy(
            isConnected = true,
            connectionMode = NexStarConnectionMode.SIMULATION,
            mountModel = "Celestron NexStar 6SE (Sim)",
            firmwareVersion = "NexStar+ v5.35.3175 [SIM]",
            isAligned = true,
            isAlignmentVerified = true,
            isSlewing = false,
            trackingMode = NexStarTrackingMode.ALT_AZ,
            trackingModeConfirmed = true,
            lastSlewStatus = "SIM_READY",
            trackRate = NexStarTrackRate.SIDEREAL
        )
        startTelemetryPolling()
    }

    fun connectUsbOtg(): Boolean {
        disconnect()
        val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
        val deviceList = usbManager.deviceList

        if (deviceList.isEmpty()) {
            addLog("Niciun dispozitiv USB detectat. Asigură-te că adaptorul USB-OTG este introdus la baza telecomenzii NexStar+ și opțiunea OTG este activată în telefon.")
            return false
        }

        // Detect if USB Hub is present
        val hasHub = deviceList.values.any { it.deviceClass == UsbConstants.USB_CLASS_HUB }
        if (hasHub) {
            addLog("Info: Detectat USB Hub. Se filtrează dispozitivul serial al telecomenzii NexStar+...")
        }

        // Find genuine UART/Serial device, skipping Hub ICs
        val device = deviceList.values.firstOrNull { dev ->
            val vid = dev.vendorId
            val isKnownUart = vid == 0x0403 || vid == 0x10C4 || vid == 0x1A86 || vid == 0x067B || vid == 0x03EB
            val isNotHub = dev.deviceClass != UsbConstants.USB_CLASS_HUB
            val hasSerialInterface = (0 until dev.interfaceCount).any { idx ->
                val iface = dev.getInterface(idx)
                iface.interfaceClass == UsbConstants.USB_CLASS_COMM ||
                iface.interfaceClass == UsbConstants.USB_CLASS_CDC_DATA ||
                iface.interfaceClass == UsbConstants.USB_CLASS_VENDOR_SPEC
            }
            isNotHub && (isKnownUart || hasSerialInterface)
        } ?: deviceList.values.firstOrNull { it.deviceClass != UsbConstants.USB_CLASS_HUB }

        if (device == null) {
            addLog("Eroare USB: A fost detectat doar un Hub USB. Conectează un cablu direct USB-OTG între telefon și telecomanda NexStar+, fără hub!")
            return false
        }

        // Request runtime permission if needed
        if (!usbManager.hasPermission(device)) {
            addLog("Solicitare permisiune USB Android pentru ${device.deviceName} (VID: 0x${Integer.toHexString(device.vendorId)}). Apasă 'Permite' pe ecran!")
            try {
                val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val permissionIntent = PendingIntent.getBroadcast(
                    context,
                    0,
                    Intent(ACTION_USB_PERMISSION).setPackage(context.packageName),
                    flags
                )
                usbManager.requestPermission(device, permissionIntent)
            } catch (e: Exception) {
                addLog("Eroare cerere permisiune USB: ${e.message}")
            }
            return false
        }

        addLog("Dispozitiv USB detectat: ${device.deviceName} (VID: 0x${Integer.toHexString(device.vendorId)} PID: 0x${Integer.toHexString(device.productId)}).")

        try {
            val connection = usbManager.openDevice(device) ?: run {
                addLog("Permisiune USB refuzată sau conexiune fizică eșuată.")
                return false
            }

            var epOut: UsbEndpoint? = null
            var epIn: UsbEndpoint? = null
            var claimed = false

            for (i in 0 until device.interfaceCount) {
                val usbInterface = device.getInterface(i)
                if (connection.claimInterface(usbInterface, true)) {
                    for (j in 0 until usbInterface.endpointCount) {
                        val ep = usbInterface.getEndpoint(j)
                        if (ep.direction == UsbConstants.USB_DIR_OUT && epOut == null) epOut = ep
                        if (ep.direction == UsbConstants.USB_DIR_IN && epIn == null) epIn = ep
                    }
                    if (epOut != null) {
                        claimed = true
                        break
                    }
                }
            }

            if (!claimed || epOut == null) {
                connection.close()
                addLog("Eroare: Nu s-a putut aloca interfața serială NexStar+ (lipsește canalul OUT de date).")
                return false
            }

            usbConnection = connection
            activeUsbDeviceName = device.deviceName
            usbEndpointOut = epOut
            usbEndpointIn = epIn

            // Configure Hardware UART chip parameters (Baud 9600, 8N1)
            val chip = configureSerialUart(connection, device.vendorId, device.productId)
            addLog("NexStar+ UART Serial configurat: $chip @ 9600 bps, 8N1.")
            addLog("Important: Telecomanda NexStar+ trebuie să fie inițializată și aliniată la cer (SkyAlign / 2-Star Align) pentru ca comenzile GoTo să fie executate de motoare.")

            _telemetry.value = _telemetry.value.copy(
                isConnected = true,
                connectionMode = NexStarConnectionMode.USB_SERIAL,
                mountModel = "Celestron NexStar 6SE",
                isAligned = false,
                isAlignmentVerified = false,
                trackingMode = NexStarTrackingMode.OFF,
                trackingModeConfirmed = false,
                lastSlewStatus = "CONNECTED_UNVERIFIED"
            )

            // Query hardware firmware version, alignment ('J'), and tracking mode ('t')
            queryHandControllerVersion()
            startTelemetryPolling()
            return true
        } catch (e: Exception) {
            addLog("Eroare la deschiderea portului serial NexStar: ${e.message}")
            return false
        }
    }

    fun connectWifi(ip: String = "192.168.4.1", port: Int = 4030) {
        disconnect()
        scope.launch {
            try {
                addLog("Conectare WiFi la modulul SkyPortal la $ip:$port...")
                val socket = Socket()
                socket.connect(InetSocketAddress(ip, port), 4000)
                socket.soTimeout = 2000

                wifiSocket = socket
                wifiOutputStream = socket.getOutputStream()
                wifiInputStream = socket.getInputStream()

                addLog("Conexiune TCP stabilită cu succes pe portul NexStar $port.")
                _telemetry.value = _telemetry.value.copy(
                    isConnected = true,
                    connectionMode = NexStarConnectionMode.WIFI_SKYPORTAL,
                    mountModel = "Celestron NexStar 6SE (WiFi)",
                    isAligned = false,
                    isAlignmentVerified = false,
                    trackingMode = NexStarTrackingMode.OFF,
                    trackingModeConfirmed = false,
                    lastSlewStatus = "CONNECTED_UNVERIFIED"
                )

                queryHandControllerVersion()
                startTelemetryPolling()
            } catch (e: Exception) {
                addLog("Eroare conexiune WiFi SkyPortal: ${e.message}")
            }
        }
    }

    fun disconnect() {
        pollingJob?.cancel()
        slewJob?.cancel()

        try {
            usbConnection?.close()
            wifiSocket?.close()
        } catch (_: Exception) {}

        usbConnection = null
        activeUsbDeviceName = null
        usbEndpointOut = null
        usbEndpointIn = null
        wifiSocket = null
        wifiOutputStream = null
        wifiInputStream = null

        _telemetry.value = _telemetry.value.copy(
            isConnected = false,
            connectionMode = NexStarConnectionMode.DISCONNECTED,
            mountModel = "Celestron NexStar 6SE (Neconectat)",
            firmwareVersion = "Neinterogat",
            isAligned = false,
            isAlignmentVerified = false,
            trackingModeConfirmed = false,
            emergencyStopConfirmed = false,
            lastSlewStatus = "DISCONNECTED_MOVEMENT_UNKNOWN",
            isSlewing = false,
            trackingMode = NexStarTrackingMode.OFF,
            currentRaHours = 0.0,
            currentDecDegrees = 0.0,
            currentRaFormatted = "N/A",
            currentDecFormatted = "N/A",
            lastCommandTx = "DISCONNECTED"
        )
        addLog("Conexiune NexStar întreruptă.")
    }

    // -------------------------------------------------------------
    // Core NexStar Protocol Commands
    // -------------------------------------------------------------

    /**
     * Slew to celestial coordinates using Celestron NexStar precise 32-bit hex protocol.
     * Official NexStar Serial Protocol v1.2: 'r<RA_HEX8>,<DEC_HEX8>' (32-bit scaled by 2^32, low byte 00).
     */
    fun slewToCoordinatesPrecise(raHours: Double, decDegrees: Double, targetName: String = "Deep-Sky Target") {
        if (!_telemetry.value.isConnected) {
            addLog("Eroare: Montura NexStar nu este conectată. Conectează USB-OTG, WiFi SkyPortal sau activează explicit Simulatorul.")
            return
        }

        if (!raHours.isFinite() || raHours < 0.0 || raHours >= 24.0 || !decDegrees.isFinite() || decDegrees !in -90.0..90.0) {
            addLog("Coordonate NexStar invalide; comanda nu a fost transmisă.")
            return
        }
        val normRa = raHours
        val clampedDec = decDegrees
        val raHex = formatRaToHex32(normRa)
        val decHex = formatDecToHex32(clampedDec)
        val command = "r$raHex,$decHex"

        addLog("Trimitere GoTo precis NexStar (32-bit) către '$targetName' (RA: ${formatHoursToRa(normRa)}, Dec: ${formatDegToDec(clampedDec)}) -> Comandă: $command")
        slewJob?.cancel()

        _telemetry.value = _telemetry.value.copy(
            isSlewing = true,
            targetName = targetName,
            targetRaHours = normRa,
            targetDecDegrees = clampedDec,
            lastCommandTx = command
        )

        if (_telemetry.value.connectionMode == NexStarConnectionMode.SIMULATION) {
            // Simulation-only smooth propagation
            slewJob = scope.launch {
                val startRa = _telemetry.value.currentRaHours
                val startDec = _telemetry.value.currentDecDegrees
                var deltaRa = (normRa - startRa) % 24.0
                if (deltaRa > 12.0) deltaRa -= 24.0
                if (deltaRa < -12.0) deltaRa += 24.0
                val deltaDec = clampedDec - startDec

                val steps = 25
                for (i in 1..steps) {
                    delay(75)
                    val t = i.toDouble() / steps
                    val ease = t * t * (3.0 - 2.0 * t)
                    val curRa = ((startRa + deltaRa * ease) % 24.0 + 24.0) % 24.0
                    val curDec = (startDec + deltaDec * ease).coerceIn(-90.0, 90.0)
                    _telemetry.value = _telemetry.value.copy(
                        currentRaHours = curRa,
                        currentDecDegrees = curDec,
                        currentRaFormatted = formatHoursToRa(curRa),
                        currentDecFormatted = formatDegToDec(curDec)
                    )
                }
                _telemetry.value = _telemetry.value.copy(
                    isSlewing = false,
                    currentRaHours = normRa,
                    currentDecDegrees = clampedDec,
                    currentRaFormatted = formatHoursToRa(normRa),
                    currentDecFormatted = formatDegToDec(clampedDec),
                    pointingErrorArcmin = 0.0
                )
                addLog("✓ [SIMULARE] Montură centrată pe '$targetName'.")
            }
        } else {
            // Real hardware: poll 'L' ('1' = slewing, '0' = complete; null/malformed = comm error, NEVER complete)
            slewJob = scope.launch {
                if (sendCommandWithResponse(command)?.trim() != "#") {
                    _telemetry.value = _telemetry.value.copy(
                        pointingErrorArcmin = Double.NaN,
                        lastSlewStatus = "GOTO_UNCONFIRMED"
                    )
                    addLog("GoTo fără confirmare; mișcarea fizică rămâne necunoscută.")
                    return@launch
                }
                executeHardwareSlewMonitoringLoop(normRa, clampedDec, targetName)
            }
        }
    }

    /**
     * SYN-299, SYN-300, SYN-301: Deterministic hardware GoTo monitoring loop with explicit
     * '0#' completion check, fresh post-GoTo coordinate validation, comm-error abort, and timeout.
     */
    internal suspend fun executeHardwareSlewMonitoringLoop(
        normRa: Double,
        clampedDec: Double,
        targetName: String
    ) {
        var completedConfirmed = false
        var consecutiveCommErrors = 0
        for (attempt in 1..maxSlewPollAttempts) {
            if (slewPollDelayMs > 0L) delay(slewPollDelayMs)
            val gotoResp = sendCommandWithResponse("L")?.trim()
            when {
                gotoResp == "0#" -> {
                    // Require fresh coordinate reading AFTER hardware confirms completion
                    val freshCoordResp = queryHardwarePreciseCoords()
                    val freshParsed = freshCoordResp != null && parsePreciseCoordinates(freshCoordResp)
                    val cur = _telemetry.value
                    val realErrArcmin = if (freshParsed) {
                        val raErrArcmin = abs(shortestRaDiffHours(cur.currentRaHours, normRa)) * 15.0 * 60.0 * cos(Math.toRadians(clampedDec))
                        val decErrArcmin = abs(cur.currentDecDegrees - clampedDec) * 60.0
                        hypot(raErrArcmin, decErrArcmin)
                    } else {
                        Double.NaN
                    }
                    _telemetry.value = cur.copy(
                        isSlewing = false,
                        pointingErrorArcmin = realErrArcmin,
                        lastSlewStatus = if (freshParsed) "COMPLETED_VERIFIED" else "COMPLETED_TELEMETRY_STALE"
                    )
                    val errText = if (realErrArcmin.isFinite()) {
                        "rezidual măsurat: ${String.format(Locale.US, "%.2f", realErrArcmin)} arcmin"
                    } else {
                        "telemetrie post-GoTo indisponibilă (eroare necalculabilă)"
                    }
                    addLog("✓ Hardware NexStar a confirmat finalizarea GoTo către '$targetName' ($errText).")
                    completedConfirmed = true
                    break
                }
                gotoResp == "1#" -> {
                    consecutiveCommErrors = 0
                    val coordResp = queryHardwarePreciseCoords()
                    if (coordResp != null) {
                        parsePreciseCoordinates(coordResp)
                    }
                }
                else -> {
                    consecutiveCommErrors++
                    addLog("⚠️ Răspuns invalid/lipsă la interogarea GoTo 'L' (încercare $attempt, erori consecutive: $consecutiveCommErrors).")
                    if (consecutiveCommErrors >= 5) {
                        _telemetry.value = _telemetry.value.copy(
                            isSlewing = false,
                            pointingErrorArcmin = Double.NaN,
                            lastSlewStatus = "COMM_ERROR"
                        )
                        addLog("✗ GoTo întrerupt din monitorizare: pierdere comunicare cu telecomanda NexStar ('L' fără răspuns valid).")
                        return
                    }
                }
            }
        }
        if (!completedConfirmed) {
            _telemetry.value = _telemetry.value.copy(
                isSlewing = false,
                pointingErrorArcmin = Double.NaN,
                lastSlewStatus = "TIMEOUT"
            )
            addLog("⚠️ TIMEOUT monitorizare GoTo către '$targetName' după ${maxSlewPollAttempts} încercări: montura nu a confirmat starea '0#'.")
        }
    }

    /**
     * Synchronizes NexStar coordinates on a nearby bright reference star ('s' precise 32-bit sync command).
     */
    fun syncCoordinates(raHours: Double, decDegrees: Double, starName: String = "Reference Star") {
        if (!_telemetry.value.isConnected) {
            addLog("Eroare: Montura NexStar nu este conectată. Sincronizarea necesită o conexiune activă.")
            return
        }
        if (!raHours.isFinite() || raHours < 0.0 || raHours >= 24.0 || !decDegrees.isFinite() || decDegrees !in -90.0..90.0) {
            addLog("Coordonate NexStar invalide; comanda nu a fost transmisă.")
            return
        }
        val normRa = raHours
        val clampedDec = decDegrees
        val raHex = formatRaToHex32(normRa)
        val decHex = formatDecToHex32(clampedDec)
        val command = "s$raHex,$decHex"

        addLog("Sincronizare calibrare cer (NexStar Star Sync 32-bit) pe '$starName' -> Comandă: $command")
        sendRawNexStarCommand(command)

        if (_telemetry.value.connectionMode == NexStarConnectionMode.SIMULATION) {
            _telemetry.value = _telemetry.value.copy(
                currentRaHours = normRa,
                currentDecDegrees = clampedDec,
                currentRaFormatted = formatHoursToRa(normRa),
                currentDecFormatted = formatDegToDec(clampedDec),
                pointingErrorArcmin = 0.0,
                lastCommandTx = command
            )
        } else {
            _telemetry.value = _telemetry.value.copy(lastCommandTx = command)
        }
        addLog("Comandă Star Sync transmisă pentru '$starName'.")
    }

    /**
     * Sets mount tracking mode (Alt-Az, Equatorial North with wedge, or Off).
     * Command: 'T' followed by binary mode byte; verifies '#' ACK on real hardware.
     */
    fun setTrackingMode(mode: NexStarTrackingMode) {
        if (!_telemetry.value.isConnected) {
            addLog("Eroare: Montura NexStar nu este conectată.")
            return
        }
        val isSim = _telemetry.value.connectionMode == NexStarConnectionMode.SIMULATION
        if (isSim) {
            _telemetry.value = _telemetry.value.copy(
                trackingMode = mode,
                trackingModeConfirmed = true,
                lastCommandTx = "T 0x0${mode.code}"
            )
            addLog("[SIMULARE] Mod urmărire comutat pe: ${mode.label}")
            return
        }
        scope.launch { setTrackingModeHardwareAndAwait(mode) }
    }

    internal fun setTrackingModeHardwareAndAwait(mode: NexStarTrackingMode): Boolean {
        val bytes = byteArrayOf('T'.code.toByte(), mode.code)
        _telemetry.value = _telemetry.value.copy(
            trackingModeConfirmed = false,
            lastCommandTx = "T 0x0${mode.code}"
        )
        val resp = sendBytesWithResponse(bytes)
        val confirmed = resp?.trim() == "#"
        if (confirmed) {
            _telemetry.value = _telemetry.value.copy(
                trackingMode = mode,
                trackingModeConfirmed = true,
                lastResponseRx = resp ?: "#"
            )
            addLog("✓ Mod urmărire confirmat de NexStar ('#'): ${mode.label}")
        } else {
            _telemetry.value = _telemetry.value.copy(trackingModeConfirmed = false)
            addLog("⚠️ Mod urmărire ${mode.label} NECONFIRMAT de telecomanda NexStar (lipsă ACK '#').")
        }
        return confirmed
    }

    /**
     * Selects track rate: Sidereal (DSOs & stars), Solar, or Lunar.
     */
    fun setTrackRate(rate: NexStarTrackRate) {
        if (!_telemetry.value.isConnected) {
            addLog("Rată de urmărire salvată local (${rate.label}); conectează montura și selectează rata pe telecomanda NexStar.")
            _telemetry.value = _telemetry.value.copy(trackRate = rate)
            return
        }
        _telemetry.value = _telemetry.value.copy(trackRate = rate)
        addLog("Rată de urmărire profil local: ${rate.label} (protocolul serial standard NexStar comandă modul prin 'T'; rata siderală/solară/lunară se confirmă din telecomandă).")
    }

    /**
     * Emergency Stop: Cancels any active GoTo slew immediately ('M' command) and checks '#' ACK.
     */
    fun emergencyStop() {
        slewJob?.cancel()
        val isSim = _telemetry.value.connectionMode == NexStarConnectionMode.SIMULATION
        if (isSim) {
            _telemetry.value = _telemetry.value.copy(
                isSlewing = false,
                emergencyStopConfirmed = true,
                lastSlewStatus = "HALTED_SIM",
                lastCommandTx = "M (CANCEL_SLEW)"
            )
            addLog("⚠️ [SIMULARE] Oprire de urgență 'M' confirmată.")
            return
        }
        scope.launch { emergencyStopHardwareAndAwait() }
    }

    internal fun emergencyStopHardwareAndAwait(): Boolean = synchronized(transportLock) {
        _telemetry.value = _telemetry.value.copy(
            emergencyStopConfirmed = false,
            lastCommandTx = "M (CANCEL_SLEW)"
        )
        val cancelAck = sendCommandWithResponse("M")?.trim() == "#"
        val status = if (cancelAck) sendCommandWithResponse("L")?.trim() else null
        val confirmed = status == "0#"
        _telemetry.value = _telemetry.value.copy(
            isSlewing = when (status) { "0#" -> false; "1#" -> true; else -> _telemetry.value.isSlewing },
            emergencyStopConfirmed = confirmed,
            lastSlewStatus = if (confirmed) "HALTED_CONFIRMED" else "HALT_UNCONFIRMED",
            lastResponseRx = status ?: "NO_GOTO_READBACK"
        )
        if (confirmed) {
            addLog("NexStar raportează că nu există GoTo activ după anulare; trackingul și oprirea mecanică nu sunt confirmate.")
        } else {
            addLog("Oprirea GoTo nu este verificată. Folosește telecomanda fizică dacă montura se mișcă.")
        }
        confirmed
    }

    /**
     * Pulse Guide for autoguiding / fine centering.
     * Uses pass-through variable rate slew commands.
     */
    fun pulseGuide(direction: NexStarGuideDirection, rateMultiplier: Int = 1) {
        if (!_telemetry.value.isConnected) {
            addLog("Eroare: Montura NexStar nu este conectată. Ghidajul necesită o conexiune activă.")
            return
        }
        if (rateMultiplier !in 1..9) {
            addLog("Rată de ghidaj invalidă; comanda nu a fost transmisă.")
            return
        }
        slewJob?.cancel()
        val axis: Byte = when (direction) {
            NexStarGuideDirection.NORTH, NexStarGuideDirection.SOUTH -> 17
            NexStarGuideDirection.EAST, NexStarGuideDirection.WEST -> 16
        }
        val dirCmd: Byte = when (direction) {
            NexStarGuideDirection.NORTH, NexStarGuideDirection.EAST -> 36
            NexStarGuideDirection.SOUTH, NexStarGuideDirection.WEST -> 37
        }
        val rateByte = rateMultiplier.coerceIn(1, 9).toByte()
        scope.launch {
            sendRawNexStarBytes(byteArrayOf('P'.code.toByte(), 3, axis, dirCmd, rateByte, 0, 0, 0), "PulseStart ${direction.name}")
            delay(250)
            sendRawNexStarBytes(byteArrayOf('P'.code.toByte(), 3, axis, 36, 0, 0, 0, 0), "PulseStop ${direction.name}")
        }

        val deltaArcsec = 30.0 * rateMultiplier.coerceAtLeast(1)
        if (_telemetry.value.connectionMode == NexStarConnectionMode.SIMULATION) {
            val rawRa = _telemetry.value.currentRaHours + when (direction) {
                NexStarGuideDirection.EAST -> (deltaArcsec / 3600.0) / 15.0
                NexStarGuideDirection.WEST -> -(deltaArcsec / 3600.0) / 15.0
                else -> 0.0
            }
            val curRa = ((rawRa % 24.0) + 24.0) % 24.0
            val curDec = (_telemetry.value.currentDecDegrees + when (direction) {
                NexStarGuideDirection.NORTH -> (deltaArcsec / 3600.0)
                NexStarGuideDirection.SOUTH -> -(deltaArcsec / 3600.0)
                else -> 0.0
            }).coerceIn(-90.0, 90.0)

            _telemetry.value = _telemetry.value.copy(
                currentRaHours = curRa,
                currentDecDegrees = curDec,
                currentRaFormatted = formatHoursToRa(curRa),
                currentDecFormatted = formatDegToDec(curDec),
                lastCommandTx = "PULSE_${direction.name}"
            )
        } else {
            _telemetry.value = _telemetry.value.copy(lastCommandTx = "PULSE_${direction.name}")
        }
        addLog("Puls fin de ghidaj pe axa ${direction.name} (rată $rateMultiplier)")
    }

    // -------------------------------------------------------------
    // Hardware Polling & Background Telemetry
    // -------------------------------------------------------------

    private fun startTelemetryPolling() {
        pollingJob?.cancel()
        pollingJob = scope.launch {
            while (isActive && _telemetry.value.isConnected) {
                delay(1000)
                if (!_telemetry.value.isSlewing) {
                    if (_telemetry.value.connectionMode == NexStarConnectionMode.SIMULATION) {
                        if (_telemetry.value.trackingMode == NexStarTrackingMode.OFF) {
                            // Earth sidereal rotation: 1.00273790935 seconds of RA per solar second = 1.0027379 / 3600 hours/sec
                            val siderealDriftHours = 1.00273790935 / 3600.0
                            val newRa = (_telemetry.value.currentRaHours + siderealDriftHours) % 24.0
                            _telemetry.value = _telemetry.value.copy(
                                currentRaHours = newRa,
                                currentRaFormatted = formatHoursToRa(newRa)
                            )
                        }
                    } else {
                        // Real hardware: query precise 32-bit coordinates with 'e' command
                        val response = queryHardwarePreciseCoords()
                        if (response != null) {
                            parsePreciseCoordinates(response)
                        }
                    }
                }
            }
        }
    }

    private fun queryHandControllerVersion() {
        scope.launch {
            val resp = sendCommandWithResponse("V")
            if (resp != null && resp.length >= 2) {
                val major = resp[0].code
                val minor = resp[1].code
                _telemetry.value = _telemetry.value.copy(
                    firmwareVersion = "NexStar+ v$major.$minor"
                )
                addLog("Firmware telecomandă NexStar+ detectat: v$major.$minor")
            }
            // Query alignment complete ('J' -> 0x01 aligned, 0x00 not aligned)
            val alignResp = sendCommandWithResponse("J")
            if (alignResp != null && alignResp.isNotEmpty()) {
                val aligned = alignResp[0].code == 1
                _telemetry.value = _telemetry.value.copy(
                    isAligned = aligned,
                    isAlignmentVerified = true
                )
                addLog("Aliniere NexStar ('J'): ${if (aligned) "CONFIRMATĂ" else "NEALINIATĂ"}.")
            }
            // Query tracking mode ('t' -> 0..3)
            val trackResp = sendCommandWithResponse("t")
            if (trackResp != null && trackResp.isNotEmpty()) {
                val codeByte = trackResp[0].code.toByte()
                val detected = NexStarTrackingMode.entries.firstOrNull { it.code == codeByte }
                if (detected != null) {
                    _telemetry.value = _telemetry.value.copy(
                        trackingMode = detected,
                        trackingModeConfirmed = true
                    )
                    addLog("Mod tracking raportat de NexStar ('t'): ${detected.label}")
                }
            }
        }
    }

    private fun queryHardwarePreciseCoords(): String? {
        return sendCommandWithResponse("e")
    }

    /**
     * Parses NexStar 'e' precise coordinate response (8-char unsigned 32-bit hex per axis,
     * scaled by 2^32 = 4294967296.0 per Celestron NexStar Protocol Specification).
     * Returns true only when a strictly valid coordinate pair is parsed.
     */
    private fun parsePreciseCoordinates(response: String): Boolean {
        val parsed = parsePreciseCoordinatesResponse(response) ?: return false
        val (raHours, decDeg) = parsed
        _telemetry.value = _telemetry.value.copy(
            currentRaHours = raHours,
            currentDecDegrees = decDeg,
            currentRaFormatted = formatHoursToRa(raHours),
            currentDecFormatted = formatDegToDec(decDeg),
            lastResponseRx = response
        )
        return true
    }

    // -------------------------------------------------------------
    // Serial / TCP Low-Level Transmission
    // -------------------------------------------------------------

    private fun sendRawNexStarCommand(command: String) {
        scope.launch {
            sendRawNexStarBytes(command.toByteArray(Charsets.US_ASCII), command)
        }
    }

    internal fun sendRawNexStarBytes(bytes: ByteArray, desc: String): Boolean = synchronized(transportLock) {
        return try {
            val mock = injectedTransport
            if (mock != null) {
                val written = mock.write(bytes, 500)
                if (written != bytes.size) {
                    addLog("⚠️ Scriere transport incompletă pentru '$desc': trimiși $written/${bytes.size} octeți.")
                    return false
                }
                return true
            }
            if (_telemetry.value.connectionMode == NexStarConnectionMode.WIFI_SKYPORTAL) {
                val os = wifiOutputStream ?: return false
                os.write(bytes)
                os.flush()
                true
            } else if (_telemetry.value.connectionMode == NexStarConnectionMode.USB_SERIAL) {
                val conn = usbConnection
                val ep = usbEndpointOut
                if (conn != null && ep != null) {
                    val written = conn.bulkTransfer(ep, bytes, bytes.size, 500)
                    if (written != bytes.size) {
                        addLog("⚠️ Scriere USB incompletă pentru '$desc': trimiși $written/${bytes.size} octeți.")
                        false
                    } else {
                        true
                    }
                } else {
                    false
                }
            } else {
                _telemetry.value.connectionMode == NexStarConnectionMode.SIMULATION
            }
        } catch (e: Exception) {
            addLog("Eroare transmitere comandă '$desc': ${e.message}")
            false
        }
    }

    internal fun sendCommandWithResponse(command: String): String? {
        return sendBytesWithResponse(command.toByteArray(Charsets.US_ASCII))
    }

    /**
     * SYN-305 & SYN-306: Serialized transaction that verifies complete byte write and strictly
     * assembles fragmented chunks until the protocol '#' terminator is received (rejects unframed partials).
     */
    internal fun sendBytesWithResponse(bytes: ByteArray, timeoutMs: Long = responseTimeoutMs): String? = synchronized(transportLock) {
        return try {
            val deadline = System.currentTimeMillis() + timeoutMs
            val mock = injectedTransport
            if (mock != null) {
                val written = mock.write(bytes, 500)
                if (written != bytes.size) {
                    addLog("⚠️ Scriere transport eșuată/incompletă ($written/${bytes.size} octeți).")
                    return null
                }
                val acc = StringBuilder()
                val inBuffer = ByteArray(64)
                while (System.currentTimeMillis() < deadline) {
                    val remaining = (deadline - System.currentTimeMillis()).toInt().coerceIn(10, 500)
                    val read = mock.read(inBuffer, remaining)
                    if (read < 0) break
                    if (read > 0) {
                        acc.append(String(inBuffer, 0, read, Charsets.US_ASCII))
                        val termIdx = acc.indexOf('#')
                        if (termIdx >= 0) {
                            return acc.substring(0, termIdx + 1)
                        }
                    } else {
                        break
                    }
                }
                return null
            }
            if (_telemetry.value.connectionMode == NexStarConnectionMode.WIFI_SKYPORTAL) {
                val os = wifiOutputStream ?: return null
                val ins = wifiInputStream ?: return null
                os.write(bytes)
                os.flush()

                val acc = StringBuilder()
                val buffer = ByteArray(64)
                while (System.currentTimeMillis() < deadline) {
                    val read = ins.read(buffer)
                    if (read <= 0) break
                    acc.append(String(buffer, 0, read, Charsets.US_ASCII))
                    val termIdx = acc.indexOf('#')
                    if (termIdx >= 0) return acc.substring(0, termIdx + 1)
                }
                null
            } else if (_telemetry.value.connectionMode == NexStarConnectionMode.USB_SERIAL) {
                val conn = usbConnection ?: return null
                val epOut = usbEndpointOut ?: return null
                val epIn = usbEndpointIn ?: return null

                val written = conn.bulkTransfer(epOut, bytes, bytes.size, 500)
                if (written != bytes.size) {
                    addLog("⚠️ Scriere USB eșuată/incompletă ($written/${bytes.size} octeți).")
                    return null
                }
                val acc = StringBuilder()
                val inBuffer = ByteArray(64)
                while (System.currentTimeMillis() < deadline) {
                    val remaining = (deadline - System.currentTimeMillis()).toInt().coerceIn(50, 500)
                    val read = conn.bulkTransfer(epIn, inBuffer, inBuffer.size, remaining)
                    if (read > 0) {
                        acc.append(String(inBuffer, 0, read, Charsets.US_ASCII))
                        val termIdx = acc.indexOf('#')
                        if (termIdx >= 0) return acc.substring(0, termIdx + 1)
                    }
                }
                null
            } else if (_telemetry.value.connectionMode == NexStarConnectionMode.SIMULATION) {
                "#"
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun addLog(msg: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val list = listOf("[$time] $msg") + _telemetry.value.statusLog.take(25)
        _telemetry.value = _telemetry.value.copy(statusLog = list)
    }

    // -------------------------------------------------------------
    // Coordinate Math Helpers
    // -------------------------------------------------------------

    /**
     * Celestron NexStar precise 24-bit-in-32-bit hex encoding (8 uppercase hex chars, low byte 00).
     */
    private fun formatRaToHex32(hours: Double): String {
        val norm = ((hours % 24.0) + 24.0) % 24.0
        val counts24 = ((norm / 24.0) * 16777216.0).roundToLong().coerceIn(0L, 16777215L)
        val counts32 = counts24 shl 8
        return String.format(Locale.US, "%08X", counts32)
    }

    private fun formatDecToHex32(deg: Double): String {
        val clamped = deg.coerceIn(-90.0, 90.0)
        val norm = if (clamped < 0.0) clamped + 360.0 else clamped
        val counts24 = ((norm / 360.0) * 16777216.0).roundToLong().coerceIn(0L, 16777215L)
        val counts32 = counts24 shl 8
        return String.format(Locale.US, "%08X", counts32)
    }

    private fun shortestRaDiffHours(a: Double, b: Double): Double {
        var diff = (b - a) % 24.0
        if (diff > 12.0) diff -= 24.0
        if (diff < -12.0) diff += 24.0
        return diff
    }

    private fun decDegNormalize(deg: Double): Double {
        return deg.coerceIn(-90.0, 90.0)
    }

    private fun formatHoursToRa(hours: Double): String {
        val normHours = ((hours % 24.0) + 24.0) % 24.0
        val totalTenths = (normHours * 36000.0).roundToInt() % 864_000
        val totalSecs = totalTenths / 10
        val tenths = totalTenths % 10
        val h = totalSecs / 3600
        val m = (totalSecs % 3600) / 60
        val s = totalSecs % 60
        return String.format(Locale.US, "%02dh %02dm %02d.%1ds", h, m, s, tenths)
    }

    private fun formatDegToDec(degrees: Double): String {
        val clamped = degrees.coerceIn(-90.0, 90.0)
        val sign = if (clamped >= 0.0) "+" else "-"
        val totalArcsec = (abs(clamped) * 3600.0).roundToInt().coerceAtMost(90 * 3600)
        val d = totalArcsec / 3600
        val m = (totalArcsec % 3600) / 60
        val s = totalArcsec % 60
        return String.format(Locale.US, "%s%02d° %02d′ %02d″", sign, d, m, s)
    }

    private fun configureSerialUart(connection: UsbDeviceConnection, vendorId: Int, productId: Int): String {
        return when (vendorId) {
            0x0403 -> { // FTDI
                connection.controlTransfer(0x40, 0x00, 0, 0, null, 0, 500)
                connection.controlTransfer(0x40, 0x03, 0x4138, 0, null, 0, 500) // 9600 bps
                connection.controlTransfer(0x40, 0x04, 0x0008, 0, null, 0, 500) // 8N1
                "FTDI FT232R/FT231X"
            }
            0x10C4 -> { // Silicon Labs CP2102 (found inside many modern NexStar+ hand controllers)
                connection.controlTransfer(0x41, 0x00, 0x0001, 0, null, 0, 500)
                val baud9600 = byteArrayOf(0x80.toByte(), 0x25.toByte(), 0x00.toByte(), 0x00.toByte())
                connection.controlTransfer(0x41, 0x1E, 0, 0, baud9600, 4, 500)
                connection.controlTransfer(0x41, 0x03, 0x0800, 0, null, 0, 500)
                "Silicon Labs CP2102/CP2104"
            }
            0x1A86 -> { // CH340
                connection.controlTransfer(0x40, 0xA1, 0xC29C, 0xB834, null, 0, 500)
                connection.controlTransfer(0x40, 0x9A, 0x2518, 0x0050, null, 0, 500)
                "WCH CH340/CH341"
            }
            0x067B -> { // Prolific PL2303 (PL2303H/HX/HXD/RA/EA/TA/TB/G)
                try {
                    val buf = ByteArray(1)
                    connection.controlTransfer(0xC0, 0x01, 0x8484, 0, buf, 1, 500)
                    connection.controlTransfer(0x40, 0x01, 0x0404, 0, null, 0, 500)
                    connection.controlTransfer(0xC0, 0x01, 0x8484, 0, buf, 1, 500)
                    connection.controlTransfer(0xC0, 0x01, 0x8383, 0, buf, 1, 500)
                    connection.controlTransfer(0xC0, 0x01, 0x8484, 0, buf, 1, 500)
                    connection.controlTransfer(0x40, 0x01, 0x0404, 1, null, 0, 500)
                    connection.controlTransfer(0xC0, 0x01, 0x8484, 0, buf, 1, 500)
                    connection.controlTransfer(0xC0, 0x01, 0x8383, 0, buf, 1, 500)
                    connection.controlTransfer(0x40, 0x01, 0, 1, null, 0, 500)
                    connection.controlTransfer(0x40, 0x01, 1, 0, null, 0, 500)
                    connection.controlTransfer(0x40, 0x01, 2, 0x44, null, 0, 500)

                    val lineCoding = byteArrayOf(
                        0x80.toByte(), 0x25.toByte(), 0x00.toByte(), 0x00.toByte(),
                        0x00.toByte(), 0x00.toByte(), 0x08.toByte()
                    )
                    connection.controlTransfer(0x21, 0x20, 0, 0, lineCoding, 7, 500)

                    // Assert DTR (0x01) and RTS (0x02) -> 0x0003
                    connection.controlTransfer(0x21, 0x22, 0x0003, 0, null, 0, 500)
                    connection.controlTransfer(0x40, 0x01, 0, 0, null, 0, 500)
                } catch (e: Exception) {
                    addLog("Avertisment init PL2303: ${e.message}")
                }
                "Prolific PL2303 (Celestron Cable)"
            }
            else -> "NexStar USB CDC Interface (VID: 0x${Integer.toHexString(vendorId)})"
        }
    }
}
