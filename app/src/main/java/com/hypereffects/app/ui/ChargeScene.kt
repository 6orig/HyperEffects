package com.hypereffects.app.ui

import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import android.widget.ImageView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.LottieConstants
import com.airbnb.lottie.compose.rememberLottieComposition
import com.hypereffects.app.core.AppLog
import com.hypereffects.app.core.BatteryInfo
import com.hypereffects.app.core.MediaKind
import com.hypereffects.app.core.MediaLibrary
import com.hypereffects.app.core.Prefs
import com.hypereffects.app.render.Frame
import com.hypereffects.app.render.Palette
import com.hypereffects.app.render.Preset
import com.hypereffects.app.render.Presets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun rememberPalette(): Palette {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    return remember(Prefs.colorSource, Prefs.customHue, config) { Palette.current(context) }
}

/** Runs one preset. [startAt] skips the opening, so thumbnails appear fully formed. */
@Composable
fun PresetCanvas(preset: Preset, level: Float, modifier: Modifier = Modifier, startAt: Float = 0f, halfRate: Boolean = Prefs.limitFps) {
    val palette = rememberPalette()
    val renderer = remember(preset.id) { preset.create() }
    val frame = remember { Frame(palette) }
    var elapsed by remember(preset.id) { mutableLongStateOf(0L) }
    LaunchedEffect(preset.id, halfRate) {
        var start = 0L
        var drawn = 0L
        while (true) withFrameNanos { now ->
            if (start == 0L) start = now - elapsed
            if (!halfRate || now - drawn > 30_000_000) {
                drawn = now
                elapsed = now - start
            }
        }
    }
    val speed = Prefs.speed
    val density = Prefs.density
    val scale = Prefs.scale
    val centerY = Prefs.centerY
    val backdrop = when (Prefs.backdrop) { "black" -> 0f; "glass" -> .25f; else -> 1f }
    Canvas(modifier.fillMaxSize().clipToBounds()) {
        frame.palette = palette
        frame.w = size.width
        frame.h = size.height
        frame.t = startAt + elapsed / 1e9f * speed
        frame.level = level
        frame.density = density
        frame.scale = scale
        frame.centerY = centerY
        frame.backdrop = backdrop
        drawIntoCanvas { renderer.draw(it.nativeCanvas, frame) }
    }
}

