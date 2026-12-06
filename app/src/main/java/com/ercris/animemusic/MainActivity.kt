package com.ercris.animemusic

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.content.Intent

class MainActivity : Activity() {
    private val bg = Color.rgb(9, 12, 31)
    private val cyan = Color.rgb(48, 220, 255)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 36, 28, 36)
            setBackgroundColor(bg)
        }
        val title = TextView(this).apply {
            text = "♪  ANIME MUSIC"
            textSize = 30f
            setTextColor(cyan)
            gravity = Gravity.CENTER
        }
        val subtitle = TextView(this).apply {
            text = "¿Qué canción de anime es?"
            textSize = 16f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 36)
        }
        val mic = Button(this).apply {
            text = "🎙  Identificar con micrófono (20 s)"
            setOnClickListener { status.text = "La captura de audio se incorporará en la siguiente etapa." }
        }
        val file = Button(this).apply {
            text = "Seleccionar archivo de audio"
            setOnClickListener {
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "audio/*"
                }
                startActivityForResult(intent, 41)
            }
        }
        val status = TextView(this).apply {
            text = "Identifica canciones, artistas y openings/endings de anime."
            textSize = 14f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 30, 0, 0)
        }
        root.addView(title)
        root.addView(subtitle)
        root.addView(mic, LinearLayout.LayoutParams(-1, -2))
        root.addView(file, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 14 })
        root.addView(status)
        setContentView(root)
    }
}
