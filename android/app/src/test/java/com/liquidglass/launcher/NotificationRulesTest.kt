package com.liquidglass.launcher

import com.liquidglass.launcher.data.notifications.LockVisibility
import com.liquidglass.launcher.data.notifications.NotificationRules
import com.liquidglass.launcher.data.notifications.RawNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationRulesTest {

    private val own = "com.liquidglass.launcher"

    private fun raw(
        key: String,
        pkg: String = "com.chat",
        title: String = "Ali",
        text: String = "Merhaba",
        time: Long = 1L,
        group: String? = null,
        summary: Boolean = false,
        ongoing: Boolean = false,
        media: Boolean = false,
        badge: Boolean = true,
        vis: LockVisibility = LockVisibility.PUBLIC,
        publicTitle: String? = null,
        publicText: String? = null,
    ) = RawNotification(key, pkg, "Chat", title, text, time, group, summary, ongoing, media, badge, vis, publicTitle, publicText)

    @Test fun badgesSkipOwnOngoingSummaryMediaAndMuted() {
        val items = listOf(
            raw("1"), raw("2"),
            raw("3", summary = true, group = "g"),
            raw("4", ongoing = true),
            raw("5", media = true),
            raw("6", badge = false),
            raw("7", pkg = own),
            raw("8", pkg = "com.mail"),
        )
        assertEquals(mapOf("com.chat" to 2, "com.mail" to 1), NotificationRules.badges(items, own))
    }

    @Test fun anAppThatPostsOnlySummariesStillGetsABadge() {
        val items = listOf(
            raw("1", pkg = "com.mail", summary = true, group = "a"),
            raw("2", pkg = "com.mail", summary = true, group = "b"),
            raw("3", pkg = "com.quiet", summary = true, badge = false),
            raw("4", summary = true, group = "g"), raw("5", group = "g"), raw("6", group = "g"),
        )
        assertEquals(mapOf("com.mail" to 1, "com.chat" to 2), NotificationRules.badges(items, own))
    }

    @Test fun lockItemsSortedNewestFirstAndLimited() {
        val items = (1..40).map { raw("k$it", time = it.toLong()) }
        val result = NotificationRules.lockItems(items, limit = 5)
        assertEquals(listOf("k40", "k39", "k38", "k37", "k36"), result.map { it.key })
    }

    @Test fun secretDroppedPrivateRedactedOrPublicVersion() {
        val items = listOf(
            raw("s", vis = LockVisibility.SECRET),
            raw("p", vis = LockVisibility.PRIVATE, time = 2),
            raw("pp", vis = LockVisibility.PRIVATE, publicTitle = "1 yeni mesaj", time = 3),
        )
        val result = NotificationRules.lockItems(items)
        assertEquals(listOf("pp", "p"), result.map { it.key })
        assertEquals("1 yeni mesaj", result[0].title)
        assertTrue(!result[0].redacted)
        assertEquals("Chat", result[1].title)
        assertEquals("İçerik gizli", result[1].text)
        assertTrue(result[1].redacted)
    }

    @Test fun summaryHiddenOnlyWhenChildrenPresent() {
        val withChildren = listOf(raw("sum", summary = true, group = "g"), raw("c1", group = "g"))
        assertEquals(listOf("c1"), NotificationRules.lockItems(withChildren).map { it.key })
        val lonely = listOf(raw("sum", summary = true, group = "g"))
        assertEquals(listOf("sum"), NotificationRules.lockItems(lonely).map { it.key })
    }

    @Test fun blankOngoingMediaAndOwnExcluded() {
        val items = listOf(
            raw("blank", title = " ", text = ""),
            raw("ongoing", ongoing = true),
            raw("media", media = true),
            raw("own", pkg = own),
            raw("ok"),
        )
        assertEquals(setOf("ok", "own"), NotificationRules.lockItems(items).map { it.key }.toSet())
    }

    @Test fun theUnlockedHomeScreenShowsThemInFull() {
        val items = listOf(
            raw(key = "1", pkg = "a", title = "Ayşe", text = "Selam", time = 1, vis = LockVisibility.PRIVATE),
            raw(key = "2", pkg = "a", title = "Mehmet", text = "Naber", time = 2, vis = LockVisibility.SECRET),
            raw(key = "3", pkg = "b", title = "", text = "", time = 3),
            raw(key = "4", pkg = "b", title = "İniyor", text = "%40", time = 4, ongoing = true),
        )
        val shown = NotificationRules.byPackage(items, "me")
        assertEquals(setOf("a"), shown.keys)
        assertEquals(listOf("Mehmet" to "Naber", "Ayşe" to "Selam"), shown.getValue("a").map { it.title to it.text })
    }

    /** An app that says nothing about it posts a private notification; the user decides what that means. */
    @Test fun theUserDecidesWhatTheLockScreenShows() {
        val nothingSaid = -1000
        assertEquals(LockVisibility.PUBLIC, NotificationRules.visibility(app = 0, allowed = nothingSaid))
        assertEquals(LockVisibility.PRIVATE, NotificationRules.visibility(app = 0, allowed = 0))
        assertEquals(LockVisibility.PRIVATE, NotificationRules.visibility(app = 1, allowed = 0))
        assertEquals(LockVisibility.SECRET, NotificationRules.visibility(app = -1, allowed = nothingSaid))
        assertEquals(LockVisibility.SECRET, NotificationRules.visibility(app = 1, allowed = -1))
        assertEquals(LockVisibility.PUBLIC, NotificationRules.visibility(app = 1, allowed = nothingSaid))
    }
}
