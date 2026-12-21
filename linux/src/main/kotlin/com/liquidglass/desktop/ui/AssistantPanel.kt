package com.liquidglass.desktop.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.desktop.ai.AiKeySource
import com.liquidglass.desktop.model.MotionLevel
import com.liquidglass.desktop.state.AssistantActions
import com.liquidglass.desktop.state.AssistantUiState
import com.liquidglass.desktop.state.ChatMessage

private val Suggestions = listOf(
    "Bir metin düzenleyici aç",
    "Bu akşam için 3 maddelik bir çalışma planı yap",
    "Fotoğraf düzenlemek için hangi uygulamam var?",
    "Kilit ekranımı mor ve sade yap",
    "Linux'ta ekran görüntüsü nasıl alırım?",
)

/** Full-window assistant overlay: chat with Claude, which can also open installed apps. */
@Composable
fun AssistantPanel(state: AssistantUiState, actions: AssistantActions) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { actions.close() },
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            Modifier.widthIn(max = 780.dp).fillMaxWidth(0.62f).fillMaxHeight(0.8f)
                .auroraRim(state.busy, width = 2.5.dp, corner = 34.dp)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
            shape = RoundedCornerShape(34.dp),
            tintBoost = 0.16f,
        ) {
            Column(Modifier.fillMaxSize()) {
                Header(state, actions)
                AnimatedContent(
                    targetState = state.keyFormOpen || !state.ready,
                    transitionSpec = { (fadeIn(tween(220)) + scaleIn(initialScale = 0.97f)) togetherWith (fadeOut(tween(160)) + scaleOut(targetScale = 1.02f)) },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    label = "assistantBody",
                ) { keyForm ->
                    if (keyForm) {
                        KeyForm(state, actions)
                    } else {
                        Column(Modifier.fillMaxSize()) {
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
    val palette = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(start = 26.dp, end = 16.dp, top = 20.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(40.dp).floating(2.dp).clip(CircleShape)
                .background(Brush.linearGradient(AURORA)),
            contentAlignment = Alignment.Center,
        ) { GlyphIcon(Glyph.Sparkle, Color.White, size = 20.dp) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("Asistan", color = palette.content, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Text(
                if (state.busy) "Yanıt yazılıyor…" else "Claude ile sohbet edin, uygulama açtırın",
                color = palette.secondary,
                fontSize = 12.sp,
            )
        }
        if (state.ready && !state.keyFormOpen) {
            HeaderButton(Glyph.Plus, "Yeni sohbet", enabled = state.messages.isNotEmpty()) { actions.newChat() }
            HeaderButton(Glyph.Key, "API anahtarı") { actions.showKeyForm(true) }
        }
        HeaderButton(Glyph.Close, "Kapat") { actions.close() }
    }
}

@Composable
private fun HeaderButton(glyph: Glyph, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier.padding(start = 6.dp).size(36.dp).pressScale(interaction, 0.85f).clip(CircleShape)
            .background(palette.content.copy(alpha = if (enabled) 0.1f else 0.04f))
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { GlyphIcon(glyph, palette.content.copy(alpha = if (enabled) 1f else 0.35f), size = 16.dp) }
}

@Composable
private fun Conversation(state: AssistantUiState, actions: AssistantActions, modifier: Modifier) {
    val palette = LocalPalette.current
    val listState = rememberLazyListState()
    val last = state.messages.lastOrNull()
    LaunchedEffect(state.messages.size, last?.text?.length) {
        if (state.messages.isNotEmpty()) listState.animateScrollToItem(state.messages.size - 1, Int.MAX_VALUE / 2)
    }
    if (state.messages.isEmpty()) {
        Column(modifier.fillMaxWidth().padding(horizontal = 32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Ne yapmak istersiniz?", color = palette.content, fontSize = 26.sp, fontWeight = FontWeight.Light, modifier = Modifier.staggeredEntrance(0))
            Spacer(Modifier.height(18.dp))
            Suggestions.forEachIndexed { i, s ->
                val interaction = remember { MutableInteractionSource() }
                Text(
                    s,
                    color = palette.content,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(vertical = 4.dp)
                        .staggeredEntrance(i + 1, stepMs = 60)
                        .pressScale(interaction, 0.95f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(palette.content.copy(alpha = 0.08f))
                        .clickable(interactionSource = interaction, indication = null) { actions.ask(s) }
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                )
            }
        }
        return
    }
    LazyColumn(modifier.fillMaxWidth(), state = listState, contentPadding = PaddingValues(horizontal = 22.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(state.messages, key = { it.id }) { m -> Bubble(m, Modifier.animateItem()) }
    }
}

@Composable
private fun Bubble(m: ChatMessage, modifier: Modifier) {
    val palette = LocalPalette.current
    val motion = LocalMotion.current
    val enter = remember(m.id) { androidx.compose.animation.core.Animatable(if (motion == MotionLevel.REDUCED) 1f else 0f) }
    LaunchedEffect(m.id) { enter.animateTo(1f, bouncy(motion)) }
    Row(modifier.fillMaxWidth(), horizontalArrangement = if (m.fromUser) Arrangement.End else Arrangement.Start) {
        Column(
            Modifier.widthIn(max = 560.dp)
                .graphicsLayer {
                    val p = enter.value
                    alpha = p.coerceIn(0f, 1f)
                    translationY = (1f - p) * 18.dp.toPx()
                    val s = 0.92f + 0.08f * p
                    scaleX = s
                    scaleY = s
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(if (m.fromUser) 1f else 0f, 1f)
                }
                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = if (m.fromUser) 20.dp else 6.dp, bottomEnd = if (m.fromUser) 6.dp else 20.dp))
                .background(
                    when {
                        m.error -> Color(0x33FF453A)
                        m.fromUser -> palette.accent.copy(alpha = 0.85f)
                        else -> palette.content.copy(alpha = 0.09f)
                    },
                )
                .shimmer(m.streaming && m.text.isEmpty())
                .padding(horizontal = 16.dp, vertical = 11.dp),
        ) {
            if (m.streaming && m.text.isEmpty()) {
                TypingDots(palette.secondary, Modifier.padding(vertical = 6.dp))
            } else {
                val textColor = if (m.fromUser) Color.White else palette.content
                SelectionContainer {
                    if (m.streaming) {
                        val caret = blinkAlpha()
                        Text(
                            androidx.compose.ui.text.buildAnnotatedString {
                                append(m.text)
                                pushStyle(androidx.compose.ui.text.SpanStyle(color = palette.accent.copy(alpha = caret)))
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
                    Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0x3334C759)).padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("↗", color = Color(0xFF34C759), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(6.dp))
                    Text("$name açıldı", color = palette.content, fontSize = 13.sp)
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
                    Text(change, color = palette.content, fontSize = 13.sp)
                }
            }
            m.note?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, color = palette.secondary, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun InputBar(state: AssistantUiState, actions: AssistantActions) {
    val palette = LocalPalette.current
    val field = rememberTextFieldState()
    val focus = remember { FocusRequester() }
    LaunchedEffect(state.focusTick) {
        kotlinx.coroutines.delay(80)
        try {
            focus.requestFocus()
        } catch (e: IllegalStateException) {
            // Not laid out yet; the next tick retries.
        }
    }
    fun submit() {
        val text = field.text.toString()
        if (text.isBlank() || state.busy) return
        actions.ask(text)
        field.clearText()
    }
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 20.dp, top = 8.dp), verticalAlignment = Alignment.Bottom) {
        Box(
            Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp))
                .background(palette.content.copy(alpha = 0.08f))
                .padding(horizontal = 18.dp, vertical = 13.dp),
        ) {
            if (field.text.isEmpty()) Text("Bir şey sorun ya da \"… aç\" deyin", color = palette.secondary, fontSize = 15.sp)
            BasicTextField(
                state = field,
                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 5),
                textStyle = TextStyle(color = palette.content, fontSize = 15.sp),
                cursorBrush = SolidColor(palette.accent),
                modifier = Modifier.fillMaxWidth().focusRequester(focus).onPreviewKeyEvent { e ->
                    if (e.type == KeyEventType.KeyDown && (e.key == Key.Enter || e.key == Key.NumPadEnter) && !e.isShiftPressed) {
                        submit()
                        true
                    } else {
                        false
                    }
                },
            )
        }
        Spacer(Modifier.width(10.dp))
        val interaction = remember { MutableInteractionSource() }
        val canSend = state.busy || field.text.isNotBlank()
        val glow by animateFloatAsState(if (canSend) 1f else 0.4f, label = "send")
        Box(
            Modifier.size(48.dp).pressScale(interaction, 0.82f).graphicsLayer { alpha = glow }.clip(CircleShape)
                .background(if (state.busy) Brush.linearGradient(listOf(Color(0xFFFF6B6B), Color(0xFFFF9F43))) else Brush.linearGradient(AURORA.take(2)))
                .clickable(interactionSource = interaction, indication = null, onClickLabel = if (state.busy) "Durdur" else "Gönder") {
                    if (state.busy) actions.stop() else submit()
                },
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(state.busy, transitionSpec = { (scaleIn() + fadeIn()) togetherWith (scaleOut() + fadeOut()) }, label = "sendIcon") { busy ->
                GlyphIcon(if (busy) Glyph.Stop else Glyph.Send, Color.White, size = 20.dp)
            }
        }
    }
}

@Composable
private fun KeyForm(state: AssistantUiState, actions: AssistantActions) {
    val palette = LocalPalette.current
    val field = rememberTextFieldState()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(120)
        try {
            focus.requestFocus()
        } catch (e: IllegalStateException) {
            // Ignored: user can click the field.
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 30.dp, vertical = 8.dp)) {
        Paragraph("Asistan, Anthropic'in Claude modelini kullanır. Kullanmak için bir Anthropic API anahtarı gerekir:")
        Paragraph("1. console.anthropic.com adresinde oturum açın ve API Keys bölümünden yeni bir anahtar oluşturun.\n2. Anahtarı aşağıya yapıştırıp Kaydet'e basın.")
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(palette.content.copy(alpha = 0.08f)).padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            if (field.text.isEmpty()) Text("sk-ant-…", color = palette.secondary, fontSize = 15.sp, fontFamily = FontFamily.Monospace)
            BasicSecureTextField(
                state = field,
                textStyle = TextStyle(color = palette.content, fontSize = 15.sp, fontFamily = FontFamily.Monospace),
                cursorBrush = SolidColor(palette.accent),
                modifier = Modifier.fillMaxWidth().focusRequester(focus).onPreviewKeyEvent { e ->
                    if (e.type == KeyEventType.KeyDown && (e.key == Key.Enter || e.key == Key.NumPadEnter)) {
                        actions.saveKey(field.text.toString())
                        true
                    } else {
                        false
                    }
                },
            )
        }
        state.keyError?.let { Text(it, color = Color(0xFFFF6B60), fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp, start = 4.dp)) }
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionPill("Kaydet", primary = true) { actions.saveKey(field.text.toString()) }
            if (state.keySource == AiKeySource.STORED) ActionPill("Kayıtlı anahtarı sil", destructive = true) { actions.removeKey() }
            if (state.ready) ActionPill("Vazgeç") { actions.showKeyForm(false) }
        }
        Spacer(Modifier.height(18.dp))
        Note(
            when (state.keySource) {
                AiKeySource.STORED -> "Kayıtlı bir anahtar var. Yeni anahtar girerseniz eskisinin yerine geçer."
                AiKeySource.ENVIRONMENT -> "Şu an ANTHROPIC_API_KEY ortam değişkeni ya da `ant auth login` oturumu kullanılıyor. Buraya anahtar girerseniz o kullanılır."
                AiKeySource.NONE -> "Alternatif: ANTHROPIC_API_KEY ortam değişkenini ayarlayın ya da terminalde `ant auth login` ile giriş yapın."
            },
        )
        Note("Anahtar yalnızca bu bilgisayarda, sadece sizin okuyabileceğiniz bir dosyada saklanır (~/.config/liquid-glass-launcher). Sorularınız ve kurulu uygulamalarınızın listesi yanıt üretmek için Anthropic'e gönderilir; kullanım API hesabınızdan ücretlendirilir.")
    }
}

@Composable
private fun ColumnScope.Paragraph(text: String) {
    Text(text, color = LocalPalette.current.content, fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.padding(vertical = 4.dp))
}

@Composable
private fun Note(text: String) {
    Text(text, color = LocalPalette.current.secondary, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(vertical = 4.dp))
}

@Composable
private fun ActionPill(text: String, primary: Boolean = false, destructive: Boolean = false, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    Text(
        text,
        color = when {
            primary -> Color.White
            destructive -> Color(0xFFFF6B60)
            else -> palette.content
        },
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.pressScale(interaction, 0.93f).clip(RoundedCornerShape(16.dp))
            .background(if (primary) palette.accent else palette.content.copy(alpha = 0.09f))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
    )
}
