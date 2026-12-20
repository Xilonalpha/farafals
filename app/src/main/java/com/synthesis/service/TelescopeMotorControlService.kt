package com.synthesis.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbManager
import android.location.Location
import android.location.LocationManager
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
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.*

enum class MountConnectionMode(val displayName: String) {
    DISCONNECTED("Neconectat"),
    USB_SERIAL_OTG("Cablu Fizic USB-OTG (FTDI/CH340/NexStar)"),
    WIFI_TCP_SOCKET("WiFi Wireless (SynScan/OnStep/Alpaca)"),
    SIMULATION_MODE("Simulator Hardware de Test (Fără Risc Mecanic)")
}

enum class MountProtocol(val displayName: String, val shortLabel: String) {
    CELESTRON_NEXSTAR("Celestron NexStar 6SE / 8SE / Evo (r/e/P#)", "Celestron NexStar"),
    MEADE_LX200("Meade LX200 / Autostar (:Sr/:Sd/:MS#)", "Meade LX200"),
    SKYWATCHER_SYNSCAN("Sky-Watcher SynScan / OnStep (HEQ5/EQ6/AZ-GTi)", "Sky-Watcher SynScan"),
    ASCOM_ALPACA("ASCOM Alpaca REST API (Port 11123)", "ASCOM Alpaca")
}

enum class SlewDirection { NORTH, SOUTH, EAST, WEST }
enum class SlewRate(val multiplier: Int, val label: String) {
    GUIDE_1X(1, "1x (Ghidaj fin)"),
    CENTER_8X(8, "8x (Centrare ocular)"),
    FIND_64X(64, "64x (Căutare)"),
    MAX_SLEW(800, "Viteza Maximă (GoTo)")
}

sealed class UsbConnectResult {
    data class Connected(val deviceName: String, val chipName: String) : UsbConnectResult()
    data class PermissionRequested(val deviceName: String) : UsbConnectResult()
    data class DeviceNotFound(val reason: String) : UsbConnectResult()
    data class OpenFailed(val reason: String) : UsbConnectResult()
}

data class MountTelemetry(
    val isConnected: Boolean = false,
    val connectionMode: MountConnectionMode = MountConnectionMode.DISCONNECTED,
    val protocol: MountProtocol = MountProtocol.CELESTRON_NEXSTAR,
    val currentRaFormatted: String = "N/A",
    val currentDecFormatted: String = "N/A",
    val currentRaHours: Double = 0.0,
    val currentDecDegrees: Double = 0.0,
    val currentAltitudeDeg: Double? = null,
    val currentAzimuthDeg: Double? = null,
    val isSlewing: Boolean = false,
    val slewProgressPercent: Int = 0,
    val isTracking: Boolean = false,
    val isParked: Boolean = false,
    val isCommandConfirmed: Boolean = false,
    val targetName: String? = null,
    val lastExecutedCommand: String = "Standby",
    val statusLog: List<String> = listOf("Controler motoare inițializat. Conectează USB-OTG, WiFi sau activează explicit Modul Simulare.")
)

