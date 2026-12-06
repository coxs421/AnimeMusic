package com.ercris.animemusic

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File

class Recorder(private val context: Context) {
    private var rec: MediaRecorder? = null
    private var file: File? = null

    fun start(): File {
        val f = File(context.cacheDir, "sample.m4a").also { it.delete() }
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
        r.setAudioSource(MediaRecorder.AudioSource.MIC)
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        r.setAudioSamplingRate(44100)
        r.setAudioEncodingBitRate(128_000)
        r.setOutputFile(f.absolutePath)
        r.prepare()
        r.start()
        rec = r; file = f
        return f
    }

    fun stop(): File? {
        val r = rec ?: return null
        try { r.stop() } catch (_: RuntimeException) { file?.delete() }
        r.release(); rec = null
        return file?.takeIf { it.exists() && it.length() > 0 }
    }
}
