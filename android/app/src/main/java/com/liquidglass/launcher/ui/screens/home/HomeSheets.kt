package com.liquidglass.launcher.ui.screens.home

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.model.AppInfo
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.ui.components.AppIconImage
import android.os.Build
import com.liquidglass.launcher.ui.components.GlassPillButton
import com.liquidglass.launcher.ui.components.Glyph
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.theme.LocalGlassStyle

/** Centered glass alert container; tapping outside dismisses. */
@Composable
fun GlassAlert(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            modifier = Modifier
                .safeDrawingPadding()
                .padding(28.dp)
                .widthIn(max = 360.dp)
                .fillMaxWidth()
                .pointerInput(Unit) { detectTapGestures { } },
            shape = RoundedCornerShape(32.dp),
            borderHighlightWidth = 1.2.dp,
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                content()
            }
        }
    }
}

@Composable
fun RemovalSheet(
    item: HomeItem?,
    apps: Map<String, AppInfo>,
    onRemoveFromHome: () -> Unit,
    onUninstall: (AppInfo) -> Unit,
    onDismiss: () -> Unit,
) {
    val style = LocalGlassStyle.current
    GlassAlert(onDismiss) {
        val app = (item as? HomeItem.App)?.let { apps[it.appKey] }
        val (title, message, removeLabel) = when (item) {
            is HomeItem.App -> Triple(
                "“${app?.label ?: "Uygulama"}” kaldırılsın mı?",
                "Ana ekrandan kaldırmak uygulamayı Uygulama Kütüphanesi'nde tutar.",
                "Ana Ekrandan Kaldır",
            )
            is HomeItem.Folder -> Triple(
                "“${item.folder.name}” klasörü kaldırılsın mı?",
                "İçindeki uygulamalar Uygulama Kütüphanesi'nde kalmaya devam eder.",
                "Klasörü Kaldır",
            )
            is HomeItem.BuiltInWidget -> Triple("“${item.type.displayName}” widget'ı kaldırılsın mı?", null, "Widget'ı Kaldır")
            is HomeItem.AndroidWidget -> Triple("Widget kaldırılsın mı?", null, "Widget'ı Kaldır")
            null -> Triple("Öğe bulunamadı", null, "Tamam")
        }
        if (app != null) AppIconImage(app, 56.dp)
        Text(title, style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center)
        if (message != null) {
            Text(message, style = MaterialTheme.typography.bodyMedium, color = style.secondaryContent, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(6.dp))
        if (app != null && !app.isSystemApp) {
            GlassPillButton(onClick = { onUninstall(app) }, text = "Uygulamayı Sil", glyph = Glyph.Trash, destructive = true, modifier = Modifier.fillMaxWidth())
        }
        if (item != null) {
            GlassPillButton(onClick = onRemoveFromHome, text = removeLabel, glyph = Glyph.Minus, modifier = Modifier.fillMaxWidth())
        }
        GlassPillButton(onClick = onDismiss, text = "Vazgeç", modifier = Modifier.fillMaxWidth())
    }
}

@Composable
fun ConfirmSheet(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = true,
) {
    val style = LocalGlassStyle.current
    GlassAlert(onDismiss) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center)
        Text(message, style = MaterialTheme.typography.bodyMedium, color = style.secondaryContent, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        GlassPillButton(onClick = onConfirm, text = confirmLabel, accent = !destructive, destructive = destructive, modifier = Modifier.fillMaxWidth())
        GlassPillButton(onClick = onDismiss, text = "Vazgeç", modifier = Modifier.fillMaxWidth())
    }
}

/** Shown before Android's own accessibility screen, which says little about why. */
val SCREEN_LOCK_ACCESS_TEXT: String = "Android, bir uygulamanın ekranı kilitlemesine yalnızca erişilebilirlik hizmeti olarak izin verir. " +
    "Liquid Glass bu izni yalnızca ekranı kilitlemek için kullanır: ekrandakileri okumaz, yazdıklarını görmez. " +
    "Parmak izi ve yüz ile açma çalışmaya devam eder.\n\n" +
    "Açılan ekranda “Liquid Glass: çift dokunup kilitleme” hizmetini aç." +
    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        " Gri görünüyorsa: telefonun Ayarlar › Uygulamalar › Liquid Glass › ⋮ › “Kısıtlanmış ayarlara izin ver”."
    } else {
        ""
    }) +
    "\n\nBazı banka uygulamaları açık erişilebilirlik hizmetleri için uyarı gösterebilir; istediğin an kapatabilirsin."

/** Long-press actions for an app in the App Library or search. */
@Composable
fun AppActionsSheet(
    app: AppInfo?,
    onHome: Boolean,
    onAddToHome: () -> Unit,
    onOpen: () -> Unit,
    onUninstall: (AppInfo) -> Unit,
    onDismiss: () -> Unit,
) {
    val style = LocalGlassStyle.current
    GlassAlert(onDismiss) {
        if (app == null) {
            Text("Uygulama bulunamadı", style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center)
            GlassPillButton(onClick = onDismiss, text = "Tamam", modifier = Modifier.fillMaxWidth())
            return@GlassAlert
        }
        AppIconImage(app, 56.dp)
        Text(app.label, style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center)
        Text(
            if (onHome) "Bu uygulama zaten ana ekranda." else "Ana ekrana ekleyince bulunduğun sayfaya, yer yoksa sonraki boş yere yerleşir.",
            style = MaterialTheme.typography.bodyMedium,
            color = style.secondaryContent,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        if (!onHome) {
            GlassPillButton(onClick = onAddToHome, text = "Ana Ekrana Ekle", glyph = Glyph.Plus, accent = true, modifier = Modifier.fillMaxWidth())
        }
        GlassPillButton(onClick = onOpen, text = "Aç", modifier = Modifier.fillMaxWidth())
        if (!app.isSystemApp) {
            GlassPillButton(onClick = { onUninstall(app) }, text = "Uygulamayı Sil", glyph = Glyph.Trash, destructive = true, modifier = Modifier.fillMaxWidth())
        }
        GlassPillButton(onClick = onDismiss, text = "Vazgeç", modifier = Modifier.fillMaxWidth())
    }
}
