package com.liquidglass.launcher

import com.liquidglass.launcher.model.TodoList
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import com.liquidglass.launcher.data.backup.PhoneBackup
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.GridConfig
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.HomePage
import com.liquidglass.launcher.model.LauncherLayout
import com.liquidglass.launcher.model.WorldCity
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import com.liquidglass.launcher.ui.screens.home.Overlay
import com.liquidglass.launcher.ui.screens.home.SpanLimits
import com.liquidglass.launcher.ui.screens.home.spanLimits
import com.liquidglass.launcher.ui.widgets.Usage
import com.liquidglass.launcher.ui.widgets.countdownText
import com.liquidglass.launcher.ui.widgets.usageText
import com.liquidglass.launcher.ui.widgets.monthWeeks
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.onNodeWithContentDescription
import com.liquidglass.launcher.ui.widgets.zoneDifference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowAppWidgetHost
import org.robolectric.util.ReflectionHelpers
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** Resizing widgets, the calendar and the world clock. */
@RunWith(RobolectricTestRunner::class)
class WidgetFlowsTest : LauncherFlows() {

    private val state get() = vm.uiState.value
    private fun widget(type: BuiltInWidgetType) =
        state.layout.pages.flatMap { it.items }.filterIsInstance<HomeItem.BuiltInWidget>().first { it.type == type }

    @Test fun aWidgetIsResizedByItsCorner() = launcher {
        val clock = widget(BuiltInWidgetType.CLOCK_DATE)
        assertEquals(4 to 2, clock.spanX to clock.spanY)
        vm.enterJiggle()
        settle()
        picture("widget-grip")
        fun drag(x: Float, y: Float) {
            rule.onNode(hasContentDescription("Widget'ı boyutlandır")).performTouchInput {
                down(center)
                // The grip follows the corner, so its own coordinates move; steps are small and many.
                moveBy(Offset(x / 2, y / 2))
            }
            settle()
            rule.onNode(hasContentDescription("Widget'ı boyutlandır")).performTouchInput { up() }
            settle()
        }
        drag(-380.dpPx, 0f)
        widget(BuiltInWidgetType.CLOCK_DATE).let { assertEquals(2 to 2, it.spanX to it.spanY) }
        assertTrue("edit mode goes on", state.isJiggleMode)
        assertEquals("the widget stays where it was", clock.x to clock.y, widget(BuiltInWidgetType.CLOCK_DATE).let { it.x to it.y })
        drag(0f, 240.dpPx)
        widget(BuiltInWidgetType.CLOCK_DATE).let { assertEquals(2 to 3, it.spanX to it.spanY) }
    }

    @Test fun growingStopsAtItsNeighbours() {
        val grid = GridConfig(4, 6)
        val widget = HomeItem.BuiltInWidget("w", BuiltInWidgetType.CLOCK_DATE, 0, 0, 2, 2)
        val layout = LauncherLayout(pages = listOf(HomePage("p", listOf(widget, HomeItem.App("a", "k", 3, 0)))))
        fun size(x: Int, y: Int) = LayoutEngine.resizeWidget(layout, "w", x, y, grid).pages[0].items.first().let { it.spanX to it.spanY }
        assertEquals(3 to 2, size(3, 2))
        assertEquals("only downwards", 2 to 3, size(4, 3))
        assertEquals("not at all", 2 to 2, size(4, 2))
        assertEquals("not off the page", 2 to 2, size(2, 7))
    }

    @Test fun anAppsWidgetKeepsToWhatItAllows() {
        val grid = GridConfig(4, 6)
        val item = HomeItem.AndroidWidget("w", 1, "a/b", 0, 0, 2, 2)
        val info = AppWidgetProviderInfo().apply {
            resizeMode = AppWidgetProviderInfo.RESIZE_HORIZONTAL
            minWidth = 180
            minResizeWidth = 90
        }
        assertEquals(SpanLimits(1..4, 2..2), spanLimits(item, info, 100f, 100f, grid))
        info.resizeMode = AppWidgetProviderInfo.RESIZE_NONE
        assertTrue(spanLimits(item, info, 100f, 100f, grid).isFixed)
        assertTrue(spanLimits(item, null, 100f, 100f, grid).isFixed)
    }

