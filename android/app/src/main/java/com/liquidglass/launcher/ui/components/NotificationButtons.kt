package com.liquidglass.launcher.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.data.notifications.NotificationButton
import com.liquidglass.launcher.ui.theme.LocalGlassStyle

/** What an app offers under its notification, on the lock screen and in the app's menu. */
@Composable
fun NotificationButtons(buttons: List<NotificationButton>, onPress: (NotificationButton) -> Unit, modifier: Modifier = Modifier) {
    if (buttons.isEmpty()) return
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        buttons.forEach { button ->
            Text(
                button.title,
                color = LocalGlassStyle.current.accent,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.glassTapTarget { onPress(button) }.padding(vertical = 10.dp),
            )
        }
    }
}
