package com.liquidglass.launcher.ui.screens.settings

import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.model.IconShape
import com.liquidglass.launcher.ui.components.glassTapTarget
import com.liquidglass.launcher.ui.glass.outline
import com.liquidglass.launcher.ui.theme.LocalGlassStyle

/** The icon shapes side by side, drawn as they are; the chosen one is in the accent colour. */
@Composable
fun IconShapePicker(current: IconShape, onSelect: (IconShape) -> Unit, modifier: Modifier = Modifier) {
    val style = LocalGlassStyle.current
    Column(modifier.padding(horizontal = 18.dp, vertical = 6.dp)) {
        Text("İkon şekli", style = MaterialTheme.typography.bodyLarge, color = style.content)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            IconShape.entries.forEach { shape ->
                val chosen = shape == current
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .semantics(mergeDescendants = true) { selected = chosen }
                        .glassTapTarget { onSelect(shape) }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Spacer(Modifier.size(44.dp).background(if (chosen) style.accent else style.content.copy(alpha = 0.22f), shape.outline))
                    Text(
                        shape.displayName,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (chosen) style.content else style.secondaryContent,
                        maxLines = 1,
                        autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = MaterialTheme.typography.bodySmall.fontSize),
                    )
                }
            }
        }
    }
}