    @Test fun theCalendarAndTheWorldClockOpenOnATap() = launcher {
        vm.addBuiltInWidget(BuiltInWidgetType.CALENDAR, 4, 2)
        vm.addBuiltInWidget(BuiltInWidgetType.WORLD_CLOCK, 4, 2)
        settle()
        picture("widgets-new")
        rule.onNode(hasContentDescription("Takvim, bugün", substring = true)).performTouchInput { down(center); up() }
        settle()
        assertTrue(generateSequence { shadowOf(app).nextStartedActivity }.any { it.categories?.contains(Intent.CATEGORY_APP_CALENDAR) == true })

        rule.onNodeWithText("Tokyo", useUnmergedTree = true).performTouchInput { down(center); up() }
        settle()
        assertEquals(Overlay.WorldCities, state.overlay)
        picture("world-cities")
        vm.toggleWorldCity(WorldCity.PARIS)
        assertEquals("four are enough", WorldCity.DEFAULT, state.settings.worldCities)
        rule.onNode(hasText("Londra") and isToggleable()).assertIsDisplayed().performClick()
        settle()
        vm.toggleWorldCity(WorldCity.PARIS)
        assertEquals(listOf("NEW_YORK", "TOKYO", "SYDNEY", "PARIS"), state.settings.worldCities)

        vm.dismissOverlay()
        vm.resizeWidget(widget(BuiltInWidgetType.CALENDAR).id, 2, 2)
        vm.resizeWidget(widget(BuiltInWidgetType.WORLD_CLOCK).id, 2, 2)
        settle()
        picture("widgets-small")
    }

