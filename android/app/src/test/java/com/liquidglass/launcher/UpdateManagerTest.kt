package com.liquidglass.launcher

import androidx.test.core.app.ApplicationProvider
import com.liquidglass.launcher.update.ReleaseManifest
import com.liquidglass.launcher.update.ReleaseRules
import com.liquidglass.launcher.update.UpdateManager
import com.liquidglass.launcher.update.UpdateState
import com.liquidglass.launcher.update.UpdateTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.security.MessageDigest

/** Self-update: manifest checks, download with hash check, and the states the screens show. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UpdateManagerTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val json = Json { ignoreUnknownKeys = true }
    private val apk = ByteArray(300_000) { (it % 251).toByte() }
    private val apkSha = MessageDigest.getInstance("SHA-256").digest(apk).joinToString("") { "%02x".format(it) }
    private val apkUrl = "https://raw.githubusercontent.com/Denizstyy/liquid-glass-launcher/main/downloads/LiquidGlassLauncher.apk"
    private var manifest = """{"versionCode":7,"versionName":"1.6.0","apkUrl":"$apkUrl","apkSha256":"$apkSha","notes":"Yenilikler"}"""
    private var served = apk
    private var fetches = 0

    private val transport = UpdateTransport { url ->
        fetches++
        when (url) {
            ReleaseRules.MANIFEST_URL -> manifest.byteInputStream() to manifest.length.toLong()
            apkUrl -> served.inputStream() to served.size.toLong()
            else -> throw IOException("unknown $url")
        }
    }

    private fun manager(verify: (java.io.File) -> String? = { null }) = UpdateManager(
        ApplicationProvider.getApplicationContext(), scope, json, installedCode = 6, transport = transport, verifyApk = verify,
    )

    private fun UpdateManager.await(predicate: (UpdateState) -> Boolean): UpdateState =
        runBlocking { withTimeout(10_000) { state.first(predicate) } }

    @After fun tearDown() = scope.cancel()

    @Test fun rulesRejectBadManifests() {
        val ok = ReleaseManifest(7, "1.6.0", apkUrl, apkSha)
        assertTrue(ReleaseRules.offersUpdate(ok, 6))
        assertFalse(ReleaseRules.offersUpdate(ok, 7))
        assertFalse(ReleaseRules.offersUpdate(ok.copy(apkUrl = "http://raw.githubusercontent.com/x.apk"), 6))
        assertFalse(ReleaseRules.offersUpdate(ok.copy(apkUrl = "https://evil.example.com/x.apk"), 6))
        assertFalse(ReleaseRules.offersUpdate(ok.copy(apkSha256 = "abc"), 6))
        assertFalse(ReleaseRules.offersUpdate(ok.copy(versionName = ""), 6))
    }

    @Test fun findsDownloadsAndReadiesUpdate() {
        val m = manager()
        m.checkNow()
        val available = m.await { it is UpdateState.Available } as UpdateState.Available
        assertEquals("1.6.0", available.release.versionName)
        m.download()
        m.await { it is UpdateState.ReadyToInstall }
        // A later check finds the file already downloaded.
        val again = manager()
        again.checkNow()
        again.await { it is UpdateState.ReadyToInstall }
    }

    @Test fun aNewerDownloadReplacesTheOneNeverInstalled() {
        val dir = java.io.File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "updates")
        val m = manager()
        m.checkNow()
        m.await { it is UpdateState.Available }
        m.download()
        m.await { it is UpdateState.ReadyToInstall }
        manifest = manifest.replace("\"versionCode\":7", "\"versionCode\":8")
        m.checkNow()
        m.await { it is UpdateState.Available }
        m.download()
        m.await { it is UpdateState.ReadyToInstall }
        assertEquals(listOf("LiquidGlassLauncher-8.apk"), dir.list()!!.toList())
    }

    @Test fun aCheckWhileTheDownloadIsStillEndingIsNotDropped() {
        val m = manager()
        m.checkNow()
        m.await { it is UpdateState.Available }
        // Unconfined: runs inside the download itself, the moment it is ready.
        scope.launch(Dispatchers.Unconfined) {
            m.state.first { it is UpdateState.ReadyToInstall }
            manifest = manifest.replace("\"versionCode\":7", "\"versionCode\":8")
            m.checkNow()
        }
        m.download()
        m.await { it is UpdateState.Available && it.release.versionCode == 8 }
    }

    @Test fun aTapWhileTheCheckIsStillEndingDownloads() {
        val m = manager()
        // Unconfined: runs inside the check itself, the moment it shows the release.
        scope.launch(Dispatchers.Unconfined) {
            m.state.first { it is UpdateState.Available }
            m.download()
        }
        m.checkNow()
        m.await { it is UpdateState.ReadyToInstall }
    }

    @Test fun twoTapsDownloadOnce() {
        val m = manager()
        m.checkNow()
        m.await { it is UpdateState.Available }
        m.download()
        m.download()
        m.await { it is UpdateState.ReadyToInstall }
        Thread.sleep(300)
        assertTrue(m.state.value is UpdateState.ReadyToInstall)
        assertEquals("manifest and one APK", 2, fetches)
    }

    @Test fun aCheckLeavesTheInstallPromptAlone() {
        val m = manager()
        m.checkNow()
        m.await { it is UpdateState.Available }
        m.download()
        m.await { it is UpdateState.ReadyToInstall }
        // Not allowed to install yet: Android's permission screen opens.
        assertNotNull(m.install())
        m.checkNow()
        Thread.sleep(300)
        assertTrue(m.state.value.toString(), m.state.value is UpdateState.NeedsPermission)
    }

    @Test fun hashMismatchIsRejected() {
        served = apk.copyOf().also { it[0] = 99 }
        val m = manager()
        m.checkNow()
        m.await { it is UpdateState.Available }
        m.download()
        val failed = m.await { it is UpdateState.Failed } as UpdateState.Failed
        assertTrue(failed.message, failed.message.contains("doğrulanamadı"))
    }

    @Test fun foreignApkIsRejected() {
        val m = manager { "İndirilen paket bu uygulamaya ait değil." }
        m.checkNow()
        m.await { it is UpdateState.Available }
        m.download()
        val failed = m.await { it is UpdateState.Failed } as UpdateState.Failed
        assertEquals("İndirilen paket bu uygulamaya ait değil.", failed.message)
    }

    @Test fun sameVersionIsUpToDate() {
        manifest = manifest.replace("\"versionCode\":7", "\"versionCode\":6")
        val m = manager()
        m.checkNow()
        assertTrue(m.await { it is UpdateState.UpToDate || it is UpdateState.Failed } is UpdateState.UpToDate)
    }

    @Test fun offlineSaysSo() {
        manifest = "{bozuk"
        val m = manager()
        m.checkNow()
        assertTrue(m.await { it is UpdateState.Failed } is UpdateState.Failed)
    }

    @Test fun automaticCheckIsThrottled() {
        val m = manager()
        m.checkIfDue(autoDownload = true)
        m.await { it is UpdateState.ReadyToInstall || it is UpdateState.Available || it is UpdateState.Failed }
        val before = fetches
        manager().checkIfDue(autoDownload = true)
        Thread.sleep(300)
        assertEquals(before, fetches)
    }

    @Test fun dismissedBannerStaysHidden() {
        val m = manager()
        m.checkNow()
        m.await { it is UpdateState.Available }
        m.dismissBanner()
        assertEquals(7, m.dismissedVersion.value)
        assertEquals(7, manager().dismissedVersion.value)
    }

    /** Shown once after an update, never after a fresh install, and again after the next one. */
    @Test fun newsComesWithAnUpdate() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        fun started(code: Long, updated: Boolean) =
            UpdateManager(app, kotlinx.coroutines.MainScope(), kotlinx.serialization.json.Json, installedCode = code, wasUpdated = { updated })
        app.getSharedPreferences("updates", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        assertEquals(false, started(37, updated = false).hasNews.value)
        assertEquals("the same version again", false, started(37, updated = false).hasNews.value)
        val next = started(38, updated = true)
        assertEquals(true, next.hasNews.value)
        assertEquals("until it is seen", true, started(38, updated = true).hasNews.value)
        next.newsSeen()
        assertEquals(false, next.hasNews.value)
        assertEquals(false, started(38, updated = true).hasNews.value)
        app.getSharedPreferences("updates", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        assertEquals("from a version that did not count", true, started(38, updated = true).hasNews.value)
    }

    /** A release without its own entry would announce the news of the one before. */
    @Test fun theNewestNewsIsThisVersion() {
        assertEquals(BuildConfig.VERSION_NAME, com.liquidglass.launcher.ui.screens.settings.NEWS.first().first)
        assertEquals(com.liquidglass.launcher.ui.screens.settings.NEWS.size, com.liquidglass.launcher.ui.screens.settings.NEWS.distinctBy { it.first }.size)
    }

    @Test fun onWifiAnUpdateComesByItself() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        // Without it Android refuses to say whether this is Wi-Fi, and nothing would ever be downloaded unasked.
        val asked = app.packageManager.getPackageInfo(app.packageName, android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        assertTrue(android.Manifest.permission.ACCESS_NETWORK_STATE in asked)

        val network = org.robolectric.Shadows.shadowOf(app.getSystemService(android.net.ConnectivityManager::class.java))
        fun on(type: Int) = network.setActiveNetworkInfo(org.robolectric.shadows.ShadowNetworkInfo.newInstance(android.net.NetworkInfo.DetailedState.CONNECTED, type, 0, true, android.net.NetworkInfo.State.CONNECTED))
        on(android.net.ConnectivityManager.TYPE_MOBILE)
        val outside = manager()
        outside.checkIfDue(autoDownload = true)
        outside.await { it is UpdateState.Available }
        Thread.sleep(200)
        assertTrue(outside.state.value is UpdateState.Available)

        app.getSharedPreferences("updates", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        on(android.net.ConnectivityManager.TYPE_WIFI)
        val home = manager()
        home.checkIfDue(autoDownload = true)
        home.await { it is UpdateState.ReadyToInstall }
    }

    @Test fun anAutomaticCheckWithoutInternetKeepsTheDownloadedUpdate() {
        val m = manager()
        m.checkNow()
        m.await { it is UpdateState.Available }
        m.download()
        val ready = m.await { it is UpdateState.ReadyToInstall }
        ApplicationProvider.getApplicationContext<android.content.Context>().getSharedPreferences("updates", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        manifest = "{bozuk"
        val before = fetches
        m.checkIfDue(autoDownload = true)
        val until = System.currentTimeMillis() + 5_000
        while (fetches == before && System.currentTimeMillis() < until) Thread.sleep(10)
        assertEquals("it looked", before + 1, fetches)
        assertEquals(ready, m.await { it !is UpdateState.Checking })
    }
}
