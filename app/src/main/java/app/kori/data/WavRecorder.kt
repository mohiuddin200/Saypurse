package app.kori.data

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
        record = rec
        running = true
        rec.startRecording()
        worker = thread(name = "wav-recorder") {
            val buf = ByteArray(minBuf)
            while (running) {
                val n = rec.read(buf, 0, buf.size)
                if (n > 0) synchronized(pcm) { pcm.write(buf, 0, n) }
            }
        }
    }

    /** Stops recording and writes [out]. Returns the length in seconds. */
    fun stop(out: File): Double {
        running = false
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

    private fun wavHeader(dataLen: Int): ByteArray =
        ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + dataLen); put("WAVE".toByteArray())
            put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1)
            putInt(sampleRate); putInt(sampleRate * 2); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(dataLen)
        }.array()
}
