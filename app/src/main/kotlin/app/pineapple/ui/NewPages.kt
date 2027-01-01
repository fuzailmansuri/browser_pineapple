package app.pineapple.ui

import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import app.pineapple.browser.*
import app.pineapple.core.Urls

/** What this browser does on its own, each with its switch. */
@Composable
internal fun BehaviourSettings(browser: Browser, onOldTabs: () -> Unit) {
    val s = browser.switches
    @Composable fun Row(title: String, detail: String, toggle: Toggle) = Line(title, detail, trailing = { Switch(toggle.on, toggle::choose) })
    Group("Tabs") {
        Row("Close tabs unused for a day", "When Pineapple starts, they move to Old tabs. Pinned tabs stay", s.closeOld)
        if (browser.archived.isNotEmpty()) Line("Old tabs", "${browser.archived.size} to reopen", onOldTabs, Symbol(Glyphs.Tabs))
        Row("Back returns to the app", "After a link from another app, Back takes you there", s.backToApp)
        Row("Close download-only tabs", "A tab that only started a download closes itself", s.closeEmpty)
        Row("Page follows your finger", "As you swipe up for your tabs", s.followSwipe)
        Row("Pull down to close search", "Drag the search panel down", s.pullToClose)
    }
    Group("Links and pages") {
        Row("Open links in apps", "Offers the app a link belongs to. A sign-in you started opens its app, but asks first in private", s.appLinks)
        Row("Camera for photo uploads", "When a page asks for a new photo or video", s.camera)
        Row("Let pages print", "A page's own Print button opens Android's print screen", s.sitePrint)
        Line("Passkeys", if (android.os.Build.VERSION.SDK_INT >= 34) "Your password manager must trust Pineapple as a browser. Google Password Manager doesn't yet" else "May not work before Android 14. A password or security code still does")
    }
    Group("Start page") {
        s.startOrder.forEachIndexed { i, part ->
            Line(part.label, trailing = {
                if (i > 0) IconButton({ s.moveUp(part) }) { Icon(Glyphs.Up, "Move ${part.label.lowercase()} up") }
                Switch(s.shows(part), { s.chooseShown(part, it) })
            })
        }
    }
}

@Composable
internal fun OldTabsPage(browser: Browser, onClose: () -> Unit) = Sheet("Old tabs", onClose) {
    if (browser.archived.isEmpty()) Text("Tabs closed for being unused wait here.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    else {
        TextButton({ browser.restore(browser.archived); onClose() }) { Text("Reopen all") }
        Group {
            browser.archived.forEach { a ->
                val name = a.tab.title.ifEmpty { Urls.host(a.tab.url) }
                Line(name, Urls.host(a.tab.url), { onClose(); browser.restore(listOf(a)) }, { SiteIcon(a.tab.url, browser.icons) }) {
                    IconButton({ browser.forgetArchived(listOf(a)) }) { Icon(Glyphs.Trash, "Remove $name") }
                }
            }
        }
    }
}
