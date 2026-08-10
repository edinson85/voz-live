package com.vozlive.ui

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vozlive.audio.LevelAnalyzer
import com.vozlive.audio.OutputDevice
import com.vozlive.audio.RelayState
import com.vozlive.audio.RouteMode
import com.vozlive.service.VoiceRelayService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

/**
 * Puente entre la UI y el [VoiceRelayService]: se enlaza al servicio una vez
 * (sobrevive a rotaciones porque vive tan solo mientras dura la Activity, no la
 * composición) y expone su estado como [StateFlow] más un puñado de comandos.
 */
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val _boundService = MutableStateFlow<VoiceRelayService?>(null)
    val boundService: StateFlow<VoiceRelayService?> = _boundService

    @OptIn(ExperimentalCoroutinesApi::class)
    val relayState: StateFlow<RelayState> = _boundService
        .flatMapLatest { it?.state ?: MutableStateFlow(RelayState()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RelayState())

    val levelAnalyzer: LevelAnalyzer? get() = _boundService.value?.levelAnalyzer

    private var isBound = false
    private var pendingStart = false

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            _boundService.value = (service as VoiceRelayService.LocalBinder).service
            if (pendingStart) {
                pendingStart = false
                _boundService.value?.startTransmission()
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            _boundService.value = null
        }
    }

    init {
        bind()
    }

    private fun bind() {
        if (isBound) return
        val context = getApplication<Application>()
        context.bindService(Intent(context, VoiceRelayService::class.java), connection, Context.BIND_AUTO_CREATE)
        isBound = true
    }

    private fun unbind() {
        if (!isBound) return
        getApplication<Application>().unbindService(connection)
        isBound = false
        _boundService.value = null
    }

    /** Promueve el servicio a primer plano (requerido por el SO) y arranca el motor. */
    fun startTransmission() {
        val context = getApplication<Application>()
        ContextCompat.startForegroundService(context, Intent(context, VoiceRelayService::class.java))
        val service = _boundService.value
        if (service != null) {
            service.startTransmission()
        } else {
            // El binding aún no ha llegado (poco probable, pero posible en un arranque frío):
            // se ejecuta en cuanto onServiceConnected complete.
            pendingStart = true
        }
    }

    fun stopTransmission() {
        pendingStart = false
        _boundService.value?.stopTransmission()
    }

    fun toggleMute() {
        _boundService.value?.toggleMute()
    }

    fun setGain(value: Float) {
        _boundService.value?.setGain(value)
    }

    fun selectDevice(device: OutputDevice) {
        _boundService.value?.setSelectedDevice(device)
    }

    fun unlinkDevice() {
        _boundService.value?.unlinkDevice()
    }

    fun setRouteMode(mode: RouteMode) {
        _boundService.value?.setRouteMode(mode)
    }

    fun setAecEnabled(enabled: Boolean) {
        _boundService.value?.setAecEnabled(enabled)
    }

    override fun onCleared() {
        unbind()
        super.onCleared()
    }
}
