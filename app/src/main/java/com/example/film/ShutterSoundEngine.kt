package com.example.film

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Synthesizes crisp tactile mechanical camera shutter, film advance, and dial click sounds in memory.
 */
object ShutterSoundEngine {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun playMechanicalShutter(isHeavyMediumFormat: Boolean = false) {
        scope.launch {
            val sampleRate = 22050
            val durationMs = if (isHeavyMediumFormat) 115 else 75
            val count = (sampleRate * durationMs) / 1000
            val samples = ShortArray(count)
            val rng = Random(42)
            for (i in 0 until count) {
                val t = i.toFloat() / sampleRate
                val env1 = exp((-t * 55f).toDouble()).toFloat()
                val env2 = if (t > 0.025f) exp((-(t - 0.025f) * 65f).toDouble()).toFloat() else 0f
                val click1 = (rng.nextFloat() * 2f - 1f) * env1 * 0.65f +
                    sin(2f * PI.toFloat() * (if (isHeavyMediumFormat) 180f else 310f) * t) * env1 * 0.35f
                val click2 = (rng.nextFloat() * 2f - 1f) * env2 * 0.45f
                samples[i] = ((click1 + click2).coerceIn(-1f, 1f) * Short.MAX_VALUE * 0.65f).toInt().toShort()
            }
            playPcm(samples, sampleRate)
        }
    }

    fun playDialTick() {
        scope.launch {
            val sampleRate = 22050
            val count = (sampleRate * 22) / 1000
            val samples = ShortArray(count)
            for (i in 0 until count) {
                val t = i.toFloat() / sampleRate
                val env = exp((-t * 160f).toDouble()).toFloat()
                val wave = sin(2f * PI.toFloat() * 1450f * t) * env
                samples[i] = (wave * Short.MAX_VALUE * 0.35f).toInt().toShort()
            }
            playPcm(samples, sampleRate)
        }
    }

    private fun playPcm(samples: ShortArray, sampleRate: Int) {
        runCatching {
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val bufferSize = maxOf(minBuf, samples.size * 2)
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(bufferSize)
                .build()
            track.write(samples, 0, samples.size)
            track.play()
            Thread.sleep((samples.size * 1000L / sampleRate) + 30L)
            track.stop()
            track.release()
        }
    }
}
