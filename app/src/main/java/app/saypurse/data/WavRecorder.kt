package app.saypurse.data

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread

/** Records 16 kHz mono 16-bit PCM and writes it as a WAV file on [stop]. */
class WavRecorder {
    private val sampleRate = 16_000
    private var record: AudioRecord? = null
    private var worker: Thread? = null
    @Volatile private var running = false

    /**
     * Muted: the mic stays open but what it hears is dropped, so the Owner can stop, think and pick up
     * again in the same recording. Nothing said while muted is kept or sent.
     */
    @Volatile var muted = false

    /** How loud the last moment was, 0..1, for the listening animation. */
    @Volatile var level: Float = 0f
        private set

    /**
     * Seconds of the recording that sounded like a voice: loud enough and clearly above the room's own
     * background noise. Near zero means nobody spoke, and the clip must not be sent: speech-to-text
     * models invent words (and amounts) from silence.
     */
    @Volatile var voicedSeconds: Double = 0.0
        private set
    private var floorDb = QUIET_ROOM_DB
    private var smoothDb = -90.0

    /** True when the last recording had enough speech in it to be worth sending. */
    val heardVoice: Boolean get() = voicedSeconds >= MIN_VOICED_SECONDS
    private val pcm = ByteArrayOutputStream()

    @SuppressLint("MissingPermission") // caller checks RECORD_AUDIO first
    fun start() {
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        val rec = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION, sampleRate,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf * 4
        )
        pcm.reset()
        muted = false
        voicedSeconds = 0.0
        floorDb = QUIET_ROOM_DB
        smoothDb = -90.0
        record = rec
        running = true
        rec.startRecording()
        worker = thread(name = "wav-recorder") {
            val buf = ByteArray(minBuf)
            while (running) {
                val n = rec.read(buf, 0, buf.size)
                if (n > 0 && muted) {
                    level = 0f
                } else if (n > 0) {
                    synchronized(pcm) { pcm.write(buf, 0, n) }
                    level = rms(buf, n)
                    countVoice(n)
                }
            }
        }
    }

    /** Stops recording and writes [out]. Returns the length in seconds. */
    fun stop(out: File): Double {
        running = false
        muted = false
        level = 0f
        worker?.join()
        record?.run { stop(); release() }
        record = null
        val data = synchronized(pcm) { pcm.toByteArray() }
        out.parentFile?.mkdirs()
        out.outputStream().use { os ->
            os.write(wavHeader(data.size))
            os.write(data)
        }
        return data.size / (sampleRate * 2.0)
    }

    private var lastDb = -90.0

    /** Adds this chunk to [voicedSeconds] when it is speech rather than silence or steady background noise. */
    private fun countVoice(n: Int) {
        val db = lastDb
        val secs = n / (sampleRate * 2.0)
        smoothDb += (db - smoothDb) * 0.3
        // The background noise: starts at a quiet room, drops to the quietest moment heard, and creeps up
        // (2 dB a second) under a steady noise such as a fan, so that noise stops counting as a voice.
        floorDb = if (smoothDb < floorDb) smoothDb else floorDb + 2.0 * secs
        if (db > VOICE_DB && db > floorDb + 10) voicedSeconds += secs
    }

    private fun rms(buf: ByteArray, n: Int): Float {
        var sum = 0.0
        var i = 0
        while (i + 1 < n) {
            val v = ((buf[i].toInt() and 0xff) or (buf[i + 1].toInt() shl 8)).toShort().toDouble()
            sum += v * v
            i += 2
        }
        val r = kotlin.math.sqrt(sum / (n / 2).coerceAtLeast(1)) / 32768.0
        // On a decibel scale, so quiet speech still moves things: about -55 dB (room) to -15 dB (loud voice).
        val db = 20 * kotlin.math.log10(r.coerceAtLeast(1e-6))
        lastDb = db
        return ((db + 55) / 40).coerceIn(0.0, 1.0).toFloat()
    }

    private fun wavHeader(dataLen: Int): ByteArray =
        ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + dataLen); put("WAVE".toByteArray())
            put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1)
            putInt(sampleRate); putInt(sampleRate * 2); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(dataLen)
        }.array()

    companion object {
        /** Louder than this (dBFS) can be a voice; a quiet room sits around -60 to -50. */
        const val VOICE_DB = -45.0
        const val QUIET_ROOM_DB = -60.0
        /** Less speech than this and the clip is treated as silence. */
        const val MIN_VOICED_SECONDS = 0.35
    }
}
