package com.liquidglass.launcher

import android.app.AppOpsManager
import android.os.Process
import com.liquidglass.launcher.ai.ScreenTalk
import com.liquidglass.launcher.ai.ScreenTalk.Asked
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class ScreenTalkTest : LauncherFlows() {
    @Test fun questionsAreUnderstood() {
        for (said in listOf("Bugün telefona ne kadar baktım?", "ekran sürem ne kadar", "Tini, ekran sürem", "bugünkü ekran süresi", "telefonda kaç saat vakit geçirdim", "ekrana bugün ne kadar baktım")) {
            assertEquals(said, Asked.Today, ScreenTalk.asked(said))
        }
        for (said in listOf("en çok hangi uygulamayı kullandım", "Bugün en çok neye baktım?")) assertEquals(said, Asked.Most, ScreenTalk.asked(said))
        assertEquals(Asked.Of("instagram a"), ScreenTalk.asked("Instagram'a ne kadar baktım?"))
        assertEquals(Asked.Of("youtube da"), ScreenTalk.asked("bugün YouTube'da ne kadar zaman harcadım"))
        // Not about the screen.
        for (said in listOf("ne kadar çalıştım", "bugün ne kadar yürüdüm", "en çok hangi takımı seversin", "30 dakika sonra haber ver", "hız sınırı kaç")) assertNull(said, ScreenTalk.asked(said))
    }

    @Test fun limitsAreUnderstood() {
        fun limit(said: String) = ScreenTalk.asked(said) as? Asked.Limit
        assertEquals(Asked.Limit("youtube a", 30), limit("YouTube'a 30 dakika sınır koy"))
        assertEquals(Asked.Limit("youtube a", 30), limit("lütfen youtube'a yarım saat sınır koyar mısın"))
        assertEquals(Asked.Limit("tiktok a", 60), limit("TikTok'a günde bir saat süre ver"))
        assertEquals(Asked.Limit("instagram icin", 90), limit("Instagram için günlük 1 saat 30 dakika sınır koy"))
        assertEquals(Asked.Limit("instagram i", 45), limit("Instagram'ı 45 dakikayla sınırla"))
        assertEquals(Asked.Limit("youtube", 20), limit("youtube sınırı 20 dk olsun"))
        assertEquals(Asked.Limit("youtube", 0), limit("YouTube sınırını kaldır"))
        assertNull(limit("youtube'a 30 saat sınır koy"))
    }

    @Test fun theAppIsFoundByItsNameWithAnEnding() {
        val names = listOf("YouTube", "YouTube Music", "Instagram", "Harita")
        assertEquals(0, ScreenTalk.meant("youtube a", names))
        assertEquals(1, ScreenTalk.meant("youtube music te", names))
        assertEquals(2, ScreenTalk.meant("instagram icin", names))
        assertEquals(2, ScreenTalk.meant("instagrama", names))
        assertEquals(3, ScreenTalk.meant("haritaya", names))
        assertNull(ScreenTalk.meant("televizyona", names))
        assertNull(ScreenTalk.meant("haritacilik", names))
    }

    @Test fun tiniSetsTheLimit() = launcher {
        val ops = shadowOf(app.getSystemService(AppOpsManager::class.java))
        ops.setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName, AppOpsManager.MODE_IGNORED)
        assertTrue(ask("Oyun 1'e 30 dakika sınır koy").contains("izin"))
        ops.setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName, AppOpsManager.MODE_ALLOWED)
        assertTrue(ask("Oyun 1'e 30 dakika sınır koy").contains("30 dk"))
        assertEquals(mapOf(appOf("Oyun 1").key to 30), vm.uiState.value.settings.appLimits)
        assertTrue(ask("Oyun 1'e ne kadar baktım").contains("sınırın 30 dk"))
        assertTrue(ask("bugün telefona ne kadar baktım").startsWith("Bugün ekran süren"))
        assertTrue(ask("Oyun 1 sınırını kaldır").contains("kaldırdım"))
        assertTrue(vm.uiState.value.settings.appLimits.isEmpty())
    }

    private fun ask(said: String): String {
        val before = vm.assistant.state.value.messages.size
        vm.assistant.startWithoutModel()
        vm.assistant.ask(said)
        waitFor("an answer to $said") { vm.assistant.state.value.let { it.messages.size > before + 1 && !it.busy } }
        return vm.assistant.state.value.messages.last().text
    }
}
