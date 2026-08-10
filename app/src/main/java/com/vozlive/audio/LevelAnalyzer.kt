package com.vozlive.audio

import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Analiza en tiempo real el audio PCM16 que pasa por el motor de transmisión:
 * nivel RMS y pico normalizados (para el orbe animado) y un histórico de
 * picos por bucket (para la forma de onda).
 *
 * [process] se llama desde el hilo de audio dedicado, a la tasa del buffer de
 * captura. Los estados de Compose se escriben directamente ahí: el sistema de
 * snapshots de Compose admite escrituras desde cualquier hilo y programa la
 * recomposición/redibujo de forma segura, así que no hace falta un Flow
 * intermedio para esto. El histórico de onda usa doble buffer con arrays
 * preasignados para no generar basura en el hilo de audio.
 */
class LevelAnalyzer(private val waveformBuckets: Int = 256) {

    /** 0f..1f. Ataque instantáneo; la sensación de "caída suave" se aplica en la UI (spring). */
    val levelState = mutableFloatStateOf(0f)

    /** 0f..1f, pico con decaimiento propio — útil para un indicador de saturación. */
    val peakState = mutableFloatStateOf(0f)

    /** Se incrementa cada vez que [publishedWaveform] cambia; la UI lo lee para invalidar el dibujo. */
    val waveformVersion = mutableIntStateOf(0)

    // Buffer circular de trabajo: solo lo toca este analizador, nunca se expone directamente.
    private val raw = FloatArray(waveformBuckets)
    private var rawWriteIndex = 0

    // Doble buffer de publicación: se llena el que no está publicado y luego se
    // intercambia la referencia. Un lector siempre ve un array completo, nunca
    // uno a medio escribir, sin necesidad de bloqueos.
    private val bufferA = FloatArray(waveformBuckets)
    private val bufferB = FloatArray(waveformBuckets)

    @Volatile
    private var aIsPublished = true

    /** Snapshot ordenado (más antiguo primero), listo para dibujar. Inmutable una vez publicado. */
    val publishedWaveform: FloatArray get() = if (aIsPublished) bufferA else bufferB
    private val nextBuffer: FloatArray get() = if (aIsPublished) bufferB else bufferA

    private var peakDecay = 0f
    private var lastEmitNanos = 0L

    fun reset() {
        levelState.floatValue = 0f
        peakState.floatValue = 0f
        peakDecay = 0f
        raw.fill(0f)
        bufferA.fill(0f)
        bufferB.fill(0f)
        rawWriteIndex = 0
        waveformVersion.intValue++
    }

    /** Procesa un bloque PCM16 recién leído (o silencio). Llamar solo desde el hilo de audio. */
    fun process(buffer: ShortArray, length: Int) {
        if (length <= 0) return

        var sumSquares = 0.0
        var peakSample = 0
        for (i in 0 until length) {
            val s = buffer[i].toInt()
            sumSquares += (s * s).toDouble()
            val a = abs(s)
            if (a > peakSample) peakSample = a
        }

        val rms = sqrt(sumSquares / length)
        val rmsNorm = amplitudeToNormalized(rms)
        val peakNorm = amplitudeToNormalized(peakSample.toDouble())

        levelState.floatValue = rmsNorm
        peakDecay = max(peakNorm, peakDecay * PEAK_DECAY_FACTOR)
        peakState.floatValue = peakDecay

        raw[rawWriteIndex] = rmsNorm
        rawWriteIndex = (rawWriteIndex + 1) % raw.size

        val now = System.nanoTime()
        if (now - lastEmitNanos >= THROTTLE_NANOS) {
            lastEmitNanos = now
            val dest = nextBuffer
            for (i in dest.indices) dest[i] = raw[(rawWriteIndex + i) % raw.size]
            aIsPublished = !aIsPublished
            waveformVersion.intValue++
        }
    }

    /** Amplitud PCM16 cruda -> dBFS -> normalizado 0..1 con piso en -50dB (se ve "vivo" al hablar). */
    private fun amplitudeToNormalized(amplitude: Double): Float {
        if (amplitude <= 1.0) return 0f
        val db = 20.0 * log10(amplitude / 32768.0)
        val clamped = db.coerceIn(FLOOR_DB.toDouble(), 0.0)
        return ((clamped - FLOOR_DB) / -FLOOR_DB).toFloat()
    }

    private companion object {
        const val PEAK_DECAY_FACTOR = 0.90f
        const val FLOOR_DB = -50f
        const val THROTTLE_NANOS = 1_000_000_000L / 60
    }
}
