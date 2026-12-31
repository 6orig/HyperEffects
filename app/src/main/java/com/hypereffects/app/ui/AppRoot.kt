package com.hypereffects.app.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SmartButton
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.hypereffects.app.ChargeActivity
import com.hypereffects.app.core.ChargeHandler
import com.hypereffects.app.core.Engine
import com.hypereffects.app.core.Prefs
import com.hypereffects.app.core.SoundPlayer
import com.hypereffects.app.core.TempService
import kotlinx.coroutines.launch

/** Pages with an icon are on the floating bar; the rest open from one of them. */
enum class Page(val label: String = "", val icon: ImageVector? = null) {
    HOME("Home", Icons.Rounded.Home),
    ANIMATION("Animation", Icons.Rounded.AutoAwesome),
    FINGERPRINT("Finger print", Icons.Rounded.Fingerprint),
    ISLAND("Island", Icons.Rounded.SmartButton),
    SOUND("Sound", Icons.Rounded.MusicNote),
    TEMPDES("TempDes", Icons.Rounded.Thermostat),
    SETTINGS("Settings", Icons.Rounded.Settings),
    LOOK, FIX, HISTORY, LOG, STOCK, FINDER, EDITOR, TWEAKS;

    val isTab get() = icon != null
}

/** Shows a short message at the bottom of the screen. */
val LocalToast = staticCompositionLocalOf<(String) -> Unit> { {} }

@Composable
fun AppRoot(request: MutableState<Page?>, previewRequest: MutableState<Boolean>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    val saver = rememberSaveableStateHolder()
    // Page names from the current tab inwards, e.g. "SETTINGS,FIX,LOG".
    var trail by rememberSaveable { mutableStateOf(Page.HOME.name) }
    val pages = trail.split(',').map(Page::valueOf)
    val page = pages.last()

    // Pages sit left to right in bar order, with deeper pages further right, and slide accordingly.
    val rank = pages.size * 100 + page.ordinal
    val travel = remember { intArrayOf(rank, 1) }
    if (travel[0] != rank) {
        travel[1] = if (rank > travel[0]) 1 else -1
        travel[0] = rank
    }

    val open: (Page) -> Unit = { p -> trail = if (p.isTab) p.name else "$trail,${p.name}" }
    val back: () -> Unit = { trail = if (',' in trail) trail.substringBeforeLast(',') else Page.HOME.name }

    LaunchedEffect(request.value) {
        request.value?.let {
            trail = if (it.isTab) it.name else "${Page.HOME.name},${it.name}"
            request.value = null
        }
    }
    LaunchedEffect(previewRequest.value) {
        if (previewRequest.value) {
            previewRequest.value = false
            ChargeHandler.preview(context)
        }
    }
    // Find out which engine is really alive each time the app comes to the front.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { scope.launch { Engine.ping(context) } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (ChargeActivity.current == null) SoundPlayer.stop() }
    LaunchedEffect(Prefs.enabled, Prefs.engine, Prefs.shouldMuteStock) { Engine.sync(context) }
    LaunchedEffect(Prefs.tempEnabled) { TempService.sync(context) }

    val dark = isDark()
    val view = LocalView.current
    SideEffect {
        (view.context as? Activity)?.window?.let { w ->
            WindowInsetsControllerCompat(w, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }

    BackHandler(page != Page.HOME, back)
    val toast: (String) -> Unit = { m ->
        scope.launch {
            snack.currentSnackbarData?.dismiss()
            snack.showSnackbar(m)
        }
    }
    CompositionLocalProvider(LocalToast provides toast) {
        val style = LocalUiStyle.current
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Box(with(style) { Modifier.fillMaxSize().wallpaper(MaterialTheme.colorScheme.surface) }) {
                AnimatedContent(page, transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(200)) using null }, label = "page") { p ->
                    Box(Modifier.fillMaxSize().then(pageMotion { travel[1] })) { saver.SaveableStateProvider(p.name) {
                        when (p) {
                            Page.HOME -> HomeScreen(open)
                            Page.ANIMATION -> AnimationScreen(open)
                            Page.ISLAND -> IslandScreen()
                            Page.FINGERPRINT -> FingerprintScreen()
                            Page.SOUND -> SoundScreen(open)
                            Page.TEMPDES -> TempScreen()
                            Page.SETTINGS -> SettingsScreen(open)
                            Page.LOOK -> LookScreen(back)
                            Page.FIX -> FixScreen(back, open)
                            Page.HISTORY -> HistoryScreen(back)
                            Page.LOG -> LogScreen(back)
                            Page.STOCK -> StockSoundsScreen(back)
                            Page.FINDER -> HookFinderScreen(back)
                            Page.EDITOR -> EditorScreen(back)
                            Page.TWEAKS -> TweaksScreen(back)
                        }
                    } }
                }
                val surface = MaterialTheme.colorScheme.surface
                // The editor needs the bottom of the screen for its controls.
                if (page != Page.EDITOR) Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(120.dp)
                        .background(Brush.verticalGradient(listOf(surface.copy(alpha = 0f), surface.copy(alpha = .92f)))),
                )
                SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 88.dp))
                if (page != Page.EDITOR) FloatingBar(pages.first(), open, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}

