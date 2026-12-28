package com.liquidglass.launcher.ui.screens.settings

import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.ui.components.GlassPillButton
import com.liquidglass.launcher.ui.screens.home.GlassAlert
import com.liquidglass.launcher.ui.theme.LocalGlassStyle

internal class Tip(val how: String, val what: String)

private val TIPS: List<Pair<String, List<Tip>>> = listOf(
    "Ana ekran" to listOf(
        Tip("Simgeye uzun bas", "Uygulamanın kısayolları ve bildirimleri; adını, ikonunu, kategorisini değiştirme, gizleme."),
        Tip("Bildirimi olan simgeye uzun bas", "Uygulamayı açmadan okur, yanıtlar ya da temizlersin."),
        Tip("Simgeyi basılı tutup sürükle", "Taşır. Başka bir simgenin üstüne bırakınca klasör olur."),
        Tip("Klasörü aç, “Büyük klasör yap”", "Klasör 2×2 yer kaplar; içindekiler ana ekrandan tek dokunuşla açılır."),
        Tip("Boş yere uzun bas", "Düzenleme modu: widget ekleme, sayfaları sıralama, ayarlar."),
        Tip("Düzenlerken simgelere dokun", "Birkaçını seçer; biri sürüklenince hepsi gider."),
        Tip("Düzenlerken widget'ın köşesi", "Sağ alttan boyutlanır; kalem varsa ayarı açılır."),
        Tip("Aşağı kaydır", "Arama ya da bildirimler; Ayarlar › Ana Ekran'dan seçilir."),
        Tip("Yukarı kaydır", "Uygulama Kütüphanesi."),
    ) + if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) listOf(Tip("Boş yere iki kez dokun", "Ekranı kilitler, feneri ya da Tini'yi açar; hangisi olacağını Ayarlar › Ana Ekran'dan seç.")) else emptyList(),
    "Widget'lar" to listOf(
        Tip("Widget'ı aynı boydaki bir widget'ın üstüne bırak", "Üst üste dururlar; yukarı aşağı kaydırınca değişirler."),
        Tip("Düzenlerken köşesinden çek", "Widget büyür ya da küçülür."),
    ),
    "Arama" to listOf(
        Tip("12*7 ya da 5 mil", "Hesaplar ve çevirir."),
        Tip("10 dk, alarm 7.30", "Zamanlayıcı başlatır, alarm kurar."),
        Tip("1 haziran ya da 100 gün sonra", "Kaç gün kaldığını, hangi güne geldiğini söyler."),
        Tip("ortalama 70 85 90, ebob 12 18, 3x+5=20", "Not ortalaması, bölenler, asal çarpanlar ve denklem; zar at ve kura Ali, Ayşe de olur."),
        Tip("wifi, pil, ızgara", "Telefonun ve Liquid Glass'ın ayarlarını bulur."),
        Tip("Telefon numarası, e-posta, site", "Aramaya, yazmaya ve açmaya hazır gelir."),
    ),
    "Kütüphane" to listOf(
        Tip("A–Z listesinin kenarı", "Parmağını harflerde kaydırınca o harfe atlar."),
        Tip("Son Yüklenenler", "Son iki haftada yüklenen uygulamalar en başta durur."),
        Tip("Mavi 2 işaretli simge", "Telefonun klonladığı ikinci uygulama. Hesabı, bildirimleri ve kilidi ayrıdır."),
    ),
    "Gizlilik" to listOf(
        Tip("Simgeye basılı tut, Kişiselleştir, Kilitle", "Uygulama buradan ekran kilidiyle açılır. Bildirimden ve son uygulamalardan yine kilitsiz açılır."),
        Tip("Simgeye basılı tut, Kişiselleştir, Gizle", "Uygulama her yerden kaybolur; Ayarlar'dan geri gelir."),
    ),
    "Bir şey ters giderse" to listOf(
        Tip("Geri al", "Kaldırdığın simge birkaç saniye içinde geri gelir."),
        Tip("Önceki ana ekranlar", "Ayarlar › Yedekleme'de ana ekranının son hâlleri durur."),
    ),
)

/** What can be done by touch and is written nowhere on the screen. */
@Composable
fun TipsSheet(onDismiss: () -> Unit) = TipList("İpuçları", TIPS, onDismiss)

@Composable
internal fun TipList(name: String, groups: List<Pair<String, List<Tip>>>, onDismiss: () -> Unit) {
    val style = LocalGlassStyle.current
    GlassAlert(onDismiss) {
        Text(name, style = MaterialTheme.typography.titleLarge, color = style.content, textAlign = TextAlign.Center)
        groups.forEach { (title, tips) ->
            Text(
                title,
                style = MaterialTheme.typography.labelLarge,
                color = style.accent,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).semantics { heading() },
            )
            tips.forEach { tip ->
                Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }) {
                    Text(tip.how, style = MaterialTheme.typography.bodyLarge, color = style.content)
                    Text(tip.what, style = MaterialTheme.typography.bodyMedium, color = style.secondaryContent)
                }
            }
        }
        GlassPillButton(onClick = onDismiss, text = "Bitti", accent = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
    }
}
