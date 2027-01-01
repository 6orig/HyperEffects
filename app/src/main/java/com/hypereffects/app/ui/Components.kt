package com.hypereffects.app.ui

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.hypereffects.app.core.Prefs
import com.hypereffects.app.render.Presets
import kotlin.math.roundToInt

/** Space the floating bar covers at the bottom of every page. */
val BarSpace = 108.dp

@Composable
fun PageList(title: String, subtitle: String? = null, onBack: (() -> Unit)? = null, content: LazyListScope.() -> Unit) {
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = top + 12.dp, bottom = bottom + BarSpace),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "page-title") { PageTitle(title, subtitle, onBack) }
        content()
    }
}

@Composable
fun PageTitle(title: String, subtitle: String?, onBack: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            Spacer(Modifier.width(4.dp))
        }
        Column(Modifier.padding(start = if (onBack == null) 8.dp else 0.dp, top = if (onBack == null) LocalUiStyle.current.titleTop else 0.dp)) {
            Text(title, style = MaterialTheme.typography.headlineLarge.copy(fontWeight = LocalUiStyle.current.titleWeight), modifier = Modifier.semantics { heading() })
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A titled run of rows that reads as one rounded block with hairline gaps. */
@Composable
fun Group(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.appear().fillMaxWidth()) {
        if (title != null) {
            Text(
                title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 16.dp, bottom = 8.dp).semantics { heading() },
            )
        }
        val style = LocalUiStyle.current
        val border = if (style == UiStyle.NOTHING) null else style.border(isDark())
        val shape = RoundedCornerShape(style.corner)
        Column(
            Modifier.animateContentSize(spring(.82f, 420f)).clip(shape).then(if (border != null) Modifier.border(border, shape) else Modifier),
            verticalArrangement = Arrangement.spacedBy(style.gap), content = content,
        )
    }
}

@Composable
private fun RowShell(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val style = LocalUiStyle.current
    Surface(
        Modifier.fillMaxWidth(), shape = RoundedCornerShape(style.innerCorner), color = style.card(),
        border = if (style == UiStyle.NOTHING) style.border(isDark()) else null,
    ) {
        Box(modifier.padding(horizontal = 18.dp, vertical = 14.dp).heightIn(min = 32.dp), contentAlignment = Alignment.CenterStart) { content() }
    }
}

@Composable
private fun RowScope.Labels(title: String, detail: String?) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        if (!detail.isNullOrEmpty()) Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LeadIcon(icon: ImageVector?) {
    if (icon != null) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
    }
}

@Composable
fun SwitchRow(title: String, checked: Boolean, detail: String? = null, onChange: (Boolean) -> Unit) {
    RowShell(Modifier.toggleable(checked, role = Role.Switch, onValueChange = onChange)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Labels(title, detail)
            StyledSwitch(checked)
        }
    }
}

@Composable
fun NavRow(title: String, detail: String? = null, icon: ImageVector? = null, onClick: () -> Unit) {
    RowShell(Modifier.clickable(role = Role.Button, onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LeadIcon(icon)
            Labels(title, detail)
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Shows or hides the rows below it. */
@Composable
fun FoldRow(title: String, detail: String? = null, icon: ImageVector? = null, open: Boolean, onClick: () -> Unit) {
    val turn by animateFloatAsState(if (open) 180f else 0f, spring(.7f, 420f), label = "fold")
    RowShell(Modifier.clickable(role = Role.Button, onClick = onClick).semantics { stateDescription = if (open) "Open" else "Closed" }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LeadIcon(icon)
            Labels(title, detail)
            Icon(Icons.Rounded.ExpandMore, null, Modifier.graphicsLayer { rotationZ = turn })
        }
    }
}

@Composable
fun InfoRow(title: String, detail: String? = null, trailing: @Composable () -> Unit = {}) {
    RowShell {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Labels(title, detail)
            trailing()
        }
    }
}

/** Slider that only writes the setting when released, so dragging stays smooth. */
@Composable
fun SliderRow(title: String, value: Float, range: ClosedFloatingPointRange<Float>, label: (Float) -> String, detail: String? = null, instant: Boolean = false, onChange: (Float) -> Unit) {
    var live by remember(value) { mutableFloatStateOf(value) }
    RowShell {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Labels(title, detail)
                Text(label(live), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            Slider(
                live, { live = it; if (instant) onChange(it) }, onValueChangeFinished = { onChange(live) }, valueRange = range,
                modifier = Modifier.semantics { contentDescription = title; stateDescription = label(live) },
            )
        }
    }
}

@Composable
fun IntSliderRow(title: String, value: Int, range: IntRange, step: Int = 1, label: (Int) -> String, detail: String? = null, onChange: (Int) -> Unit) {
    fun snap(f: Float) = ((f - range.first) / step).roundToInt() * step + range.first
    SliderRow(title, value.toFloat(), range.first.toFloat()..range.last.toFloat(), { label(snap(it)) }, detail) { onChange(snap(it)) }
}

/** Resizes the chosen animation while the slider moves. Own videos and pictures keep a size of their own. */
@Composable
fun SizeRow() {
    if (Presets.byRef(Prefs.animation) != null) SliderRow("Size", Prefs.scale, .2f..1.6f, ::percent, "How big the animation is on the screen", instant = true) { Prefs.scale = it }
    else SliderRow("Size", Prefs.mediaScale, .2f..1.6f, ::percent, "How big your own animation is on the screen", instant = true) { Prefs.mediaScale = it }
}

/** Every option visible at once as chips, so choices never hide in a menu. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChoiceRow(title: String, options: List<Pair<String, String>>, value: String, detail: String? = null, onChange: (String) -> Unit) {
    RowShell {
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // Long lists start short, with the chosen one always in view.
            var all by rememberSaveable { mutableStateOf(false) }
            val shown = if (all || options.size <= 20) options else options.filterIndexed { i, o -> i < 12 || o.first == value }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                for ((id, name) in shown) {
                    val on = id == value
                    FilterChip(
                        on, { onChange(id) }, { Text(name) }, shape = CircleShape,
                        leadingIcon = if (on) ({ Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) }) else null,
                    )
                }
                if (options.size > 20) TextButton({ all = !all }) { Text(if (all) "Show fewer" else "Show all ${options.size}") }
            }
        }
    }
}

@Composable
fun ContentRow(content: @Composable () -> Unit) = RowShell { content() }

/** Where the app and the animations get their colours. */
@Composable
fun ColourRows() {
    ChoiceRow("Colours from", listOf("dynamic" to "Wallpaper", "icon" to "App icon", "custom" to "My colour", "set" to "A colour set"), Prefs.colorSource, "Used by the app and the animations") { Prefs.colorSource = it }
    if (Prefs.colorSource == "custom") SliderRow("Hue", Prefs.customHue, 0f..360f, { "${it.toInt()}°" }) { Prefs.customHue = it }
    if (Prefs.colorSource == "set") ChoiceRow("Colour set", ColorSets.map { it.id to it.name }, Prefs.colorSet) { Prefs.colorSet = it }
}
