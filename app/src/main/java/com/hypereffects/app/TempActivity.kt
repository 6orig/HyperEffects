package com.hypereffects.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.hypereffects.app.core.Prefs
import com.hypereffects.app.core.TempDesign
import com.hypereffects.app.core.TempMode
import com.hypereffects.app.core.rememberBattery
import com.hypereffects.app.render.TempCanvas
import kotlinx.coroutines.delay
import org.json.JSONObject

/** The full-screen freezing or overheating animation. Tap to close. */
class TempActivity : ComponentActivity() {
    private var design by mutableStateOf<TempDesign?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!read(intent)) return
        setShowWhenLocked(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent {
            val d = design ?: return@setContent
            val battery by rememberBattery()
            val show = remember { Animatable(0f) }
            LaunchedEffect(d) {
                show.animateTo(1f, tween(450))
                delay(Prefs.tempSeconds * 1000L)
                show.animateTo(0f, tween(450))
                finish()
            }
            Box(
                Modifier.fillMaxSize().graphicsLayer { alpha = show.value }
                    .clickable(remember { MutableInteractionSource() }, null) { finish() },
            ) {
                TempCanvas(d, Modifier.fillMaxSize())
                Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(32.dp, 0.dp, 32.dp, 96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("%.1f °C".format(battery.tempC), color = Color.White, fontSize = 56.sp, fontWeight = FontWeight.Bold)
                    Text(
                        d.message.ifBlank { if (d.mode == TempMode.COLD) "Your phone is freezing" else "Your phone is too hot" },
                        color = Color.White, fontSize = 18.sp, textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        read(intent)
    }

    private fun read(i: Intent): Boolean {
        val d = runCatching { TempDesign.fromJson(JSONObject(i.getStringExtra(EXTRA)!!)) }.getOrNull()
        if (d == null) finish() else design = d
        return d != null
    }

    companion object {
        private const val EXTRA = "design"

        fun intent(context: Context, d: TempDesign) = Intent(context, TempActivity::class.java).putExtra(EXTRA, d.toJson().toString())
    }
}
