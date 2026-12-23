package tm.yakyn.ui.parts

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.innerShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import tm.yakyn.ui.theme.Light
import tm.yakyn.ui.theme.Motion
import tm.yakyn.ui.theme.Shapes
import tm.yakyn.ui.theme.Type
import tm.yakyn.ui.theme.Yakyn
import tm.yakyn.ui.theme.lifted
import tm.yakyn.ui.theme.glowing

/** Gives way under the finger. */
@Composable
fun Modifier.pressable(source: MutableInteractionSource, depth: Float = 0.94f): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) depth else 1f, Motion.lively(), label = "press")
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** The one thing to do on a screen. */
@Composable
fun LightButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: Int? = null,
    enabled: Boolean = true,
    dangerous: Boolean = false,
    light: Light = Yakyn.light,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val visible by animateFloatAsState(if (enabled) 1f else 0.42f, label = "enabled")
    val on = if (dangerous) Color.White else light.on
    Row(
        modifier
            .pressable(source, 0.96f)
            .graphicsLayer { alpha = visible }
            .then(if (enabled && !dangerous) Modifier.glowing(Shapes.capsule, light, 20.dp, 0.42f) else Modifier)
            .clip(Shapes.capsule)
            .then(if (dangerous) Modifier.background(Color(0xFFD9363E)) else Modifier.background(light.brush))
            .innerShadow(Shapes.capsule, Shadow(3.dp, Color.White, offset = DpOffset(0.dp, 1.5.dp), alpha = 0.5f))
            .clickable(source, null, enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 52.dp)
            .padding(horizontal = 22.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { Glyph(it, on, size = 20.dp) }
        Text(text, style = Type.name, color = on, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun PlainButton(text: String, modifier: Modifier = Modifier, icon: Int? = null, color: Color = Yakyn.palette.ink, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Row(
        modifier.pressable(source, 0.96f).clip(Shapes.capsule).background(Yakyn.palette.well)
            .clickable(source, null, role = Role.Button, onClick = onClick).heightIn(min = 52.dp).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { Glyph(it, color, size = 20.dp) }
        Text(text, style = Type.name, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun IconButton(
    icon: Int,
    description: String,
    modifier: Modifier = Modifier,
    tint: Color = Yakyn.palette.ink,
    background: Color = Color.Transparent,
    size: Dp = 44.dp,
    iconSize: Dp = 23.dp,
    shape: Shape = Shapes.capsule,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    Box(
        modifier.size(size).pressable(source, 0.86f).clip(shape).background(background)
            .clickable(source, androidx.compose.foundation.LocalIndication.current, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { Glyph(icon, tint, size = iconSize) }
}

/** An action with its name below, as on a profile. */
@Composable
fun ActionTile(icon: Int, text: String, modifier: Modifier = Modifier, light: Light? = null, enabled: Boolean = true, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val palette = Yakyn.palette
    Column(
        modifier.pressable(source, 0.95f).graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .then(if (light != null && enabled) Modifier.glowing(Shapes.card, light, 18.dp, 0.4f) else Modifier)
            .clip(Shapes.card)
            .then(if (light != null) Modifier.background(light.brush) else Modifier.background(palette.well))
            .clickable(source, null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        val color = light?.on ?: palette.ink
        Glyph(icon, color)
        Text(text, style = Type.label, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

@Composable
fun Toggle(checked: Boolean, modifier: Modifier = Modifier) {
    val light = Yakyn.light
    val place by animateDpAsState(if (checked) 22.dp else 0.dp, Motion.lively(), label = "place")
    val track by animateColorAsState(if (checked) light.deep else Yakyn.palette.faint.copy(alpha = 0.35f), label = "track")
    Box(modifier.size(52.dp, 30.dp).clip(Shapes.capsule).background(track).innerShadow(Shapes.capsule, Shadow(5.dp, Color.Black, offset = DpOffset(0.dp, 1.dp), alpha = 0.22f)).padding(3.dp)) {
        Box(Modifier.offset { IntOffset(place.roundToPx(), 0) }.size(24.dp).lifted(Shapes.person, 3.dp, 0.8f).background(Color.White, Shapes.person))
    }
}

/** A line in the settings or on a profile. */
@Composable
fun Line(
    title: String,
    modifier: Modifier = Modifier,
    icon: Int? = null,
    text: String? = null,
    color: Color = Yakyn.palette.ink,
    iconTint: Color = Yakyn.palette.soft,
    end: @Composable RowScope.() -> Unit = {},
    onClick: (() -> Unit)? = null,
) = Row(
    modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
        .defaultMinSize(minHeight = 58.dp).padding(horizontal = 18.dp, vertical = 11.dp),
    horizontalArrangement = Arrangement.spacedBy(16.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    icon?.let { Glyph(it, iconTint) }
    Column(Modifier.weight(1f)) {
        Text(title, style = Type.name, color = color)
        if (!text.isNullOrEmpty()) Text(text, style = Type.small, color = Yakyn.palette.soft)
    }
    end()
}

@Composable
fun ToggleLine(title: String, checked: Boolean, icon: Int? = null, text: String? = null, onChange: (Boolean) -> Unit) =
    Line(title, Modifier.toggleable(checked, role = Role.Switch, onValueChange = onChange), icon, text, end = { Toggle(checked) })

/** Lines that belong together. */
@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(
    modifier.fillMaxWidth().lifted(Shapes.card, 8.dp, 0.55f, hollow = true).clip(Shapes.card)
        .background(Yakyn.palette.surface.copy(alpha = if (Yakyn.palette.dark) 0.78f else 0.86f)),
    content = content,
)

@Composable
fun Field(
    value: String,
    onChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    icon: Int? = null,
    lines: Int = 1,
    limit: Int = Int.MAX_VALUE,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    actions: KeyboardActions = KeyboardActions.Default,
) {
    val palette = Yakyn.palette
    BasicTextField(
        value = value,
        onValueChange = { if (it.length <= limit) onChange(it) },
        modifier = modifier.fillMaxWidth().semantics { contentDescription = hint },
        textStyle = Type.body.copy(color = palette.ink),
        cursorBrush = SolidColor(Yakyn.light.deep),
        singleLine = lines == 1,
        maxLines = lines,
        keyboardOptions = keyboard,
        keyboardActions = actions,
        decorationBox = { inner ->
            Row(
                Modifier.clip(Shapes.field).background(palette.well)
                    .innerShadow(Shapes.field, Shadow(4.dp, palette.shadow, offset = DpOffset(0.dp, 1.dp), alpha = 0.18f))
                    .defaultMinSize(minHeight = 52.dp).padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = if (lines == 1) Alignment.CenterVertically else Alignment.Top,
            ) {
                icon?.let { Glyph(it, palette.faint, size = 21.dp) }
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Text(hint, style = Type.body, color = palette.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    inner()
                }
            }
        },
    )
}

/** A number that wants attention. */
@Composable
fun Badge(count: Int, modifier: Modifier = Modifier, quiet: Boolean = false) {
    val light = Yakyn.light
    Box(
        modifier.defaultMinSize(minWidth = 22.dp, minHeight = 22.dp)
            .then(if (quiet) Modifier.background(Yakyn.palette.faint.copy(alpha = 0.4f), Shapes.capsule) else Modifier.glowing(Shapes.capsule, light, 8.dp, 0.5f).background(light.brush, Shapes.capsule))
            .padding(horizontal = 7.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) { Text(if (count > 99) "99+" else "$count", style = Type.tiny, color = if (quiet) Yakyn.palette.ink else light.on) }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.padding(start = 6.dp, top = 26.dp, bottom = 10.dp), style = Type.heading)

/** What a screen shows when there is nothing yet, and what to do about it. */
@Composable
fun Emptiness(icon: Int, title: String, text: String, modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) = Column(
    modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 32.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(10.dp),
) {
    Box(Modifier.size(84.dp).background(Yakyn.palette.well, Shapes.person), contentAlignment = Alignment.Center) {
        Glyph(icon, Yakyn.light.text(), size = 36.dp)
    }
    Text(title, Modifier.padding(top = 8.dp), style = Type.heading, textAlign = TextAlign.Center)
    Text(text, style = Type.small, color = Yakyn.palette.soft, textAlign = TextAlign.Center)
    Box(Modifier.padding(top = 10.dp)) { action() }
}
