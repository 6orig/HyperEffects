package com.hypereffects.app.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Settings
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
import kotlinx.coroutines.launch

/** Pages with an icon are on the floating bar; the rest open from one of them. */
enum class Page(val label: String = "", val icon: ImageVector? = null) {
    HOME("Home", Icons.Rounded.Home),
    ANIMATION("Animation", Icons.Rounded.AutoAwesome),
    SOUND("Sound", Icons.Rounded.MusicNote),
    SETTINGS("Settings", Icons.Rounded.Settings),
    LOOK, FIX, HISTORY, LOG, STOCK, FINDER;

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
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Box(Modifier.fillMaxSize()) {
                AnimatedContent(page, transitionSpec = { fadeIn() + scaleIn(initialScale = .97f) togetherWith fadeOut() }, label = "page") { p ->
                    saver.SaveableStateProvider(p.name) {
                        when (p) {
                            Page.HOME -> HomeScreen(open)
                            Page.ANIMATION -> AnimationScreen(open)
                            Page.SOUND -> SoundScreen(open)
                            Page.SETTINGS -> SettingsScreen(open)
                            Page.LOOK -> LookScreen(back)
                            Page.FIX -> FixScreen(back, open)
                            Page.HISTORY -> HistoryScreen(back)
                            Page.LOG -> LogScreen(back)
                            Page.STOCK -> StockSoundsScreen(back)
                            Page.FINDER -> HookFinderScreen(back)
                        }
                    }
                }
                val surface = MaterialTheme.colorScheme.surface
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(120.dp)
                        .background(Brush.verticalGradient(listOf(surface.copy(alpha = 0f), surface.copy(alpha = .92f)))),
                )
                SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 88.dp))
                FloatingBar(pages.first(), open, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}

@Composable
private fun FloatingBar(current: Page, onSelect: (Page) -> Unit, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier.navigationBarsPadding().padding(bottom = 14.dp),
        shape = CircleShape, color = scheme.surfaceContainerHighest, shadowElevation = 6.dp,
    ) {
        Row(Modifier.padding(6.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            for (p in Page.entries.filter { it.isTab }) {
                val on = p == current
                val bg by animateColorAsState(if (on) scheme.primary else Color.Transparent, label = "bg")
                val fg by animateColorAsState(if (on) scheme.onPrimary else scheme.onSurfaceVariant, label = "fg")
                Row(
                    Modifier.height(52.dp).clip(CircleShape).background(bg)
                        .selectable(on, role = Role.Tab) { onSelect(p) }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(p.icon!!, p.label.takeIf { !on }, tint = fg)
                    AnimatedVisibility(on, enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()) {
                        Text(p.label, color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}
