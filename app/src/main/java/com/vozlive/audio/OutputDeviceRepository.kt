package com.vozlive.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * Enumera los dispositivos de salida de audio disponibles y los agrupa por
 * nombre de producto: un mismo parlante Bluetooth suele aparecer como dos
 * entradas independientes de Android (A2DP y SCO/manos libres); aquí se
 * combinan en una sola tarjeta seleccionable por el usuario.
 */
class OutputDeviceRepository(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Emite la lista de dispositivos cada vez que Android detecta un cambio (conexión/desconexión). */
    fun observeDevices(): Flow<List<OutputDevice>> = callbackFlow {
        fun emitCurrent() {
            trySend(currentDevices())
        }

        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = emitCurrent()
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = emitCurrent()
        }
        audioManager.registerAudioDeviceCallback(callback, null)
        emitCurrent()

        awaitClose { audioManager.unregisterAudioDeviceCallback(callback) }
    }

    fun currentDevices(): List<OutputDevice> {
        val infos = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val grouped = LinkedHashMap<String, MutableOutputDevice>()

        for (info in infos) {
            if (info.type !in RELEVANT_TYPES) continue
            val name = deviceName(info)
            val key = groupKey(info, name)
            val entry = grouped.getOrPut(key) {
                MutableOutputDevice(displayName = name, isBluetooth = isBluetoothType(info.type))
            }
            when (info.type) {
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> entry.a2dpInfo = info
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> entry.scoInfo = info
                else -> if (entry.a2dpInfo == null) entry.a2dpInfo = info
            }
        }

        return grouped.entries
            .map { (key, value) -> value.toOutputDevice(key) }
            .sortedWith(compareByDescending<OutputDevice> { it.isBluetooth }.thenBy { it.displayName })
    }

    /** Última clave elegida; null si nunca se eligió nada; [NONE_SENTINEL] si el usuario desvinculó a propósito. */
    fun lastSelectedKey(): String? = prefs.getString(KEY_LAST_SELECTED, null)

    fun saveSelected(device: OutputDevice) {
        prefs.edit().putString(KEY_LAST_SELECTED, device.key).apply()
    }

    /** Marca que el usuario desvinculó a propósito: no se debe auto-seleccionar nada hasta que elija de nuevo. */
    fun clearSelected() {
        prefs.edit().putString(KEY_LAST_SELECTED, NONE_SENTINEL).apply()
    }

    private fun deviceName(info: AudioDeviceInfo): String {
        val name = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.productName?.toString()?.trim()
        } else {
            null
        }
        return if (name.isNullOrEmpty() || name == "?") fallbackName(info.type) else name
    }

    private fun fallbackName(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Dispositivo Bluetooth"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Altavoz del teléfono"
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Auriculares con cable"
        else -> "Dispositivo de audio"
    }

    /** Agrupa por nombre para Bluetooth (une A2DP+SCO del mismo parlante); por tipo+id para el resto. */
    private fun groupKey(info: AudioDeviceInfo, name: String): String =
        if (isBluetoothType(info.type) || isBleType(info.type)) "bt:$name" else "dev:${info.type}:${info.id}"

    private fun isBluetoothType(type: Int) =
        type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO

    private fun isBleType(type: Int): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        return type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER
    }

    private class MutableOutputDevice(val displayName: String, val isBluetooth: Boolean) {
        var a2dpInfo: AudioDeviceInfo? = null
        var scoInfo: AudioDeviceInfo? = null
        fun toOutputDevice(key: String) = OutputDevice(key, displayName, isBluetooth, a2dpInfo, scoInfo)
    }

    companion object {
        /** Valor persistido cuando el usuario desvincula explícitamente el dispositivo. */
        const val NONE_SENTINEL = ""

        private const val PREFS_NAME = "vozlive_prefs"
        private const val KEY_LAST_SELECTED = "last_selected_device"

        val RELEVANT_TYPES: Set<Int> = buildSet {
            add(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
            add(AudioDeviceInfo.TYPE_BLUETOOTH_SCO)
            add(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
            add(AudioDeviceInfo.TYPE_WIRED_HEADSET)
            add(AudioDeviceInfo.TYPE_WIRED_HEADPHONES)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(AudioDeviceInfo.TYPE_BLE_HEADSET)
                add(AudioDeviceInfo.TYPE_BLE_SPEAKER)
            }
        }
    }
}
