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
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.hypereffects.app.core.AppLog
import com.hypereffects.app.core.BatteryInfo
import com.hypereffects.app.core.MediaKind
import com.hypereffects.app.core.MediaLibrary
import com.hypereffects.app.core.Prefs
import com.hypereffects.app.render.Frame
import com.hypereffects.app.render.Opening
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
import kotlin.math.roundToInt

@Composable
fun rememberPalette(): Palette {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    return remember(Prefs.colorSource, Prefs.customHue, Prefs.vivid, config) { Palette.current(context) }
}

/** Runs one preset. [startAt] skips the opening, so thumbnails appear fully formed. */
@Composable
fun PresetCanvas(
    preset: Preset, level: Float, modifier: Modifier = Modifier,
    startAt: Float = 0f, halfRate: Boolean = Prefs.limitFps, detail: Float = 1f, opening: Boolean = false,
) {
    val palette = rememberPalette()
    val renderer = remember(preset.id) { preset.create() }
    val frame = remember { Frame(palette) }
    val burst = remember(opening) { if (opening) Opening() else null }
    var elapsed by remember(preset.id) { mutableLongStateOf(0L) }
    // Drops when this phone can't keep up, which thins out particles instead of stuttering.
    var quality by remember(preset.id) { mutableFloatStateOf(1f) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(preset.id, halfRate) {
        var start = 0L
        var drawn = 0L
        var last = 0L
        var frames = 0
        var slow = 0
        // Previews stand still while the full-screen animation plays over them, so it gets all the speed.
        while (true) if (startAt > 0f && !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            start = 0L
            last = 0L
            delay(100)
        } else withFrameNanos { now ->
            if (start == 0L) start = now - elapsed
            if (last != 0L) {
                frames++
                if (now - last > 26_000_000) slow++
            }
            last = now
            if (frames == 40) {
                if (slow > 20 && quality > .4f) quality *= .7f
                frames = 0
                slow = 0
            }
            if (!halfRate || now - drawn > 30_000_000) {
                drawn = now
                elapsed = now - start
            }
        }
    }
    val speed = Prefs.speed
    val density = Prefs.density * detail
    val shutter = Prefs.motionBlur * .1f
    val scale = Prefs.scale
    val centerY = Prefs.centerY
    Canvas(modifier.fillMaxSize().clipToBounds()) {
        frame.palette = palette
        frame.w = size.width
        frame.h = size.height
        frame.t = startAt + elapsed / 1e9f * speed
        frame.level = level
        frame.density = density * quality
        frame.shutter = shutter
        frame.scale = scale
        frame.centerY = centerY
        drawIntoCanvas {
            renderer.draw(it.nativeCanvas, frame)
            burst?.draw(it.nativeCanvas, frame)
        }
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
fun AnimationLayer(ref: String, level: Float, withSound: Boolean = false, startAt: Float = 0f, opening: Boolean = false) {
    var broken by remember(ref) { mutableStateOf(false) }
    val item = MediaLibrary.item(ref)
    val file = MediaLibrary.file(ref)
    val preset = Presets.byRef(ref) ?: if (item == null || file == null || broken) Presets.all.first() else null
    if (preset != null) PresetCanvas(preset, level, startAt = startAt, opening = opening)
    else MediaAnimation(file!!, item!!.kind, withSound) { broken = true }
}

/** Quick off the mark, then a long settle. */
private val Settle = CubicBezierEasing(.16f, 1f, .3f, 1f)

/**
 * The whole charging screen: what's behind it, the animation and the readouts.
 *
 * [visible] runs 0 to 1 as the screen opens and back as it closes ([leaving]). [behind] is a blurred
 * picture of the screen, for phones that can't blur it live.
 */
@Composable
fun ChargeScene(
    ref: String, battery: BatteryInfo, modifier: Modifier = Modifier, withSound: Boolean = false,
    visible: () -> Float = { 1f }, leaving: Boolean = false, behind: ImageBitmap? = null, blurred: Boolean = true,
) {
    val dark = MaterialTheme.colorScheme
    val isPreset = Presets.byRef(ref) != null
    // Without any blur, sharp text behind would fight with the readouts, so darken it more.
    val dim = if (blurred || Prefs.glassBlur == 0) Prefs.glassDim else maxOf(Prefs.glassDim, .55f)
    val backdrop = when (Prefs.backdrop) {
        "black" -> Brush.verticalGradient(listOf(Color.Black, Color.Black))
        "tonal" -> Brush.verticalGradient(listOf(dark.surface, dark.surfaceContainer, dark.surface))
        // A little darker at the top and bottom, where the clock and the readouts are.
        else -> Brush.verticalGradient(
            0f to Color.Black.copy(alpha = (dim * 1.35f).coerceAtMost(1f)), .3f to Color.Black.copy(alpha = dim),
            .7f to Color.Black.copy(alpha = dim), 1f to Color.Black.copy(alpha = (dim * 1.6f).coerceAtMost(1f)),
        )
    }
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(1100, easing = Settle)) }

    BoxWithConstraints(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = visible() }) {
            if (behind != null) Image(behind, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds, filterQuality = FilterQuality.High)
            Box(Modifier.fillMaxSize().background(backdrop))
        }
        // The animation itself stays solid: it zooms and defocuses out of the way, then goes.
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                val v = visible()
                alpha = (v * 1.6f).coerceAtMost(1f)
                if (leaving) {
                    val gone = 1 - v
                    scaleX = 1 + .45f * gone * gone
                    scaleY = scaleX
                    filmSmear(gone * 22.dp.toPx(), gone * 22.dp.toPx())
                } else if (!isPreset) {
                    scaleX = 1.12f - .12f * enter.value
                    scaleY = scaleX
                }
            },
        ) { AnimationLayer(ref, battery.level / 100f, withSound, opening = isPreset && Prefs.opening) }

        val h = maxHeight
        val r = minOf(maxWidth, h * .62f) * .33f * Prefs.scale
        // Text slides in from its own edge, blurred by its speed, and leaves the same way.
        fun slide(from: Float) = Modifier.graphicsLayer {
            val away = if (leaving) 1 - visible() else 1 - enter.value
            translationY = from * away * 90.dp.toPx()
            alpha = (1 - away * 1.3f).coerceIn(0f, 1f)
            filmSmear(0f, away * 26.dp.toPx())
        }
        if (Prefs.showClock) Clock(Modifier.align(Alignment.TopCenter).padding(top = h * .09f).then(slide(-1f)))
        if (Prefs.showPercent) {
            Box(
                Modifier.fillMaxSize().offset(y = if (isPreset) h * (Prefs.centerY - .5f) else h * .16f).graphicsLayer {
                    val away = if (leaving) 1 - visible() else 1 - enter.value
                    val s = if (leaving) 1 + .45f * away * away else 1 - .55f * away
                    scaleX = s
                    scaleY = s
                    alpha = (1 - away * 1.2f).coerceIn(0f, 1f)
                    filmSmear(if (leaving) away * 18.dp.toPx() else 0f, away * 18.dp.toPx())
                },
                contentAlignment = Alignment.Center,
            ) { Percent((battery.level * enter.value).roundToInt(), r) }
        }
        Readouts(battery, Modifier.align(Alignment.BottomCenter).padding(bottom = h * .11f, start = 24.dp, end = 24.dp).then(slide(1f)))
    }
}

/** Stands in for a blurred wallpaper behind previews, in the wallpaper's own colours. */
@Composable
fun Modifier.previewBackdrop(): Modifier {
    val s = MaterialTheme.colorScheme
    return when (Prefs.backdrop) {
        "black" -> background(Color.Black)
        "tonal" -> background(s.surface)
        else -> background(
            Brush.linearGradient(
                0f to lerpColor(s.surface, s.tertiaryContainer, .75f), .5f to lerpColor(s.surface, s.primaryContainer, .35f), 1f to lerpColor(s.surface, s.primaryContainer, .95f),
            ),
        )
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
        if (Prefs.showSpeed) Text(b.speedLabel, style = MaterialTheme.typography.titleMedium.copy(shadow = legible), color = lerpColor(MaterialTheme.colorScheme.primary, Color.White, .7f))
        if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodyMedium.copy(shadow = legible), color = Color.White.copy(alpha = .85f), textAlign = TextAlign.Center)
    }
}
