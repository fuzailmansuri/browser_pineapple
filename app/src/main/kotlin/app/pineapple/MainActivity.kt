package app.pineapple

import android.app.SearchManager
import android.app.role.RoleManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import app.pineapple.browser.Host
import app.pineapple.ui.BrowserScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class MainActivity : ComponentActivity(), Host {
    private val browser get() = (application as PineappleApp).browser

    private var picked: ((List<Uri>) -> Unit)? = null
    private var permitted: ((Boolean) -> Unit)? = null
    private val pickOne = registerForActivityResult(OpenDocument()) { deliver(listOfNotNull(it)) }
    private val pickMany = registerForActivityResult(OpenMultipleDocuments()) { deliver(it) }
    private val askPermissions = registerForActivityResult(RequestMultiplePermissions()) { r -> permitted?.invoke(r.values.any { it }); permitted = null }
    private val askRole = registerForActivityResult(StartActivityForResult()) {}

    override fun onCreate(state: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(state)
        window.isNavigationBarContrastEnforced = false
        browser.host = this
        setContent { BrowserScreen(browser, ::hideBars, ::becomeDefault) }
        // After the first frame, so the interface is on screen while the engine starts.
        window.decorView.post { 
            val link = if (state == null) textOf(intent) else null
            browser.start(link != null)
            link?.let(browser::open)
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); textOf(intent)?.let(browser::open) }

    /** The address or search another app sent, if any. */
    private fun textOf(intent: Intent): String? = when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
            Intent.ACTION_WEB_SEARCH -> intent.getStringExtra(SearchManager.QUERY)
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.let { t -> Regex("https?://\\S+").find(t)?.value ?: t }
            else -> null
        }?.takeIf { it.isNotBlank() }

    override fun onStart() { super.onStart(); browser.visible(true) }
    override fun onStop() { browser.visible(false); browser.flush(); super.onStop() }
    override fun onDestroy() { if (browser.host == this) browser.host = null; super.onDestroy() }
    override fun onTrimMemory(level: Int) { super.onTrimMemory(level); if (level >= TRIM_MEMORY_BACKGROUND) browser.trimMemory() }

    private fun hideBars(on: Boolean) = WindowCompat.getInsetsController(window, window.decorView).run {
        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (on) hide(WindowInsetsCompat.Type.systemBars()) else show(WindowInsetsCompat.Type.systemBars())
    }

    private fun becomeDefault() {
        val roles = getSystemService(RoleManager::class.java)
        if (roles.isRoleHeld(RoleManager.ROLE_BROWSER)) browser.notice = "Pineapple is already your default browser"
        else askRole.launch(roles.createRequestRoleIntent(RoleManager.ROLE_BROWSER))
    }

    // Host

    override fun fileContext() = this

    override fun pickFiles(mimeTypes: Array<String>, multiple: Boolean, done: (List<Uri>) -> Unit) {
        picked = done
        // Sites may list extensions, which the picker does not understand.
        val types = mimeTypes.filter { '/' in it }.toTypedArray().ifEmpty { arrayOf("*/*") }
        runCatching { if (multiple) pickMany.launch(types) else pickOne.launch(types) }.onFailure { deliver(emptyList()) }
    }

    /** The engine reads files by path, so picked documents are copied to private storage first. */
    private fun deliver(uris: List<Uri>) {
        val done = picked ?: return
        picked = null
        lifecycleScope.launch {
            val files = withContext(Dispatchers.IO) {
                val root = File(cacheDir, "uploads")
                root.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 24 * 60 * 60 * 1000L }?.forEach { it.deleteRecursively() }
                uris.mapNotNull { uri ->
                    runCatching {
                        val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
                        val file = File(root, UUID.randomUUID().toString()).apply { mkdirs() }.resolve(File(name ?: "file").name)
                        contentResolver.openInputStream(uri)!!.use { i -> file.outputStream().use { i.copyTo(it) } }
                        Uri.fromFile(file)
                    }.getOrNull()
                }
            }
            done(files)
        }
    }

    override fun requestPermissions(permissions: Array<String>, done: (Boolean) -> Unit) {
        permitted?.invoke(false)
        permitted = done
        askPermissions.launch(permissions)
    }

    override fun share(text: String) = startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
}
