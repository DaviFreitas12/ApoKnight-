package com.cinzaechumbo.game

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

enum class SfxType {
    SHOOT_PISTOL,
    SHOOT_SHOTGUN,
    SHOOT_PLASMA,
    SHOOT_RAILGUN,
    MELEE_SLASH,
    DEFLECT,
    CARD_PLAY,
    EXPLOSION,
    DASH,
    PICKUP,
    HIT_PLAYER
}

object SoundEngine {
    @Volatile var enabled: Boolean = true
    private val executor = Executors.newSingleThreadExecutor()
    private val cache = mutableMapOf<SfxType, ShortArray>()
    private const val SAMPLE_RATE = 22050

    init {
        // Pré-gera os efeitos sonoros sintetizados na memória (zero arquivos externos)
        for (type in SfxType.values()) {
            cache[type] = synthesize(type)
        }
    }

    fun play(type: SfxType) {
        if (!enabled) return
        val samples = cache[type] ?: return
        executor.execute {
            try {
                val bufferBytes = samples.size * 2
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(bufferBytes)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(samples, 0, samples.size)
                track.play()
                val durationMs = (samples.size * 1000L) / SAMPLE_RATE + 25L
                Thread.sleep(durationMs)
                track.stop()
                track.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun synthesize(type: SfxType): ShortArray {
        val durationSec = when (type) {
            SfxType.SHOOT_PISTOL -> 0.08f
            SfxType.SHOOT_SHOTGUN -> 0.16f
            SfxType.SHOOT_PLASMA -> 0.11f
            SfxType.SHOOT_RAILGUN -> 0.22f
            SfxType.MELEE_SLASH -> 0.10f
            SfxType.DEFLECT -> 0.12f
            SfxType.CARD_PLAY -> 0.16f
            SfxType.EXPLOSION -> 0.28f
            SfxType.DASH -> 0.11f
            SfxType.PICKUP -> 0.18f
            SfxType.HIT_PLAYER -> 0.16f
        }
        val count = (SAMPLE_RATE * durationSec).toInt()
        val out = ShortArray(count)

        for (i in 0 until count) {
            val t = i.toFloat() / SAMPLE_RATE
            val progress = i.toFloat() / count
            val env = exp((-5.5f * progress).toDouble()).toFloat()

            val wave: Float = when (type) {
                SfxType.SHOOT_PISTOL -> {
                    val freq = 520f * (1f - progress * 0.72f)
                    val tone = sin(2.0 * PI * freq * t).toFloat()
                    val noise = (Random.nextFloat() * 2f - 1f) * 0.55f
                    (tone * 0.5f + noise) * env * 0.45f
                }
                SfxType.SHOOT_SHOTGUN -> {
                    val freq = 240f * (1f - progress * 0.65f)
                    val tone = sin(2.0 * PI * freq * t).toFloat()
                    val noise = (Random.nextFloat() * 2f - 1f) * 0.85f
                    (tone * 0.4f + noise) * env * 0.55f
                }
                SfxType.SHOOT_PLASMA -> {
                    val freq = 880f * (1f - progress * 0.65f)
                    sin(2.0 * PI * freq * t).toFloat() * env * 0.40f
                }
                SfxType.SHOOT_RAILGUN -> {
                    val freq = 1350f * (1f - progress * 0.80f)
                    val tone = sin(2.0 * PI * freq * t).toFloat()
                    val sub = sin(2.0 * PI * 140f * t).toFloat()
                    (tone * 0.65f + sub * 0.35f) * env * 0.55f
                }
                SfxType.MELEE_SLASH -> {
                    val noise = (Random.nextFloat() * 2f - 1f)
                    val sweep = sin(2.0 * PI * (320f + 420f * progress) * t).toFloat()
                    (noise * 0.65f + sweep * 0.35f) * env * 0.42f
                }
                SfxType.DEFLECT -> {
                    val f1 = sin(2.0 * PI * 1480f * t).toFloat()
                    val f2 = sin(2.0 * PI * 2220f * t).toFloat()
                    (f1 * 0.6f + f2 * 0.4f) * env * 0.45f
                }
                SfxType.CARD_PLAY -> {
                    val freq = if (progress < 0.45f) 587f else 880f
                    sin(2.0 * PI * freq * t).toFloat() * (1f - progress * 0.6f) * 0.42f
                }
                SfxType.EXPLOSION -> {
                    val noise = (Random.nextFloat() * 2f - 1f)
                    val rumble = sin(2.0 * PI * (95f * (1f - progress * 0.5f)) * t).toFloat()
                    (noise * 0.7f + rumble * 0.5f) * env * 0.65f
                }
                SfxType.DASH -> {
                    val noise = (Random.nextFloat() * 2f - 1f)
                    noise * sin(PI * progress).toFloat() * 0.38f
                }
                SfxType.PICKUP -> {
                    val freq = when {
                        progress < 0.33f -> 523f
                        progress < 0.66f -> 659f
                        else -> 1046f
                    }
                    sin(2.0 * PI * freq * t).toFloat() * 0.40f
                }
                SfxType.HIT_PLAYER -> {
                    val freq = 150f * (1f - progress * 0.5f)
                    sin(2.0 * PI * freq * t).toFloat() * env * 0.60f
                }
            }

            val clamped = (wave * 32767f).toInt().coerceIn(-32767, 32767)
            out[i] = clamped.toShort()
        }
        return out
    }
}
