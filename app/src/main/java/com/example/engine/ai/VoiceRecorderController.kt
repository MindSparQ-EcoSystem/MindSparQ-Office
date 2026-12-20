package com.example.engine.ai

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import com.example.core.security.BoundedStreamReader
import java.io.File

private const val TAG = "VoiceRecorder"

/**
 * Real Android MediaRecorder controller that captures compressed AAC/M4A voice clips
 * to app-private cache for multimodal Gemini audio transcription (English & Nepali).
 */
class VoiceRecorderController(private val context: Context) {

    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null

    fun startRecording(): Result<Unit> = runCatching {
        stopAndDiscard()
        val cacheDir = File(context.cacheDir, "voice_notes").apply { mkdirs() }
        val file = File(cacheDir, "voice_${System.currentTimeMillis()}.m4a")
        outputFile = file

        val mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }

        mediaRecorder.apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioSamplingRate(16_000)
            setAudioEncodingBitRate(64_000)
            setOutputFile(file.absolutePath)
            prepare()
            start()
        }
        recorder = mediaRecorder
    }.onFailure { e ->
        Log.e(TAG, "Failed to start voice recording", e)
        stopAndDiscard()
    }

    fun stopAndReadBytes(): Result<ByteArray> = runCatching {
        val active = recorder ?: throw IllegalStateException("No active recording.")
        val file = outputFile ?: throw IllegalStateException("Missing recording output file.")
        try {
            active.stop()
        } finally {
            runCatching { active.release() }
            recorder = null
        }
        val bytes = BoundedStreamReader.readFileBytesBounded(
            file,
            BoundedStreamReader.DEFAULT_MAX_AUDIO_BYTES,
            "Voice recording"
        )
        runCatching { file.delete() }
        outputFile = null
        if (bytes.isEmpty()) {
            throw IllegalStateException("Captured audio clip was empty.")
        }
        bytes
    }.onFailure {
        stopAndDiscard()
    }

    fun stopAndDiscard() {
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        recorder = null
        outputFile?.let { runCatching { it.delete() } }
        outputFile = null
    }
}