/** The user's own video, picture or Lottie file. Calls [onError] if it can't be shown. */
@Composable
private fun MediaAnimation(file: File, kind: MediaKind, withSound: Boolean, onError: () -> Unit) {
    val crop = Prefs.videoFit == "crop"
    when (kind) {
        MediaKind.VIDEO -> AndroidView(
            factory = { VideoTexture(it, file, withSound, onError) },
            update = { it.setCrop(crop) },
            modifier = Modifier.fillMaxSize(),
        )
        MediaKind.IMAGE -> {
            val drawable by produceState<Drawable?>(null, file) {
                value = withContext(Dispatchers.IO) {
                    runCatching {
                        ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)) { d, info, _ ->
                            d.setTargetSampleSize(maxOf(1, maxOf(info.size.width, info.size.height) / 2400 + 1).let { if (maxOf(info.size.width, info.size.height) <= 2400) 1 else it })
                        }
                    }.getOrNull()
                } ?: run { onError(); null }
            }
            AndroidView(
                factory = { ImageView(it) },
                update = { v ->
                    v.scaleType = if (crop) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
                    if (v.drawable !== drawable) {
                        v.setImageDrawable(drawable)
                        (drawable as? AnimatedImageDrawable)?.apply {
                            repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                            start()
                        }
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        else -> {
            val result = rememberLottieComposition(LottieCompositionSpec.File(file.path))
            LaunchedEffect(result.isFailure) { if (result.isFailure) onError() }
            LottieAnimation(
                composition = result.value,
                iterations = LottieConstants.IterateForever,
                speed = Prefs.speed,
                contentScale = if (crop) ContentScale.Crop else ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private class VideoTexture(
    context: android.content.Context,
    private val file: File,
    private val withSound: Boolean,
    private val onError: () -> Unit,
) : TextureView(context), TextureView.SurfaceTextureListener {
    private var player: MediaPlayer? = null
    private var crop = true
    private var vw = 0
    private var vh = 0

    init {
        isOpaque = false
        surfaceTextureListener = this
    }

    fun setCrop(value: Boolean) {
        crop = value
        fit()
    }

    private fun fit() {
        if (vw == 0 || vh == 0 || width == 0) return
        val sx = width / vw.toFloat()
        val sy = height / vh.toFloat()
        val s = if (crop) maxOf(sx, sy) else minOf(sx, sy)
        setTransform(Matrix().apply { setScale(s / sx, s / sy, width / 2f, height / 2f) })
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
        val mp = MediaPlayer()
        player = mp
        try {
            file.inputStream().use { mp.setDataSource(it.fd) }
            mp.setSurface(Surface(st))
            mp.isLooping = true
            val v = if (withSound) Prefs.volume else 0f
            mp.setVolume(v, v)
            mp.setOnVideoSizeChangedListener { _, a, b -> vw = a; vh = b; fit() }
            mp.setOnPreparedListener { it.start() }
            mp.setOnErrorListener { _, what, extra ->
                AppLog.e("video", "This phone couldn't play the video (error $what/$extra)")
                onError()
                true
            }
            mp.prepareAsync()
        } catch (e: Exception) {
            AppLog.e("video", "Couldn't open the video", e)
            onError()
        }
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = fit()
    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        player?.release()
        player = null
        return true
    }
}

/** The animation alone, preset or imported. Falls back to a preset if a file won't play. */
@Composable
fun AnimationLayer(ref: String, level: Float, withSound: Boolean = false, startAt: Float = 0f) {
    var broken by remember(ref) { mutableStateOf(false) }
    val item = MediaLibrary.item(ref)
    val file = MediaLibrary.file(ref)
    val preset = Presets.byRef(ref) ?: if (item == null || file == null || broken) Presets.all.first() else null
    if (preset != null) PresetCanvas(preset, level, startAt = startAt)
    else MediaAnimation(file!!, item!!.kind, withSound) { broken = true }
}

/** The whole charging screen: backdrop, animation and readouts. Always drawn on dark. */
@Composable
fun ChargeScene(ref: String, battery: BatteryInfo, modifier: Modifier = Modifier, withSound: Boolean = false) {
    val dark = MaterialTheme.colorScheme
    val isPreset = Presets.byRef(ref) != null
    val backdrop = when (Prefs.backdrop) {
        "black" -> Brush.verticalGradient(listOf(Color.Black, Color.Black))
        "glass" -> Brush.verticalGradient(listOf(Color.Black.copy(alpha = Prefs.glassDim), Color.Black.copy(alpha = Prefs.glassDim)))
        else -> Brush.verticalGradient(listOf(dark.surface, dark.surfaceContainer, dark.surface))
    }
    BoxWithConstraints(modifier.fillMaxSize().background(backdrop)) {
        AnimationLayer(ref, battery.level / 100f, withSound)
        val h = maxHeight
        val r = minOf(maxWidth, h * .62f) * .33f * Prefs.scale

        if (Prefs.showClock) Clock(Modifier.align(Alignment.TopCenter).padding(top = h * .09f))
        if (Prefs.showPercent) {
            Box(
                Modifier.fillMaxSize().offset(y = if (isPreset) h * (Prefs.centerY - .5f) else h * .16f),
                contentAlignment = Alignment.Center,
            ) { Percent(battery.level, r) }
        }
        Readouts(battery, Modifier.align(Alignment.BottomCenter).padding(bottom = h * .11f, start = 24.dp, end = 24.dp))
    }
}

private val legible = Shadow(Color.Black.copy(alpha = .45f), blurRadius = 18f)

@Composable
fun Percent(level: Int, radius: Dp, scale: Float = Prefs.textScale) {
    val size = with(LocalDensity.current) { (radius * .74f * scale).toSp() }
    Row(verticalAlignment = Alignment.Top) {
        Text("$level", color = Color.White, style = TextStyle(fontSize = size, lineHeight = size, fontWeight = FontWeight.Medium, letterSpacing = (-0.03).sp * size.value, shadow = legible))
        Text("%", color = Color.White.copy(alpha = .8f), style = TextStyle(fontSize = size * .38f, lineHeight = size * .5f, fontWeight = FontWeight.Medium, shadow = legible), modifier = Modifier.padding(top = radius * .07f))
    }
}

@Composable
private fun Clock(modifier: Modifier) {
    val now by produceState(Date()) {
        while (true) {
            value = Date()
            delay(60_000 - System.currentTimeMillis() % 60_000)
        }
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            DateFormat.getTimeInstance(DateFormat.SHORT).format(now),
            style = MaterialTheme.typography.displayMedium.copy(shadow = legible), color = Color.White,
        )
        Text(
            SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now),
            style = MaterialTheme.typography.titleSmall.copy(shadow = legible), color = Color.White.copy(alpha = .8f),
        )
    }
}

@Composable
private fun Readouts(b: BatteryInfo, modifier: Modifier) {
    val detail = listOfNotNull(
        "%.1f W".format(b.watts).takeIf { Prefs.showWatts && b.watts >= .1f },
        "%.1f °C".format(b.tempC).takeIf { Prefs.showTemp && b.tempC > 0 },
        b.etaLabel.takeIf { Prefs.showEta },
    ).joinToString("  ·  ")
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (Prefs.message.isNotBlank()) {
            Text(Prefs.message, style = MaterialTheme.typography.headlineSmall.copy(shadow = legible), color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 420.dp))
        }
        if (Prefs.showSpeed) Text(b.speedLabel, style = MaterialTheme.typography.titleMedium.copy(shadow = legible), color = MaterialTheme.colorScheme.primary)
        if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodyMedium.copy(shadow = legible), color = Color.White.copy(alpha = .85f), textAlign = TextAlign.Center)
    }
}