    @Test fun notesAndCountdownsAreWrittenOnTheHomeScreen() = launcher {
        vm.addBuiltInWidget(BuiltInWidgetType.NOTE, 2, 2)
        settle()
        val note = widget(BuiltInWidgetType.NOTE)
        assertEquals("a new note is opened", Overlay.EditWidget(note.id), state.overlay)
        rule.onNodeWithContentDescription("Notun metni").performTextInput("Süt al")
        picture("note-sheet")
        // Closed with Back, right after typing.
        vm.dismissOverlay()
        settle()
        assertEquals("Süt al", widget(BuiltInWidgetType.NOTE).text)

        vm.enterJiggle()
        settle()
        picture("note-setup-badge")
        rule.onNodeWithContentDescription("Widget'ı ayarla").performClick()
        settle()
        assertEquals(Overlay.EditWidget(note.id), state.overlay)
        vm.dismissOverlay()
        vm.exitJiggle()
        settle()

        vm.addBuiltInWidget(BuiltInWidgetType.COUNTDOWN, 2, 2)
        settle()
        rule.onNodeWithContentDescription("Neye kaldığı").performTextInput("Sınav")
        val day = LocalDate.now().withDayOfMonth(1).plusMonths(1).plusDays(14)
        rule.onNodeWithContentDescription("Sonraki ay").performScrollToAndClick()
        settle()
        rule.onNode(hasContentDescription(day.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy EEEE", java.util.Locale.forLanguageTag("tr"))))).performScrollToAndClick()
        settle()
        picture("countdown-sheet")
        vm.dismissOverlay()
        settle()
        widget(BuiltInWidgetType.COUNTDOWN).let { assertEquals("Sınav" to day.toEpochDay(), it.text to it.day) }

        vm.addBuiltInWidget(BuiltInWidgetType.PHONE_STATE, 4, 2)
        settle()
        picture("widgets-own")
        val stored = app.container.json.encodeToString(HomeItem.serializer(), widget(BuiltInWidgetType.NOTE))
        assertEquals(widget(BuiltInWidgetType.NOTE), app.container.json.decodeFromString(HomeItem.serializer(), stored))
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.performScrollToAndClick() = performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)

    @Test fun countdownsAndUsageInWords() {
        val today = LocalDate.of(2026, 12, 28)
        assertEquals("Bugün" to "", countdownText(today, today))
        assertEquals("4" to "gün kaldı", countdownText(today, LocalDate.of(2027, 1, 1)))
        assertEquals("3" to "gün geçti", countdownText(today, LocalDate.of(2026, 12, 25)))
        assertEquals("41,2 / 128 GB", usageText(Usage(41_200_000_000, 128_000_000_000)))
        assertEquals("6 / 7,6 GB", usageText(Usage(6_000_000_000, 7_600_000_000)))
        assertEquals(1f, Usage(9, 8).fraction)
    }

    /** The launcher ended between putting the model in its place and forgetting the download. */
    @Test fun aFinishedModelForgetsItsDownload() = launcher {
        val prefs = app.getSharedPreferences("tini_model", android.content.Context.MODE_PRIVATE)
        val store = com.liquidglass.launcher.ai.TiniModelStore(app, app.container.appScope)
        val file = store.file!!
        file.parentFile!!.mkdirs()
        java.io.RandomAccessFile(file, "rw").use { it.setLength(com.liquidglass.tini.TiniModelInfo.SIZE) }
        prefs.edit().putLong("download_id", 7).commit()
        store.start()
        assertEquals(com.liquidglass.tini.ModelState.Ready, store.state.value)
        assertTrue("download_id" !in prefs.all)
        file.delete()
    }

    private fun provider(name: String, label: String, pkg: String = "com.example.notes", change: AppWidgetProviderInfo.() -> Unit = {}): ComponentName {
        val component = ComponentName(pkg, "$pkg.$name")
        shadowOf(AppWidgetManager.getInstance(app)).addInstalledProvider(
            AppWidgetProviderInfo().apply {
                provider = component
                minWidth = 300
                minHeight = 200
                // Where loadLabel looks.
val activity = ActivityInfo().apply {
                    packageName = component.packageName
                    this.name = component.className
                    nonLocalizedLabel = label
                    applicationInfo = ApplicationInfo().apply { packageName = component.packageName }
                }
                ReflectionHelpers.setField(this, "providerInfo", activity)
                change()
            },
        )
        return component
    }

    private val appWidgets get() = state.layout.pages.flatMap { it.items }.filterIsInstance<HomeItem.AndroidWidget>()

    @Test fun aRestoredWidgetWaitsInItsPlaceForATap() = launcher {
        val notes = provider("Notes", "Son notlar") {
            configure = ComponentName("com.example.notes", "com.example.notes.Setup")
            widgetFeatures = AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE or AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL
        }
        val manager = shadowOf(AppWidgetManager.getInstance(app))
        manager.setAllowedToBindAppWidgets(false)
        val waiting = HomeItem.AndroidWidget("w", 77, notes.flattenToString(), 0, 3, 4, 2)
        val gone = HomeItem.AndroidWidget("g", 78, "com.gone/com.gone.W", 0, 5, 2, 1)
        val home = LauncherLayout(pages = listOf(HomePage("p", listOf(waiting, gone, HomeItem.App("a", appOf("Notlar").key, 0, 0)))))
        app.container.localBackups.save(PhoneBackup.create(state.settings, home, state.apps, "1"), always = true)
        vm.openLocalBackups()
        waitFor("list") { state.overlay is Overlay.LocalBackups }
        vm.pickLocalBackup((state.overlay as Overlay.LocalBackups).list.first())
        waitFor("question") { state.overlay is Overlay.RestoreConfirm }
        vm.restoreBackup()
        waitFor("the restored home screen") { appWidgets.isNotEmpty() }
        settle()
        appWidgets.single().let {
            assertEquals("nothing is bound yet", LayoutEngine.NO_WIDGET, it.appWidgetId)
            assertEquals(listOf(0, 3, 4, 2), listOf(it.x, it.y, it.spanX, it.spanY))
        }
        picture("widget-waiting")

        manager.setAllowedToBindAppWidgets(true)
        val host = ReflectionHelpers.getField<AppWidgetHost>(app.container.widgetHostManager, "host")
        Shadow.extract<ShadowAppWidgetHost>(host).setAppWidgetIdToAllocate(5)
        rule.onNode(hasText("Kurmak için dokun")).performTouchInput { down(center); up() }
        waitFor("set up") { appWidgets.single().appWidgetId != LayoutEngine.NO_WIDGET }
        settle()
        appWidgets.single().let { assertEquals(listOf(0, 3, 4, 2), listOf(it.x, it.y, it.spanX, it.spanY)) }
        assertEquals(notes, app.container.widgetHostManager.providerInfo(appWidgets.single().appWidgetId)?.provider)
        rule.onNode(hasText("Kurmak için dokun")).assertDoesNotExist()

        // Its settings open again from edit mode, and the widget stays whatever comes of it.
        val before = appWidgets
        vm.enterJiggle()
        settle()
        picture("widget-setup-badge")
        rule.onNodeWithContentDescription("Widget'ı ayarla").performClick()
        settle()
        assertEquals(before, appWidgets)
    }

    @Test fun widgetsAreFoundByNameAndShownAsTheyLook() = launcher {
        // Of this app, whose resources the test can read.
        provider("Notes", "Son notlar", app.packageName) {
            targetCellWidth = 4
            targetCellHeight = 1
            previewLayout = android.R.layout.simple_list_item_1
        }
        provider("Lists", "Listeler") { previewLayout = 0x7f7f0001 } // not there
        vm.openWidgetPicker()
        waitFor("widgets") { state.widgetProviders.size == 2 }
        settle()
        picture("widget-picker")
        rule.onNode(hasContentDescription("Widget ara")).performTextInput("son not")
        settle()
        settle()
        picture("widget-picker-search")
        rule.onNodeWithText("Son notlar", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("4×1", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("Dünya saati", useUnmergedTree = true, ignoreCase = true).assertDoesNotExist()
        rule.onNode(hasContentDescription("Widget ara")).performTextInput("zzz")
        settle()
        rule.onNodeWithText("Eşleşen widget yok").assertIsDisplayed()
    }

    @Test fun anAppsMenuLeadsToItsWidgets() = launcher {
        provider("Notes", "Son notlar", "com.example.notes")
        provider("Lists", "Listeler", "com.example.game1")
        vm.showAppActions(appOf("Oyun 2"))
        settle()
        rule.onNodeWithText("Widget'ları").assertDoesNotExist()
        back()
        vm.showAppActions(appOf("Notlar"))
        waitFor("the row") { state.appHasWidgets }
        settle()
        picture("menu-widgets")
        rule.onNodeWithText("Widget'ları").performClick()
        waitFor("widgets") { state.widgetProviders.size == 2 }
        settle()
        picture("app-widgets")
        rule.onNodeWithText("Notlar Widget'ları").assertIsDisplayed()
        rule.onNodeWithText("Son notlar", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("Listeler", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithText("LIQUID GLASS").assertDoesNotExist()
        back()
    }

    @Test fun monthsStartOnMonday() {
        val december = monthWeeks(LocalDate.of(2026, 12, 27))
        assertEquals(listOf(null, 1, 2, 3, 4, 5, 6), december.first())
        assertEquals(listOf(28, 29, 30, 31, null, null, null), december.last())
        assertEquals(4, monthWeeks(LocalDate.of(2027, 2, 1)).size)
        assertEquals(6, monthWeeks(LocalDate.of(2026, 8, 1)).size)
    }

    @Test fun differencesAreToldInHoursAndDays() {
        val here = ZonedDateTime.of(2026, 12, 27, 22, 0, 0, 0, ZoneId.of("Europe/Istanbul"))
        fun to(city: WorldCity) = zoneDifference(here, here.withZoneSameInstant(ZoneId.of(city.zone)))
        assertEquals("−3 sa", to(WorldCity.LONDON))
        assertEquals("+6 sa, yarın", to(WorldCity.TOKYO))
        assertEquals("+2,5 sa, yarın", to(WorldCity.DELHI))
        assertEquals("Aynı saat", to(WorldCity.MOSCOW))
        val early = here.withHour(3)
        assertEquals("−8 sa, dün", zoneDifference(early, early.withZoneSameInstant(ZoneId.of("America/New_York"))))
    }

    /** It fills up on the return to the launcher, opens apps, and forgets when it is told to. */
    @Test fun suggestionsFollowWhatIsOpened() = launcher {
        vm.updateSettings { it.copy(searchRecents = false) }
        vm.updateSettings { it.copy(searchRecents = true) }
        vm.addBuiltInWidget(BuiltInWidgetType.SUGGESTIONS, 4, 2)
        settle()
        assertEquals(emptyList<String>(), vm.suggestions.value.apps.map { it.label })
        rule.onNodeWithText("Uygulama açtıkça", substring = true).assertExists()
        repeat(2) { vm.onAppTap(appOf("Notlar"), null) }
        (1..5).forEach { vm.onAppTap(appOf("Oyun $it"), null) }
        settle()
        assertEquals("nothing moves while an app opens", 0, vm.suggestions.value.apps.size)
        scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED)
        scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        settle()
        assertEquals("Notlar", vm.suggestions.value.apps.first().label)
        assertEquals(6, vm.suggestions.value.apps.size)
        picture("suggestions")
        fun stored() = kotlinx.coroutines.runBlocking { app.container.preferences.habits() }.opened
        waitFor("all of it to be stored") { stored().size == 6 && stored().getValue(appOf("Notlar").key).values.sum() == 2f }

        generateSequence { org.robolectric.Shadows.shadowOf(app).nextStartedActivity }.count()
        rule.onNode(hasContentDescription("Oyun 3") and androidx.compose.ui.test.SemanticsMatcher("here") { it.positionInRoot.x in 0f..393.dpPx }).performTouchInput { down(center); up() }
        settle()
        assertEquals(appOf("Oyun 3").packageName, org.robolectric.Shadows.shadowOf(app).nextStartedActivity?.component?.packageName)

        vm.hideApp(appOf("Oyun 2"))
        settle()
        assertEquals(false, vm.suggestions.value.apps.any { it.label == "Oyun 2" })
        vm.updateSettings { it.copy(searchRecents = false) }
        settle()
        assertEquals(0, vm.suggestions.value.apps.size)
        rule.onNodeWithText("Son kullanılan uygulamalar", substring = true).assertExists()
        waitFor("it to be forgotten") { stored().isEmpty() }
        vm.updateSettings { it.copy(searchRecents = true, hiddenApps = emptyList()) }
    }

    @Test fun thingsToDoAreTickedOffOnTheHomeScreen() = launcher {
        vm.addBuiltInWidget(BuiltInWidgetType.TODO, 4, 2)
        settle()
        rule.onNodeWithContentDescription("Yapılacaklar listesi").performTextInput("Ödevi bitir\nMarkete uğra\n\nAnneyi ara")
        vm.dismissOverlay()
        settle()
        rule.onNodeWithText("3 iş kaldı").assertIsDisplayed()
        rule.onNodeWithText("Markete uğra").performTouchInput { down(center); up() }
        settle()
        assertEquals("Ödevi bitir\n✓ Markete uğra\n\nAnneyi ara", widget(BuiltInWidgetType.TODO).text)
        assertEquals("ticking does not open the list", Overlay.None, state.overlay)
        rule.onNodeWithText("2 iş kaldı").assertIsDisplayed()
        picture("todo")
        rule.onNodeWithText("2 iş kaldı", useUnmergedTree = true).performTouchInput { down(center); up() }
        settle()
        assertEquals(Overlay.EditWidget(widget(BuiltInWidgetType.TODO).id), state.overlay)
        picture("todo-sheet")
        rule.onNodeWithText("Bitenleri sil").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        vm.dismissOverlay()
        settle()
        assertEquals("Ödevi bitir\n\nAnneyi ara", widget(BuiltInWidgetType.TODO).text)
        vm.resizeWidget(widget(BuiltInWidgetType.TODO).id, 2, 1)
        settle()
        picture("todo-small")
    }

    @Test fun listsAreReadFromTheirText() {
        val text = "bir\n✓iki\n  ✓ üç \n✓\n"
        assertEquals(listOf("bir" to false, "iki" to true, "üç" to true), TodoList.parse(text).map { it.text to it.done })
        assertEquals("bir\niki\n  ✓ üç \n✓\n", TodoList.toggled(text, 1))
        assertEquals("✓ bir", TodoList.toggled("bir", 0))
        assertEquals(text, TodoList.toggled(text, 9))
        assertEquals("bir\n✓\n", TodoList.withoutDone(text))
    }

    @Test fun aTimetableIsWrittenADayAtATime() = launcher {
        vm.addBuiltInWidget(BuiltInWidgetType.TIMETABLE, 4, 2)
        settle()
        fun day(name: String) {
            rule.onNodeWithContentDescription(name).performTouchInput { down(center); up() }
            settle()
        }
        day("Pazartesi")
        rule.onNodeWithContentDescription("Günün dersleri").performTextInput("00.00 Matematik\n23.59 Fizik")
        day("Cuma")
        rule.onNodeWithContentDescription("Günün dersleri").performTextInput("10.00 Tarih")
        day("Pazartesi")
        rule.onNodeWithText("00.00 Matematik", substring = true).assertExists()
        picture("timetable-sheet")
        vm.dismissOverlay()
        settle()
        assertEquals("#1\n00.00 Matematik\n23.59 Fizik\n#5\n10.00 Tarih", widget(BuiltInWidgetType.TIMETABLE).text)
        val today = java.time.LocalDate.now().dayOfWeek
        vm.setLessons(widget(BuiltInWidgetType.TIMETABLE).id, today, "00.00 Matematik\n23.59 Fizik\nKitabı geri ver")
        settle()
        rule.onNodeWithText("bitmesine", substring = true, useUnmergedTree = true).assertIsDisplayed()
        picture("timetable")
        vm.resizeWidget(widget(BuiltInWidgetType.TIMETABLE).id, 2, 1)
        settle()
        picture("timetable-small")
    }

    @Test fun controlsDoWhatTheySay() = launcher {
        vm.addBuiltInWidget(BuiltInWidgetType.CONTROLS, 4, 2)
        settle()
        fun press(name: String) {
            rule.onNodeWithContentDescription(name).performTouchInput { down(center); up() }
            settle()
        }
        val shadow = org.robolectric.Shadows.shadowOf(app)
        generateSequence { shadow.nextStartedActivity }.count()
        press("Bluetooth")
        assertEquals(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS, shadow.nextStartedActivity?.action)
        val audio = app.getSystemService(android.media.AudioManager::class.java)
        audio.ringerMode = android.media.AudioManager.RINGER_MODE_NORMAL
        press("Titreşim")
        assertEquals(android.media.AudioManager.RINGER_MODE_VIBRATE, audio.ringerMode)
        press("Titreşim")
        assertEquals(android.media.AudioManager.RINGER_MODE_NORMAL, audio.ringerMode)
        picture("controls")
        press("Kilitle")
        assertEquals("the way to allow it", Overlay.ScreenLockAccess(fromSettings = false), state.overlay)
        vm.dismissOverlay()
        vm.resizeWidget(widget(BuiltInWidgetType.CONTROLS).id, 2, 1)
        settle()
        picture("controls-small")
    }

    @Test fun controlsFillTheirPlace() {
        assertEquals(4 to 2, com.liquidglass.launcher.ui.widgets.controlGrid(340f, 170f, 8))
        assertEquals(2 to 2, com.liquidglass.launcher.ui.widgets.controlGrid(150f, 150f, 8))
        assertEquals(1 to 1, com.liquidglass.launcher.ui.widgets.controlGrid(40f, 30f, 8))
    }

    @Test fun aTimerIsOneTapAway() = launcher {
        vm.addBuiltInWidget(BuiltInWidgetType.TIMERS, 4, 2)
        settle()
        picture("timers")
        val shadow = org.robolectric.Shadows.shadowOf(app)
        generateSequence { shadow.nextStartedActivity }.count()
        rule.onNodeWithContentDescription("25 dakikalık zamanlayıcı").performTouchInput { down(center); up() }
        settle()
        val started = shadow.nextStartedActivity
        assertEquals(android.provider.AlarmClock.ACTION_SET_TIMER, started?.action)
        assertEquals(1500, started?.getIntExtra(android.provider.AlarmClock.EXTRA_LENGTH, 0))
        vm.resizeWidget(widget(BuiltInWidgetType.TIMERS).id, 2, 1)
        settle()
        picture("timers-small")
        assertEquals(listOf(5, 10, 25), com.liquidglass.launcher.ui.widgets.timersFor(3))
    }

    @Test fun thingsToDoMayHaveADay() {
        val today = java.time.LocalDate.of(2026, 12, 28)
        fun due(text: String) = TodoList.due(text, today).let { (name, day) -> name to day?.toString() }
        assertEquals("Fizik ödevi" to "2027-01-15", due("Fizik ödevi 15 ocak"))
        assertEquals("Fizik ödevi" to "2027-01-15", due("15 Ocak'a kadar: Fizik ödevi"))
        assertEquals("Kitap" to "2028-02-29", due("Kitap (29 ŞUBAT 2028)"))
        assertEquals("nearest, not next" to "2026-12-20", due("nearest, not next 20 aralık"))
        for (no in listOf("Dişçi 15.10", "31 şubat", "3 martı say", "Oda 115 ocak", "Ocak ayı")) assertEquals(no to null, due(no))
        assertEquals("15 ocak" to "2027-01-15", due("15 ocak"))

        val list = TodoList.parse("Süt al\nFizik 15 ocak\n✓ Bitti 1 ocak\nTarih 29 aralık\nEkmek")
        assertEquals(listOf("Tarih 29 aralık", "Fizik 15 ocak", "Süt al", "Ekmek", "Bitti 1 ocak"), TodoList.ordered(list, today).map { it.text })
        assertEquals(listOf("2 gün geçti", "bugün", "yarın", "7 gün"), listOf(-2L, 0L, 1L, 7L).map { TodoList.until(today.plusDays(it), today) })

        assertEquals("a\nb 29 Aralık\nc" to 14, TodoList.withDue("a\nb\nc", 2, today.plusDays(1), today).let { it.first to it.second + 1 })
        assertEquals("b 4 Ocak", TodoList.withDue("b 29 Aralık", 0, today.plusDays(7), today).first)
        assertEquals("28 Aralık", TodoList.withDue("", 0, today, today).first)
        assertEquals("28 Aralık", TodoList.withDue("29 Aralık", 3, today, today).first)
    }

    @Test fun theSoonestThingToDoIsOnTop() = launcher {
        vm.addBuiltInWidget(BuiltInWidgetType.TODO, 4, 2)
        settle()
        rule.onNodeWithContentDescription("Yapılacaklar listesi").performTextInput("Süt al\nFizik ödevi")
        rule.onNodeWithText("Yarın").performTouchInput { down(center); up() }
        settle()
        picture("todo-day-sheet")
        vm.dismissOverlay()
        settle()
        val names = listOf("Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran", "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık")
        val day = java.time.LocalDate.now().plusDays(1)
        assertEquals("Süt al\nFizik ödevi ${day.dayOfMonth} ${names[day.monthValue - 1]}", widget(BuiltInWidgetType.TODO).text)
        rule.onNodeWithText("yarın", useUnmergedTree = true).assertIsDisplayed()
        val tops = listOf("Fizik ödevi", "Süt al").map { rule.onNodeWithText(it, useUnmergedTree = true).fetchSemanticsNode().positionInRoot.y }
        assertEquals(tops.sorted(), tops)
        picture("todo-day")
        rule.onNodeWithText("Fizik ödevi").performTouchInput { down(center); up() }
        settle()
        assertEquals(true, widget(BuiltInWidgetType.TODO).text.lines()[1].startsWith("✓ Fizik ödevi"))
    }

    @Test fun whatIsWrittenOnTheHomeScreenIsFound() = launcher {
        fun write(type: BuiltInWidgetType, height: Int, text: String) {
            vm.addBuiltInWidget(type, 4, height)
            settle()
            // The sheet would write what it holds when it goes.
            vm.dismissOverlay()
            settle()
            vm.setWidgetText(widget(type).id, text)
            settle()
        }
        write(BuiltInWidgetType.TODO, 2, "Fizik ödevi\n✓ Çöpü at")
        write(BuiltInWidgetType.TIMETABLE, 2, "#1\n08.30 Matematik\n#4\n09.20 Fizik")
        fun found(text: String): List<Pair<String, String>> {
            if (state.overlay != Overlay.Search) vm.openSearch()
            vm.onQueryChange(text)
            waitFor("results") { state.searchResults.query == text }
            settle()
            return state.searchResults.notes.map { it.text to it.place }
        }
        assertEquals(listOf("Fizik ödevi" to "Yapılacaklar", "09.20 Fizik" to "Perşembe"), found("fizik"))
        picture("search-notes")
        assertEquals(listOf("Çöpü at" to "Bitti"), found("copu"))
        assertEquals("too little to go by", emptyList<Any>(), found("fi"))
        assertEquals(emptyList<Any>(), found("fizik sınavı"))
        found("ödev fizik")
        rule.onNodeWithText("Fizik ödevi").performTouchInput { down(center); up() }
        settle()
        assertEquals(Overlay.EditWidget(widget(BuiltInWidgetType.TODO).id), state.overlay)
    }

    @Test fun habitsKeepTheirDays() {
        val h = com.liquidglass.launcher.model.Habits
        var text = h.named("", "Kitap oku\n\nSu iç\nSu iç")
        assertEquals(listOf("Kitap oku", "Su iç"), h.parse(text).map { it.name })
        for (day in listOf(97L, 98L, 99L)) text = h.toggled(text, 1, day)
        assertEquals("today may still come", 3, h.parse(text)[1].streak(100))
        assertEquals(0, h.parse(text)[1].streak(101))
        assertEquals(4, h.parse(h.toggled(text, 1, 100))[1].streak(100))
        assertEquals("a tap takes it back", text, h.toggled(h.toggled(text, 1, 100), 1, 100))
        val renamed = h.parse(h.named(text, "Kitap oku\nBol su iç"))[1]
        assertEquals("Bol su iç" to 3, renamed.name to renamed.streak(100))
        assertEquals("moved up", 3, h.parse(h.named(text, "Su iç\nKitap oku\nKoş"))[0].streak(100))
        assertEquals("a new one has none", 0, h.parse(h.named(text, "Su iç\nKitap oku\nKoş"))[2].streak(100))
        assertEquals("", h.named(text, ""))
    }

    @Test fun aHabitIsTickedOnTheHomeScreen() = launcher {
        vm.addBuiltInWidget(com.liquidglass.launcher.model.BuiltInWidgetType.HABITS, 4, 2)
        settle()
        assertTrue(vm.uiState.value.overlay is com.liquidglass.launcher.ui.screens.home.Overlay.EditWidget)
        rule.onNode(androidx.compose.ui.test.hasContentDescription("Alışkanlıkların")).performTextInput("Kitap oku\nSu iç")
        settle()
        picture("habits-sheet")
        vm.dismissOverlay()
        settle()
        fun widget() = com.liquidglass.launcher.ui.screens.home.LayoutEngine.widgets(vm.uiState.value.layout)
            .filterIsInstance<com.liquidglass.launcher.model.HomeItem.BuiltInWidget>().single { it.type == com.liquidglass.launcher.model.BuiltInWidgetType.HABITS }
        waitFor("the names") { widget().text == "Kitap oku\nSu iç" }
        val today = java.time.LocalDate.now().toEpochDay()
        vm.setWidgetText(widget().id, "Kitap oku\t${today - 1},${today - 2},${today - 4}\nSu iç")
        settle()
        rule.onNodeWithText("Kitap oku").performClick()
        settle()
        assertEquals(3, com.liquidglass.launcher.model.Habits.parse(widget().text)[0].streak(today))
        rule.onNodeWithText("3 gün").assertExists()
        picture("habits")
    }

    @Test fun peopleAreCalledFromTheHomeScreen() = launcher {
        vm.addBuiltInWidget(BuiltInWidgetType.PEOPLE, 4, 2)
        settle()
        picture("people-empty")
        fun widget() = LayoutEngine.widgets(vm.uiState.value.layout).filterIsInstance<HomeItem.BuiltInWidget>().single { it.type == BuiltInWidgetType.PEOPLE }
        val uri = android.net.Uri.parse("content://com.android.contacts/data/7")
        val row = org.robolectric.fakes.RoboCursor().apply {
            setColumnNames(listOf("display_name", "data1"))
            setResults(arrayOf(arrayOf<Any>("Ayşe Işık", "0555 111 22 33")))
        }
        shadowOf(app.contentResolver).setCursor(uri, row)
        vm.usePerson(uri)
        waitFor("the person") { widget().text.isNotEmpty() }
        assertEquals("Ayşe Işık\t0555 111 22 33", widget().text)
        val people = com.liquidglass.launcher.model.People
        vm.setWidgetText(widget().id, people.with(people.with(widget().text, "Baba", "0532 1"), "", "112"))
        settle()
        picture("people")
        assertEquals("AI", people.parse(widget().text)[0].initials)
        assertEquals("112", people.parse(widget().text)[2].name)
        generateSequence { shadowOf(app).nextStartedActivity }.toList()
        rule.onNode(hasContentDescription("Ayşe Işık, ara")).performTouchInput { down(center); up() }
        settle()
        assertEquals("tel:0555%20111%2022%2033", generateSequence { shadowOf(app).nextStartedActivity }.single { it.action == Intent.ACTION_DIAL }.dataString)

        val shared = PhoneBackup.create(vm.uiState.value.settings, vm.uiState.value.layout, vm.uiState.value.apps, "1").layout.toString()
        assertTrue("0555" !in shared && "PEOPLE" in shared)
        assertTrue("0555" in PhoneBackup.create(vm.uiState.value.settings, vm.uiState.value.layout, vm.uiState.value.apps, "1", withPeople = true).layout.toString())

        vm.openSearch()
        vm.onQueryChange("ayse")
        waitFor("the call") { vm.uiState.value.searchResults.direct.isNotEmpty() }
        settle()
        rule.onNodeWithText("Ara: Ayşe Işık").assertIsDisplayed()
        vm.closeSearch()
        settle()

        vm.onItemTap(widget(), null)
        settle()
        picture("people-sheet")
        rule.onNode(hasContentDescription("Baba: kaldır")).performTouchInput { down(center); up() }
        settle()
        assertEquals(listOf("Ayşe Işık", "112"), people.parse(widget().text).map { it.name })
    }
}
