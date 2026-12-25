package tm.perde.core.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tm.perde.core.ui.theme.LocalPerdeColors

private val PillShape = RoundedCornerShape(10.dp)

/** Gives under the finger and springs back. */
@Composable
fun Modifier.springy(source: InteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.90f else 1f,
        if (pressed) spring(stiffness = Spring.StiffnessHigh) else spring(0.38f, Spring.StiffnessMediumLow),
        label = "press",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * For the title of a page that scrolls. Up to Android 8 a new page hands its focus to the first
 * element that takes it by touch, which would be a slider somewhere below, and scrolls there.
 */
fun Modifier.takesFirstFocus(): Modifier = focusable()

/** Icon button for the rail over the stage; [active] fills it. */
@Composable
fun RailIcon(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    tint: Color? = null,
) {
    val colors = LocalPerdeColors.current
    val source = remember { MutableInteractionSource() }
    val fill by animateColorAsState(if (active) colors.accent else colors.accent.copy(alpha = 0f), label = "rail")
    IconButton(
        onClick = onClick,
        modifier = modifier.springy(source),
        interactionSource = source,
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = fill,
            contentColor = if (active) colors.onAccent else tint ?: colors.text,
        ),
    ) { Icon(painterResource(icon), contentDescription = label) }
}

/** Compact button with an optional icon. [strong] marks the main action of a screen. */
@Composable
fun Pill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    strong: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = LocalPerdeColors.current
    val content = if (strong) colors.onAccent else colors.text
    val source = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.springy(source),
        interactionSource = source,
        shape = PillShape,
        color = if (strong) colors.accent else colors.panel.copy(alpha = 0.86f),
        contentColor = if (enabled) content else content.copy(alpha = 0.45f),
        border = if (strong) null else BorderStroke(1.dp, colors.panelLine),
    ) {
        Row(
            Modifier.defaultMinSize(minHeight = 38.dp).padding(PaddingValues(horizontal = 14.dp)),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(painterResource(icon), contentDescription = null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** An on/off pill, for pedals and the like. */
@Composable
fun TogglePill(text: String, on: Boolean, onToggle: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalPerdeColors.current
    val source = remember { MutableInteractionSource() }
    val fill by animateColorAsState(if (on) colors.accent else colors.panel.copy(alpha = 0.86f), label = "fill")
    Surface(
        modifier = modifier
            .springy(source)
            .toggleable(on, source, LocalIndication.current, role = Role.Switch, onValueChange = onToggle),
        shape = PillShape,
        color = fill,
        contentColor = if (on) colors.onAccent else colors.text,
        border = BorderStroke(1.dp, if (on) colors.accent else colors.panelLine),
    ) {
        Row(
            Modifier.defaultMinSize(minWidth = 76.dp, minHeight = 36.dp).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) { Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
    }
}

/** One of many short options, as many to a line as fit. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Chips(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    minWidth: Dp = 0.dp,
) {
    val colors = LocalPerdeColors.current
    FlowRow(
        Modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (option in options) {
            val on = option == selected
            val source = remember { MutableInteractionSource() }
            val fill by animateColorAsState(if (on) colors.accent else colors.lacquer.copy(alpha = 0.35f), label = "chip")
            Surface(
                modifier = Modifier
                    .springy(source)
                    .selectable(on, source, LocalIndication.current, role = Role.RadioButton, onClick = { onSelect(option) }),
                shape = PillShape,
                color = fill,
                contentColor = if (on) colors.onAccent else colors.text,
                border = BorderStroke(1.dp, if (on) colors.accent else colors.panelLine),
            ) {
                Box(
                    Modifier.defaultMinSize(minWidth = minWidth, minHeight = 40.dp).padding(horizontal = 13.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(label(option), style = MaterialTheme.typography.labelLarge, maxLines = 1) }
            }
        }
    }
}

/** One of several full-width options in a panel. */
@Composable
fun OptionRow(title: String, selected: Boolean, onSelect: () -> Unit, hint: String? = null) {
    val colors = LocalPerdeColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .selectable(selected, role = Role.RadioButton, onClick = onSelect),
        shape = PillShape,
        color = if (selected) colors.accent else Color.Transparent,
        contentColor = if (selected) colors.onAccent else colors.text,
    ) {
        Row(
            Modifier.defaultMinSize(minHeight = 44.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.padding(vertical = if (hint == null) 0.dp else 7.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                if (hint != null) {
                    Text(
                        hint,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (selected) colors.onAccent.copy(alpha = 0.8f) else colors.textMuted,
                    )
                }
            }
        }
    }
}

/** Counts the sections of a panel that has just been opened, so that they come in one by one. */
internal class Arrivals {
    var next = 0
}

internal val LocalArrivals = staticCompositionLocalOf<Arrivals?> { null }

@Composable
private fun Modifier.arriving(): Modifier {
    val arrivals = LocalArrivals.current ?: return this
    val order = remember { arrivals.next++ }
    val way = remember { Animatable(if (order < 6) 0f else 1f) }
    LaunchedEffect(Unit) {
        delay(45L * order)
        way.animateTo(1f, spring(0.80f, Spring.StiffnessMediumLow))
    }
    return graphicsLayer {
        alpha = way.value.coerceIn(0f, 1f)
        translationX = (1f - way.value) * 56.dp.toPx()
    }
}

@Composable
fun PanelSection(title: String, hint: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().arriving().padding(top = 18.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        if (hint != null) {
            Text(
                hint,
                style = MaterialTheme.typography.bodyMedium,
                color = LocalPerdeColors.current.textMuted,
            )
        }
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
fun <T> Choice(options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    val colors = LocalPerdeColors.current
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            SegmentedButton(
                selected = option == selected,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                icon = { },
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = colors.accent,
                    activeContentColor = colors.onAccent,
                    inactiveContainerColor = colors.panel,
                    inactiveContentColor = colors.text,
                ),
                label = {
                    Text(label(option), maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
            )
        }
    }
}

/** [onChange] follows the finger; [onDone] comes once, when the finger lifts. */
@Composable
fun LabeledSlider(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    format: @Composable (Float) -> String,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onDone: (Float) -> Unit = {},
) {
    val colors = LocalPerdeColors.current
    val slider = remember(value, range) { SliderState(value = value, trackRange = range) }
    val shown = format(slider.value)
    Column(modifier.fillMaxWidth().padding(top = 6.dp)) {
        Row {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(shown, style = MaterialTheme.typography.labelLarge, color = colors.textMuted)
        }
        Slider(
            state = slider,
            onValueChange = {
                slider.value = it
                onChange(it)
            },
            onValueChangeFinished = { onDone(slider.value) },
            colors = SliderDefaults.colors(inactiveTrackColor = colors.panelLine),
            modifier = Modifier.semantics {
                contentDescription = title
                stateDescription = shown
            },
        )
    }
}

@Composable
fun SwitchRow(title: String, on: Boolean, onToggle: (Boolean) -> Unit, hint: String? = null) {
    val colors = LocalPerdeColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(on, role = Role.Switch, onValueChange = onToggle)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (hint != null) {
                Text(hint, style = MaterialTheme.typography.bodyMedium, color = colors.textMuted)
            }
        }
        Switch(
            checked = on,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedTrackColor = colors.accent,
                checkedThumbColor = colors.onAccent,
                uncheckedTrackColor = colors.panel,
                uncheckedBorderColor = colors.panelLine,
                uncheckedThumbColor = colors.textMuted,
            ),
        )
    }
}

/** A slider for a tight row: no title of its own, so it needs a [label] for screen readers. */
@Composable
fun CompactSlider(
    value: Float,
    label: String,
    valueText: String,
    enabled: Boolean,
    onChange: (Float) -> Unit,
    onDone: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPerdeColors.current
    val slider = remember(value) { SliderState(value = value) }
    Slider(
        state = slider,
        onValueChange = {
            slider.value = it
            onChange(it)
        },
        onValueChangeFinished = { onDone(slider.value) },
        colors = SliderDefaults.colors(
            thumbColor = if (enabled) colors.accent else colors.textMuted,
            activeTrackColor = if (enabled) colors.accent else colors.textMuted,
            inactiveTrackColor = colors.panelLine,
        ),
        modifier = modifier.semantics {
            contentDescription = label
            stateDescription = valueText
        },
    )
}

/** A number with a button on each side. */
@Composable
fun Stepper(
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    @DrawableRes minus: Int,
    @DrawableRes plus: Int,
    minusLabel: String,
    plusLabel: String,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onMinus) { Icon(painterResource(minus), minusLabel) }
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.defaultMinSize(minWidth = 64.dp),
            textAlign = TextAlign.Center,
        )
        IconButton(onClick = onPlus) { Icon(painterResource(plus), plusLabel) }
    }
}
