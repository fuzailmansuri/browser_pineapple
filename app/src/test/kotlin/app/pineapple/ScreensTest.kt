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
        store.save(Saved(
            listOf(Space("a", "Personal", 0), Space("b", "Work", 4, true)),
            listOf(
                TabInfo("1", "a", "https://en.wikipedia.org/wiki/Pineapple", "Pineapple - Wikipedia", lastUsed = now),
                TabInfo("2", "a", "https://www.theverge.com/", "The Verge", lastUsed = now),
                TabInfo("3", "a", "https://m.youtube.com/watch?v=1", "Costa Rica in 4K HDR", lastUsed = now),
                TabInfo("4", "a", "https://mail.google.com", "Inbox", pinned = true),
                TabInfo("5", "a", "https://old.example", "Old tab", lastUsed = 0),
            ),
            mapOf("a" to listOf(Favorite("https://m.youtube.com", "YouTube"), Favorite("https://mail.google.com", "Gmail"), Favorite("https://github.com", "GitHub"), Favorite("https://en.wikipedia.org", "Wikipedia"))),
            "a", current, emptyMap(),
        ))
        // The engine is never created: these tests must not reach it.
        return Browser(rule.activity, CoroutineScope(Dispatchers.Main.immediate), store) { error("engine") }
    }

    private fun show(b: Browser) = rule.setContent { BrowserScreen(b) { tab, m -> FakePage(tab.info.title, m) } }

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

    @Test fun page() { show(browser("3")); shot("page"); rule.onNodeWithContentDescription("Open in YouTube for HDR").assertExists() }

    @Test @Config(qualifiers = "w411dp-h890dp-night-xhdpi") fun pageDark() { show(browser("3")); shot("page-dark") }

    @Test fun start() { show(browser(null)); shot("start") }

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

    @Test fun menu() { val b = browser("3"); rule.setContent { PineappleTheme(0) { Surface { PageMenuContent(b, b.current!!, {}, {}, {}) } } }; shot("menu") }

    @Test fun settings() { val b = browser("3"); rule.setContent { PineappleTheme(0) { SettingsPage(b, {}, {}) } }; shot("settings") }
}
