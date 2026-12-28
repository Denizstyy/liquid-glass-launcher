package com.liquidglass.launcher.ui.screens.assistant

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import com.liquidglass.launcher.ui.components.sheetWidth
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.liquidglass.launcher.ui.components.sheetExit
import com.liquidglass.launcher.ui.components.sheetEnter
import com.liquidglass.launcher.ui.components.glide
import com.liquidglass.launcher.ui.components.Timing
import androidx.compose.animation.core.EaseOutCubic
import com.liquidglass.launcher.ui.components.ASSISTANT_NAME
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.launcher.model.MotionLevel
import com.liquidglass.launcher.ui.components.AURORA
import com.liquidglass.launcher.ui.components.GlassGlyph
import com.liquidglass.launcher.ui.components.Glyph
import com.liquidglass.launcher.ui.components.LocalMotion
import com.liquidglass.launcher.ui.components.TypingDots
import com.liquidglass.launcher.ui.components.auroraRim
import com.liquidglass.launcher.ui.components.blinkAlpha
import com.liquidglass.launcher.ui.components.floating
import com.liquidglass.launcher.ui.components.pressBounce
import com.liquidglass.launcher.ui.components.shimmer
import com.liquidglass.launcher.ui.components.staggeredEntrance
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import com.liquidglass.tini.AssistantActions
import com.liquidglass.tini.AssistantUiState
import com.liquidglass.tini.ChatMessage
import com.liquidglass.tini.ModelState
import com.liquidglass.tini.TiniModelInfo
import kotlinx.coroutines.delay

private val Suggestions = listOf(
    "Yarın 7 buçuğa alarm kur",
    "10 dakika sonra çayı hatırlat",
    "Feneri aç",
    "Duvar kağıdımı mordan turuncuya geçir",
    "Ana ekranımı koyu cam yap, simgeler büyük olsun",
    "Kilit ekranımı gün batımı renklerine boya",
    "Moralim biraz bozuk",
)

/** Fetching Tini's model, which is over a gigabyte. */
interface ModelDownload {
    /** Asked when the button is tapped. */
    val isMetered: Boolean

    /** Without [overMobileData] Android waits for Wi-Fi. */
    fun start(overMobileData: Boolean)
}

