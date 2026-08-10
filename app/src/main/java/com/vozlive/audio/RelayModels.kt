package com.vozlive.audio

import android.media.AudioDeviceInfo

/** Ruta de audio hacia el dispositivo de salida. */
enum class RouteMode {
    /** A2DP: mejor calidad, estéreo/48kHz, ~150-250ms de retardo. Modo por defecto. */
    A2DP,

    /** SCO/manos libres: mono 8-16kHz, retardo bajo. Solo disponible si el dispositivo lo soporta. */
    LOW_LATENCY,
}

/**
 * Un destino de salida "para el usuario". Android suele reportar el mismo parlante
 * Bluetooth como dos [AudioDeviceInfo] independientes (uno A2DP, otro SCO); aquí se
 * agrupan en una sola tarjeta seleccionable.
 */
data class OutputDevice(
    val key: String,
    val displayName: String,
    val isBluetooth: Boolean,
    val a2dpInfo: AudioDeviceInfo?,
    val scoInfo: AudioDeviceInfo?,
) {
    val supportsLowLatency: Boolean get() = scoInfo != null

    fun infoFor(mode: RouteMode): AudioDeviceInfo? = when (mode) {
        RouteMode.A2DP -> a2dpInfo ?: scoInfo
        RouteMode.LOW_LATENCY -> scoInfo
    }
}

/** Estado observable del motor de audio: lo que realmente está pasando, no lo que se pidió. */
data class EngineStatus(
    val isRunning: Boolean = false,
    val sampleRateHz: Int = 0,
    val actualRouteName: String? = null,
    val routeMismatch: Boolean = false,
    val scoPending: Boolean = false,
    val warning: String? = null,
    val errorMessage: String? = null,
)

/** Estado completo que expone el servicio a la UI: preferencias del usuario + realidad del motor. */
data class RelayState(
    val isRunning: Boolean = false,
    val isMuted: Boolean = false,
    val devices: List<OutputDevice> = emptyList(),
    val selectedDeviceKey: String? = null,
    val routeMode: RouteMode = RouteMode.A2DP,
    val aecEnabled: Boolean = true,
    val gain: Float = 1.0f,
    val engineStatus: EngineStatus = EngineStatus(),
) {
    val selectedDevice: OutputDevice? get() = devices.firstOrNull { it.key == selectedDeviceKey }
}
