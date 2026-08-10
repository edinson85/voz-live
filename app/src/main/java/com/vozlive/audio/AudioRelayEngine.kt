package com.vozlive.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import androidx.core.content.ContextCompat
import com.vozlive.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * El motor del enrutamiento de voz: captura del micrófono con [AudioRecord],
 * reproducción en el destino elegido con [AudioTrack], en un hilo dedicado
 * con prioridad de audio en tiempo real. Vive dentro del servicio en primer
 * plano, no en el ViewModel, para sobrevivir a rotaciones y a que la app
 * pase a segundo plano.
 */
class AudioRelayEngine(private val context: Context) {

    val levelAnalyzer = LevelAnalyzer()

    private val _status = MutableStateFlow(EngineStatus())
    val status: StateFlow<EngineStatus> = _status

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var gain = 1.0f
    @Volatile private var muted = false
    private val running = AtomicBoolean(false)

    private var audioThread: Thread? = null
    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var aec: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var agc: AutomaticGainControl? = null

    private var currentDevice: OutputDevice? = null
    private var currentRouteMode: RouteMode = RouteMode.A2DP
    private var currentAecEnabled: Boolean = true

    private var scoReceiver: BroadcastReceiver? = null
    private var routingListener: AudioTrack.OnRoutingChangedListener? = null

    val isRunning: Boolean get() = running.get()

    fun setGain(value: Float) {
        gain = value.coerceIn(MIN_GAIN, MAX_GAIN)
    }

    fun setMuted(value: Boolean) {
        muted = value
    }

    /** Informa que no se puede transmitir porque no hay ningún dispositivo de salida elegido. */
    fun reportNoDeviceSelected() {
        _status.update { it.copy(errorMessage = context.getString(R.string.output_device_required)) }
    }

    /** Arranca la captura y el enrutamiento. Requiere RECORD_AUDIO ya concedido. */
    @SuppressLint("MissingPermission")
    fun start(
        device: OutputDevice,
        routeMode: RouteMode,
        aecEnabled: Boolean,
        initialGain: Float,
        initialMuted: Boolean,
    ) {
        if (running.get()) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            _status.update { it.copy(errorMessage = context.getString(R.string.permission_mic_denied)) }
            return
        }

        gain = initialGain
        muted = initialMuted
        currentDevice = device
        currentRouteMode = routeMode
        currentAecEnabled = aecEnabled
        levelAnalyzer.reset()

        val sampleRate = pickSupportedSampleRate()
        if (sampleRate == 0) {
            _status.update { it.copy(errorMessage = "El micrófono no soporta ninguna frecuencia compatible") }
            return
        }