/** Full-screen glass chat with Tini, which runs on the phone and can open installed apps. */
@Composable
fun AssistantSheet(state: AssistantUiState, actions: AssistantActions, download: ModelDownload) {
    var askingFor by remember { mutableStateOf<ModelState?>(null) }
    // The question goes away by itself once the download has begun or failed again.
    val asking = askingFor != null && askingFor == state.model
    val onDownload = {
        if (download.isMetered) askingFor = state.model else download.start(overMobileData = false)
    }
    val motion = LocalMotion.current
    Box(
        Modifier
            .fillMaxSize()
            // Not clickable(): that would make the whole chat one single thing to a screen reader.
            .pointerInput(actions) { detectTapGestures { actions.close() } }
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        GlassSurface(
            modifier = Modifier
                .fillMaxSize()
                .wrapContentWidth()
                .sheetWidth()
                .auroraRim(state.busy, width = 2.5.dp, corner = 32.dp)
                .pointerInput(Unit) { detectTapGestures { } },
            shape = RoundedCornerShape(32.dp),
            borderHighlightWidth = 1.2.dp,
            pressScaleFactor = 1f,
        ) {
            Column(Modifier.fillMaxSize()) {
                Header(state, actions)
                AnimatedContent(
                    targetState = !state.chatting,
                    transitionSpec = {
                        sheetEnter(motion, from = 0.97f) togetherWith sheetExit(motion, to = 1.02f)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    label = "assistantBody",
                ) { needsModel ->
                    if (needsModel) {
                        ModelForm(state, actions, asking, download, onDownload)
                    } else {
                        Column(Modifier.fillMaxSize()) {
                            if (!state.ready) ModelBar(state.model, asking, download, onDownload)
                            Conversation(state, actions, Modifier.weight(1f))
                            InputBar(state, actions)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(state: AssistantUiState, actions: AssistantActions) {
    val style = LocalGlassStyle.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(38.dp)
                .floating(state.busy, 2.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(AURORA)),
            contentAlignment = Alignment.Center,
        ) { GlassGlyph(Glyph.Sparkle, Color.White, size = 19.dp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(ASSISTANT_NAME, style = MaterialTheme.typography.titleLarge, color = style.content, fontWeight = FontWeight.SemiBold)
            Text(
                when {
                    state.status != null -> state.status
                    state.busy -> "Yanıt yazılıyor…"
                    else -> "Telefonunda çalışır · sohbet et, iş yaptır"
                },
                style = MaterialTheme.typography.bodySmall,
                color = style.secondaryContent,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (state.chatting) {
            HeaderButton(Glyph.Plus, "Yeni sohbet", enabled = state.messages.isNotEmpty()) { actions.newChat() }
        }
        HeaderButton(Glyph.Close, "Kapat") { actions.close() }
    }
}

@Composable
private fun HeaderButton(glyph: Glyph, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val style = LocalGlassStyle.current
    Box(
        Modifier
            .padding(start = 6.dp)
            .size(40.dp)
            .pressBounce(0.82f)
            .clip(CircleShape)
            .background(style.content.copy(alpha = if (enabled) 0.1f else 0.04f))
            .semantics { contentDescription = label }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { GlassGlyph(glyph, style.content.copy(alpha = if (enabled) 1f else 0.35f), size = 16.dp) }
}

@Composable
private fun Conversation(state: AssistantUiState, actions: AssistantActions, modifier: Modifier) {
    val style = LocalGlassStyle.current
    val listState = rememberLazyListState()
    val last = state.messages.lastOrNull()
    // Whoever scrolls up to read on is left there until they come back down or something new is asked.
    var follow by remember { mutableStateOf(true) }
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged) { if (dragged) follow = false }
    LaunchedEffect(listState) {
        snapshotFlow { !listState.isScrollInProgress && !listState.canScrollForward }.collect { atEnd -> if (atEnd) follow = true }
    }
    LaunchedEffect(state.messages.size) { follow = true }
    LaunchedEffect(state.messages.size, last?.text?.length, last?.streaming) {
        if (follow && state.messages.isNotEmpty()) listState.animateScrollToItem(state.messages.size - 1, Int.MAX_VALUE / 2)
    }
    if (state.messages.isEmpty()) {
        Column(
            modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(24.dp))
            Text(
                "Merhaba, ben Tini!",
                color = style.content,
                fontSize = 24.sp,
                fontWeight = FontWeight.Light,
                modifier = Modifier.staggeredEntrance(0),
            )
            Spacer(Modifier.height(16.dp))
            Suggestions.forEachIndexed { i, s ->
                Text(
                    s,
                    color = style.content,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .padding(vertical = 4.dp)
                        .staggeredEntrance(i + 1, stepMs = 60)
                        .pressBounce(0.94f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(style.content.copy(alpha = 0.08f))
                        .clickable { actions.ask(s) }
                        .padding(horizontal = 18.dp, vertical = 11.dp),
                )
            }
        }
        return
    }
    LazyColumn(
        modifier.fillMaxWidth(),
        state = listState,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(state.messages, key = { it.id }) { m -> Bubble(m, Modifier.animateItem()) { actions.accept(m.id) } }
    }
}

@Composable
private fun Bubble(m: ChatMessage, modifier: Modifier, onOffer: () -> Unit) {
    val style = LocalGlassStyle.current
    val motion = LocalMotion.current
    val enter = remember(m.id) { Animatable(if (motion == MotionLevel.REDUCED) 1f else 0f) }
    LaunchedEffect(m.id) { enter.animateTo(1f, glide(motion, Timing.OVERVIEW, EaseOutCubic)) }
    Row(modifier.fillMaxWidth(), horizontalArrangement = if (m.fromUser) Arrangement.End else Arrangement.Start) {
        Column(
            Modifier
                .widthIn(max = 320.dp)
                .graphicsLayer {
                    val p = enter.value
                    alpha = p.coerceIn(0f, 1f)
                    translationY = (1f - p) * 18.dp.toPx()
                    val s = 0.92f + 0.08f * p
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin(if (m.fromUser) 1f else 0f, 1f)
                }
                .clip(
                    RoundedCornerShape(
                        topStart = 20.dp,
                        topEnd = 20.dp,
                        bottomStart = if (m.fromUser) 20.dp else 6.dp,
                        bottomEnd = if (m.fromUser) 6.dp else 20.dp,
                    ),
                )
                .background(
                    when {
                        m.error -> Color(0x33FF453A)
                        m.fromUser -> style.accent.copy(alpha = 0.88f)
                        else -> style.content.copy(alpha = 0.09f)
                    },
                )
                .shimmer(m.streaming && m.text.isEmpty())
                .padding(horizontal = 15.dp, vertical = 10.dp),
        ) {
            if (m.streaming && m.text.isEmpty()) {
                TypingDots(style.secondaryContent, Modifier.padding(vertical = 6.dp))
            } else {
                val textColor = if (m.fromUser) Color.White else style.content
                SelectionContainer {
                    if (m.streaming) {
                        val caret = blinkAlpha()
                        Text(
                            buildAnnotatedString {
                                append(m.text)
                                pushStyle(SpanStyle(color = style.accent.copy(alpha = caret)))
                                append(" ▍")
                                pop()
                            },
                            color = textColor,
                            fontSize = 15.sp,
                            lineHeight = 21.sp,
                        )
                    } else {
                        Text(m.text, color = textColor, fontSize = 15.sp, lineHeight = 21.sp)
                    }
                }
            }
            m.opened.forEach { name ->
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x3334C759))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("↗", color = Color(0xFF34C759), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(6.dp))
                    Text("$name açıldı", color = style.content, fontSize = 13.sp)
                }
            }
            m.changes.forEach { change ->
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0x33AF52DE)).padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("✓", color = Color(0xFFBF5AF2), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(6.dp))
                    Text(change, color = style.content, fontSize = 13.sp)
                }
            }
            m.offer?.let { offer ->
                Spacer(Modifier.height(10.dp))
                ActionPill(offer.label, primary = true, onClick = onOffer)
            }
            m.note?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, color = style.secondaryContent, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun InputBar(state: AssistantUiState, actions: AssistantActions) {
    val style = LocalGlassStyle.current
    val field = rememberTextFieldState()
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(state.focusTick) {
        delay(120)
        try {
            focus.requestFocus()
        } catch (e: IllegalStateException) {
            // Not attached yet (sheet still animating in); the user can tap the field.
        }
    }
    fun submit() {
        val text = field.text.toString()
        if (text.isBlank() || state.busy) return
        actions.ask(text)
        field.clearText()
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 14.dp, bottom = 14.dp, top = 6.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Box(
            Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(style.content.copy(alpha = 0.08f))
                .padding(horizontal = 16.dp, vertical = 13.dp),
        ) {
            if (field.text.isEmpty()) Text("Bir şey sor ya da \"… aç\" de", color = style.secondaryContent, fontSize = 15.sp, maxLines = 1)
            BasicTextField(
                state = field,
                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 5),
                textStyle = TextStyle(color = style.content, fontSize = 15.sp),
                cursorBrush = SolidColor(style.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                onKeyboardAction = { submit() },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .semantics { contentDescription = "$ASSISTANT_NAME'a yaz" },
            )
        }
        Spacer(Modifier.width(10.dp))
        val canSend = state.busy || field.text.isNotBlank()
        val glow by animateFloatAsState(if (canSend) 1f else 0.4f, label = "send")
        Box(
            Modifier
                .size(48.dp)
                .pressBounce(0.8f)
                .graphicsLayer { alpha = glow }
                .clip(CircleShape)
                .background(
                    if (state.busy) Brush.linearGradient(listOf(Color(0xFFFF6B6B), Color(0xFFFF9F43))) else Brush.linearGradient(AURORA.take(2)),
                )
                .semantics { contentDescription = if (state.busy) "Durdur" else "Gönder" }
                .clickable(role = Role.Button) {
                    if (state.busy) {
                        actions.stop()
                    } else {
                        submit()
                        keyboard?.hide()
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(state.busy, transitionSpec = { (scaleIn() + fadeIn()) togetherWith (scaleOut() + fadeOut()) }, label = "sendIcon") { busy ->
                GlassGlyph(if (busy) Glyph.Stop else Glyph.Send, Color.White, size = 20.dp)
            }
        }
    }
}

@Composable
private fun ModelForm(state: AssistantUiState, actions: AssistantActions, asking: Boolean, download: ModelDownload, onDownload: () -> Unit) {
    val size = TiniModelInfo.gb(TiniModelInfo.SIZE)
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 6.dp),
    ) {
        Paragraph("$ASSISTANT_NAME tamamen bu telefonda çalışır: söylediklerin hiçbir yere gönderilmez, internet ya da hesap gerekmez.")
        Paragraph("Modelsiz de uygulama açar, alarm kurar, hesap yapar, sesi ve görünümü değiştirir. Sohbet etmek, soru sormak ve yazı yazdırmak için dil modelini (${TiniModelInfo.NAME}, $size) bir kez indirmesi gerekiyor. Wi-Fi'da indirmen iyi olur.")
        Spacer(Modifier.height(8.dp))
        when (val m = state.model) {
            ModelState.Missing, ModelState.Ready -> if (asking) {
                MobileDataQuestion(download)
            } else {
                Choices {
                    ActionPill("Modeli indir ($size)", primary = true, onClick = onDownload)
                    ActionPill("Şimdilik modelsiz kullan") { actions.startWithoutModel() }
                }
            }
            is ModelState.Failed -> {
                Text(m.message, color = Color(0xFFFF6B60), fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(vertical = 6.dp))
                if (asking) {
                    MobileDataQuestion(download)
                } else {
                    Choices {
                        ActionPill("Yeniden dene", primary = true, onClick = onDownload)
                        ActionPill("Şimdilik modelsiz kullan") { actions.startWithoutModel() }
                    }
                }
            }
            is ModelState.Downloading -> {
                ProgressBar(m.fraction)
                val label = buildString {
                    append(TiniModelInfo.gb(m.done)).append(" / ").append(TiniModelInfo.gb(m.total))
                    m.fraction?.let { append("  ·  %").append((it * 100).toInt()) }
                    if (m.paused) append("  ·  bağlantı bekleniyor")
                }
                Note(label)
                Note("İndirme arka planda sürer; bu ekranı kapatabilirsin.")
                Choices {
                    ActionPill("İnerken kullanmaya başla", primary = true) { actions.startWithoutModel() }
                    ActionPill("İndirmeyi iptal et", destructive = true) { actions.cancelDownload() }
                }
            }
            ModelState.Verifying -> {
                ProgressBar(null)
                Note("İndirilen dosya kontrol ediliyor…")
            }
        }
        Spacer(Modifier.height(16.dp))
        if (state.lowMemory) {
            Note("Bu telefonun belleği az: Tini çalışır ama yavaş olabilir. Sohbetten önce diğer uygulamaları kapatmak hızlandırır.")
        }
        Note("Tini küçük bir model kullandığı için bazen yanılabilir ve güncel bilgilere (haber, hava durumu) ulaşamaz. Modeli Ayarlar › Tini AI bölümünden silebilirsin.")
    }
}

@Composable
private fun MobileDataQuestion(download: ModelDownload) {
    Paragraph("Şu an mobil veridesin: ${TiniModelInfo.gb(TiniModelInfo.SIZE)} internet paketinden düşer.")
    Choices {
        ActionPill("Wi-Fi'yi bekle", primary = true) { download.start(overMobileData = false) }
        ActionPill("Yine de indir") { download.start(overMobileData = true) }
    }
}

/** Buttons side by side, or below each other on narrow screens and with large text. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choices(buttons: @Composable () -> Unit) {
    FlowRow(
        Modifier.padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) { buttons() }
}

/** Above a conversation that has no model yet: where it stands, in one line. */
@Composable
private fun ModelBar(model: ModelState, asking: Boolean, download: ModelDownload, onDownload: () -> Unit) {
    val style = LocalGlassStyle.current
    Column(
        Modifier
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(style.content.copy(alpha = 0.07f))
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when (model) {
                    is ModelState.Downloading ->
                        "Dil modeli iniyor" + (model.fraction?.let { " · %${(it * 100).toInt()}" } ?: "") + if (model.paused) " · bağlantı bekleniyor" else ""
                    ModelState.Verifying -> "Dil modeli kontrol ediliyor…"
                    is ModelState.Failed -> model.message
                    else -> "Sohbet için dil modeli gerekiyor"
                },
                color = style.secondaryContent,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                modifier = Modifier.weight(1f).padding(vertical = 4.dp),
            )
            if (!asking && (model == ModelState.Missing || model is ModelState.Failed)) {
                Spacer(Modifier.width(10.dp))
                ActionPill(if (model is ModelState.Failed) "Yeniden dene" else "İndir (${TiniModelInfo.gb(TiniModelInfo.SIZE)})", primary = true, onClick = onDownload)
            }
        }
        if (asking) MobileDataQuestion(download)
        if (model is ModelState.Downloading) ProgressBar(model.fraction)
    }
}

@Composable
private fun ProgressBar(fraction: Float?) {
    val style = LocalGlassStyle.current
    Box(
        Modifier
            .padding(vertical = 8.dp)
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(style.content.copy(alpha = 0.1f)),
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction ?: 1f)
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Brush.linearGradient(AURORA))
                .shimmer(fraction == null),
        )
    }
}

@Composable
private fun Paragraph(text: String) {
    Text(text, color = LocalGlassStyle.current.content, fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.padding(vertical = 4.dp))
}

@Composable
private fun Note(text: String) {
    Text(text, color = LocalGlassStyle.current.secondaryContent, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(vertical = 4.dp))
}

@Composable
private fun ActionPill(text: String, primary: Boolean = false, destructive: Boolean = false, onClick: () -> Unit) {
    val style = LocalGlassStyle.current
    Text(
        text,
        color = when {
            primary -> Color.White
            destructive -> if (style.content.luminance() > 0.5f) Color(0xFFFF8A80) else Color(0xFFB3261E)
            else -> style.content
        },
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .pressBounce(0.92f)
            .clip(RoundedCornerShape(16.dp))
            .background(if (primary) style.accent else style.content.copy(alpha = 0.09f))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 11.dp),
    )
}
