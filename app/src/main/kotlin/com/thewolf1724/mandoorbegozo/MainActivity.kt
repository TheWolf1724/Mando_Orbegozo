// Mando Orbegozo — Autor: TheWolf1724
package com.thewolf1724.mandoorbegozo

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.thewolf1724.mandoorbegozo.ui.App

const val BANNER = """╔══════════════════════════════════════════════════════╗
║                                                      ║
║             M A N D O   O R B E G O Z O              ║
║                    by TheWolf1724                    ║
║                                                      ║
╚══════════════════════════════════════════════════════╝"""

class MainActivity : ComponentActivity() {
    private val model: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            BANNER.lines().forEach { Log.i("MandoOrbegozo", it) }
            Log.i("MandoOrbegozo", "Versión ${BuildConfig.VERSION_NAME}")
        }
        setContent { App(model) }
    }

    /** Nada se sigue emitiendo con la app fuera de la pantalla. */
    override fun onStop() {
        super.onStop()
        model.pause()
        model.stopRepeat()
    }
}