        val minRecordBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        val framesPerBurst = audioManager
            .getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)
            ?.toIntOrNull() ?: 240
        val burstBytes = framesPerBurst * 2 // mono, 16 bits
        val bufferBytes = maxOf(minRecordBuf, burstBytes * 4)

        val source = if (aecEnabled) MediaRecorder.AudioSource.VOICE_COMMUNICATION else MediaRecorder.AudioSource.MIC

        val record = try {
            AudioRecord(source, sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufferBytes)
        } catch (e: Exception) {
            _status.update { it.copy(errorMessage = "No se pudo abrir el micrófono: ${e.message}") }
            return
        }
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            _status.update { it.copy(errorMessage = "El micrófono no se pudo inicializar") }
            return
        }

        val attributes = buildAudioAttributes(routeMode)
        val minTrackBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        val trackBufferBytes = maxOf(minTrackBuf, burstBytes * 4)

        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build(),
                )
                .setBufferSizeInBytes(trackBufferBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .build()
        } catch (e: Exception) {
            record.release()
            _status.update { it.copy(errorMessage = "No se pudo abrir la salida de audio: ${e.message}") }
            return
        }

        attachEffects(record, aecEnabled)

        audioRecord = record
        audioTrack = track

        applyRouting(device, routeMode, track)

        val listener = AudioTrack.OnRoutingChangedListener { verifyRouting() }
        routingListener = listener
        track.addOnRoutingChangedListener(listener, null)

        try {
            record.startRecording()
            track.play()
        } catch (e: Exception) {
            _status.update { it.copy(errorMessage = "No se pudo iniciar la transmisión: ${e.message}") }
            teardown()
            return
        }

        running.set(true)
        _status.update {
            EngineStatus(
                isRunning = true,
                sampleRateHz = sampleRate,
            )
        }

        audioThread = thread(name = "VozLiveAudioThread") {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            audioLoop(record, track, bufferBytes / 2)
        }

        // El sistema tarda unos frames en confirmar la ruta real; se revisa poco después
        // además de quedar el listener de cambios de ruta activo durante toda la sesión.
        mainHandler.postDelayed({ verifyRouting() }, ROUTE_VERIFY_DELAY_MS)
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        teardown()
        levelAnalyzer.reset()
        _status.value = EngineStatus()
    }

    /** Cambia dispositivo/modo de ruta sin reiniciar la captura. */
    fun updateRoute(device: OutputDevice, routeMode: RouteMode) {
        currentDevice = device
        currentRouteMode = routeMode
        val track = audioTrack ?: return
        applyRouting(device, routeMode, track)
        mainHandler.postDelayed({ verifyRouting() }, ROUTE_VERIFY_DELAY_MS)
    }

    /** El AEC solo se puede fijar al elegir la fuente de captura: reinicia la sesión si está en vivo. */
    fun setAecEnabled(enabled: Boolean) {
        currentAecEnabled = enabled
        if (!running.get()) return
        val device = currentDevice ?: return
        val routeMode = currentRouteMode
        val g = gain
        val m = muted
        stop()
        start(device, routeMode, enabled, g, m)
    }

    // ---- privado ----

    private fun audioLoop(record: AudioRecord, track: AudioTrack, bufferShorts: Int) {
        val buffer = ShortArray(bufferShorts)
        val silence = ShortArray(bufferShorts)
        while (running.get()) {
            val read = record.read(buffer, 0, buffer.size)
            if (read <= 0) continue

            if (muted) {
                track.write(silence, 0, read)
                levelAnalyzer.process(silence, read)
                continue
            }

            val g = gain
            if (g != 1.0f) {
                for (i in 0 until read) {
                    val amplified = buffer[i] * g
                    buffer[i] = amplified.coerceIn(-32768f, 32767f).toInt().toShort()
                }
            }

            levelAnalyzer.process(buffer, read)
            track.write(buffer, 0, read)
        }
    }

    private fun pickSupportedSampleRate(): Int {
        for (rate in CANDIDATE_SAMPLE_RATES) {
            val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            if (min > 0) return rate
        }
        return 0
    }

    private fun buildAudioAttributes(routeMode: RouteMode): AudioAttributes =
        AudioAttributes.Builder()
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .setUsage(
                if (routeMode == RouteMode.LOW_LATENCY) {
                    AudioAttributes.USAGE_VOICE_COMMUNICATION
                } else {
                    AudioAttributes.USAGE_MEDIA
                },
            )
            .build()

    @SuppressLint("MissingPermission")
    private fun applyRouting(device: OutputDevice, routeMode: RouteMode, track: AudioTrack) {
        try {
            when (routeMode) {
                RouteMode.A2DP -> {
                    clearCommunicationRouting()
                    device.infoFor(RouteMode.A2DP)?.let { track.preferredDevice = it }
                }

                RouteMode.LOW_LATENCY -> {
                    val info = device.scoInfo
                    if (info == null) {
                        _status.update { it.copy(warning = context.getString(R.string.output_device_no_low_latency)) }
                        return
                    }
                    track.preferredDevice = info
                    startCommunicationRouting(info)
                }
            }
        } catch (e: SecurityException) {
            _status.update { it.copy(warning = context.getString(R.string.permission_bluetooth_warning)) }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startCommunicationRouting(info: AudioDeviceInfo) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            audioManager.setCommunicationDevice(info)
        } else {
            @Suppress("DEPRECATION")
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            registerScoReceiver()
            @Suppress("DEPRECATION")
            audioManager.startBluetoothSco()
            @Suppress("DEPRECATION")
            audioManager.isBluetoothScoOn = true
        }
    }

    private fun clearCommunicationRouting() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            audioManager.clearCommunicationDevice()
        } else {
            @Suppress("DEPRECATION")
            if (audioManager.isBluetoothScoOn) {
                audioManager.stopBluetoothSco()
                audioManager.isBluetoothScoOn = false
            }
            audioManager.mode = AudioManager.MODE_NORMAL
        }
        unregisterScoReceiver()
    }

    private fun registerScoReceiver() {
        if (scoReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                val state = intent.getIntExtra(AudioManager.EXTRA_SCO_AUDIO_STATE, -1)
                _status.update { it.copy(scoPending = state != AudioManager.SCO_AUDIO_STATE_CONNECTED) }
            }
        }
        scoReceiver = receiver
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    private fun unregisterScoReceiver() {
        scoReceiver?.let {
            try {
                context.unregisterReceiver(it)
            } catch (_: IllegalArgumentException) {
                // Ya estaba desregistrado; no es un error real.
            }
        }
        scoReceiver = null
    }

    private fun attachEffects(record: AudioRecord, aecEnabled: Boolean) {
        releaseEffects()
        val sessionId = record.audioSessionId
        if (aecEnabled && AcousticEchoCanceler.isAvailable()) {
            aec = AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
        }
        if (NoiseSuppressor.isAvailable()) {
            noiseSuppressor = NoiseSuppressor.create(sessionId)?.apply { enabled = true }
        }
        if (AutomaticGainControl.isAvailable()) {
            agc = AutomaticGainControl.create(sessionId)?.apply { enabled = true }
        }
    }

    private fun releaseEffects() {
        aec?.release()
        aec = null
        noiseSuppressor?.release()
        noiseSuppressor = null
        agc?.release()
        agc = null
    }

    private fun verifyRouting() {
        val track = audioTrack ?: return
        val device = currentDevice ?: return
        val routed = track.routedDevice
        val expected = device.infoFor(currentRouteMode)
        val mismatch = expected != null && routed != null && routed.id != expected.id
        _status.update {
            it.copy(
                actualRouteName = routed?.let(::friendlyName),
                routeMismatch = mismatch,
                warning = if (mismatch) {
                    context.getString(R.string.status_route_mismatch, routed?.let(::friendlyName) ?: "?")
                } else {
                    it.warning
                },
            )
        }
    }

    private fun friendlyName(info: AudioDeviceInfo): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.productName?.toString()?.takeIf { it.isNotBlank() } ?: typeName(info.type)
        } else {
            typeName(info.type)
        }

    private fun typeName(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> context.getString(R.string.output_device_badge_speaker)
        else -> "Dispositivo de audio"
    }

    private fun teardown() {
        audioThread?.let { t ->
            running.set(false)
            t.join(500)
        }
        audioThread = null

        routingListener?.let { l -> audioTrack?.removeOnRoutingChangedListener(l) }
        routingListener = null

        clearCommunicationRouting()
        releaseEffects()

        audioTrack?.let { t ->
            try {
                t.stop()
            } catch (_: Exception) {
            }
            t.release()
        }
        audioTrack = null

        audioRecord?.let { r ->
            try {
                r.stop()
            } catch (_: Exception) {
            }
            r.release()
        }
        audioRecord = null
    }

    private companion object {
        val CANDIDATE_SAMPLE_RATES = intArrayOf(48000, 44100, 16000)
        const val MIN_GAIN = 0.5f
        const val MAX_GAIN = 4.0f
        const val ROUTE_VERIFY_DELAY_MS = 400L
    }
}
