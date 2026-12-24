package com.hypereffects.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.hypereffects.app.core.Prefs
import com.hypereffects.app.island.IslandService
import com.hypereffects.app.ui.AppRoot
import com.hypereffects.app.ui.HyperTheme
import com.hypereffects.app.ui.Page
import com.hypereffects.app.ui.runFastest

class MainActivity : ComponentActivity() {
    /** Page requested by a launcher shortcut, consumed by the UI. */
    private val request = mutableStateOf<Page?>(null)
    private val previewRequest = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) route(intent)
        setContent { HyperTheme { AppRoot(request, previewRequest) } }
    }

    override fun onResume() {
        super.onResume()
        runFastest()
        // Phones that had the old charging island on get the merged one.
        if (Prefs.unlockedMode == "pill" && !Prefs.islandEnabled) Prefs.islandEnabled = true
        IslandService.sync(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        route(intent)
    }

    private fun route(i: Intent) {
        when (i.action) {
            "com.hypereffects.app.open.SOUND" -> request.value = Page.SOUND
            "com.hypereffects.app.open.ANIMATION" -> request.value = Page.ANIMATION
            "com.hypereffects.app.open.ISLAND" -> request.value = Page.ISLAND
            "com.hypereffects.app.open.FIX" -> request.value = Page.FIX
            "com.hypereffects.app.open.PREVIEW" -> previewRequest.value = true
        }
    }
}
