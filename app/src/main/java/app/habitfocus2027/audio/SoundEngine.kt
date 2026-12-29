package app.habitfocus2027.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Zero-bloat synthesized PCM sound engine (zero MP3/OGG assets, 100% offline).
 * Produces:
 *  - Crisp ascending chime when checking off a habit
 *  - Soft muted pop when unchecking
 *  - Subtle mechanical watch tick / tock every second during Focus
 *  - Calm singing-bowl bell when a Focus/Break session ends
 */
object SoundEngine {
    private const val SAMPLE_RATE = 44100

    private val checkChime: ShortArray by lazy { generateCheckChime() }
    private val uncheckPop: ShortArray by lazy { generateUncheckPop() }
    private val tickHigh: ShortArray by lazy { generateWatchTick(2150.0, 0.22) }
    private val tickLow: ShortArray by lazy { generateWatchTick(1650.0, 0.17) }
    private val sessionBell: ShortArray by lazy { generateBell() }

    private var toggleTick = false

    fun playCheck() = playPcm(checkChime)
    fun playUncheck() = playPcm(uncheckPop)
    fun playBell() = playPcm(sessionBell)

    fun playTick() {
        toggleTick = !toggleTick
        playPcm(if (toggleTick) tickHigh else tickLow)
    }

    private fun playPcm(samples: ShortArray) {
        Thread {
            runCatching {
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
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(samples.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(samples, 0, samples.size)
                track.play()
                val durationMs = (samples.size * 1000L / SAMPLE_RATE) + 40L
                Thread.sleep(durationMs)
                track.stop()
                track.release()
            }
        }.start()
    }

    private fun generateCheckChime(): ShortArray {
        // Joyful game-win major arpeggio: C5 -> E5 -> G5 -> C6 with warm bell overtone
        val totalSec = 0.62
        val count = (SAMPLE_RATE * totalSec).toInt()
        val out = ShortArray(count)
        val noteFreqs = doubleArrayOf(523.25, 659.25, 783.99, 1046.50)
        val noteStarts = doubleArrayOf(0.00, 0.06, 0.12, 0.18)
        val noteDecays = doubleArrayOf(12.0, 12.0, 10.0, 6.2)
        val noteVols = doubleArrayOf(0.26, 0.26, 0.28, 0.34)

        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            var mix = 0.0
            for (n in noteFreqs.indices) {
                val nt = t - noteStarts[n]
                if (nt >= 0.0) {
                    val f = noteFreqs[n]
                    val attack = (nt / 0.012).coerceAtMost(1.0)
                    val env = attack * exp(-nt * noteDecays[n]) * noteVols[n]
                    val wave = sin(2.0 * PI * f * nt) * 0.78 + sin(2.0 * PI * f * 2.0 * nt) * 0.22
                    mix += wave * env
                }
            }
            out[i] = (mix.coerceIn(-0.98, 0.98) * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun generateUncheckPop(): ShortArray {
        val count = (SAMPLE_RATE * 0.065).toInt()
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val freq = 320.0 - t * 1400.0
            val env = exp(-t * 48.0) * 0.25
            val s = sin(2.0 * PI * freq * t)
            out[i] = (s * env * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun generateWatchTick(freqHz: Double, volume: Double): ShortArray {
        val count = (SAMPLE_RATE * 0.022).toInt()
        val out = ShortArray(count)
        val rng = Random(freqHz.toInt())
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val env = exp(-t * 260.0) * volume
            val click = sin(2.0 * PI * freqHz * t) * 0.7 + (rng.nextDouble() * 2.0 - 1.0) * 0.3
            out[i] = (click * env * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun generateBell(): ShortArray {
        val count = (SAMPLE_RATE * 0.9).toInt()
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val env = exp(-t * 4.2) * 0.38
            val s = sin(2.0 * PI * 528.0 * t) * 0.75 + sin(2.0 * PI * 1056.0 * t) * 0.25
            out[i] = (s * env * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }
}
