package com.liquidglass.launcher.ui.components

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.model.AppInfo
import com.liquidglass.launcher.model.FolderItem
import com.liquidglass.launcher.model.IconShape
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.glass.outline
import com.liquidglass.launcher.ui.theme.LocalGlassStyle

/** Folder tile on the home screen: glass in the shape of the icons with a 3×3 preview of its apps. */
@Composable
fun FolderIconView(
    folder: FolderItem,
    apps: Map<String, AppInfo>,
    iconSize: Dp,
    showLabel: Boolean,
    modifier: Modifier = Modifier,
    isMergeTarget: Boolean = false,
    badge: (@Composable () -> Unit)? = null,
    notificationCount: Int = 0,
) {
    val scale = animateFloatAsState(
        targetValue = if (isMergeTarget) 1.16f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow),
        label = "folderMerge",
    )
    val shape by LocalIconCache.current.shape.collectAsState()
    val size = remember(folder.appKeys, apps) { folder.appKeys.count { it in apps } }
    Column(
        modifier.semantics { contentDescription = "${folder.name} klasörü, $size uygulama" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            GlassSurface(
                modifier = Modifier
                    .size(iconSize)
                    .graphicsLayer {
                        scaleX = scale.value
                        scaleY = scale.value
                    },
                shape = shape.outline,
                borderHighlightWidth = 0.8.dp,
                contentAlignment = Alignment.Center,
            ) {
                FolderPreviewGrid(folder, apps, iconSize, shape)
            }
            if (notificationCount > 0 && badge == null) {
                NotificationBadge(notificationCount, Modifier.align(Alignment.TopEnd).offset(x = 7.dp, y = (-7).dp))
            }
            if (badge != null) {
                Box(Modifier.align(Alignment.TopStart).offset(x = (-6).dp, y = (-6).dp)) { badge() }
            }
        }
        if (showLabel) {
            Spacer(Modifier.height(5.dp))
            LauncherLabel(folder.name, maxWidth = iconSize + 22.dp)
        }
    }
}

@Composable
fun FolderPreviewGrid(folder: FolderItem, apps: Map<String, AppInfo>, iconSize: Dp, shape: IconShape) {
    // Round tiles have no corners to put icons in.
    val padding = iconSize * if (shape == IconShape.CIRCLE || shape == IconShape.TEARDROP) 0.18f else 0.13f
    val gap = iconSize * 0.05f
    val mini = (iconSize - padding * 2 - gap * 2) / 3
    val preview = remember(folder.appKeys, apps) { folder.appKeys.mapNotNull { apps[it] }.take(9) }
    Column(
        modifier = Modifier.fillMaxSize().padding(padding),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        for (row in 0 until 3) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                for (col in 0 until 3) {
                    val app = preview.getOrNull(row * 3 + col)
                    if (app != null) AppIconImage(app, mini) else Spacer(Modifier.size(mini))
                }
            }
        }
    }
}

/**
 * Expanded folder: editable title and a glass panel with the folder's apps. Tapping outside
 * dismisses. Long-press (or slop-drag in edit mode) on an app hands it to the drag layer so it
 * can be dragged out of the folder.
 */
@Composable
fun FolderOverlay(
    folder: FolderItem,
    apps: Map<String, AppInfo>,
    iconSize: Dp,
    isJiggle: Boolean,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
    onAppTap: (AppInfo, androidx.compose.ui.geometry.Rect?) -> Unit,
    onAppDragStart: (AppInfo, DragStartInfo) -> Unit,
    onRemoveFromFolder: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val style = LocalGlassStyle.current
    val focusManager = LocalFocusManager.current
    val nameState = remember(folder.id) { TextFieldState(folder.name) }
    val currentRename by rememberUpdatedState(onRename)
    val folderApps = remember(folder.appKeys, apps) { folder.appKeys.mapNotNull { apps[it] } }

    fun commitName() {
        val trimmed = nameState.text.toString().trim().ifEmpty { "Klasör" }
        if (trimmed != folder.name) currentRename(trimmed)
    }
    DisposableEffect(folder.id) {
        onDispose { commitName() }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { focusManager.clearFocus(); onDismiss() } }
            .imePadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 28.dp),
        ) {
            BasicTextField(
                state = nameState,
                inputTransformation = InputTransformation.maxLengthTrim(40),
                lineLimits = TextFieldLineLimits.SingleLine,
                textStyle = MaterialTheme.typography.headlineMedium.copy(
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    shadow = Shadow(Color(0x66000000), Offset(0f, 2f), 8f),
                ),
                cursorBrush = SolidColor(Color.White),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                onKeyboardAction = {
                    commitName()
                    focusManager.clearFocus()
                },
                modifier = Modifier
                    .widthIn(min = 120.dp, max = 320.dp)
                    .onFocusChanged { if (!it.isFocused) commitName() },
            )
            Spacer(Modifier.height(20.dp))
            GlassSurface(
                modifier = Modifier
                    .widthIn(max = 360.dp)
                    .fillMaxWidth()
                    .heightIn(max = 470.dp)
                    .pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } },
                shape = RoundedCornerShape(38.dp),
                borderHighlightWidth = 1.2.dp,
            ) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(folderApps, key = { _, it -> it.key }) { index, app ->
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem()
                                .staggeredEntrance(index, stepMs = 35)
                                .then(if (isJiggle) Modifier else Modifier.pressBounce()),
                        ) {
                            AppIconView(
                                app = app,
                                iconSize = iconSize,
                                showLabel = true,
                                labelColor = style.content,
                                modifier = Modifier
                                    .jiggle(isJiggle, app.key.hashCode())
                                    .launcherItemGestures(
                                        key = app.key,
                                        allowDragStart = { isJiggle },
                                        onTap = { bounds -> if (!isJiggle) onAppTap(app, bounds) },
                                        onDragStart = { info -> onAppDragStart(app, info) },
                                    ),
                                badge = if (isJiggle) {
                                    { RemoveBadge(onClick = { onRemoveFromFolder(app.key) }, name = app.label) }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
