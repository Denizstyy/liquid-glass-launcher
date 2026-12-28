package com.liquidglass.launcher.ui.screens.settings

import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.liquidglass.launcher.data.search.SettingsSection
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.launcher.BuildConfig
import com.liquidglass.launcher.ui.components.AURORA
import com.liquidglass.launcher.ui.components.GlassActionRow
import com.liquidglass.launcher.ui.components.GlassGlyph
import com.liquidglass.launcher.ui.components.GlassSection
import com.liquidglass.launcher.ui.components.GlassSwitchRow
import com.liquidglass.launcher.ui.components.Glyph
import com.liquidglass.launcher.ui.components.glassTapTarget
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import com.liquidglass.launcher.update.UpdateState

/** What the settings screen and the home banner can ask of the updater. */
interface UpdateActions {
    fun check()
    fun download()
    fun install()
    fun dismiss()
    fun openNews()
    fun closeNews()
}

/** One line on where the updater stands. */
fun UpdateState.describe(): String = when (this) {
    UpdateState.Idle -> "Henüz denetlenmedi"
    UpdateState.Checking -> "Denetleniyor…"
    is UpdateState.UpToDate -> "Güncel"
    is UpdateState.Available -> "${release.versionName} çıktı"
    is UpdateState.Downloading -> if (progress < 0f) "${release.versionName} indiriliyor…" else "${release.versionName} indiriliyor · %${(progress * 100).toInt()}"
    is UpdateState.ReadyToInstall -> "${release.versionName} yüklenmeye hazır"
    is UpdateState.NeedsPermission -> "Yükleme izni bekleniyor"
    is UpdateState.Installing -> "Yükleniyor…"
    is UpdateState.Failed -> message
}

@Composable
fun UpdateSection(state: UpdateState, autoUpdate: Boolean, onAutoUpdate: (Boolean) -> Unit, actions: UpdateActions, modifier: Modifier = Modifier) {
    val style = LocalGlassStyle.current
    GlassSection(title = SettingsSection.UPDATES.title, modifier = modifier) {
        GlassSwitchRow(
            label = "Otomatik güncelle",
            subtitle = "Yeni sürümü kendisi bulur, Wi-Fi'da indirir. Yüklemeden önce onayın istenir.",
            checked = autoUpdate,
            onCheckedChange = onAutoUpdate,
        )
        Text(
            text = "Yüklü sürüm ${BuildConfig.VERSION_NAME} · ${state.describe()}",
            style = MaterialTheme.typography.bodySmall,
            color = if (state is UpdateState.Failed) Color(0xFFFF6B60) else style.secondaryContent,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
        )
        when (state) {
            is UpdateState.Available -> GlassActionRow("${state.release.versionName} sürümünü indir", actions::download, glyph = Glyph.Plus)
            is UpdateState.ReadyToInstall, is UpdateState.NeedsPermission ->
                GlassActionRow("Şimdi yükle", actions::install, glyph = Glyph.Check)
            is UpdateState.Failed -> GlassActionRow(
                "Tekrar dene",
                if (state.release != null) actions::download else actions::check,
                glyph = Glyph.Bolt,
            )
            UpdateState.Checking, is UpdateState.Downloading, is UpdateState.Installing -> Unit
            else -> GlassActionRow("Şimdi denetle", actions::check, glyph = Glyph.Search)
        }
        val notes = when (state) {
            is UpdateState.Available -> state.release.notes
            is UpdateState.ReadyToInstall -> state.release.notes
            else -> ""
        }
        if (notes.isNotBlank()) {
            Text(notes, style = MaterialTheme.typography.bodySmall, color = style.secondaryContent, modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp))
        }
    }
}

/** Home screen card for a release that is out; closing it hides it until the next release. */
@Composable
fun UpdateBanner(state: UpdateState, dismissedVersion: Int, actions: UpdateActions, modifier: Modifier = Modifier) {
    val release = when (state) {
        is UpdateState.Available -> state.release
        is UpdateState.Downloading -> state.release
        is UpdateState.ReadyToInstall -> state.release
        is UpdateState.NeedsPermission -> state.release
        else -> null
    } ?: return
    if (release.versionCode <= dismissedVersion) return
    val style = LocalGlassStyle.current
    GlassSurface(modifier = modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(22.dp)) {
        Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(Brush.linearGradient(AURORA)),
                contentAlignment = Alignment.Center,
            ) { GlassGlyph(Glyph.Bolt, Color.White, size = 16.dp) }
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text("Liquid Glass ${release.versionName}", color = style.content, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(state.describe(), color = style.secondaryContent, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                when (state) {
                    is UpdateState.Available -> BannerButton("İndir", actions::download)
                    is UpdateState.ReadyToInstall, is UpdateState.NeedsPermission -> BannerButton("Yükle", actions::install)
                    else -> Unit
                }
                Box(Modifier.glassTapTarget(actions::dismiss).semantics { contentDescription = "Kapat" }) { GlassGlyph(Glyph.Close, style.secondaryContent, size = 14.dp) }
            }
        }
    }
}

/** After crashes in a row: why the widgets are missing, and the way back. */
@Composable
fun CarefulBanner(onTryAgain: () -> Unit, modifier: Modifier = Modifier) {
    val style = LocalGlassStyle.current
    GlassSurface(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 10.dp)) {
                Text("Güvenli açılış", color = style.content, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text("Art arda çöktü; uygulama widget'ları kapalı", color = style.secondaryContent, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            BannerButton("Geri aç", onTryAgain)
        }
    }
}

/** Once after an update: what it brought. */
@Composable
fun NewsBanner(actions: UpdateActions, modifier: Modifier = Modifier) {
    val style = LocalGlassStyle.current
    GlassSurface(modifier = modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(22.dp)) {
        Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(Brush.linearGradient(AURORA)),
                contentAlignment = Alignment.Center,
            ) { GlassGlyph(Glyph.Sparkle, Color.White, size = 16.dp) }
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text("Liquid Glass ${BuildConfig.VERSION_NAME}", color = style.content, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text("Güncellendi", color = style.secondaryContent, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                BannerButton("Yenilikler", actions::openNews)
                Box(Modifier.glassTapTarget(actions::closeNews).semantics { contentDescription = "Kapat" }) { GlassGlyph(Glyph.Close, style.secondaryContent, size = 14.dp) }
            }
        }
    }
}

@Composable
private fun BannerButton(label: String, onClick: () -> Unit) {
    Text(
        label,
        color = Color.White,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.linearGradient(AURORA))
            .glassTapTarget(onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    )
}
