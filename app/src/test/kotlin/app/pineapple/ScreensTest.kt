package app.pineapple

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
        rule.onNodeWithContentDescription("Play in HDR").performClick()
        rule.mainClock.advanceTimeBy(1000); rule.waitUntil(5000) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1)); org.robolectric.Shadows.shadowOf(rule.activity).peekNextStartedActivity() != null }
        assertEquals("app.pineapple.hdr.HdrActivity", org.robolectric.Shadows.shadowOf(rule.activity).nextStartedActivity.component?.className)
    }

    @Test @Config(qualifiers = "w411dp-h890dp-night-xhdpi") fun pageDark() { show(browser("3")); shot("page-dark") }

    @Test fun start() { val b = browser(null); b.start(true, engine = false); rule.waitUntil { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); b.visits.isNotEmpty() }; show(b); shot("start") }

    @Test fun overviewDropsDayOldTabs() {
        show(browser("3"))
        rule.onNodeWithContentDescription("Tabs").performClick()
        shot("overview")
        rule.onNodeWithText("Old tab").assertDoesNotExist()
        rule.onNodeWithText("Pinned").assertExists()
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

    @Test fun menu() { val b = browser("3"); rule.setContent { PineappleTheme(0) { Surface { PageMenuContent(b, b.current!!, {}, {}, {}, {}) } } }; shot("menu") }

    @Test fun settings() { val b = browser("3"); rule.setContent { PineappleTheme(0) { SettingsPage(b, {}, {}, {}) } }; shot("settings") }

    @Test fun history() { val b = browser("3"); b.start(true, engine = false); rule.waitUntil { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); b.visits.isNotEmpty() }; rule.setContent { PineappleTheme(0) { HistoryPage(b) {} } }
        rule.onNodeWithText("GitLab").assertExists()
        rule.onNodeWithText("Search titles and what pages said").performTextReplacement("warmth")
        rule.waitUntil { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); rule.onAllNodes(androidx.compose.ui.test.hasText("Heating a small flat")).fetchSemanticsNodes().isNotEmpty() }
        shot("history")
    }

    @Test fun closingCanBeUndone() {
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

    @Test fun wallpaperColors() {
        val b = browser("3"); rule.setContent { PineappleTheme(b.spaceOf().color) { SettingsPage(b, {}, {}, {}) } }
        rule.onNode(androidx.compose.ui.test.isToggleable() and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isRoot()) and androidx.compose.ui.test.isOff()).performClick()
        rule.waitForIdle()
        assertEquals(8, b.spaceOf().color)
        shot("wallpaper-settings")
    }

    @Test fun wallpaperOverview() { val b = browser("3"); b.editSpace("a", "Personal", 8); show(b); rule.onNodeWithContentDescription("Tabs").performClick(); shot("wallpaper-overview") }

    @Test fun loading() { val b = browser("3"); show(b); rule.waitForIdle(); rule.mainClock.autoAdvance = false; rule.runOnUiThread { b.current!!.progress = 0.5f; b.current!!.painted = false; b.previews.clear() }; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); rule.mainClock.advanceTimeBy(1000)
        File("build/screens/loading.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) } }

    /** A real answer from YouTube, parsed the way the player will. */
    @Test fun youTubeAnswerBecomesAnHdrManifest() {
        val file = File(System.getenv("YT_FIXTURE") ?: return)
        val p = app.pineapple.hdr.YouTubeClient.parse(org.json.JSONObject(file.readText()))
        org.junit.Assert.assertTrue(p.hdr)
        val m = androidx.media3.exoplayer.dash.manifest.DashManifestParser().parse(android.net.Uri.EMPTY, p.manifest!!.byteInputStream())
        val formats = m.getPeriod(0).adaptationSets.flatMap { s -> s.representations.map { it.format } }
        println(formats.joinToString("\n") { "${it.id} ${it.sampleMimeType} ${it.codecs} ${it.width}x${it.height} ${it.frameRate}" })
        org.junit.Assert.assertTrue(formats.any { it.height == 2160 } && formats.none { it.id == "315" } && formats.any { it.sampleMimeType == "audio/opus" })
        org.junit.Assert.assertTrue(m.getPeriod(0).adaptationSets.flatMap { it.representations }.all { it.index != null || it.indexUri != null })
    }
}
