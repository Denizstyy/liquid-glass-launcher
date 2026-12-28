package com.liquidglass.launcher.ui.components

import androidx.compose.foundation.Image
import com.liquidglass.launcher.ui.theme.GlassColors
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.data.apps.IconCache
import com.liquidglass.launcher.model.AppInfo
import com.liquidglass.launcher.model.BadgeStyle
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.ui.glass.outline
import com.liquidglass.launcher.ui.theme.LocalGlassStyle

val LocalIconCache = staticCompositionLocalOf<IconCache> { error("IconCache not provided") }

/** Base iOS icon size; scaled by the user's icon size setting. */
val BaseIconSize: Dp = 60.dp

/** Between an icon and its label. */
val IconLabelGap: Dp = 5.dp

/** Icon bitmap from [IconCache]: synchronous cache hit, otherwise loaded off the main thread. */
@Composable
fun AppIconImage(app: AppInfo, size: Dp, modifier: Modifier = Modifier) {
    val cache = LocalIconCache.current
    val epoch by cache.epoch.collectAsState()
    val shape by cache.shape.collectAsState()
    val px = with(LocalDensity.current) { size.roundToPx() }
    val bitmap: ImageBitmap? by produceState(cache.peek(app, px), app.key, app.lastUpdateTime, px, epoch) {
        value = cache.peek(app, px) ?: cache.load(app, px)
    }
    Box(modifier.size(size)) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                filterQuality = FilterQuality.Medium,
            )
        } else {
            Spacer(
                Modifier
                    .fillMaxSize()
                    .clip(shape.outline)
                    .background(Color.White.copy(alpha = 0.18f)),
            )
        }
    }
}

@Composable
fun launcherLabelStyle(): TextStyle {
    val base = MaterialTheme.typography.labelMedium
    val scale = LocalGlassStyle.current.iconLabelScale
    if (scale == 1f) return base
    return base.copy(fontSize = base.fontSize * scale, lineHeight = if (base.lineHeight.isSp) base.lineHeight * scale else base.lineHeight)
}

/** Single-line, ellipsized, shadowed label used under home screen items. */
@Composable
fun LauncherLabel(text: String, maxWidth: Dp, modifier: Modifier = Modifier, color: Color? = null) {
    val style = LocalGlassStyle.current
    val textColor = color ?: style.iconLabelColor
    Text(
        text = text,
        modifier = modifier.widthIn(max = maxWidth),
        style = launcherLabelStyle().copy(
            color = textColor,
            shadow = if (color == null) Shadow(style.iconLabelShadow, Offset(0f, 1f), 4f) else null,
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
    )
}

@Composable
fun AppIconView(
    app: AppInfo,
    iconSize: Dp,
    showLabel: Boolean,
    modifier: Modifier = Modifier,
    labelColor: Color? = null,
    badge: (@Composable () -> Unit)? = null,
    notificationCount: Int = 0,
) {
    Column(
        modifier = modifier.semantics { contentDescription = app.label },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            AppIconImage(app, iconSize)
            if (notificationCount > 0 && badge == null) {
                NotificationBadge(notificationCount, Modifier.align(Alignment.TopEnd).offset(x = 7.dp, y = (-7).dp))
            }
            if (badge != null) {
                Box(Modifier.align(Alignment.TopStart).offset(x = (-6).dp, y = (-6).dp)) { badge() }
            }
        }
        if (showLabel) {
            Spacer(Modifier.height(IconLabelGap))
            LauncherLabel(app.label, maxWidth = iconSize + 22.dp, color = labelColor)
        }
    }
}


/** A pinned shortcut: its own icon with that of its [app] in the corner. */
@Composable
fun ShortcutIconView(
    item: HomeItem.Shortcut,
    app: AppInfo?,
    iconSize: Dp,
    showLabel: Boolean,
    modifier: Modifier = Modifier,
    badge: (@Composable () -> Unit)? = null,
) {
    val cache = LocalIconCache.current
    val shape by cache.shape.collectAsState()
    val px = with(LocalDensity.current) { iconSize.roundToPx() }
    val epoch by cache.epoch.collectAsState()
    val icon by produceState<ImageBitmap?>(null, item.shortcutId, item.packageName, px, epoch) { value = cache.shortcutIcon(item, px) }
    Column(
        modifier = modifier.semantics { contentDescription = "${item.label} kısayolu" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(iconSize)) {
            val image = icon
            if (image != null) {
                Image(image, contentDescription = null, modifier = Modifier.fillMaxSize(), filterQuality = FilterQuality.Medium)
            } else {
                Box(Modifier.fillMaxSize().clip(shape.outline).background(Color.White.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                    GlassGlyph(Glyph.Bolt, Color.White, size = iconSize * 0.5f)
                }
            }
            if (app != null) AppIconImage(app, iconSize * 0.4f, Modifier.align(Alignment.BottomEnd).offset(x = 4.dp, y = 4.dp))
            if (badge != null) {
                Box(Modifier.align(Alignment.TopStart).offset(x = (-6).dp, y = (-6).dp)) { badge() }
            }
        }
        if (showLabel) {
            Spacer(Modifier.height(IconLabelGap))
            LauncherLabel(item.label, maxWidth = iconSize + 22.dp)
        }
    }
}

val LocalBadgeStyle = staticCompositionLocalOf { BadgeStyle.NUMBER }

/** iOS-style red count bubble; "99+" beyond two digits. */
@Composable
fun NotificationBadge(count: Int, modifier: Modifier = Modifier) {
    if (LocalBadgeStyle.current == BadgeStyle.DOT) {
        Box(
            modifier
                // Where the middle of a number would be.
                .size(22.dp)
                .semantics { contentDescription = "$count bildirim" }
                .padding(3.dp)
                .shadow(3.dp, CircleShape)
                .background(GlassColors.SystemRed, CircleShape),
        )
        return
    }
    val text = if (count > 99) "99+" else count.toString()
    Box(
        modifier = modifier
            .semantics { contentDescription = "$count bildirim" }
            .defaultMinSize(minWidth = 22.dp, minHeight = 22.dp)
            .shadow(3.dp, CircleShape)
            .background(GlassColors.SystemRed, RoundedCornerShape(50))
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
