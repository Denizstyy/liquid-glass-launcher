package com.liquidglass.launcher.ui.components

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.SliderState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.theme.GlassColors
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import com.liquidglass.launcher.ui.widgets.TurkishLocale

/** Capsule glass button with optional glyph. */
@Composable
fun GlassPillButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    text: String? = null,
    glyph: Glyph? = null,
    accent: Boolean = false,
    destructive: Boolean = false,
    contentDescription: String? = null,
) {
    val style = LocalGlassStyle.current
    val tint = when {
        destructive -> GlassColors.SystemRed
        accent -> style.accent
        else -> style.tint
    }
    val contentColor = if (accent || destructive) Color.White else style.content
    GlassSurface(
        modifier = modifier
            .heightIn(min = 40.dp)
            .then(if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier),
        shape = RoundedCornerShape(50),
        glassTint = tint,
        glassAlpha = if (accent || destructive) 0.85f else style.glassAlpha,
        onClick = onClick,
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (text == null) 11.dp else 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (glyph != null) GlassGlyph(glyph, contentColor, size = 18.dp)
            if (glyph != null && text != null) Spacer(Modifier.width(8.dp))
            if (text != null) {
                Text(
                    text,
                    style = MaterialTheme.typography.labelLarge,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    // With a large font a word would be missing from the button; it shrinks instead.
                    autoSize = TextAutoSize.StepBased(minFontSize = with(LocalDensity.current) { 10.dp.toSp() }, maxFontSize = MaterialTheme.typography.labelLarge.fontSize),
                )
            }
        }
    }
}

/** Titled glass group, like an inset grouped table section. */
@Composable
fun GlassSection(title: String?, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val style = LocalGlassStyle.current
    Column(modifier.fillMaxWidth()) {
        if (title != null) {
            Text(
                text = title.uppercase(TurkishLocale),
                style = MaterialTheme.typography.labelMedium,
                color = style.secondaryContent,
                modifier = Modifier.padding(start = 18.dp, bottom = 6.dp).semantics { heading() },
            )
        }
        GlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(26.dp),
        ) {
            Column(Modifier.padding(vertical = 6.dp), content = content)
        }
    }
}

@Composable
fun GlassSliderRow(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    valueText: String = "%${(value * 100).roundToInt()}",
) {
    val style = LocalGlassStyle.current
    Column(modifier.padding(horizontal = 18.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = style.content, modifier = Modifier.weight(1f))
            Text(valueText, style = MaterialTheme.typography.bodyMedium, color = style.secondaryContent)
        }
        val sliderState = remember(valueRange) {
            SliderState(value.coerceIn(valueRange.start, valueRange.endInclusive), 0, valueRange)
        }
        // Follow external changes (reset, sanitize) unless the user is dragging the thumb.
        LaunchedEffect(sliderState, value) {
            if (!sliderState.isDragging) sliderState.value = value.coerceIn(valueRange.start, valueRange.endInclusive)
        }
        Slider(
            state = sliderState,
            onValueChange = { v ->
                sliderState.value = v
                onValueChange(v)
            },
            modifier = Modifier.semantics {
                contentDescription = label
                stateDescription = valueText
            },
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = style.accent,
                inactiveTrackColor = style.content.copy(alpha = 0.18f),
            ),
        )
    }
}

@Composable
fun GlassSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, subtitle: String? = null) {
    val style = LocalGlassStyle.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                interactionSource = null,
                indication = null,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = style.content)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = style.secondaryContent)
        }
        Switch(
            checked = checked,
            // The whole row is the switch.
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = GlassColors.SystemGreen,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = style.content.copy(alpha = 0.2f),
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

/** Glass segmented control with a sliding, springy selection lozenge. */
@Composable
fun GlassSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val style = LocalGlassStyle.current
    val position = animateFloatAsState(
        targetValue = selectedIndex.coerceAtLeast(0).toFloat(),
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 500f),
        label = "segment",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .height(38.dp),
    ) {
        val count = options.size.coerceAtLeast(1)
        Canvas(Modifier.fillMaxSize()) {
            val segW = size.width / count
            drawRoundRect(style.content.copy(alpha = 0.08f), cornerRadius = CornerRadius(size.height / 2))
            drawRoundRect(
                color = if (style.isLight) Color.White.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.22f),
                topLeft = Offset(segW * position.value + 3.dp.toPx(), 3.dp.toPx()),
                size = Size(segW - 6.dp.toPx(), size.height - 6.dp.toPx()),
                cornerRadius = CornerRadius((size.height - 6.dp.toPx()) / 2),
            )
        }
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.SpaceEvenly) {
            options.forEachIndexed { index, option ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .semantics { selected = index == selectedIndex }
                        .glassTapTarget { onSelect(index) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        option,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (index == selectedIndex) style.content else style.secondaryContent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        // With a large font the longer names shrink a little instead of being cut.
                        autoSize = TextAutoSize.StepBased(minFontSize = with(LocalDensity.current) { 9.dp.toSp() }, maxFontSize = MaterialTheme.typography.labelLarge.fontSize),
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                }
            }
        }
    }
}

/** Plain tappable row inside a [GlassSection]. */
@Composable
fun GlassActionRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    glyph: Glyph? = null,
    destructive: Boolean = false,
    trailing: String? = null,
    selected: Boolean = false,
) {
    val style = LocalGlassStyle.current
    val color = if (destructive) GlassColors.SystemRed else style.content
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (selected) Modifier.semantics { this.selected = true } else Modifier)
            .glassTapTarget(onClick)
            .padding(horizontal = 18.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyph != null) {
            GlassGlyph(glyph, color, size = 18.dp)
            Spacer(Modifier.width(12.dp))
        }
        Text(label, style = MaterialTheme.typography.bodyLarge, color = color, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (trailing != null) Text(trailing, modifier = Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium, color = style.secondaryContent)
        if (selected) GlassGlyph(Glyph.Check, style.accent, size = 18.dp)
    }
}
