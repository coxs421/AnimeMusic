package com.ercris.animemusic

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File

class Recorder(private val context: Context) {
    private var rec: MediaRecorder? = null
    private var file: File? = null

    fun start(): File {
        abort()
        val output = File(context.cacheDir, "sample.m4a")
        output.delete()
        val recorder = if (Build.VERSION.SDK_INT >= 31) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }

        try {
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            recorder.setAudioSamplingRate(44100)
            recorder.setAudioEncodingBitRate(128_000)
            recorder.setOutputFile(output.absolutePath)
            recorder.prepare()
            recorder.start()
            rec = recorder
            file = output
            return output
        } catch (e: Exception) {
            runCatching { recorder.reset() }
            runCatching { recorder.release() }
            output.delete()
            throw e
        }
    }

    fun stop(): File? {
        val recorder = rec ?: return null
        val output = file
        var recordingSucceeded = true
        try {
            recorder.stop()
        } catch (_: RuntimeException) {
            recordingSucceeded = false
        } finally {
            runCatching { recorder.release() }
            rec = null
            file = null
        }

        if (!recordingSucceeded) {
            output?.delete()
            return null
        }
        return output?.takeIf { it.exists() && it.length() > 0 } ?: run {
            output?.delete()
            null
        }
    }

    /** Detiene y elimina cualquier grabación parcial o temporal. */
    fun abort() {
        val recorder = rec
        rec = null
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        file?.delete()
        file = null
        File(context.cacheDir, "sample.m4a").delete()
    }
}