@Singleton
class TelescopeMotorControlService @Inject constructor(
    @ApplicationContext private val context: Context,
    private val alpacaService: AlpacaTelescopeService = AlpacaTelescopeService()
) {
    private var alpacaHost: String? = null
    private var alpacaPort: Int = 11123
    private var alpacaDeviceNumber: Int = 0

    fun configureAlpacaEndpoint(host: String, port: Int = 11123, deviceNumber: Int = 0) {
        alpacaHost = host.trim().takeIf { it.isNotEmpty() }
        alpacaPort = port
        alpacaDeviceNumber = deviceNumber
    }

    internal fun attachAlpacaForTest(host: String, port: Int = 11123, deviceNumber: Int = 0, initialSlewing: Boolean = false, initialTracking: Boolean = false) {
        configureAlpacaEndpoint(host, port, deviceNumber)
        _telemetry.value = _telemetry.value.copy(
            isConnected = true,
            connectionMode = MountConnectionMode.WIFI_TCP_SOCKET,
            protocol = MountProtocol.ASCOM_ALPACA,
            isSlewing = initialSlewing,
            isTracking = initialTracking,
            isParked = false,
            isCommandConfirmed = false
        )
    }
    companion object {
        const val USB_NOTIFICATION_CHANNEL_ID = "synthesis_telescope_hardware_channel"
        const val USB_DISCONNECT_NOTIFICATION_ID = 4202
        const val ACTION_USB_PERMISSION = "com.synthesis.USB_PERMISSION"

        fun parseRaToHoursOrNull(raStr: String): Double? {
            return try {
                val trimmed = raStr.trim()
                if (trimmed.isEmpty()) return null
                // Reject negative signs or invalid characters
                if (!trimmed.matches(Regex("^[0-9.:\\shmsHMS]+$"))) return null
                val clean = trimmed
                    .replace(Regex("[hmsHMS:]"), " ")
                    .trim()
                if (clean.isEmpty()) return null
                val parts = clean.split(Regex("\\s+"))
                if (parts.isEmpty() || parts.size > 3) return null

                val h = parts[0].toDoubleOrNull() ?: return null
                if (!h.isFinite() || h < 0.0 || h > 24.0) return null

                val m = if (parts.size >= 2) {
                    val mv = parts[1].toDoubleOrNull() ?: return null
                    if (!mv.isFinite() || mv < 0.0 || mv >= 60.0) return null
                    if (h != floor(h)) return null
                    mv
                } else 0.0

                val s = if (parts.size == 3) {
                    val sv = parts[2].toDoubleOrNull() ?: return null
                    if (!sv.isFinite() || sv < 0.0 || sv >= 60.0) return null
                    if (m != floor(m)) return null
                    sv
                } else 0.0

                val total = h + m / 60.0 + s / 3600.0
                if (!total.isFinite() || total < 0.0 || total > 24.0) return null
                if (total == 24.0 && (m > 0.0 || s > 0.0)) return null
                total
            } catch (_: Exception) {
                null
            }
        }

        fun parseDecToDegreesOrNull(decStr: String): Double? {
            return try {
                val trimmed = decStr.trim()
                if (trimmed.isEmpty()) return null
                val sign = when {
                    trimmed.startsWith("-") -> -1.0
                    trimmed.startsWith("+") -> 1.0
                    else -> 1.0
                }
                val body = if (trimmed.startsWith("+") || trimmed.startsWith("-")) {
                    trimmed.substring(1).trim()
                } else {
                    trimmed
                }
                if (body.isEmpty()) return null
                // Reject embedded signs or alphabetic garbage
                if (!body.matches(Regex("^[0-9.:\\s°′″'\"dDmMsS]+$"))) return null
                val clean = body
                    .replace(Regex("[°′″'\"dDmMsS:]"), " ")
                    .trim()
                if (clean.isEmpty()) return null
                val parts = clean.split(Regex("\\s+"))
                if (parts.isEmpty() || parts.size > 3) return null

                val d = parts[0].toDoubleOrNull() ?: return null
                if (!d.isFinite() || d < 0.0 || d > 90.0) return null

                val m = if (parts.size >= 2) {
                    val mv = parts[1].toDoubleOrNull() ?: return null
                    if (!mv.isFinite() || mv < 0.0 || mv >= 60.0) return null
                    if (d != floor(d)) return null
                    mv
                } else 0.0

                val s = if (parts.size == 3) {
                    val sv = parts[2].toDoubleOrNull() ?: return null
                    if (!sv.isFinite() || sv < 0.0 || sv >= 60.0) return null
                    if (m != floor(m)) return null
                    sv
                } else 0.0

                val mag = d + m / 60.0 + s / 3600.0
                if (!mag.isFinite() || mag > 90.0) return null
                sign * mag
            } catch (_: Exception) {
                null
            }
        }
    }

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val _telemetry = MutableStateFlow(MountTelemetry())
    val telemetry: StateFlow<MountTelemetry> = _telemetry.asStateFlow()

    private var tcpSocket: Socket? = null
    private var tcpOutputStream: OutputStream? = null

    private var usbConnection: UsbDeviceConnection? = null
    private var usbEndpointOut: UsbEndpoint? = null
    private var usbEndpointIn: UsbEndpoint? = null
    private var readJob: Job? = null

    private var slewJob: Job? = null
    private var jogStopJob: Job? = null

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
                        addLog("✓ Permisiune USB aprobată pentru ${device.deviceName}! Conectare automată...")
                        openAndConfigureDevice(device)
                    } else {
                        addLog("⚠️ Permisiunea USB a fost refuzată de utilizator.")
                    }
                }
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    addLog("Dispozitiv USB detectat fizic. Apasă 'CABLU USB-OTG' pentru inițializare.")
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    if (_telemetry.value.connectionMode == MountConnectionMode.USB_SERIAL_OTG || usbConnection != null || _telemetry.value.isConnected) {
                        slewJob?.cancel()
                        readJob?.cancel()
                        disconnect()
                        val alertMessage = "ALERTA HARDWARE: Cablul USB al monturii a fost deconectat fizic din dispozitiv! Motoarele au fost oprite."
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

    fun connectSimulation() {
        disconnect()
        addLog("Conectat la Simulatorul Hardware de Montură Ecuatorială (Goto activ).")
        _telemetry.value = _telemetry.value.copy(
            isConnected = true,
            connectionMode = MountConnectionMode.SIMULATION_MODE,
            isParked = false,
            isTracking = true,
            lastExecutedCommand = "SIM_CONNECT_OK"
        )
    }

    fun connectUsbOtg(): UsbConnectResult {
        disconnect()
        val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
        val deviceList: Map<String, UsbDevice> = usbManager.deviceList

        if (deviceList.isEmpty()) {
            val msg = "Niciun dispozitiv USB detectat în telefon. Asigură-te că adaptorul OTG este introdus, montura este pornită și 'Conexiune OTG' este activată în Setările telefonului."
            addLog(msg)
            return UsbConnectResult.DeviceNotFound(msg)
        }

        // 1. Detect if a USB Hub is present and log a warning
        val hasHub = deviceList.values.any { it.deviceClass == UsbConstants.USB_CLASS_HUB }
        if (hasHub) {
            addLog("Info: Detectat USB Hub. Se caută adaptorul serial al monturii (Prolific/FTDI/CP210x/CH340)...")
        }

        // 2. Select the true UART serial adapter device, prioritizing Prolific PL2303, FTDI, CP210x, CH340
        val serialDevice = deviceList.values.firstOrNull { dev ->
            val vid = dev.vendorId
            val isKnownUart = vid == 0x067B || vid == 0x0403 || vid == 0x10C4 || vid == 0x1A86 || vid == 0x03EB
            val isNotHub = dev.deviceClass != UsbConstants.USB_CLASS_HUB
            val hasSerialInterface = (0 until dev.interfaceCount).any { idx ->
                val iface = dev.getInterface(idx)
                iface.interfaceClass == UsbConstants.USB_CLASS_COMM ||
                iface.interfaceClass == UsbConstants.USB_CLASS_CDC_DATA ||
                iface.interfaceClass == UsbConstants.USB_CLASS_VENDOR_SPEC
            }
            isNotHub && (isKnownUart || hasSerialInterface)
        } ?: deviceList.values.firstOrNull { it.deviceClass != UsbConstants.USB_CLASS_HUB }

        if (serialDevice == null) {
            val msg = "Eroare USB: A fost detectat doar un Hub USB, dar niciun port serial. Conectează cablul USB-OTG DIRECT între telefon și telecomandă."
            addLog(msg)
            return UsbConnectResult.DeviceNotFound(msg)
        }

        // 3. Check and request Android USB runtime permission
        if (!usbManager.hasPermission(serialDevice)) {
            addLog("Solicitare permisiune USB Android pentru ${serialDevice.deviceName} (VID: 0x${Integer.toHexString(serialDevice.vendorId).uppercase()}). Apasă 'Permite' pe dialogul de pe ecran!")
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
                usbManager.requestPermission(serialDevice, permissionIntent)
            } catch (e: Exception) {
                addLog("Eroare cerere permisiune USB: ${e.message}")
            }
            return UsbConnectResult.PermissionRequested(serialDevice.deviceName)
        }

        return openAndConfigureDevice(serialDevice)
    }

    fun openAndConfigureDevice(serialDevice: UsbDevice): UsbConnectResult {
        val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager

        addLog("Dispozitiv USB telescop: ${serialDevice.deviceName} (VID: 0x${Integer.toHexString(serialDevice.vendorId).uppercase()} PID: 0x${Integer.toHexString(serialDevice.productId).uppercase()}). Deschidere canal serial...")

        var connection: UsbDeviceConnection? = null
        try {
            connection = usbManager.openDevice(serialDevice)
        } catch (e: Exception) {
            val msg = "Eroare la deschiderea dispozitivului USB: ${e.message}"
            addLog(msg)
            return UsbConnectResult.OpenFailed(msg)
        }

        if (connection == null) {
            val msg = "Eșec la deschiderea conexiunii USB fizice. Dacă ai folosit o aplicație terminal (ex: 'Serial USB Terminal'), te rugăm să o ÎNCHIZI complet din Recente (Swipe Up) pentru a elibera portul USB."
            addLog(msg)
            return UsbConnectResult.OpenFailed(msg)
        }

        var epOut: UsbEndpoint? = null
        var epIn: UsbEndpoint? = null
        var claimed = false

        for (i in 0 until serialDevice.interfaceCount) {
            val usbIf = serialDevice.getInterface(i)
            if (connection.claimInterface(usbIf, true)) {
                for (j in 0 until usbIf.endpointCount) {
                    val ep = usbIf.getEndpoint(j)
                    if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                        if (ep.direction == UsbConstants.USB_DIR_OUT && epOut == null) epOut = ep
                        if (ep.direction == UsbConstants.USB_DIR_IN && epIn == null) epIn = ep
                    }
                }
                if (epOut != null) {
                    claimed = true
                    break
                }
            }
        }

        if (!claimed || epOut == null) {
            connection.close()
            val msg = "Eroare: Nu s-a putut aloca interfața serială USB (Lipsește canalul OUT de date). Verifică compatibilitatea cablului."
            addLog(msg)
            return UsbConnectResult.OpenFailed(msg)
        }

        usbConnection = connection
        usbEndpointOut = epOut
        usbEndpointIn = epIn

        // Configure Hardware UART chip parameters (Baud 9600, 8N1, DTR/RTS)
        val chipName = configureUsbSerialChip(connection, serialDevice.vendorId, serialDevice.productId)
        addLog("✓ Port fizic UART configurat: $chipName @ 9600 bps, 8N1.")
        addLog("Important: Verifică ca telecomanda monturii (NexStar+/SynScan) să fie pornită și să fi trecut de ecranul inițial.")

        _telemetry.value = _telemetry.value.copy(
            isConnected = true,
            connectionMode = MountConnectionMode.USB_SERIAL_OTG,
            isParked = false,
            isTracking = true,
            lastExecutedCommand = "PORT_DESCHIS: $chipName (9600 8N1)"
        )

        startSerialReader(connection, epIn)
        return UsbConnectResult.Connected(serialDevice.deviceName, chipName)
    }

    private fun startSerialReader(connection: UsbDeviceConnection, epIn: UsbEndpoint?) {
        readJob?.cancel()
        if (epIn == null) return
        readJob = scope.launch {
            val buffer = ByteArray(256)
            while (isActive && _telemetry.value.isConnected) {
                try {
                    val len = connection.bulkTransfer(epIn, buffer, buffer.size, 500)
                    if (len > 0) {
                        val text = String(buffer, 0, len, Charsets.US_ASCII).trim()
                        if (text.isNotEmpty()) {
                            addLog("RX Montură: $text")
                        }
                    }
                } catch (_: Exception) {
                    delay(200)
                }
            }
        }
    }

    fun connectWifi(ip: String = "192.168.4.1", port: Int = 4030) {
        disconnect()
        scope.launch {
            try {
                addLog("Tentativă conectare TCP Socket la $ip:$port...")
                val socket = Socket()
                socket.connect(InetSocketAddress(ip, port), 3000)
                tcpSocket = socket
                tcpOutputStream = socket.getOutputStream()
                addLog("Conexiune WiFi stabilită cu succes la montură ($ip:$port)!")
                _telemetry.value = _telemetry.value.copy(
                    isConnected = true,
                    connectionMode = MountConnectionMode.WIFI_TCP_SOCKET,
                    isParked = false,
                    isTracking = true,
                    lastExecutedCommand = "TCP_CONNECT_OK"
                )
            } catch (e: Exception) {
                addLog("Eroare conexiune WiFi ($ip:$port): ${e.localizedMessage}. Treci pe Mod Simulare pentru test.")
                _telemetry.value = _telemetry.value.copy(isConnected = false)
            }
        }
    }

    fun disconnect() {
        slewJob?.cancel()
        readJob?.cancel()
        readJob = null
        try {
            tcpOutputStream?.close()
            tcpSocket?.close()
        } catch (_: Exception) {}
        tcpOutputStream = null
        tcpSocket = null
        try {
            usbConnection?.close()
        } catch (_: Exception) {}
        usbConnection = null
        usbEndpointOut = null
        usbEndpointIn = null
        _telemetry.value = _telemetry.value.copy(
            isConnected = false,
            connectionMode = MountConnectionMode.DISCONNECTED,
            isSlewing = false,
            isTracking = false,
            currentRaFormatted = "N/A",
            currentDecFormatted = "N/A",
            currentRaHours = 0.0,
            currentDecDegrees = 0.0,
            currentAltitudeDeg = null,
            currentAzimuthDeg = null,
            lastExecutedCommand = "DISCONNECTED"
        )
        addLog("Montură deconectată.")
    }

    private var observerLatDeg: Double? = null
    private var observerLonDeg: Double? = null

    fun setObserverLocation(latDeg: Double, lonDeg: Double) {
        if (!latDeg.isFinite() || !lonDeg.isFinite() || latDeg !in -90.0..90.0 || lonDeg !in -180.0..180.0) return
        observerLatDeg = latDeg.coerceIn(-90.0, 90.0)
        observerLonDeg = lonDeg.coerceIn(-180.0, 180.0)
        addLog("Locație observator actualizată: ${String.format(java.util.Locale.US, "%.4f°, %.4f°", observerLatDeg, observerLonDeg)}")
    }

    @SuppressLint("MissingPermission")
    private fun ensureObserverLocationFromGps() {
        if (observerLatDeg != null && observerLonDeg != null) return
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        val bestLastKnown: Location? = providers
            .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
        if (bestLastKnown != null && bestLastKnown.latitude in -90.0..90.0 && bestLastKnown.longitude in -180.0..180.0 &&
            bestLastKnown.hasAccuracy() && bestLastKnown.accuracy in 0f..10000f &&
            System.currentTimeMillis() - bestLastKnown.time in 0L..300000L) {
            observerLatDeg = bestLastKnown.latitude.coerceIn(-90.0, 90.0)
            observerLonDeg = bestLastKnown.longitude.coerceIn(-180.0, 180.0)
        }
    }

    private fun computeHorizontalIfLocationAvailable(raDeg: Double, decDeg: Double): Pair<Double, Double>? {
        ensureObserverLocationFromGps()
        val lat = observerLatDeg ?: return null
        val lon = observerLonDeg ?: return null
        return ArSkyTrackerService.computeHorizontalCoordinates(
            raDeg = raDeg,
            decDeg = decDeg,
            latDeg = lat,
            lonDeg = lon
        )
    }

    fun setMountProtocol(protocol: MountProtocol) {
        _telemetry.value = _telemetry.value.copy(protocol = protocol)
        addLog("Protocol montură selectat: ${protocol.displayName}")
    }

    /**
     * Executes real physical GoTo slew to numeric celestial coordinates (RA hours, Dec degrees).
     */
    fun slewToTargetCoordinates(targetName: String, raHours: Double, decDeg: Double) {
        if (!raHours.isFinite() || raHours < 0.0 || raHours >= 24.0 || !decDeg.isFinite() || decDeg !in -90.0..90.0) {
            addLog("GoTo anulat: coordonate numerice invalide.")
            return
        }
        val normRa = raHours
        val clampedDec = decDeg
        slewToTarget(targetName, formatHoursToRa(normRa), formatDegToDec(clampedDec))
    }

    /**
     * Executes real physical GoTo slew to celestial target coordinates (RA/Dec).
     */
    fun slewToTarget(targetName: String, raHoursStr: String, decDegStr: String) {
        val parsedRa = parseRaToHoursOrNull(raHoursStr)
        val parsedDec = parseDecToDegreesOrNull(decDegStr)
        if (parsedRa == null || parsedDec == null) {
            addLog("⚠️ Comandă GoTo anulată: coordonate RA/Dec invalide ('$raHoursStr', '$decDegStr').")
            return
        }
        if (!_telemetry.value.isConnected) {
            addLog("Eroare: Montura nu este conectată. Conectează USB-OTG, WiFi sau activează explicit Modul Simulare.")
            return
        }
        val raHours = ((parsedRa % 24.0) + 24.0) % 24.0
        val decDeg = parsedDec.coerceIn(-90.0, 90.0)

        addLog("Comandă GoTo inițiată pentru '$targetName' (RA: $raHoursStr, Dec: $decDegStr)")

        // Meade LX200 ASCII protocol
        val meadeRaCmd = ":Sr${formatMeadeRa(raHours)}#"
        val meadeDecCmd = ":Sd${formatMeadeDec(decDeg)}#"
        val meadeSlewCmd = ":MS#"

        // Celestron NexStar precise 32-bit hex GoTo ('r<8HEX>,<8HEX>') & SynScan 16-bit ('R<4HEX>,<4HEX>')
        val normDec = if (decDeg < 0.0) decDeg + 360.0 else decDeg
        val nexStarRa32 = (((raHours / 24.0) * 16777216.0).roundToLong().coerceIn(0L, 16777215L)) shl 8
        val nexStarDec32 = (((normDec / 360.0) * 16777216.0).roundToLong().coerceIn(0L, 16777215L)) shl 8
        val nexStarSlewCmd = String.format(java.util.Locale.US, "r%08X,%08X", nexStarRa32, nexStarDec32)

        val synScanRa16 = ((raHours / 24.0) * 65536.0).roundToInt().coerceIn(0, 65535)
        val synScanDec16 = ((normDec / 360.0) * 65536.0).roundToInt().coerceIn(0, 65535)
        val synScanSlewCmd = String.format(java.util.Locale.US, "R%04X,%04X", synScanRa16, synScanDec16)
        val alpacaSlewCmd = String.format(java.util.Locale.US, "PUT /api/v1/telescope/0/slewtocoordinatesasync (RA=%.4fh, Dec=%.4f°)", raHours, decDeg)

        val activeProto = _telemetry.value.protocol
        val isSim = _telemetry.value.connectionMode == MountConnectionMode.SIMULATION_MODE
        if (activeProto == MountProtocol.ASCOM_ALPACA && !isSim) {
            addLog("Info: Protocolul ASCOM Alpaca utilizează endpoint-ul REST HTTP (AlpacaTelescopeService) — stare GoTo nemodificată fără confirmare HTTP.")
            _telemetry.value = _telemetry.value.copy(
                isCommandConfirmed = false,
                lastExecutedCommand = "ALPACA_REST_DEFERRED -> $alpacaSlewCmd"
            )
            return
        }

        val executedCmdSummary = when (activeProto) {
            MountProtocol.CELESTRON_NEXSTAR -> {
                sendPhysicalCommand(nexStarSlewCmd)
                "NEXSTAR_GOTO -> $nexStarSlewCmd"
            }
            MountProtocol.MEADE_LX200 -> {
                sendPhysicalCommand("$meadeRaCmd$meadeDecCmd$meadeSlewCmd")
                "LX200_GOTO -> $meadeRaCmd$meadeDecCmd$meadeSlewCmd"
            }
            MountProtocol.SKYWATCHER_SYNSCAN -> {
                sendPhysicalCommand(synScanSlewCmd)
                "SYNSCAN_GOTO -> $synScanSlewCmd"
            }
            MountProtocol.ASCOM_ALPACA -> {
                addLog("Info [SIMULARE]: Simulare GoTo profil ASCOM Alpaca.")
                "ALPACA_SIM -> $alpacaSlewCmd"
            }
        }

        _telemetry.value = _telemetry.value.copy(
            isSlewing = true,
            slewProgressPercent = 5,
            isParked = false,
            isCommandConfirmed = isSim,
            targetName = targetName,
            lastExecutedCommand = executedCmdSummary
        )

        jogStopJob?.cancel()
        slewJob?.cancel()
        if (_telemetry.value.connectionMode == MountConnectionMode.SIMULATION_MODE) {
            slewJob = scope.launch {
                val startRa = _telemetry.value.currentRaHours
                val startDec = _telemetry.value.currentDecDegrees

                var deltaRa = (raHours - startRa) % 24.0
                if (deltaRa > 12.0) deltaRa -= 24.0
                if (deltaRa < -12.0) deltaRa += 24.0
                val deltaDec = decDeg - startDec

                val steps = 25
                for (i in 1..steps) {
                    delay(75)
                    val t = i.toDouble() / steps
                    val ease = t * t * (3.0 - 2.0 * t)
                    val curRa = ((startRa + deltaRa * ease) % 24.0 + 24.0) % 24.0
                    val curDec = (startDec + deltaDec * ease).coerceIn(-90.0, 90.0)
                    val horiz = computeHorizontalIfLocationAvailable(curRa * 15.0, curDec)
                    _telemetry.value = _telemetry.value.copy(
                        isSlewing = true,
                        slewProgressPercent = ((i * 100) / steps).coerceIn(5, 99),
                        currentRaHours = curRa,
                        currentDecDegrees = curDec,
                        currentAltitudeDeg = horiz?.first,
                        currentAzimuthDeg = horiz?.second,
                        currentRaFormatted = formatHoursToRa(curRa),
                        currentDecFormatted = formatDegToDec(curDec)
                    )
                }
                val finalHoriz = computeHorizontalIfLocationAvailable(raHours * 15.0, decDeg)
                _telemetry.value = _telemetry.value.copy(
                    isSlewing = false,
                    slewProgressPercent = 100,
                    isTracking = true,
                    currentRaHours = raHours,
                    currentDecDegrees = decDeg,
                    currentAltitudeDeg = finalHoriz?.first,
                    currentAzimuthDeg = finalHoriz?.second,
                    currentRaFormatted = formatHoursToRa(raHours),
                    currentDecFormatted = formatDegToDec(decDeg),
                    lastExecutedCommand = "SIM_TARGET_ACQUIRED ($targetName) [${activeProto.shortLabel}]"
                )
                val altAzSummary = if (finalHoriz != null) {
                    "Alt: ${String.format(java.util.Locale.US, "%.1f", finalHoriz.first)}°, Az: ${String.format(java.util.Locale.US, "%.1f", finalHoriz.second)}°"
                } else {
                    "Alt/Az: N/A (GPS lipsă)"
                }
                addLog("✓ [SIMULARE] Montură centrată pe '$targetName' ($altAzSummary).")
            }
        } else {
            addLog("Comandă GoTo expediată către hardware (${activeProto.shortLabel}). Așteptare confirmare poziție de la montură.")
        }
    }

    fun pulseManualJog(direction: SlewDirection, rate: SlewRate) {
        if (!_telemetry.value.isConnected) {
            addLog("Eroare: Montura nu este conectată. Conectează USB-OTG, WiFi sau activează explicit Modul Simulare.")
            return
        }
        slewJob?.cancel()
        jogStopJob?.cancel()

        val nexStarRate: Byte = when (rate) {
            SlewRate.GUIDE_1X -> 2
            SlewRate.CENTER_8X -> 5
            SlewRate.FIND_64X -> 7
            SlewRate.MAX_SLEW -> 9
        }

        val meadeCmd = when (direction) {
            SlewDirection.NORTH -> ":Mn#"
            SlewDirection.SOUTH -> ":Ms#"
            SlewDirection.EAST -> ":Me#"
            SlewDirection.WEST -> ":Mw#"
        }
        val meadeStopCmd = when (direction) {
            SlewDirection.NORTH -> ":Qn#"
            SlewDirection.SOUTH -> ":Qs#"
            SlewDirection.EAST -> ":Qe#"
            SlewDirection.WEST -> ":Qw#"
        }

        val celestronAxis: Byte = when (direction) {
            SlewDirection.NORTH, SlewDirection.SOUTH -> 17
            SlewDirection.EAST, SlewDirection.WEST -> 16
        }
        val celestronDirCmd: Byte = when (direction) {
            SlewDirection.NORTH, SlewDirection.EAST -> 36
            SlewDirection.SOUTH, SlewDirection.WEST -> 37
        }
        val celestronStartBytes = byteArrayOf('P'.code.toByte(), 3, celestronAxis, celestronDirCmd, nexStarRate, 0, 0, 0)
        val celestronStopBytes = byteArrayOf('P'.code.toByte(), 3, celestronAxis, 36, 0, 0, 0, 0)

        val activeProto = _telemetry.value.protocol
        when (activeProto) {
            MountProtocol.MEADE_LX200 -> {
                sendPhysicalCommand(meadeCmd)
                jogStopJob = scope.launch {
                    delay(300)
                    sendPhysicalCommand(meadeStopCmd)
                }
            }
            MountProtocol.CELESTRON_NEXSTAR, MountProtocol.SKYWATCHER_SYNSCAN -> {
                sendPhysicalBytes(celestronStartBytes)
                jogStopJob = scope.launch {
                    delay(300)
                    sendPhysicalBytes(celestronStopBytes)
                }
            }
            MountProtocol.ASCOM_ALPACA -> {
                addLog("Info: Jog manual pentru ASCOM Alpaca necesită comanda MoveAxis REST HTTP.")
            }
        }

        if (_telemetry.value.connectionMode == MountConnectionMode.SIMULATION_MODE) {
            val deltaDeg = when (rate) {
                SlewRate.GUIDE_1X -> 0.08
                SlewRate.CENTER_8X -> 0.35
                SlewRate.FIND_64X -> 1.50
                SlewRate.MAX_SLEW -> 5.00
            }

            val rawRa = _telemetry.value.currentRaHours + when (direction) {
                SlewDirection.EAST -> deltaDeg / 15.0
                SlewDirection.WEST -> -deltaDeg / 15.0
                else -> 0.0
            }
            val curRa = ((rawRa % 24.0) + 24.0) % 24.0
            val curDec = (_telemetry.value.currentDecDegrees + when (direction) {
                SlewDirection.NORTH -> deltaDeg
                SlewDirection.SOUTH -> -deltaDeg
                else -> 0.0
            }).coerceIn(-90.0, 90.0)

            val horiz = computeHorizontalIfLocationAvailable(curRa * 15.0, curDec)

            _telemetry.value = _telemetry.value.copy(
                isSlewing = false,
                isParked = false,
                currentRaHours = curRa,
                currentDecDegrees = curDec,
                currentAltitudeDeg = horiz?.first,
                currentAzimuthDeg = horiz?.second,
                currentRaFormatted = formatHoursToRa(curRa),
                currentDecFormatted = formatDegToDec(curDec),
                lastExecutedCommand = "JOG_${direction.name}_${rate.multiplier}X"
            )
            addLog("[SIMULARE] Jog ${direction.name} (${rate.label}): RA=${formatHoursToRa(curRa)}, Dec=${formatDegToDec(curDec)}")
        } else {
            _telemetry.value = _telemetry.value.copy(lastExecutedCommand = "JOG_${direction.name}_${rate.multiplier}X")
            addLog("Puls Jog ${direction.name} (${rate.label}) transmis pe busul hardware.")
        }
    }

    fun emergencyStop() {
        slewJob?.cancel()
        jogStopJob?.cancel()
        val isSim = _telemetry.value.connectionMode == MountConnectionMode.SIMULATION_MODE
        if (_telemetry.value.protocol == MountProtocol.ASCOM_ALPACA && !isSim) {
            scope.launch { emergencyStopAlpacaAndAwait() }
            return
        }
        when (_telemetry.value.protocol) {
            MountProtocol.MEADE_LX200 -> sendPhysicalCommand(":Q#")
            MountProtocol.CELESTRON_NEXSTAR, MountProtocol.SKYWATCHER_SYNSCAN -> {
                sendPhysicalBytes(byteArrayOf('P'.code.toByte(), 3, 16, 36, 0, 0, 0, 0))
                sendPhysicalBytes(byteArrayOf('P'.code.toByte(), 3, 17, 36, 0, 0, 0, 0))
                sendPhysicalCommand("M")
            }
            MountProtocol.ASCOM_ALPACA -> Unit
        }
        _telemetry.value = _telemetry.value.copy(
            isSlewing = if (isSim) false else _telemetry.value.isSlewing,
            isTracking = if (isSim) false else _telemetry.value.isTracking,
            isCommandConfirmed = isSim,
            lastExecutedCommand = if (isSim) "EMERGENCY_HALT_SIM" else "EMERGENCY_HALT_SENT_UNCONFIRMED"
        )
        addLog("⚠️ OPRIRE DE URGENȚĂ MOTOARE ${if (isSim) "EXECUTATĂ [SIMULARE]" else "TRANSMISĂ (neconfirmată hardware)"} (${_telemetry.value.protocol.shortLabel})!")
    }

    /**
     * SYN-144: Sends real ASCOM Alpaca PUT /abortslew and updates stopped state ONLY upon ErrorNumber==0.
     */
    suspend fun emergencyStopAlpacaAndAwait(): Boolean {
        val host = alpacaHost
        if (host.isNullOrBlank()) {
            _telemetry.value = _telemetry.value.copy(
                isCommandConfirmed = false,
                lastExecutedCommand = "EMERGENCY_HALT_ALPACA_NO_HOST"
            )
            addLog("✗ Oprire urgență ASCOM Alpaca eșuată: endpoint neconfigurat. Starea monturii rămâne NECONFIRMATĂ!")
            return false
        }
        val confirmed = runCatching {
            alpacaService.abortSlew(host, alpacaPort, alpacaDeviceNumber)
        }.getOrDefault(false)

        _telemetry.value = if (confirmed) {
            _telemetry.value.copy(
                isSlewing = false,
                isCommandConfirmed = true,
                lastExecutedCommand = "EMERGENCY_HALT_ALPACA_CONFIRMED"
            )
        } else {
            _telemetry.value.copy(
                isCommandConfirmed = false,
                lastExecutedCommand = "EMERGENCY_HALT_ALPACA_UNCONFIRMED"
            )
        }
        addLog(
            if (confirmed) "✓ Oprire urgență ASCOM Alpaca CONFIRMATĂ de server (ErrorNumber=0)."
            else "✗ AVERTISMENT SIGURANȚĂ: Oprirea ASCOM Alpaca NU a fost confirmată! Oprește fizic montura!"
        )
        return confirmed
    }

    fun parkMount() {
        if (!_telemetry.value.isConnected) {
            addLog("Eroare: Montura nu este conectată. Parcarea necesită o conexiune activă.")
            return
        }
        slewJob?.cancel()
        jogStopJob?.cancel()
        val isSim = _telemetry.value.connectionMode == MountConnectionMode.SIMULATION_MODE
        val proto = _telemetry.value.protocol

        if (proto == MountProtocol.ASCOM_ALPACA && !isSim) {
            scope.launch { parkMountAlpacaAndAwait() }
            return
        }

        when (proto) {
            MountProtocol.MEADE_LX200 -> sendPhysicalCommand(":hP#")
            MountProtocol.CELESTRON_NEXSTAR, MountProtocol.SKYWATCHER_SYNSCAN -> {
                sendPhysicalBytes(byteArrayOf('T'.code.toByte(), 0x00)) // Only disables tracking, does not slew to park index
            }
            MountProtocol.ASCOM_ALPACA -> Unit
        }

        if (isSim) {
            val horiz = computeHorizontalIfLocationAvailable(0.0, 90.0)
            _telemetry.value = _telemetry.value.copy(
                isSlewing = false,
                isTracking = false,
                isParked = true,
                isCommandConfirmed = true,
                targetName = "North Celestial Pole (Home)",
                currentRaHours = 0.0,
                currentDecDegrees = 90.0,
                currentAltitudeDeg = horiz?.first,
                currentAzimuthDeg = horiz?.second,
                currentRaFormatted = "00h 00m 00s",
                currentDecFormatted = "+90° 00′ 00″ (NCP / Home)",
                lastExecutedCommand = "SIM_PARK_HOME"
            )
            addLog("[SIMULARE] Telescop parcat la Polul Nord Ceresc (+90° 00′ 00″, tracking oprit).")
        } else if (proto == MountProtocol.CELESTRON_NEXSTAR || proto == MountProtocol.SKYWATCHER_SYNSCAN) {
            _telemetry.value = _telemetry.value.copy(
                isSlewing = false,
                isTracking = false,
                isParked = false,
                isCommandConfirmed = false,
                lastExecutedCommand = "TRACKING_OFF_ONLY"
            )
            addLog("Tracking oprit ('T' 0x00). Protocolul ${proto.shortLabel} necesită comanda dedicată Park/Hibernate din telecomandă pentru parcare mecanică.")
        } else {
            _telemetry.value = _telemetry.value.copy(
                isSlewing = false,
                isTracking = false,
                isParked = false,
                isCommandConfirmed = false,
                targetName = "Home / Park (Trimis)",
                lastExecutedCommand = "PARK_HOME_SENT"
            )
            addLog("Comandă Park (:hP#) expediată către montura LX200 (confirmare mecanică neverificată).")
        }
    }

    /**
     * SYN-145: Sends real ASCOM Alpaca PUT /park AND verifies GET /atpark == true before setting isParked=true.
     */
    suspend fun parkMountAlpacaAndAwait(): Boolean {
        val host = alpacaHost
        if (host.isNullOrBlank()) {
            _telemetry.value = _telemetry.value.copy(
                isParked = false,
                isCommandConfirmed = false,
                lastExecutedCommand = "PARK_ALPACA_NO_HOST"
            )
            return false
        }
        val parkAccepted = runCatching {
            alpacaService.parkMount(host, alpacaPort, alpacaDeviceNumber)
        }.getOrDefault(false)
        if (!parkAccepted) {
            _telemetry.value = _telemetry.value.copy(
                isParked = false,
                isCommandConfirmed = false,
                lastExecutedCommand = "PARK_ALPACA_REJECTED"
            )
            addLog("✗ Parcare ASCOM Alpaca respinsă sau eșuată HTTP.")
            return false
        }
        val atParkVerified = runCatching {
            alpacaService.getAtPark(host, alpacaPort, alpacaDeviceNumber)
        }.getOrNull() == true

        _telemetry.value = _telemetry.value.copy(
            isSlewing = !atParkVerified,
            isTracking = if (atParkVerified) false else _telemetry.value.isTracking,
            isParked = atParkVerified,
            isCommandConfirmed = atParkVerified,
            lastExecutedCommand = if (atParkVerified) "PARK_ALPACA_CONFIRMED" else "PARK_ALPACA_IN_PROGRESS_UNCONFIRMED"
        )
        addLog(
            if (atParkVerified) "✓ Parcare ASCOM Alpaca CONFIRMATĂ (atpark=true)."
            else "⚠️ Comandă Park ASCOM Alpaca acceptată, dar atpark NU este încă confirmat true."
        )
        return atParkVerified
    }

    fun toggleTracking() {
        if (!_telemetry.value.isConnected) {
            addLog("Eroare: Montura nu este conectată. Comutarea urmăririi necesită o conexiune activă.")
            return
        }
        val isSim = _telemetry.value.connectionMode == MountConnectionMode.SIMULATION_MODE
        val newTracking = !_telemetry.value.isTracking
        if (_telemetry.value.protocol == MountProtocol.ASCOM_ALPACA && !isSim) {
            scope.launch { setTrackingAlpacaAndAwait(newTracking) }
            return
        }
        when (_telemetry.value.protocol) {
            MountProtocol.MEADE_LX200 -> sendPhysicalCommand(if (newTracking) ":Te#" else ":Td#")
            MountProtocol.CELESTRON_NEXSTAR, MountProtocol.SKYWATCHER_SYNSCAN -> {
                val modeByte: Byte = if (newTracking) 0x02 else 0x00
                sendPhysicalBytes(byteArrayOf('T'.code.toByte(), modeByte))
            }
            MountProtocol.ASCOM_ALPACA -> Unit
        }
        _telemetry.value = _telemetry.value.copy(
            isTracking = if (isSim) newTracking else _telemetry.value.isTracking,
            isCommandConfirmed = isSim,
            lastExecutedCommand = "TRACKING_${if (newTracking) "ON" else "OFF"}${if (isSim) "_SIM" else "_SENT_UNCONFIRMED"}"
        )
        addLog("Urmărire siderală motoare: ${if (newTracking) "PORNITĂ" else "OPRITĂ"}${if (isSim) " [SIMULARE]" else " (comandă trimisă, confirmare necesară)"}")
    }

    /**
     * SYN-147: Sends real ASCOM Alpaca PUT /tracking and mutates isTracking ONLY on confirmed ErrorNumber==0.
     */
    suspend fun setTrackingAlpacaAndAwait(enabled: Boolean): Boolean {
        val host = alpacaHost
        if (host.isNullOrBlank()) {
            _telemetry.value = _telemetry.value.copy(
                isCommandConfirmed = false,
                lastExecutedCommand = "TRACKING_ALPACA_NO_HOST"
            )
            return false
        }
        val confirmed = runCatching {
            alpacaService.setTracking(host, alpacaPort, alpacaDeviceNumber, enabled)
        }.getOrDefault(false)

        _telemetry.value = if (confirmed) {
            _telemetry.value.copy(
                isTracking = enabled,
                isCommandConfirmed = true,
                lastExecutedCommand = "TRACKING_${if (enabled) "ON" else "OFF"}_ALPACA_CONFIRMED"
            )
        } else {
            _telemetry.value.copy(
                isCommandConfirmed = false,
                lastExecutedCommand = "TRACKING_${if (enabled) "ON" else "OFF"}_ALPACA_UNCONFIRMED"
            )
        }
        addLog(
            if (confirmed) "✓ Urmărire ASCOM Alpaca ${if (enabled) "PORNITĂ" else "OPRITĂ"} — CONFIRMAT (ErrorNumber=0)."
            else "✗ Comanda tracking ASCOM Alpaca a eșuat; starea locală rămâne nemodificată."
        )
        return confirmed
    }

    private fun sendPhysicalBytes(bytes: ByteArray) {
        scope.launch {
            try {
                if (_telemetry.value.connectionMode == MountConnectionMode.WIFI_TCP_SOCKET) {
                    tcpOutputStream?.let { os ->
                        os.write(bytes)
                        os.flush()
                    }
                } else if (_telemetry.value.connectionMode == MountConnectionMode.USB_SERIAL_OTG) {
                    val conn = usbConnection
                    val ep = usbEndpointOut
                    if (conn != null && ep != null) {
                        conn.bulkTransfer(ep, bytes, bytes.size, 1000)
                    }
                }
            } catch (e: Exception) {
                addLog("Eroare transmitere octeți USB/Serial: ${e.message}")
            }
        }
    }

    private fun sendPhysicalCommand(asciiCommand: String) {
        scope.launch {
            try {
                val bytes = asciiCommand.toByteArray(Charsets.US_ASCII)
                if (_telemetry.value.connectionMode == MountConnectionMode.WIFI_TCP_SOCKET) {
                    tcpOutputStream?.let { os ->
                        os.write(bytes)
                        os.flush()
                    }
                } else if (_telemetry.value.connectionMode == MountConnectionMode.USB_SERIAL_OTG) {
                    val conn = usbConnection
                    val ep = usbEndpointOut
                    if (conn != null && ep != null) {
                        val sent = conn.bulkTransfer(ep, bytes, bytes.size, 1000)
                        if (sent >= 0) {
                            addLog("Comandă trimisă fizic ($sent octeți): $asciiCommand")
                        } else {
                            addLog("Avertisment USB: Trimitere eșuată ($sent). Verifică conexiunea cablului.")
                        }
                    } else {
                        addLog("Eroare hardware: Portul fizic USB nu este activ. Reîncearcă conexiunea cablului OTG!")
                    }
                }
            } catch (e: Exception) {
                addLog("Eroare transmitere comandă serială/USB: ${e.message}")
            }
        }
    }

    private fun addLog(message: String) {
        val timestamp = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())
        val updated = listOf("[$timestamp] $message") + _telemetry.value.statusLog.take(30)
        _telemetry.value = _telemetry.value.copy(statusLog = updated)
    }

    // Strict sexagesimal RA/Dec parsing delegates to companion object (SYN-143)

    private fun formatMeadeRa(hours: Double): String {
        val normHours = ((hours % 24.0) + 24.0) % 24.0
        val totalSecs = (normHours * 3600.0).roundToInt() % 86_400
        val h = totalSecs / 3600
        val m = (totalSecs % 3600) / 60
        val s = totalSecs % 60
        return String.format(java.util.Locale.US, "%02d:%02d:%02d", h, m, s)
    }

    private fun formatMeadeDec(degrees: Double): String {
        val clamped = degrees.coerceIn(-90.0, 90.0)
        val sign = if (clamped >= 0.0) "+" else "-"
        val totalArcsec = (abs(clamped) * 3600.0).roundToInt().coerceAtMost(90 * 3600)
        val d = totalArcsec / 3600
        val m = (totalArcsec % 3600) / 60
        val s = totalArcsec % 60
        return String.format(java.util.Locale.US, "%s%02d*%02d:%02d", sign, d, m, s)
    }

    private fun formatHoursToRa(hours: Double): String {
        val normHours = ((hours % 24.0) + 24.0) % 24.0
        val totalSecs = (normHours * 3600.0).roundToInt() % 86_400
        val h = totalSecs / 3600
        val m = (totalSecs % 3600) / 60
        val s = totalSecs % 60
        return String.format(java.util.Locale.US, "%02dh %02dm %02ds", h, m, s)
    }

    private fun formatDegToDec(degrees: Double): String {
        val clamped = degrees.coerceIn(-90.0, 90.0)
        val sign = if (clamped >= 0.0) "+" else "-"
        val totalArcsec = (abs(clamped) * 3600.0).roundToInt().coerceAtMost(90 * 3600)
        val d = totalArcsec / 3600
        val m = (totalArcsec % 3600) / 60
        val s = totalArcsec % 60
        return String.format(java.util.Locale.US, "%s%02d° %02d′ %02d″", sign, d, m, s)
    }

    /**
     * Sends vendor-specific USB setup control packets to configure baud rate (9600 bps),
     * data frame (8 bits), parity (none), and stop bit (1 stop bit) on serial chipsets.
     */
    private fun configureUsbSerialChip(connection: UsbDeviceConnection, vendorId: Int, productId: Int): String {
        return when (vendorId) {
            0x0403 -> { // FTDI (FT232R, FT231X)
                connection.controlTransfer(0x40, 0x00, 0, 0, null, 0, 500)
                connection.controlTransfer(0x40, 0x03, 0x4138, 0, null, 0, 500)
                connection.controlTransfer(0x40, 0x04, 0x0008, 0, null, 0, 500)
                connection.controlTransfer(0x40, 0x01, 0x0101, 0, null, 0, 500)
                connection.controlTransfer(0x40, 0x02, 0x0000, 0, null, 0, 500)
                "FTDI FT232R/FT231X"
            }
            0x1A86 -> { // WCH (CH340 / CH341)
                connection.controlTransfer(0x40, 0xA1, 0xC29C, 0xB834, null, 0, 500)
                connection.controlTransfer(0x40, 0x9A, 0x2518, 0x0050, null, 0, 500)
                connection.controlTransfer(0x40, 0x9A, 0x1312, 0xB282, null, 0, 500)
                connection.controlTransfer(0x40, 0xA4, 0x00FF, 0, null, 0, 500)
                "WCH CH340/CH341"
            }
            0x10C4 -> { // Silicon Labs (CP2102, CP2104, CP2108)
                connection.controlTransfer(0x41, 0x00, 0x0001, 0, null, 0, 500)
                val baud9600 = byteArrayOf(0x80.toByte(), 0x25.toByte(), 0x00.toByte(), 0x00.toByte())
                connection.controlTransfer(0x41, 0x1E, 0, 0, baud9600, 4, 500)
                connection.controlTransfer(0x41, 0x03, 0x0800, 0, null, 0, 500)
                connection.controlTransfer(0x41, 0x07, 0x0303, 0, null, 0, 500)
                "Silicon Labs CP210x"
            }
            0x067B -> { // Prolific PL2303 (PL2303H/HX/HXD/RA/EA/TA/TB/G)
                try {
                    // Prolific vendor init sequence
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

                    // Line coding: 9600 bps, 1 stop bit, no parity, 8 data bits
                    val lineCoding = byteArrayOf(
                        0x80.toByte(), 0x25.toByte(), 0x00.toByte(), 0x00.toByte(),
                        0x00.toByte(), 0x00.toByte(), 0x08.toByte()
                    )
                    connection.controlTransfer(0x21, 0x20, 0, 0, lineCoding, 7, 500)

                    // CRITICAL for PL2303: Assert DTR (0x01) and RTS (0x02) -> 0x0003
                    connection.controlTransfer(0x21, 0x22, 0x0003, 0, null, 0, 500)

                    // Reset flow control
                    connection.controlTransfer(0x40, 0x01, 0, 0, null, 0, 500)
                } catch (e: Exception) {
                    addLog("Avertisment init PL2303: ${e.message}")
                }
                "Prolific PL2303 (Celestron/SkyWatcher Cable)"
            }
            else -> "Generic USB-CDC Serial (VID: 0x${Integer.toHexString(vendorId)})"
        }
    }
}
