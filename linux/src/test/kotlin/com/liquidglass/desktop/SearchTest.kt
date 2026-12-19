package com.liquidglass.desktop

import com.liquidglass.desktop.model.AppCategory
import com.liquidglass.desktop.model.DesktopApp
import com.liquidglass.desktop.state.Search
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

fun fakeApp(name: String, id: String = name.lowercase().replace(' ', '-') + ".desktop", comment: String? = null, keywords: List<String> = emptyList(), categories: List<String> = emptyList(), icon: String? = null) =
    DesktopApp(id, name, null, comment, keywords, categories, icon, "true", false, null, "/tmp/$id")

class SearchTest {
    private val apps = listOf(
        fakeApp("Visual Studio Code", comment = "Code editing"),
        fakeApp("Dosyalar", keywords = listOf("klasör")),
        fakeApp("Firefox", comment = "İnternette gezinin"),
        fakeApp("Disk Kullanım Çözümleyici"),
        fakeApp("Code Viewer"),
    )

    @Test fun prefixBeatsContains() {
        assertEquals("Code Viewer", Search.rank(apps, "code", emptyMap()).first().name)
    }

    @Test fun initialsMatch() {
        assertEquals("Visual Studio Code", Search.rank(apps, "vsc", emptyMap()).first().name)
    }

    @Test fun turkishFoldingBothWays() {
        assertEquals("Disk Kullanım Çözümleyici", Search.rank(apps, "cozumleyici", emptyMap()).first().name)
        assertEquals("Dosyalar", Search.rank(apps, "KLASÖR", emptyMap()).first().name)
        assertEquals("Firefox", Search.rank(apps, "internet", emptyMap()).first().name)
    }

    @Test fun usageBoostsTies() {
        val tied = listOf(fakeApp("Code Viewer"), fakeApp("Code Studio"))
        assertEquals("Code Viewer", Search.rank(tied, "code", emptyMap()).first().name)
        assertEquals("Code Studio", Search.rank(tied, "code", mapOf("code-studio.desktop" to 5)).first().name)
    }

    @Test fun blankAndNoMatch() {
        assertTrue(Search.rank(apps, "   ", emptyMap()).isEmpty())
        assertTrue(Search.rank(apps, "zzzz", emptyMap()).isEmpty())
    }

    @Test fun categories() {
        assertEquals(AppCategory.INTERNET, AppCategory.of(fakeApp("x", categories = listOf("GTK", "WebBrowser"))))
        assertEquals(AppCategory.OTHER, AppCategory.of(fakeApp("y", categories = listOf("GTK"))))
    }
}
