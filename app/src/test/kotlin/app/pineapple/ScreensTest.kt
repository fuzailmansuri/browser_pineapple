package app.pineapple

import app.pineapple.browser.*
import app.pineapple.ui.page
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import android.app.Application
import android.graphics.Bitmap
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pineapple.browser.Browser
import app.pineapple.browser.Saved
import app.pineapple.browser.Store
import app.pineapple.core.Favorite
import app.pineapple.core.Space
import app.pineapple.core.TabInfo
import app.pineapple.ui.BrowserScreen
import app.pineapple.ui.HistoryPage
import app.pineapple.ui.PageMenuContent
import app.pineapple.ui.PineappleTheme
import app.pineapple.ui.SettingsPage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Drives the interface on the JVM with a stand-in page. Images land in build/screens for review. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h890dp-xhdpi")
class ScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun browser(current: String?): Browser {
        val store = Store(rule.activity)
        val now = System.currentTimeMillis()
        store.visit("https://github.com/termux", now); store.title("https://github.com/termux", "Termux on GitHub")
        store.visit("https://gitlab.com", now); store.title("https://gitlab.com", "GitLab")
        store.remember("https://example.org/heat", "Heating a small flat", listOf("A heat pump moves warmth instead of making it, so it uses far less power."), now)
        store.save(Saved(
            listOf(Space("a", "Personal", 0), Space("b", "Work", 4, true)),
            listOf(
                TabInfo("1", "a", "https://en.wikipedia.org/wiki/Pineapple", "Pineapple - Wikipedia", lastUsed = now),
                TabInfo("2", "a", "https://www.theverge.com/", "The Verge", lastUsed = now),
                TabInfo("3", "a", "https://m.youtube.com/watch?v=LXb3EKWsInQ", "Costa Rica in 4K HDR", lastUsed = now),
                TabInfo("4", "a", "https://mail.google.com", "Inbox", pinned = true),
                TabInfo("5", "a", "https://old.example", "Old tab", lastUsed = 0),
            ),
            mapOf("a" to listOf(Favorite("https://m.youtube.com", "YouTube"), Favorite("https://mail.google.com", "Gmail"), Favorite("https://github.com", "GitHub"), Favorite("https://en.wikipedia.org", "Wikipedia"))),
            "a", current, emptyMap(),
        ))
        // The engine is never created: these tests must not reach it.
        return Browser(rule.activity, CoroutineScope(Dispatchers.Main.immediate), store) { error("engine") }
    }

    private fun show(b: Browser) = b.tabs.forEach { it.painted = true; if (it.id != "4") b.previews[it.id] = picture(it.id.toInt()) }.let { rule.setContent { BrowserScreen(b) { tab, m -> FakePage(tab.info.title, m) } } }

    private fun picture(seed: Int) = Bitmap.createBitmap(420, 860, Bitmap.Config.RGB_565).also { b ->
        val c = android.graphics.Canvas(b); val p = android.graphics.Paint()
        c.drawColor(0xFFFFFFFF.toInt())
        p.color = longArrayOf(0xFF2F6F5E, 0xFFB5523B, 0xFF35507A, 0xFF6B4A8A)[seed % 4].toInt(); c.drawRect(24f, 60f, 396f, 230f, p)
        p.color = 0xFFDDDDDD.toInt(); for (y in 260..800 step 28) c.drawRect(24f, y.toFloat(), 380f - y % 90, y + 10f, p)
    }

    @Composable
    private fun FakePage(title: String, m: Modifier) = Column(m.background(Color.White).padding(24.dp), Arrangement.spacedBy(16.dp)) {
        Text(title, Modifier.padding(top = 24.dp), fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, color = Color.Black)
        Surface(Modifier.fillMaxWidth().height(200.dp), shape = RoundedCornerShape(12.dp), color = Color(0xFFDDE3E8)) {}
        repeat(9) { Surface(Modifier.fillMaxWidth(if (it % 4 == 3) 0.6f else 1f).height(12.dp), shape = RoundedCornerShape(6.dp), color = Color(0xFFE9EBEE)) {} }
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        File("build/screens").mkdirs()
        File("build/screens/$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun page() { show(browser("3")); shot("page"); 
        rule.onNodeWithContentDescription("Open in the player").performClick()
        rule.mainClock.advanceTimeBy(1000); rule.waitUntil(5000) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1)); org.robolectric.Shadows.shadowOf(rule.activity).peekNextStartedActivity() != null }
        assertEquals("app.pineapple.hdr.HdrActivity", org.robolectric.Shadows.shadowOf(rule.activity).nextStartedActivity.component?.className)
    }

    @Test @Config(qualifiers = "w411dp-h890dp-night-xhdpi") fun pageDark() { show(browser("3")); shot("page-dark") }

    @Test fun start() { val b = browser(null); b.start(true, engine = false); rule.waitUntil { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); b.visits.isNotEmpty() }; show(b); shot("start") }

    private fun closeOld() = rule.activity.getSharedPreferences("pineapple", 0).edit().putBoolean("closeOld", true).commit()

    @Test fun overviewDropsDayOldTabs() {
        closeOld()
        show(browser("3"))
        rule.onNodeWithContentDescription("Tabs").performClick()
        shot("overview")
        rule.onNodeWithText("Old tab").assertDoesNotExist()
        rule.onNodeWithContentDescription("Pinned").assertExists(); rule.onNodeWithText("YouTube").assertDoesNotExist()
    }
    @Test fun plusStandsInTheMiddle() {
        show(browser("3")); rule.onNodeWithContentDescription("Tabs").performClick(); rule.waitForIdle()
        val at = rule.onNodeWithContentDescription("New tab").fetchSemanticsNode().boundsInRoot; val all = rule.onRoot().fetchSemanticsNode().boundsInRoot
        assertEquals(all.center.x, at.center.x, 2f); assertTrue(at.top > all.height * 0.85f)
    }
    @Test fun spacesStandAtTheTop() {
        val b = browser(null); show(b); rule.waitForIdle()
        assertTrue(rule.onNodeWithContentDescription("Work").fetchSemanticsNode().boundsInRoot.bottom < rule.onRoot().fetchSemanticsNode().boundsInRoot.height * 0.15f)
        rule.onNodeWithContentDescription("Work").performClick(); rule.waitForIdle(); assertEquals("b", b.space)
    }
    /** Over the tab list, without history, and back returns to the list. */
    @Test fun newTabPanelStaysSmall() {
        val b = browser("3"); b.start(true, engine = false); rule.waitUntil { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); b.visits.isNotEmpty() }; show(b)
        rule.onNodeWithContentDescription("Tabs").performClick(); rule.waitForIdle(); rule.onNodeWithContentDescription("New tab").performClick(); rule.waitForIdle(); shot("new-tab")
        rule.onNodeWithText("Termux on GitHub").assertDoesNotExist(); rule.onNodeWithText("Gmail").assertExists()
        assertTrue(rule.onNodeWithText("Gmail").fetchSemanticsNode().boundsInRoot.top > rule.onRoot().fetchSemanticsNode().boundsInRoot.height * 0.6f)
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle(); rule.onNodeWithContentDescription("New space").assertExists()
    }
    @Test fun marksBelongToTheirSites() {
        val of = { h: String -> app.pineapple.ui.Brand.of(h) }
        assertTrue(of("m.youtube.com") != null && of("mail.google.com") != of("google.com")); assertNull(of("notgoogle.com")); assertNull(of("google.com.evil.example")); assertNull(of("com"))
    }

    @Test @Config(qualifiers = "w411dp-h890dp-night-xhdpi") fun overviewDark() { show(browser("3")); rule.onNodeWithContentDescription("Tabs").performClick(); shot("overview-dark") }

    @Test fun switchingSpaceChangesTabs() {
        val b = browser("3"); show(b)
        rule.onNodeWithContentDescription("Tabs").performClick()
        rule.onNodeWithContentDescription("Work").performClick()
        rule.waitForIdle()
        assertEquals("b", b.space); assertNull(b.current)
        shot("space-work")
    }

    @Test fun halfSwipeReturns() {
        val b = browser("2"); show(b)
        rule.onNodeWithText("theverge.com").performTouchInput { down(center); moveBy(androidx.compose.ui.geometry.Offset(-60f, 0f)); moveBy(androidx.compose.ui.geometry.Offset(-200f, 0f)) }
        shot("swipe")
        rule.onNodeWithText("theverge.com").performTouchInput { advanceEventTime(500); moveBy(androidx.compose.ui.geometry.Offset(200f, 0f)); advanceEventTime(500); up() }
        rule.waitForIdle()
        assertEquals("2", b.current?.id)
    }

    @Test fun commandBar() {
        val b = browser("3"); show(b)
        rule.waitForIdle()
        rule.onNodeWithText("m.youtube.com").performClick()
        rule.onNodeWithContentDescription("Search or enter address").performTextReplacement("wiki")
        shot("command")
        rule.onNodeWithText("Switch to tab").assertExists()
    }

    @Test fun suggestionsStaySmall() {
        val b = browser("3"); val now = System.currentTimeMillis()
        Store(rule.activity).addVisits(List(30) { app.pineapple.core.Visit("https://fruit$it.example/", "Mango $it", 30 - it, now) })
        b.start(true, engine = false); rule.waitUntil { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); b.visits.size > 20 }
        show(b)
        rule.onNodeWithText("m.youtube.com").performClick()
        val field = rule.onNodeWithContentDescription("Search or enter address")
        field.performTextReplacement("mango")
        rule.waitUntil(5000) { rule.onAllNodes(androidx.compose.ui.test.hasText("Mango 0")).fetchSemanticsNodes().isNotEmpty() }
        shot("suggestions")
        rule.onNodeWithText("Mango 9").assertDoesNotExist()
        rule.onNodeWithText("Mango 0").performTouchInput { swipe(center, center + androidx.compose.ui.geometry.Offset(0f, 900f), 200) }
        rule.waitForIdle()
        rule.onNodeWithText("Mango 0").assertDoesNotExist()
        field.performTextReplacement("mango 7")
        rule.waitUntil(5000) { rule.onAllNodes(androidx.compose.ui.test.hasText("Mango 7")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Mango 1").assertDoesNotExist()
    }

    @Test fun menu() { val b = browser("3"); rule.setContent { PineappleTheme(0) { Surface { PageMenuContent(b, b.current!!, app.pineapple.ui.MenuActions({}, {}, {}, {}, {})) } } }; shot("menu") }

    @Test fun touchAndVoice() {
        rule.setContent { PineappleTheme(0) { Surface { Column(Modifier.padding(16.dp), Arrangement.spacedBy(16.dp)) { app.pineapple.ui.FeelRows(); app.pineapple.ui.Wave.entries.forEach { w -> val n = remember { mutableIntStateOf(0) }
            LaunchedEffect(Unit) { repeat(64) { n.intValue++; withFrameNanos { } } }
            app.pineapple.ui.VoiceWave({ 0.5f + 0.4f * kotlin.math.sin(n.intValue * 0.6f) }, { n.intValue }, MaterialTheme.colorScheme.onSurface, Modifier.fillMaxWidth().height(40.dp), w) } } } } }
        shot("feel"); rule.onNodeWithText("Bars").performClick(); rule.waitForIdle(); assertEquals(app.pineapple.ui.Wave.BARS, app.pineapple.ui.Feel.wave)
        rule.onNode(androidx.compose.ui.test.isToggleable()).performClick(); rule.waitForIdle(); assertEquals(false, app.pineapple.ui.Feel.light)
        app.pineapple.ui.Feel.chooseLight(true); app.pineapple.ui.Feel.chooseWave(app.pineapple.ui.Wave.DOTS)
    }
    @Test fun settings() { val b = browser("3"); rule.setContent { PineappleTheme(0) { SettingsPage(b, {}, {}, {}, {}, {}) } }; shot("settings") }

    private fun settingsIn(space: Int, look: app.pineapple.ui.Look, name: String) { val b = wears(browser("3"), look); rule.setContent { PineappleTheme(space) { SettingsPage(b, {}, {}, {}, {}, {}) } }; shot(name) }
    @Test @Config(qualifiers = "w411dp-h890dp-night-xhdpi") fun settingsDark() = settingsIn(0, app.pineapple.ui.Look.MATERIAL, "settings-dark")
    @Test @Config(qualifiers = "w411dp-h890dp-night-xhdpi") fun settingsDarkGlass() = settingsIn(4, app.pineapple.ui.Look.CLEAR, "settings-dark-glass")
    @Test @Config(qualifiers = "w411dp-h890dp-night-xhdpi") fun settingsDarkWallpaper() = settingsIn(app.pineapple.ui.WALLPAPER, app.pineapple.ui.Look.TINTED, "settings-dark-wallpaper")

    /** Every color must have its glow: the foot of the page is colored, and not as the middle is. */
    private fun glows(space: Int, private: Boolean, name: String) {
        rule.setContent { PineappleTheme(space, private = private) { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().page()) } }; rule.waitForIdle()
        val b = rule.onRoot().captureToImage().asAndroidBitmap(); val foot = b.getPixel(b.width / 2 + 3, b.height - 6); val top = b.getPixel(b.width / 2 + 3, b.height / 4)
        val far = listOf(16, 8, 0).sumOf { kotlin.math.abs((foot shr it and 255) - (top shr it and 255)) }; shot(name); assertTrue("$name: $far", far > 40)
    }
    @Test fun glowCoral() = glows(1, false, "glow-1")
    @Test fun glowGrape() = glows(3, false, "glow-3")
    @Test fun glowOcean() = glows(4, false, "glow-4")
    @Test fun glowPalm() = glows(6, false, "glow-6")
    @Test fun glowLime() = glows(7, false, "glow-7")
    @Test fun glowTinted() = glows(app.pineapple.ui.OWN, false, "glow-tinted")
    @Test fun glowWallpaper() = glows(app.pineapple.ui.WALLPAPER, false, "glow-wallpaper")
    @Test fun glowPrivate() = glows(0, true, "glow-private")
    @Test @Config(qualifiers = "w411dp-h890dp-night-xhdpi") fun glowRoseDark() = glows(2, false, "glow-2-dark")
    @Test @Config(qualifiers = "w411dp-h890dp-night-xhdpi") fun glowWallpaperDark() = glows(app.pineapple.ui.WALLPAPER, false, "glow-wallpaper-dark")

    @Test fun history() { val b = browser("3"); b.start(true, engine = false); rule.waitUntil { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); b.visits.isNotEmpty() }; rule.setContent { PineappleTheme(0) { HistoryPage(b) {} } }
        rule.onNodeWithText("GitLab").assertExists()
        rule.onNodeWithText("Search titles and what pages said").performTextReplacement("warmth")
        rule.waitUntil { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); rule.onAllNodes(androidx.compose.ui.test.hasText("Heating a small flat")).fetchSemanticsNodes().isNotEmpty() }
        shot("history")
    }

    @Test fun closingCanBeUndone() {
        closeOld()
        val b = browser("3"); show(b)
        b.dismiss(listOf(b.tabs.first { it.id == "1" }))
        shot("undo")
        rule.onNodeWithText("Undo").performClick()
        rule.waitForIdle()
        assertEquals(listOf("1", "2", "3", "4"), b.tabs.map { it.id })
    }

    @Test fun remembersTextAndChanges() {
        val store = Store(rule.activity)
        val day = 24 * 60 * 60 * 1000L
        val first = listOf("Compact heat pump, price 499 rupees", "Ships within two working days", "Rated by 312 customers so far")
        assertEquals(emptyList<Int>(), store.remember("https://shop.example/pump#top", "Pump", first, day))
        val second = listOf(first[0].replace("499", "449"), first[1], first[2])
        assertEquals(listOf(0), store.remember("https://shop.example/pump", "Pump", second, 3 * day))
        // A reload in the same visit still shows it; the visit after that does not.
        assertEquals(listOf(0), store.remember("https://shop.example/pump", "Pump", second, 3 * day + 60_000))
        assertEquals(emptyList<Int>(), store.remember("https://shop.example/pump", "Pump", second, 5 * day))
        assertEquals("https://shop.example/pump", store.search("heat pum", 5).single().url)
        assertEquals(0, store.search("499", 5).size)
        store.forget("https://shop.example/pump")
        assertEquals(0, store.search("heat pump", 5).size)
    }

    @Test fun changesChip() { val b = browser("2"); b.tabs.first { it.id == "2" }.changes = 3; show(b); shot("changes"); rule.onNodeWithText("3 new").assertExists() }

    /** A strong style on the phone, as Android's Expressive makes, must not reach the cards, and what is chosen stays readable. */
    @Test fun wallpaperKeepsSurfaces() {
        val loud = androidx.compose.material3.lightColorScheme(primary = Color(0xFF8E2A6B), onPrimary = Color.White, primaryContainer = Color(0xFFFF9BD2), onPrimaryContainer = Color(0xFF3B0028), surfaceContainer = Color(0xFFE5D0F0), onSurfaceVariant = Color(0xFF7A5A8A), outlineVariant = Color(0xFFC0A0D0))
        val s = app.pineapple.ui.accents(loud, false); assertEquals(Color.White, s.surfaceContainerLow); assertEquals(loud.primary, s.primary)
        val b = browser("3"); rule.setContent { PineappleTheme(0) { MaterialTheme(s) { SettingsPage(b, {}, {}, {}, {}, {}) } } }; shot("settings-loud")
    }

    @Test fun pageVideoCanBeSaved() {
        val b = browser("3"); show(b); b.savePageVideo(b.tabs.first { it.id == "2" }, null); rule.waitForIdle(); assertNull(b.pageSave); assertEquals("Start the video first, then try again", b.notice)
        b.offerSave(app.pineapple.browser.Browser.PageSave("A film", listOf("1080p", "720p").map { app.pineapple.hdr.Choice(it, 0, false, "", { emptyMap() }) { emptyList() } })); rule.waitForIdle()
        rule.onNodeWithText("720p").assertExists(); rule.onNodeWithText("A film").assertExists(); b.stopSaving(); rule.waitForIdle(); rule.onNodeWithText("720p").assertDoesNotExist()
    }

    @Test fun wallpaperColors() {
        val b = browser("3"); rule.setContent { PineappleTheme(b.spaceOf().color) { SettingsPage(b, {}, {}, {}, {}, {}) } }
        rule.onNodeWithContentDescription("From your wallpaper").performClick()
        rule.waitForIdle()
        assertEquals(8, b.spaceOf().color)
        shot("wallpaper-settings")
    }

    @Test fun wallpaperOverview() { val b = browser("3"); b.editSpace("a", "Personal", 8); show(b); rule.onNodeWithContentDescription("Tabs").performClick(); shot("wallpaper-overview") }

    @Test fun loading() { val b = browser("3"); show(b); rule.waitForIdle(); rule.mainClock.autoAdvance = false; rule.runOnUiThread { b.current!!.progress = 0.5f; b.current!!.painted = false; b.previews.clear() }; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); rule.mainClock.advanceTimeBy(1000)
        File("build/screens/loading.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) } }

    /** A real answer from YouTube, parsed the way the player will. */
    @Test fun youTubeAnswerBecomesAnHdrManifest() {
        val file = File(System.getenv("YT_FIXTURE").also { org.junit.Assume.assumeNotNull("Needs a saved YouTube answer in YT_FIXTURE", it) }!!)
        val p = app.pineapple.hdr.YouTubeClient.parse(org.json.JSONObject(file.readText()))
        org.junit.Assert.assertTrue(p.hdr)
        val m = androidx.media3.exoplayer.dash.manifest.DashManifestParser().parse(android.net.Uri.EMPTY, p.manifest!!.byteInputStream())
        val formats = m.getPeriod(0).adaptationSets.flatMap { s -> s.representations.map { it.format } }
        println(formats.joinToString("\n") { "${it.id} ${it.sampleMimeType} ${it.codecs} ${it.width}x${it.height} ${it.frameRate}" })
        org.junit.Assert.assertTrue(formats.any { it.height == 2160 } && formats.none { it.id == "315" } && formats.any { it.sampleMimeType == "audio/opus" })
        org.junit.Assert.assertTrue(m.getPeriod(0).adaptationSets.flatMap { it.representations }.all { it.index != null || it.indexUri != null })
    }

    private fun temp() = java.nio.file.Files.createTempDirectory("t").toFile()

    @Test fun chromeTakeoutImport() {
        val dir = temp()
        val zip = File(dir, "takeout.zip")
        java.util.zip.ZipOutputStream(zip.outputStream()).use { z ->
            fun put(n: String, t: String) { z.putNextEntry(java.util.zip.ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() }
            put("Takeout/Chrome/History.json", """{"Session":[{"a":1}],"Browser History":[{"title":"One","url":"https://a.example/","time_usec":1700000000000000,"favicon_url":null},{"title":"One new","url":"https://a.example/","time_usec":1700000001000000},{"title":"x","url":"chrome://settings","time_usec":1}]}""")
            put("Takeout/Chrome/Settings.json", """{"history":"no"}""")
            put("Takeout/Chrome/Bookmarks.html", "<!DOCTYPE NETSCAPE-Bookmark-file-1><DL><DT><A HREF=\"https://b.example/?x=1&amp;y=2\" ICON=\"data:\">Tom &amp; Co</A><DT><A HREF=\"javascript:1\">no</A></DL>")
        }
        val d = app.pineapple.browser.ChromeData(dir).apply { read(zip) }
        assertEquals(listOf(app.pineapple.core.Visit("https://a.example/", "One new", 2, 1700000001000)), d.visits.values.toList())
        assertEquals(listOf(Favorite("https://b.example/?x=1&y=2", "Tom & Co")), d.bookmarks.values.toList())
        val store = Store(rule.activity)
        repeat(2) { store.addVisits(d.visits.values) }
        assertEquals(2, store.findVisits("a.example", 9).single().count)
        assertEquals(0, store.findVisits("100%_", 9).size)
        val db = File(dir, "History")
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(db, null).use { it.execSQL("CREATE TABLE urls(id INTEGER, url TEXT, title TEXT, visit_count INTEGER, last_visit_time INTEGER, hidden INTEGER)"); it.execSQL("INSERT INTO urls VALUES(1,'https://c.example/','C',5,13344473600000000,0)") }
        assertEquals(1700000000000, app.pineapple.browser.ChromeData(dir).apply { read(db) }.visits.values.single().last)
    }

    @Test fun backupBringsEverythingBackAndRefusesBadFiles() {
        val a = temp(); val b = temp()
        File(a, "files/mozilla/x.default/cache2").mkdirs(); File(a, "files/mozilla/x.default/cookies.sqlite").writeText("signed in"); File(a, "files/mozilla/x.default/cache2/junk").writeText("j"); File(a, "shared_prefs").mkdirs(); File(a, "shared_prefs/p.xml").writeText("p")
        val out = java.io.ByteArrayOutputStream(); Backup.write(a, out, "password".toCharArray())
        File(b, "files").mkdirs(); File(b, "files/old").writeText("old")
        for (bad in listOf(out.toByteArray() to "nope", out.toByteArray().dropLast(1).toByteArray() to "password", "junk".toByteArray() to "password")) {
            org.junit.Assert.assertThrows(java.io.IOException::class.java) { Backup.restore(b, bad.first.inputStream(), bad.second.toCharArray()) }
            assertEquals("old", File(b, "files/old").readText())
        }
        Backup.restore(b, out.toByteArray().inputStream(), "password".toCharArray())
        assertEquals("signed in", File(b, "files/mozilla/x.default/cookies.sqlite").readText())
        assertEquals("p", File(b, "shared_prefs/p.xml").readText())
        org.junit.Assert.assertFalse(File(b, "files/old").exists() || File(b, "files/mozilla/x.default/cache2").exists() || File(b, "restoring").exists())
    }

    @Test fun sponsorMarks() {
        val json = """[{"videoID":"other","segments":[{"segment":[0,9]}]},{"videoID":"LXb3EKWsInQ","segments":[{"segment":[1.5,20.25],"actionType":"skip"},{"segment":[30,30.2]},{"segment":[40,60],"actionType":"mute"}]}]"""
        assertEquals(listOf(1500L..20250L), app.pineapple.hdr.Skips.parse(json, "LXb3EKWsInQ"))
    }

    /** The engine can hang the app when its surface changes size again just after it was made. */
    @Test fun pageKeepsItsSizeWhileSystemBarsComeAndGo() {
        val b = browser("3")
        b.tabs.forEach { it.painted = true }
        val sizes = mutableListOf<androidx.compose.ui.unit.IntSize>()
        rule.setContent { BrowserScreen(b) { tab, m -> FakePage(tab.info.title, m.onSizeChanged { sizes += it }) } }
        fun bars(top: Int, bottom: Int) {
            val status = androidx.core.view.WindowInsetsCompat.Type.statusBars(); val nav = androidx.core.view.WindowInsetsCompat.Type.navigationBars()
            fun insets(t: Int, n: Int) = androidx.core.graphics.Insets.of(0, t, 0, n)
            val all = androidx.core.view.WindowInsetsCompat.Builder().setInsets(status, insets(top, 0)).setInsets(nav, insets(0, bottom))
                .setInsetsIgnoringVisibility(status, insets(48, 0)).setInsetsIgnoringVisibility(nav, insets(0, 96)).setVisible(status, top > 0).setVisible(nav, bottom > 0).build()
            rule.runOnUiThread { androidx.core.view.ViewCompat.dispatchApplyWindowInsets(rule.activity.window.decorView, all) }
            rule.waitForIdle()
        }
        bars(48, 96); sizes.clear()
        // Hidden by the player, then sliding back in.
        bars(0, 0); bars(12, 24); bars(30, 60); bars(48, 96)
        assertEquals(emptyList<Any>(), sizes)
        b.fullScreen = true; rule.waitForIdle(); bars(0, 0)
        assertEquals("full screen is one step", 1, sizes.size)
        b.fullScreen = false; rule.waitForIdle(); bars(20, 40); bars(48, 96)
        assertEquals("and so is leaving it", 2, sizes.size)
    }

    @Test fun startWithTabs() { val b = browser(null); show(b); shot("start-tabs"); rule.onNodeWithContentDescription("Menu").performClick(); rule.onNodeWithText("Downloads").performClick(); rule.onNodeWithContentDescription("Close downloads").assertExists() }

    @Test fun openingFrames() {
        val b = browser(null).also { it.revealed = false }
        rule.mainClock.autoAdvance = false
        b.tabs.forEach { it.painted = true; if (it.id != "4") b.previews[it.id] = picture(it.id.toInt()) }
        rule.setContent { BrowserScreen(b) { tab, m -> FakePage(tab.info.title, m) } }
        rule.mainClock.advanceTimeBy(64); b.revealed = true
        for (i in 1..4) { rule.mainClock.advanceTimeBy(if (i == 4) 1200 else 144); File("build/screens/opening-$i.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }

    @Test fun oldPageStaysUntilTheNextHasContent() {
        val tab = browser("3").current!!
        val frame = picture(3)
        tab.hold()(frame); assert(tab.held === frame)
        tab.drawn(); assert(tab.held === frame) { "the old page drawing must not count" }
        tab.commit(); assert(tab.held === frame)
        tab.drawn(); assert(tab.held == null)
        // A frame that comes back after the next page is already there must never cover it.
        // A second page before the first has drawn: the old picture stays rather than leaving a gap.
        tab.hold()(frame); tab.commit(); tab.hold(); assert(tab.held === frame); tab.commit(); tab.drawn(); assert(tab.held == null)
        val late = tab.hold(); tab.commit(); late(frame); assert(tab.held == null)
        // Nor may an earlier page's time limit end a later hold.
        tab.hold()(frame); val turn = tab.commit()!!
        tab.hold()(frame); tab.release(turn); assert(tab.held === frame)
        // The engine's own empty first page is nothing to show.
        tab.painted = false; tab.empty = true; tab.ended(); assert(!tab.painted); tab.empty = false; tab.ended(); assert(tab.painted)
        tab.hold()(frame)
        // Cancelled before the switch: the number it returns ends the hold.
        tab.started = true; tab.release(tab.ended()); assert(tab.held == null && !tab.started)
    }

    private fun withPrivate(b: Browser) = listOf("1", "2").forEach { id -> val i = b.tabs.indexOfFirst { it.id == id }; b.tabs[i] = app.pineapple.browser.Tab(b.tabs[i].info.copy(private = true)).also { it.painted = true; it.blocked = "4" } }

    @Test fun privateStart() {
        closeOld()
        val b = browser(null); show(b); withPrivate(b); rule.runOnUiThread { b.startPrivate() }; rule.waitForIdle(); shot("private")
        rule.onNodeWithText("Burn all").performClick(); rule.waitForIdle()
        assert(b.privateTabs().isEmpty() && b.closed.isEmpty() && b.undo == null) { "burnt tabs must not come back" }
        assertEquals("2 private tabs erased. 8 ads and trackers blocked", b.notice)
        assertEquals(2, b.tabs.size); shot("private-burnt")
    }

    @Test fun privateLockHidesEverything() {
        val b = browser(null); show(b); withPrivate(b); rule.runOnUiThread { b.startPrivate(); b.privacy.locked = true }; rule.waitForIdle(); shot("private-locked")
        rule.onNodeWithText("Unlock").assertExists()
        rule.onNodeWithText("Leave private").performClick(); rule.onNodeWithText("Unlock").assertDoesNotExist(); shot("private-left")
        rule.onNodeWithText("Pineapple - Wikipedia").assertDoesNotExist()
    }

    @Test fun privateTabsAreSeparate() {
        val b = browser("3"); withPrivate(b)
        val (one, two) = b.privateTabs()
        assert(one.identity != null && one.identity != two.identity && b.current!!.identity == null)
        assert(app.pineapple.browser.PrivateRules.late(1, 60_000) && !app.pineapple.browser.PrivateRules.late(1, 59_000) && !app.pineapple.browser.PrivateRules.late(0, Long.MAX_VALUE))
    }

    @Test fun reader() { val b = browser("3"); b.current!!.text = "The first paragraph of a page, long enough to wrap onto a second line on a phone.\nA second one.\nA third."; rule.setContent { PineappleTheme(0) { app.pineapple.ui.ReaderPage(b, "https://a.example/x", "A page", b.current!!.text!!) {} } }; rule.onNodeWithText("A third.").assertExists(); shot("reader") }

    @Test fun addonsAndLater() {
        val a = app.pineapple.browser.Addons
        assertEquals("darkreader", a.slug("https://addons.mozilla.org/en-US/android/addon/darkreader/?src=x"))
        assertEquals("ublock-origin", a.slug("https://addons.mozilla.org/firefox/addon/ublock-origin/"))
        assertEquals(null, a.slug("https://addons.mozilla.org.evil.example/firefox/addon/x/")); assertEquals(null, a.slug("https://addons.mozilla.org/firefox/addon/x/reviews/"))
        assert(a.isAddon("https://release-assets.githubusercontent.com/x/y?sp=r", mapOf("Content-Type" to "application/x-xpinstall")))
        assert(!a.isAddon("https://a.example/file.zip", mapOf("content-type" to "application/zip"))); assert(!a.isAddon("http://a.example/a.xpi", emptyMap()))
        assert("all sites" in a.explain(arrayOf("cookies"), arrayOf("<all_urls>"), emptyArray()))
        val f = temp().resolve("later.json"); val file = app.pineapple.browser.LaterFile(f)
        assert(file.load().isEmpty()); file.save(listOf(app.pineapple.browser.Later("https://a.example", "Ä", "one\ntwo"))); assertEquals("one\ntwo", file.load().single().text)
        val b = browser("3"); val tab = b.current!!; tab.text = "Words"; b.saveLater(tab); b.saveLater(tab); assertEquals(1, b.later.size)
        rule.setContent { PineappleTheme(0) { app.pineapple.ui.AddonsPage(b) {} } }; shot("addons")
    }

    @Test fun later() { val b = browser("3"); b.current!!.text = "Words"; b.saveLater(b.current!!); rule.setContent { PineappleTheme(0) { app.pineapple.ui.LaterPage(b) {} } }; shot("later"); rule.onNodeWithText("Costa Rica in 4K HDR").performClick(); rule.onNodeWithText("Words").assertExists(); rule.onNodeWithText("Open page").assertExists() }

    @Test fun favoriteEdits() {
        val b = browser(null); val f = b.favorites["a"]!![1]
        b.editFavorite("a", f, "Mail", f.url); b.firstFavorite("a", b.favorites["a"]!![1]); assertEquals("Mail", b.favorites["a"]!![0].title)
        b.editFavorite("a", b.favorites["a"]!![0], null, ""); assertEquals(3, b.favorites["a"]!!.size)
    }

    @Test fun site() { val b = browser("3"); rule.setContent { PineappleTheme(0) { app.pineapple.ui.SitePage(b, b.current!!) {} } }; shot("site") }

    @Test fun answersFromTheWeb() {
        assertEquals(listOf("pineapple cake", "ананас"), app.pineapple.browser.parseSuggestions("""["pine",["pineapple cake","ананас"],[],{"a":1}]"""))
        assertEquals(emptyList<String>(), app.pineapple.browser.parseSuggestions("<html>"))
        assert(app.pineapple.browser.newer("v0.10.0", "0.9.9") && !app.pineapple.browser.newer("v0.7.0", "0.7.0") && !app.pineapple.browser.newer("0.6.9", "0.7"))
    }

    @Test fun heldPageShows() { val b = browser("3"); show(b); rule.runOnUiThread { b.current!!.hold()(picture(1)) }; rule.waitForIdle(); shot("held"); rule.runOnUiThread { b.current!!.release() }; rule.waitForIdle(); shot("held-gone") }

    @Test fun pullShows() { val b = browser("3"); show(b); rule.runOnUiThread { b.pull = 300f }; rule.waitForIdle(); shot("pull") }

    @Test fun closedTabsReopenButPrivateOnesNever() {
        val b = browser("3")
        val tab = b.tabs.first { it.info.url.startsWith("http") && !it.info.private && it != b.current }
        val hidden = b.tabs.first { it != tab && it != b.current }.also { it.info = it.info.copy(private = true) }
        b.dismiss(listOf(tab, hidden))
        rule.runOnIdle { assert(b.closed.single().first.id == tab.id) }
        // Waking the tab needs the engine, which tests don't have; the tab is back in the list before that.
        assert(runCatching { b.reopen() }.exceptionOrNull()?.message == "engine")
        assert(b.closed.isEmpty() && b.tabs.count { it.info.url == tab.info.url } == 1 && b.tabs.none { it.info.private })
    }

    @Test fun swipeClosesAndUndoReturns() {
        closeOld()
        val b = browser(null); show(b)
        rule.onNodeWithText("The Verge").performTouchInput { swipeUp(startY = bottom, endY = top - 400f, durationMillis = 150) }
        rule.waitUntil(5000) { b.tabs.none { it.id == "2" } }
        rule.onNodeWithText("Undo").performClick()
        assertEquals(setOf("1", "2", "3", "4"), b.tabs.mapTo(HashSet()) { it.id })
    }

    @Test fun clearAllKeepsPinnedAndGoesHome() {
        // The engine throws here, so this also fails if clearing wakes any tab on the way.
        val b = browser("3"); show(b)
        rule.onNodeWithContentDescription("Tabs").performClick()
        rule.onNodeWithText("Clear all").performClick()
        rule.waitForIdle()
        assertEquals(listOf("4"), b.tabs.map { it.id }); assertNull(b.current)
        shot("cleared")
    }

    @Test fun swipeInTheTabListSurvivesAnotherTouch() {
        closeOld()
        val b = browser(null); show(b)
        rule.onNodeWithContentDescription("Tabs").performClick()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        val card = rule.onAllNodes(androidx.compose.ui.test.hasText("The Verge") and androidx.compose.ui.test.hasClickAction()).let { all -> all[all.fetchSemanticsNodes().lastIndex] }
        card.performTouchInput { swipeRight(startX = left + 10f, endX = right, durationMillis = 120) }
        rule.mainClock.advanceTimeBy(48)
        rule.onRoot().performTouchInput { down(center); moveBy(androidx.compose.ui.geometry.Offset(-80f, 0f)); up() }
        rule.mainClock.autoAdvance = true
        rule.waitUntil(5000) { b.tabs.none { it.id == "2" } }
        assertEquals(setOf("1", "3", "4"), b.tabs.mapTo(HashSet()) { it.id })
    }

    @Test fun downloads() {
        val t = Transfer("ubuntu.iso") { android.net.Uri.EMPTY }.apply { share = 0.43f }
        val now = System.currentTimeMillis()
        rule.setContent { PineappleTheme(0) { app.pineapple.ui.DownloadsContent(listOf(t), listOf(app.pineapple.Saved(android.net.Uri.parse("a:1"), "Costa Rica in 4K 60fps HDR.webm", "video/webm", 266_000_000, now), app.pineapple.Saved(android.net.Uri.parse("a:2"), "invoice.pdf", "application/pdf", 88_000, now - 90_000_000)), {}, {}, {}, {}) } }
        shot("downloads")
        rule.onNodeWithContentDescription("Cancel ubuntu.iso").performClick()
        org.junit.Assert.assertTrue(t.cancelled)
        org.junit.Assert.assertThrows(java.io.IOException::class.java) { t.step(0.5f) }
    }

    @Test fun youTubeDownloads() {
        val file = File(System.getenv("YT_FIXTURE").also { org.junit.Assume.assumeNotNull("Needs a saved YouTube answer in YT_FIXTURE", it) }!!)
        val c = app.pineapple.hdr.Saving.choices(app.pineapple.hdr.YouTubeClient.parse(org.json.JSONObject(file.readText())))
        println(c.joinToString("\n") { "SAVE ${it.label} ${it.type}" })
        org.junit.Assert.assertTrue(c.first().label.startsWith("2160p60 HDR") && c.any { it.type == "video/mp4" } && c.last().type == "audio/mp4")
        assertEquals("1080p60 HDR", app.pineapple.hdr.Saving.best(c, 1080, true).label.substringBefore(","))
        assertEquals("720p60", app.pineapple.hdr.Saving.best(c, 720, false).label.substringBefore(","))
    }

    @Test @Config(qualifiers = "w890dp-h411dp-land-night-xhdpi") fun player() {
        rule.setContent { app.pineapple.hdr.PlayerTheme { androidx.compose.foundation.layout.Box(Modifier.background(Color(0xFF223344))) { app.pineapple.hdr.PlayerPreview(null) } } }
        shot("player")
    }

    private fun playerPanel(p: app.pineapple.hdr.Panel, name: String, size: String = "w890dp-h1500dp-night-xhdpi") {
        org.robolectric.RuntimeEnvironment.setQualifiers(size)
        rule.setContent { app.pineapple.hdr.PlayerTheme { androidx.compose.foundation.layout.Box(Modifier.background(Color(0xFF223344))) { app.pineapple.hdr.PlayerPreview(p) } } }
        shot(name)
    }
    @Test fun playerSettings() { playerPanel(app.pineapple.hdr.Panel.More, "player-settings"); rule.onNodeWithText("End the part here").assertExists() }
    @Test fun playerDownload() {
        val all = listOf("2160p60 HDR, 1127 MB", "1440p60 HDR, 541 MB", "1080p60 HDR, 260 MB", "720p60 HDR, 141 MB", "Sound only, 4 MB").map { app.pineapple.hdr.Choice(it, 0, true, "", { emptyMap() }) { emptyList() } }
        playerPanel(app.pineapple.hdr.Panel.Save(all), "player-download", "w890dp-h411dp-land-night-xhdpi"); rule.onNodeWithText("2160p60 HDR, 1127 MB").assertExists()
    }
    @Test fun playerQuality() { playerPanel(app.pineapple.hdr.Panel.Quality, "player-quality", "w890dp-h411dp-land-night-xhdpi"); rule.onNodeWithText("2160p60 HDR").assertExists() }
    @Test fun playerCaptions() { playerPanel(app.pineapple.hdr.Panel.Captions, "player-captions"); rule.onNodeWithText("Now 0.5 seconds earlier").assertExists() }
    @Test fun playerSound() { playerPanel(app.pineapple.hdr.Panel.Sound, "player-sound"); rule.onNodeWithText("Hindi, AAC stereo").assertExists() }
    @Test fun playerSpeed() { playerPanel(app.pineapple.hdr.Panel.Speed, "player-speed", "w890dp-h411dp-land-night-xhdpi"); rule.onNodeWithText("1.75x").assertExists() }
    /** Upright, the panel comes from below, and the row under the video reaches every tool by scrolling. */
    @Test @Config(qualifiers = "w411dp-h890dp-night-xhdpi") fun playerUpright() {
        rule.setContent { app.pineapple.hdr.PlayerTheme(4) { androidx.compose.foundation.layout.Box(Modifier.background(Color(0xFF223344))) { app.pineapple.hdr.PlayerPreview(app.pineapple.hdr.Panel.Speed) } } }; shot("player-upright")
        assertTrue(rule.onNodeWithText("1.75x").fetchSemanticsNode().boundsInRoot.top > rule.onRoot().fetchSemanticsNode().boundsInRoot.height * 0.6f)
    }
    @Test @Config(qualifiers = "w411dp-h890dp-night-xhdpi") fun playerColors() {
        rule.setContent { androidx.compose.foundation.layout.Column { listOf(1, 3, 6).forEach { c -> app.pineapple.hdr.PlayerTheme(c) { androidx.compose.foundation.layout.Box(Modifier.weight(1f).background(Color(0xFF223344))) { app.pineapple.hdr.PlayerPreview(null) } } } } }; shot("player-colors")
        rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Lock controls"))[0].performScrollTo().assertExists()
    }
    @Test fun playerDetails() { playerPanel(app.pineapple.hdr.Panel.Details, "player-details"); rule.onNodeWithText("Built-in software decoder").assertExists() }

    @Test fun answersAndShortcutsWhileTyping() {
        show(browser("3"))
        rule.onNodeWithText("youtube.com", substring = true).performClick()
        val field = rule.onNodeWithContentDescription("Search or enter address")
        field.performTextReplacement("20% of 500")
        rule.onNodeWithText("100").assertExists(); shot("answer")
        field.performTextReplacement("!w pine cone")
        rule.onNodeWithText("Search Wikipedia").assertExists(); rule.onNodeWithText("pine cone").assertExists(); shot("shortcut")
        field.performTextReplacement("20% of 500"); rule.onNodeWithText("100").performClick()
        val clip = rule.activity.getSystemService(android.content.ClipboardManager::class.java).primaryClip!!
        assertEquals("100", clip.getItemAt(0).text.toString())
    }

    @Test fun shortcutsAreKeptAndReplaced() {
        val b = browser("3"); val old = b.shortcuts.first()
        b.changeShortcut(null, app.pineapple.core.Shortcut("!Y", "Yandex", "https://ya.ru/%s"))
        b.changeShortcut(null, app.pineapple.core.Shortcut("!y", "Yahoo", "https://yahoo.com/%s"))
        b.changeShortcut(old, null)
        val again = browser("3").shortcuts
        assertEquals(b.shortcuts, again)
        assertEquals(listOf("Yahoo"), again.filter { it.word.equals("!y", true) }.map { it.name })
        assert(old !in again)
    }

    @Test fun lookingThroughSpacesOpensNothing() {
        // Opening a page would reach for the engine, which fails here.
        val b = browser("3")
        b.lookAt("b"); assertNull(b.current); b.lookAt("a"); b.lookAt("b"); assertEquals("b", b.space)
        b.settle(); assertNull(b.current); assert(b.tabs.all { it.session == null })
    }

    @Test fun newPagesComeToTheFront() {
        val b = browser("3"); show(b)
        rule.onNodeWithContentDescription("Tabs").performClick(); rule.onNodeWithContentDescription("Settings").performClick(); rule.waitForIdle()
        rule.onNodeWithContentDescription("Close settings").assertExists()
        rule.runOnIdle { b.opened++ }; rule.waitForIdle()
        rule.onNodeWithContentDescription("Close settings").assertDoesNotExist(); rule.onNodeWithContentDescription("New space").assertDoesNotExist()
    }

    @Test fun severalTabsAtOnce() {
        closeOld()
        val b = browser("3"); show(b); rule.onNodeWithContentDescription("Tabs").performClick(); rule.waitForIdle()
        fun card(name: String) = rule.onAllNodes(androidx.compose.ui.test.hasText(name, substring = true) and androidx.compose.ui.test.hasClickAction()).let { all -> all[all.fetchSemanticsNodes().lastIndex] }
        card("The Verge").performTouchInput { down(center); advanceEventTime(900); up() }
        rule.onNodeWithText("1 chosen").assertExists()
        card("Pineapple - W").performClick(); rule.onNodeWithText("2 chosen").assertExists(); shot("choosing")
        // Tapping again lets one go, and the last one ends it.
        card("The Verge").performClick(); card("Pineapple - W").performClick(); rule.onNodeWithContentDescription("Stop choosing").assertDoesNotExist()
        card("The Verge").performTouchInput { down(center); advanceEventTime(900); up() }; card("Pineapple - W").performClick()
        rule.onNodeWithText("Close").performClick(); rule.waitForIdle()
        assertEquals(setOf("3", "4"), b.tabs.mapTo(HashSet()) { it.id })
        rule.onNodeWithText("Undo").performClick(); rule.waitForIdle()
        assertEquals(setOf("1", "2", "3", "4"), b.tabs.mapTo(HashSet()) { it.id })
    }

    @Test fun sitesHaveAHomeSpace() {
        val b = browser("3"); b.chooseHome("github.com", "b"); b.chooseHome("example.org", "gone")
        val again = browser("3")
        assert(!again.goHome("https://example.org/x")); assert(!again.goHome("pineapple cake")); assertEquals("a", again.space)
        assert(again.goHome("https://github.com/termux")); assertEquals("b", again.space)
        again.chooseHome("github.com", null); assert(!browser("3").goHome("https://github.com/termux"))
    }

    @Test fun scriptsAndDnsAreRemembered() {
        val b = browser("3"); val verge = b.tabs.first { it.id == "2" }
        b.chooseScripts(verge, false); b.chooseDns(app.pineapple.browser.PrivateDns.QUAD9)
        val again = browser("3")
        assertEquals(setOf("theverge.com"), again.scriptless); assertEquals(app.pineapple.browser.PrivateDns.QUAD9, again.dns)
        again.chooseScripts(again.tabs.first { it.id == "2" }, true); assertEquals(emptySet<String>(), browser("3").scriptless)
    }

    /** Someone updating from the version that closed old tabs silently: nothing goes until they ask for it. */
    @Test fun oldTabsStayUnlessAskedFor() {
        java.io.File(rule.activity.filesDir, "archive.json").delete()
        val b = browser("3")
        assert(b.tabs.any { it.id == "5" } && b.archived.isEmpty())
    }

    @Test fun oldTabsCanBeBroughtBackAfterARestart() {
        java.io.File(rule.activity.filesDir, "archive.json").delete()
        closeOld()
        val b = browser("3")
        assert(b.tabs.none { it.id == "5" })
        assertEquals(listOf("5"), b.archived.map { it.tab.id })
        // A second start reads the list from its file, with the open tabs written without the old one.
        val store = Store(rule.activity)
        val again = Browser(rule.activity, CoroutineScope(Dispatchers.Main.immediate), store) { error("engine") }
        assertEquals("https://old.example", again.archived.single().tab.url)
        again.forgetArchived(again.archived)
        assert(again.archived.isEmpty())
    }

    /** The flag that asks a keyboard not to learn, on the field that has the focus. */
    private fun untaught(): Boolean {
        rule.waitForIdle()
        val info = android.view.inputmethod.EditorInfo()
        rule.runOnUiThread { rule.activity.window.decorView.findFocus().onCreateInputConnection(info) }
        return info.imeOptions and android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0
    }

    @Test fun tickingPrivateTabTellsTheKeyboardNotToLearn() {
        show(browser("3"))
        rule.onNodeWithContentDescription("Tabs").performClick(); rule.waitForIdle()
        rule.onNodeWithContentDescription("New tab").performClick(); rule.waitForIdle()
        assert(!untaught())
        rule.onNodeWithText("Private tab").performClick()
        assert(untaught())
    }

    @Test fun startsWhenAnOldTabsSiteIsToBeForgotten() {
        rule.activity.getSharedPreferences("pineapple", 0).edit().putStringSet("fleeting", setOf("old.example")).commit()
        closeOld()
        browser("3")
        assertEquals(setOf("old.example"), rule.activity.getSharedPreferences("pineapple", 0).getStringSet("leaving", null))
    }

    @Test fun savedPageStateSurvivesATabThatIsNeverOpened() {
        val t = app.pineapple.browser.Tab(TabInfo("x", "a", "https://a.org", ""))
        assertNull(t.written())
        t.restore("saved"); assertEquals("saved", t.written()!!())
        t.state = null; assertNull(t.written())
    }

    @Test fun sitesToForgetAreRemembered() {
        val b = browser("3")
        b.chooseFleeting("youtube.com", true); b.chooseFleeting("theverge.com", true); b.chooseFleeting("youtube.com", false)
        assertEquals(setOf("theverge.com"), browser("3").fleeting)
        b.close(b.tabs.first { it.id == "2" })
        assertEquals(setOf("theverge.com"), rule.activity.getSharedPreferences("pineapple", 0).getStringSet("leaving", null))
        // Another tab closing changes nothing.
        b.close(b.tabs.first { it.id == "1" })
        assertEquals(1, rule.activity.getSharedPreferences("pineapple", 0).getStringSet("leaving", null)!!.size)
    }

    @Test fun olderHistoryKeepsWorking() {
        rule.activity.getDatabasePath("history.db").apply { parentFile!!.mkdirs(); delete() }
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(rule.activity.getDatabasePath("history.db"), null).use { db ->
            db.execSQL("CREATE TABLE visits(url TEXT PRIMARY KEY, title TEXT NOT NULL, count INTEGER NOT NULL, last INTEGER NOT NULL)")
            db.execSQL("INSERT INTO visits VALUES('https://kept.org','Kept',3,5)")
            db.version = 1
        }
        val store = Store(rule.activity)
        assertEquals("Kept", store.visits().single().title)
        assertEquals(listOf(true, false), store.visited(arrayOf("https://kept.org", "https://no.org")).toList())
        store.remember("https://kept.org", "Kept", listOf("some words about warmth that are long enough"), 9)
        store.forget("https://kept.org"); assert(store.visits().isEmpty()); assert(store.search("warmth", 5).isEmpty())
    }

    private fun wears(b: Browser, look: app.pineapple.ui.Look) = b.apply { chooseLook(look) }

    /** The computer can't run the lens, so these show where things are, not how light bends. */
    @Test fun glassPage() { show(wears(browser("3"), app.pineapple.ui.Look.CLEAR)); shot("glass-page"); rule.onNodeWithContentDescription("Page menu").performClick(); rule.onNodeWithText("Settings").assertExists(); shot("glass-menu") }
    @Test @Config(qualifiers = "w411dp-h890dp-night-xhdpi") fun glassDark() { show(wears(browser("3"), app.pineapple.ui.Look.TINTED)); shot("glass-dark") }
    @Test fun glassStart() { show(wears(browser(null), app.pineapple.ui.Look.CLEAR)); shot("glass-start") }

    @Test fun glassBarStepsAsideAndComesBack() {
        val b = wears(browser("3"), app.pineapple.ui.Look.CLEAR); show(b); b.current!!.progress = 1f
        rule.runOnIdle { b.small = true }; rule.waitForIdle(); shot("glass-small")
        rule.onNodeWithContentDescription("Page menu").assertDoesNotExist()
        rule.onNodeWithText("m.youtube.com").performClick(); rule.waitForIdle()
        rule.onNodeWithContentDescription("Page menu").assertExists()
        assertEquals(app.pineapple.ui.Look.CLEAR, b.look)
    }

    @Test fun pilotSetup() { val b = browser("3"); rule.setContent { PineappleTheme(0) { Surface { app.pineapple.ui.PilotContent(b.pilot, "", true, {}, {}) } } }; shot("pilot-setup"); rule.onNodeWithText("Claude").performClick(); rule.onNodeWithText("Get a key").assertExists(); shot("pilot-key") }

    @Test fun pilotProvider() { val b = browser("3"); rule.setContent { PineappleTheme(0) { Surface { app.pineapple.ui.PilotContent(b.pilot, "", true, {}, {}) } } }; rule.onNodeWithText("Another provider or your own").performScrollTo().performClick(); rule.onNodeWithText("Claude").assertDoesNotExist(); rule.onNodeWithText("Address").assertExists(); shot("pilot-provider") }

    @Test fun damagedVoiceIsThrownAway() {
        val c = org.robolectric.RuntimeEnvironment.getApplication(); val before = app.pineapple.pilot.Whisper.from
        java.net.ServerSocket(0, 4, java.net.InetAddress.getByName("127.0.0.1")).use { s ->
            kotlin.concurrent.thread(isDaemon = true) { runCatching { while (true) s.accept().use { x -> val i = x.getInputStream().bufferedReader(); while (i.readLine().isNotEmpty()) Unit; x.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 5\r\nConnection: close\r\n\r\nwrong".toByteArray()) } } }
            try {
                app.pineapple.pilot.Whisper.from = "http://127.0.0.1:${s.localPort}/"
                val w = app.pineapple.pilot.Whisper(c, CoroutineScope(Dispatchers.Main)); w.download(app.pineapple.pilot.Ear.BASE)
                until { w.arrived == null }
                assertEquals("The download was damaged. Try again", w.trouble); assertTrue(!w.ready); assertTrue(c.noBackupFilesDir.listFiles().orEmpty().none { "whisper" in it.name })
            } finally { app.pineapple.pilot.Whisper.from = before }
        }
    }

    @Test fun voiceKeyLeavesTheThinkerAlone() {
        val prefs = org.robolectric.RuntimeEnvironment.getApplication().getSharedPreferences("pilot", 0)
        prefs.edit().putString("maker", "CLAUDE").putString("model_CLAUDE", "m").commit()
        try {
            val b = browser("3"); assertNull(b.pilot.hearer)
            rule.setContent { PineappleTheme(0) { Surface { app.pineapple.ui.PilotContent(b.pilot, "", true, {}, {}) } } }
            rule.onNodeWithText("your phone's own recognizer", substring = true).assertExists()
            rule.onNodeWithText("Claude").performClick(); shot("pilot-voice")
            rule.onNodeWithText("Hear me on this phone").assertExists(); rule.onNodeWithText("Hear me with Groq").performScrollTo().performClick(); rule.onNodeWithText("Groq API key").assertExists()
            assertEquals(app.pineapple.pilot.Maker.CLAUDE, b.pilot.maker)
            // A key kept from before is found again.
            prefs.edit().putString("s_GROQ", "x").commit(); val c = browser("3")
            assertEquals(app.pineapple.pilot.Maker.GROQ, c.pilot.hearer); assertEquals(app.pineapple.pilot.Maker.CLAUDE, c.pilot.maker)
        } finally { prefs.edit().clear().commit() }
    }

    /** A model at home that tidies speech and then takes the steps it is given. */
    private fun live(said: List<String>, vararg steps: String, look: (Browser) -> Unit) {
        val prefs = org.robolectric.RuntimeEnvironment.getApplication().getSharedPreferences("pilot", 0)
        java.net.ServerSocket(0, 8, java.net.InetAddress.getByName("127.0.0.1")).use { s ->
            val left = ArrayDeque(steps.toList())
            kotlin.concurrent.thread(isDaemon = true) { runCatching { while (true) s.accept().use { c ->
                val i = java.io.DataInputStream(c.getInputStream()); val h = StringBuilder(); while (!h.endsWith("\r\n\r\n")) h.append(i.readByte().toInt().toChar())
                val b = ByteArray(Regex("(?i)content-length: (\\d+)").find(h)!!.groupValues[1].toInt()); i.readFully(b)
                val m = org.json.JSONObject(String(b)).getJSONArray("messages"); val user = m.getJSONObject(1).getString("content")
                val reply = if (user.startsWith("GOAL")) left.removeFirst() else user
                val r = org.json.JSONObject().put("choices", org.json.JSONArray().put(org.json.JSONObject().put("message", org.json.JSONObject().put("content", reply)))).toString().toByteArray()
                c.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: ${r.size}\r\nConnection: close\r\n\r\n".toByteArray() + r)
            } } }
            prefs.edit().putString("maker", "OWN").putString("model_OWN", "m").putString("own", "http://127.0.0.1:${s.localPort}/v1").commit()
            try {
                val b = browser(null)
                b.host = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(app.pineapple.browser.Host::class.java)) { _, m, args -> if (m.name == "requestPermissions") { @Suppress("UNCHECKED_CAST") (args!![1] as (Boolean) -> Unit)(true) }; null } as app.pineapple.browser.Host
                val words = ArrayDeque(said)
                b.pilot.hearing = { words.removeFirstOrNull()?.let { listOf(it) } ?: kotlinx.coroutines.awaitCancellation() }
                look(b)
            } finally { prefs.edit().clear().commit() }
        }
    }
    private fun until(why: () -> String = { "" }, what: () -> Boolean) { val end = System.currentTimeMillis() + 12_000; while (!what() && System.currentTimeMillis() < end) { Thread.sleep(15); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(40)); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }; assertTrue(why(), what()) }

    @Test fun damagedTabsComeBack() {
        val c = org.robolectric.RuntimeEnvironment.getApplication(); val dir = c.filesDir
        val names = listOf("tabs.json", "tabs.last.json", "tabs.damaged.json"); names.forEach { File(dir, it).delete() }
        fun saved(url: String) = app.pineapple.browser.Saved(listOf(app.pineapple.core.Space("s", "Home", 0)), listOf(app.pineapple.core.TabInfo("t", "s", url, "T", false, false, 1)), emptyMap(), "s", "t", emptyMap())
        try {
            app.pineapple.browser.Store(c).run { assertNull(load()); assertTrue(!damaged); save(saved("https://a.example/")) }
            app.pineapple.browser.Store(c).run { assertEquals("https://a.example/", load()!!.tabs[0].url) }
            File(dir, "tabs.json").writeText("{\"spaces\":[{\"id\"")
            app.pineapple.browser.Store(c).run { assertEquals("https://a.example/", load()!!.tabs[0].url); assertTrue(damaged) }
            assertEquals("{\"spaces\":[{\"id\"", File(dir, "tabs.damaged.json").readText())
        } finally { names.forEach { File(dir, it).delete() } }
    }

    @Test fun handsFreeRunsUntilToldToStop() = live(listOf("Thank you.", "what is two plus two", "and three more", "Stop listening."), "{\"act\":\"done\",\"text\":\"Four\"}", "{\"act\":\"done\",\"text\":\"Seven\"}") { b ->
        b.pilot.goLive(); assertTrue(b.pilot.live != app.pineapple.pilot.Pilot.Live.OFF)
        val now = { "${b.pilot.live} ${b.pilot.flight?.goal} ${b.pilot.flight?.steps?.toList()} ${b.pilot.flight?.result} ${b.pilot.flight?.question?.text} ${b.notice}" }; until(now) { b.pilot.flight?.result == "Four" }; assertTrue(b.pilot.live != app.pineapple.pilot.Pilot.Live.OFF)
        until(now) { b.pilot.flight?.result == "Seven" }; until(now) { b.pilot.live == app.pineapple.pilot.Pilot.Live.OFF }
        assertEquals("Seven", b.pilot.flight?.result); assertEquals(listOf("And three more", "What is two plus two"), b.pilot.recent.toList())
    }

    @Test fun handsFreeCantAgreeToAnything() = live(listOf("open the bank", "yes", "allow", "yes"), "{\"act\":\"open\",\"text\":\"https://strange.example/\"}") { b ->
        b.pilot.goLive(); until { b.pilot.flight?.question != null }
        repeat(20) { Thread.sleep(10); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200)) }
        assertEquals(app.pineapple.pilot.Question.Kind.ALLOW, b.pilot.flight?.question?.kind); assertEquals(app.pineapple.pilot.Pilot.Live.WORKING, b.pilot.live)
        b.pilot.hush(); assertEquals(app.pineapple.pilot.Pilot.Live.OFF, b.pilot.live); b.pilot.stop()
    }

    @Test fun handsFreeShows() = live(emptyList()) { b -> show(b); rule.runOnIdle { b.pilot.goLive() }; rule.onNodeWithText("Listening").assertExists(); shot("pilot-live"); rule.onNodeWithText("Turn off").performClick(); rule.waitForIdle(); assertEquals(app.pineapple.pilot.Pilot.Live.OFF, b.pilot.live); rule.onNodeWithText("Turn off").assertDoesNotExist() }

    @Test fun speakingNeverStartsAFlight() {
        val prefs = org.robolectric.RuntimeEnvironment.getApplication().getSharedPreferences("pilot", 0)
        prefs.edit().putString("maker", "GROQ").putString("model_GROQ", "m").commit()
        try {
            val b = browser("3")
            var allow: ((Boolean) -> Unit)? = null
            b.host = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(app.pineapple.browser.Host::class.java)) { _, m, args ->
                if (m.name == "requestPermissions") { @Suppress("UNCHECKED_CAST") (args!![1] as (Boolean) -> Unit).let { allow = it } }; null
            } as app.pineapple.browser.Host
            rule.setContent { PineappleTheme(0) { Surface { app.pineapple.ui.PilotContent(b.pilot, "", true, {}, {}) } } }
            shot("pilot-groq")
            rule.onNodeWithContentDescription("Speak").performClick(); rule.runOnIdle { allow!!(false) }
            rule.onNodeWithText("Allow the microphone", substring = true).assertExists()
            // The test phone's microphone hears only silence.
            rule.onNodeWithContentDescription("Speak").performClick(); rule.runOnIdle { allow!!(true) }
            val end = System.currentTimeMillis() + 8000; while (b.pilot.hears != app.pineapple.pilot.Pilot.Hears.NOTHING && System.currentTimeMillis() < end) { Thread.sleep(20); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle() }
            assertEquals("The phone muted the microphone. Check its microphone switch", b.pilot.unheard)
            rule.onNodeWithText("muted the microphone", substring = true).assertExists(); shot("pilot-unheard")
            assertEquals(app.pineapple.pilot.Pilot.Hears.NOTHING, b.pilot.hears); assertNull(b.pilot.flight)
        } finally { prefs.edit().clear().commit() }
    }

    /** What Hex shows while someone speaks, halfway through opening, while listening, and while writing down. */
    @Test fun voiceStrip() {
        val level = androidx.compose.runtime.mutableFloatStateOf(0f); val beat = androidx.compose.runtime.mutableIntStateOf(0); val writing = androidx.compose.runtime.mutableStateOf(false); var done = 0
        rule.setContent { PineappleTheme(0) { Surface { Column(Modifier.padding(16.dp)) { app.pineapple.ui.VoiceStrip({ level.floatValue }, { beat.intValue }, writing.value, {}, { done++ }); app.pineapple.ui.VoiceWell("Listening", { level.floatValue }, { beat.intValue }, true, Modifier.padding(top = 12.dp)) } } } }
        for (i in 0..80) { rule.runOnUiThread { level.floatValue = (0.45f + 0.45f * kotlin.math.sin(i * 0.4f)); beat.intValue++ }; rule.waitForIdle() }
        shot("voice"); rule.onNodeWithContentDescription("Finish speaking").performClick(); assertEquals(1, done)
        rule.mainClock.autoAdvance = false; rule.runOnUiThread { writing.value = true; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }; repeat(10) { rule.mainClock.advanceTimeByFrame() }
        rule.onNodeWithContentDescription("Finish speaking").assertDoesNotExist(); rule.onNodeWithContentDescription("Throw it away").assertExists()
    }

    @Test fun pilotFreeKey() { val b = browser("3"); rule.setContent { PineappleTheme(0) { Surface { app.pineapple.ui.PilotContent(b.pilot, "", true, {}, {}) } } }; rule.onNodeWithText("Watch a practice flight").assertExists(); rule.onNodeWithText("Gemini").performClick(); shot("pilot-free") }

    @Test fun themeIsChosenInSettings() {
        val b = browser("3"); rule.setContent { PineappleTheme(b.spaceOf().color) { SettingsPage(b, {}, {}, {}, {}, {}) } }
        rule.onNodeWithContentDescription("Ocean").performClick(); assertEquals(4, b.spaceOf().color)
        rule.onNodeWithText("Dark").performClick(); shot("settings-chosen")
        assertEquals(app.pineapple.ui.Hour.DARK, app.pineapple.ui.hour); b.chooseHour(app.pineapple.ui.Hour.PHONE)
    }

    @Test fun credits() { var to = ""; rule.setContent { PineappleTheme(0) { Surface { androidx.compose.foundation.layout.Column(Modifier.padding(16.dp)) { app.pineapple.ui.Credits { to = it } } } } }; rule.onNodeWithText("Freedive").performClick(); assertEquals("https://github.com/LarryWg/freedive", to); shot("credits") }

    @Test fun pilotBar() {
        val f = app.pineapple.pilot.Flight("Find a kettle", false)
        var stopped = false
        rule.setContent { PineappleTheme(0) { Box(Modifier.fillMaxSize().background(Color.White).padding(10.dp)) { app.pineapple.ui.PilotBar(f, Modifier.align(androidx.compose.ui.Alignment.BottomCenter), { stopped = true }, {}, {}) } } }
        rule.mainClock.autoAdvance = false; rule.mainClock.advanceTimeBy(600)
        f.question = app.pineapple.pilot.Question("Tap “Buy now” on shop.example?", app.pineapple.pilot.Question.Kind.ALLOW)
        rule.mainClock.autoAdvance = true; shot("pilot-asks")
        rule.onNodeWithText("Don't").performClick()
        rule.runOnIdle { f.question = null; f.result = "The glass kettle costs 1,499 rupees and has a two year warranty (shop.example)." }
        shot("pilot-done"); rule.onNodeWithText("Close").performClick(); assertTrue(stopped)
    }
}
