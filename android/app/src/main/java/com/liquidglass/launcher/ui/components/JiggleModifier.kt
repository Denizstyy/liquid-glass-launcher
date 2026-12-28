package com.liquidglass.launcher.ui.components

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * iOS edit-mode wobble. Implemented as a [Modifier.Node] that animates rotation in its own
 * coroutine and applies it in a layer block, so no recomposition happens while jiggling.
 * Each item gets a phase/amplitude derived from [seed] so the grid does not move in lockstep.
 */
fun Modifier.jiggle(enabled: Boolean, seed: Int): Modifier = this then JiggleElement(enabled, seed)

private data class JiggleElement(val enabled: Boolean, val seed: Int) : ModifierNodeElement<JiggleNode>() {
    override fun create(): JiggleNode = JiggleNode(enabled, seed)
    override fun update(node: JiggleNode) = node.update(enabled, seed)
    override fun InspectorInfo.inspectableProperties() {
        name = "jiggle"
        properties["enabled"] = enabled
        properties["seed"] = seed
    }
}

private class JiggleNode(private var enabled: Boolean, private var seed: Int) : Modifier.Node(), LayoutModifierNode {
    private val rotation = Animatable(0f)
    private val lift = Animatable(0f)
    private var job: Job? = null

    override fun onAttach() {
        if (enabled) start()
    }

    override fun onDetach() {
        job?.cancel()
        job = null
    }

    fun update(enabled: Boolean, seed: Int) {
        val changed = enabled != this.enabled || seed != this.seed
        this.enabled = enabled
        this.seed = seed
        if (!isAttached || !changed) return
        if (enabled) start() else stop()
    }

    private fun start() {
        job?.cancel()
        val amplitude = 1.3f + (Math.floorMod(seed, 5)) * 0.12f
        val period = 118 + Math.floorMod(seed, 4) * 9
        val phase = Math.floorMod(seed, 7) * 23L
        job = coroutineScope.launch {
            delay(phase)
            launch {
                while (isActive) {
                    lift.animateTo(-0.6f, tween(period * 2, easing = FastOutSlowInEasing))
                    lift.animateTo(0.6f, tween(period * 2, easing = FastOutSlowInEasing))
                }
            }
            rotation.animateTo(amplitude, tween(period / 2))
            while (isActive) {
                rotation.animateTo(-amplitude, tween(period, easing = FastOutSlowInEasing))
                rotation.animateTo(amplitude, tween(period, easing = FastOutSlowInEasing))
            }
        }
    }

    private fun stop() {
        job?.cancel()
        job = coroutineScope.launch {
            launch { lift.animateTo(0f, spring()) }
            rotation.animateTo(0f, spring(dampingRatio = 0.5f, stiffness = 600f))
        }
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                rotationZ = rotation.value
                translationY = lift.value * density
            }
        }
    }
}

/** Edit mode's way to the settings of a widget. */
@Composable
fun SetupBadge(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val style = LocalGlassStyle.current
    Box(modifier.size(44.dp).semantics { contentDescription = "Widget'ı ayarla" }.glassTapTarget(onClick), contentAlignment = Alignment.Center) {
        GlassSurface(
            modifier = Modifier.size(28.dp),
            shape = CircleShape,
            glassTint = if (style.isLight) Color(0xFFE9EAEE) else Color(0xFF2A2C33),
            glassAlpha = 0.9f,
            contentAlignment = Alignment.Center,
        ) {
            GlassGlyph(Glyph.Pencil, style.content, size = 14.dp)
        }
    }
}

/** Small "–" glass badge shown at the top-left of items in edit mode; [name] is the item it removes. */
@Composable
fun RemoveBadge(onClick: () -> Unit, name: String, modifier: Modifier = Modifier) {
    val style = LocalGlassStyle.current
    GlassSurface(
        modifier = modifier.size(24.dp).semantics { contentDescription = "$name: kaldır" },
        shape = CircleShape,
        glassTint = if (style.isLight) Color(0xFFE9EAEE) else Color(0xFF2A2C33),
        glassAlpha = 0.9f,
        pressScaleFactor = 0.85f,
        onClick = onClick,
        contentAlignment = Alignment.Center,
    ) {
        Box(contentAlignment = Alignment.Center) {
            GlassGlyph(Glyph.Minus, style.content, size = 12.dp, strokeWidth = 2.4.dp)
        }
    }
}