/** The highlight is one piece that slides between tabs, its front edge ahead of its back edge. */
@Composable
private fun FloatingBar(current: Page, onSelect: (Page) -> Unit, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val tabs = Page.entries.filter { it.isTab }
    val spots = remember { mutableStateMapOf<Page, Pair<Float, Float>>() }
    val at = spots[current] ?: (0f to 0f)
    val order = tabs.indexOf(current)
    val move = remember { intArrayOf(order, 1) }
    if (move[0] != order) {
        move[1] = if (order > move[0]) 1 else -1
        move[0] = order
    }
    val placed = spots.size == tabs.size
    val quick = spring<Float>(.78f, 900f)
    val slow = spring<Float>(.82f, 320f)
    val left by animateFloatAsState(at.first, if (!placed) snap() else if (move[1] > 0) slow else quick, label = "left")
    val right by animateFloatAsState(at.second, if (!placed) snap() else if (move[1] > 0) quick else slow, label = "right")
    val style = LocalUiStyle.current
    Surface(
        modifier.navigationBarsPadding().padding(bottom = 14.dp),
        shape = if (style == UiStyle.ONEUI || style == UiStyle.NOTHING) RoundedCornerShape(style.corner) else CircleShape,
        color = if (style == UiStyle.GLASS) scheme.surfaceContainerHighest.copy(alpha = .72f) else scheme.surfaceContainerHighest,
        border = style.border(isDark()), shadowElevation = if (style == UiStyle.GLASS) 0.dp else 6.dp,
    ) {
        Row(
            Modifier.padding(6.dp).drawBehind {
                val w = (right - left).coerceAtLeast(0f)
                // Stretching thins it, like a drop being pulled along.
                val stretch = ((w - (at.second - at.first)) / size.width).coerceIn(0f, .5f)
                val tall = size.height * (1 - stretch * .55f)
                drawRoundRect(scheme.primary, Offset(left, (size.height - tall) / 2), Size(w, tall), CornerRadius(tall / 2))
            }.selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            for (p in tabs) {
                val on = p == current
                val touch = remember { MutableInteractionSource() }
                val fg by animateColorAsState(if (on) scheme.onPrimary else scheme.onSurfaceVariant, label = "fg")
                val hop = remember { Animatable(0f) }
                LaunchedEffect(on) {
                    if (on) {
                        hop.animateTo(1f, tween(110))
                        hop.animateTo(0f, spring(.35f, 420f))
                    }
                }
                Row(
                    Modifier.onPlaced { val x = it.positionInParent().x; spots[p] = x to x + it.size.width }
                        .height(52.dp).clip(CircleShape)
                        .selectable(on, touch, LocalIndication.current, role = Role.Tab) { onSelect(p) }
                        .pressBounce(touch, .12f)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        p.icon!!, p.label.takeIf { !on }, tint = fg,
                        modifier = Modifier.graphicsLayer {
                            val k = hop.value
                            translationY = -5.dp.toPx() * k
                            scaleX = 1 + .16f * k
                            scaleY = scaleX
                            rotationZ = -10 * k * move[1]
                            smear(0f, 5.dp.toPx() * k * (1 - k))
                        },
                    )
                    AnimatedVisibility(on, enter = fadeIn(tween(220, 60)) + expandHorizontally(spring(.8f, 420f)), exit = fadeOut(tween(90)) + shrinkHorizontally(spring(1f, 700f))) {
                        Text(p.label, color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1, modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
        }
    }
}
