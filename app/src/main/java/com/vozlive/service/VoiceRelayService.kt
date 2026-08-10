package com.vozlive.service

import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import com.vozlive.audio.AudioRelayEngine
import com.vozlive.audio.LevelAnalyzer
import com.vozlive.audio.OutputDevice
import com.vozlive.audio.OutputDeviceRepository
import com.vozlive.audio.RelayState
import com.vozlive.audio.RouteMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update

/**
 * Servicio en primer plano que aloja el [AudioRelayEngine]. Vive independiente
 * de la Activity (arranca con `startForegroundService` + se enlaza con `bindService`)
 * para que rotar la pantalla o mandar la app a segundo plano no corte la transmisión.
 */
class VoiceRelayService : Service() {

    inner class LocalBinder : Binder() {
        val service: VoiceRelayService get() = this@VoiceRelayService
    }

    private val binder = LocalBinder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private lateinit var engine: AudioRelayEngine
    private lateinit var deviceRepository: OutputDeviceRepository

    private val _userPrefs = MutableStateFlow(UserPrefs())
    private val _devices = MutableStateFlow<List<OutputDevice>>(emptyList())

    private val _state = MutableStateFlow(RelayState())
    val state: StateFlow<RelayState> get() = _state

    val levelAnalyzer: LevelAnalyzer get() = engine.levelAnalyzer

    private var wakeLock: PowerManager.WakeLock? = null
    private var lastNotifiedSignature: String? = null

    override fun onCreate() {
        super.onCreate()
        engine = AudioRelayEngine(applicationContext)
        deviceRepository = OutputDeviceRepository(applicationContext)
        RelayNotification.ensureChannel(this)

        deviceRepository.observeDevices()
            .onEach { list ->
                _devices.value = list
                autoSelectDeviceIfNeeded(list)
            }
            .launchIn(scope)

        combine(_userPrefs, _devices, engine.status) { prefs, devices, engineStatus ->
            RelayState(
                isRunning = engineStatus.isRunning,
                isMuted = prefs.muted,
                devices = devices,
                selectedDeviceKey = prefs.selectedDeviceKey,
                routeMode = prefs.routeMode,
                aecEnabled = prefs.aecEnabled,
                gain = prefs.gain,
                engineStatus = engineStatus,
            )
        }.onEach { newState ->
            _state.value = newState
            updateNotification(newState)
        }.launchIn(scope)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            RelayNotification.ACTION_TOGGLE_MUTE -> toggleMute()
            RelayNotification.ACTION_STOP -> stopTransmission()
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onDestroy() {
        engine.stop()
        releaseWakeLock()
        scope.cancel()
        super.onDestroy()
    }

    // ---- comandos desde la UI ----

    fun startTransmission() {
        val prefs = _userPrefs.value
        val device = resolveSelectedDevice(prefs.selectedDeviceKey)

        // Debe llamarse casi de inmediato en cualquier caso: el sistema exige startForeground()
        // poco después de startForegroundService(), que ya invocó la Activity al pulsar "activar".
        startForegroundNow(prefs.muted)

        if (device == null) {
            engine.reportNoDeviceSelected()
            stopTransmission()
            return
        }

        engine.setGain(prefs.gain)
        engine.start(device, prefs.routeMode, prefs.aecEnabled, prefs.gain, prefs.muted)

        if (engine.isRunning) {
            acquireWakeLock()
            _userPrefs.update { it.copy(selectedDeviceKey = device.key) }
        } else {
            // El motor no pudo arrancar (permiso, hardware ocupado...). Se retira la
            // notificación pero el servicio sigue enlazado para que la UI muestre el error.
            stopTransmission()
        }
    }

    fun stopTransmission() {
        engine.stop()
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    fun toggleMute() {
        val newMuted = !_userPrefs.value.muted
        _userPrefs.update { it.copy(muted = newMuted) }
        engine.setMuted(newMuted)
    }

    fun setGain(value: Float) {
        _userPrefs.update { it.copy(gain = value) }
        engine.setGain(value)
    }

    fun setSelectedDevice(device: OutputDevice) {
        deviceRepository.saveSelected(device)
        _userPrefs.update { it.copy(selectedDeviceKey = device.key) }
        if (engine.isRunning) {
            engine.updateRoute(device, _userPrefs.value.routeMode)
        }
    }

    /** Quita el dispositivo elegido y evita que se vuelva a auto-seleccionar uno. */
    fun unlinkDevice() {
        if (engine.isRunning) {
            stopTransmission()
        }
        deviceRepository.clearSelected()
        _userPrefs.update { it.copy(selectedDeviceKey = null) }
    }

    fun setRouteMode(mode: RouteMode) {
        _userPrefs.update { it.copy(routeMode = mode) }
        val device = resolveSelectedDevice(_userPrefs.value.selectedDeviceKey) ?: return
        if (engine.isRunning) {
            engine.updateRoute(device, mode)
        }
    }

    fun setAecEnabled(enabled: Boolean) {
        _userPrefs.update { it.copy(aecEnabled = enabled) }
        engine.setAecEnabled(enabled)
    }

    // ---- privado ----

    private fun autoSelectDeviceIfNeeded(devices: List<OutputDevice>) {
        if (devices.isEmpty()) return
        val prefs = _userPrefs.value
        if (devices.any { it.key == prefs.selectedDeviceKey }) return
        val lastKey = deviceRepository.lastSelectedKey()
        if (lastKey == OutputDeviceRepository.NONE_SENTINEL) return
        val restored = devices.firstOrNull { it.key == lastKey }
        val fallback = devices.firstOrNull { it.isBluetooth } ?: devices.first()
        _userPrefs.update { it.copy(selectedDeviceKey = (restored ?: fallback).key) }
    }

    private fun resolveSelectedDevice(key: String?): OutputDevice? =
        _devices.value.firstOrNull { it.key == key }

    private fun startForegroundNow(isMuted: Boolean) {
        val notification = RelayNotification.build(this, isMuted = isMuted, routeLabel = null)
        ServiceCompat.startForeground(
            this,
            RelayNotification.NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
        )
    }

    private fun updateNotification(newState: RelayState) {
        if (!newState.isRunning) return
        val label = newState.engineStatus.actualRouteName ?: newState.selectedDevice?.displayName
        val signature = "${newState.isMuted}|$label"
        if (signature == lastNotifiedSignature) return
        lastNotifiedSignature = signature

        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(RelayNotification.NOTIFICATION_ID, RelayNotification.build(this, newState.isMuted, label))
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(PowerManager::class.java) ?: return
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VozLive:relay").apply {
            setReferenceCounted(false)
            acquire(WAKE_LOCK_TIMEOUT_MS)
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        lastNotifiedSignature = null
    }

    private data class UserPrefs(
        val muted: Boolean = false,
        val selectedDeviceKey: String? = null,
        val routeMode: RouteMode = RouteMode.A2DP,
        val aecEnabled: Boolean = true,
        val gain: Float = 1.0f,
    )

    private companion object {
        // Cota de seguridad: si algo impide liberar el wake lock, no se queda para siempre.
        const val WAKE_LOCK_TIMEOUT_MS = 12L * 60 * 60 * 1000
    }
}
