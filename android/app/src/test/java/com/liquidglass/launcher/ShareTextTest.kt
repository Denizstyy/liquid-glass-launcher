package com.liquidglass.launcher

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Text goes from other apps to the lists on the home screen and back out. */
@RunWith(RobolectricTestRunner::class)
class ShareTextTest : LauncherFlows() {

    private fun texts(type: BuiltInWidgetType) =
        LayoutEngine.widgets(vm.uiState.value.layout).filterIsInstance<HomeItem.BuiltInWidget>().filter { it.type == type }.map { it.text }

    private fun share(text: String?, subject: String? = null, press: String) {
        val intent = Intent(app, ShareTextActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).putExtra(Intent.EXTRA_SUBJECT, subject)
        ActivityScenario.launch<ShareTextActivity>(intent).use { asked ->
            settle()
            asked.onActivity { a ->
                val view = a.window.decorView
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(bitmap))
                File("build/screenshots").mkdirs()
                File("build/screenshots/share-ask.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            rule.onNode(hasText(press)).performClick()
        }
        settle()
    }

    @Test fun readsWhatAppsShare() {
        assertEquals("Vikipedi https://tr.wikipedia.org", ShareTextActivity.sharedText("Vikipedi", "https://tr.wikipedia.org"))
        assertEquals("Vikipedi https://x.org", ShareTextActivity.sharedText("Vikipedi", "Vikipedi https://x.org"))
        assertEquals("Süt al\nÇöpü at", ShareTextActivity.sharedText(null, "  Süt al\n\n Çöpü at \n"))
        assertEquals("", ShareTextActivity.sharedText(null, null))
        assertEquals(HomeItem.BuiltInWidget.MAX_NOTE, ShareTextActivity.sharedText(null, "a".repeat(5000)).length)
    }

    @Test fun aSharedTextGoesToTheListOnTheHomeScreen() = launcher {
        // Without such a widget it brings one.
        share("Kitabı geri ver", press = "Yapılacaklara ekle")
        waitFor("the list") { texts(BuiltInWidgetType.TODO) == listOf("Kitabı geri ver") }
        share("Süt al\nEkmek al", press = "Yapılacaklara ekle")
        waitFor("more in it") { texts(BuiltInWidgetType.TODO) == listOf("Kitabı geri ver\nSüt al\nEkmek al") }
        share("https://x.org", subject = "Sayfa", press = "Nota ekle")
        waitFor("the note") { texts(BuiltInWidgetType.NOTE) == listOf("Sayfa https://x.org") }
        // One that is full stays as it is.
        share("a".repeat(990), press = "Nota ekle")
        waitFor("a second note") { texts(BuiltInWidgetType.NOTE).size == 2 }
        assertTrue("Sayfa https://x.org" in texts(BuiltInWidgetType.NOTE))
    }

    @Test fun aListIsSharedFromItsSheet() = launcher {
        vm.addBuiltInWidget(BuiltInWidgetType.TIMETABLE, 4, 2)
        settle()
        val id = LayoutEngine.widgets(vm.uiState.value.layout).filterIsInstance<HomeItem.BuiltInWidget>().first { it.type == BuiltInWidgetType.TIMETABLE }.id
        rule.onNode(hasText("Paylaş")).assertDoesNotExist()
        vm.setWidgetText(id, "#1\n08.30 Matematik\n#3\n10.00 Tarih")
        settle()
        picture("share-sheet")
        rule.onNode(hasText("Paylaş")).performClick()
        settle()
        val sent = shadowOf(app).nextStartedActivity.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals("Pazartesi\n08.30 Matematik\n\nÇarşamba\n10.00 Tarih", sent.getStringExtra(Intent.EXTRA_TEXT))
    }
}
