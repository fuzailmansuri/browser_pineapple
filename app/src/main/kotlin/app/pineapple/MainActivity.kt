package app.pineapple

import app.pineapple.browser.*
import android.view.ViewTreeObserver
import android.os.SystemClock
import android.os.Build
import android.os.CancellationSignal
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.view.WindowManager
import android.app.SearchManager
import android.app.role.RoleManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import app.pineapple.browser.Host
import app.pineapple.core.Uploads
import android.Manifest
import android.content.ClipData
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import app.pineapple.ui.BrowserScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private val SPLASH = intArrayOf(R.style.Theme_Pineapple_S0, R.style.Theme_Pineapple_S1, R.style.Theme_Pineapple_S2, R.style.Theme_Pineapple_S3, R.style.Theme_Pineapple_S4, R.style.Theme_Pineapple_S5, R.style.Theme_Pineapple_S6, R.style.Theme_Pineapple_S7, R.style.Theme_Pineapple_S8, R.style.Theme_Pineapple_S9)

private const val PRIVATE = "app.pineapple.PRIVATE"

class MainActivity : ComponentActivity(), Host {
    private val browser get() = (application as PineappleApp).browser

    private var picked: ((List<Uri>) -> Unit)? = null
    private var permitted: ((Boolean) -> Unit)? = null
    private val pickOne = registerForActivityResult(OpenDocument()) { deliver(listOfNotNull(it)) }
    private val pickMany = registerForActivityResult(OpenMultipleDocuments()) { deliver(it) }
    private val askPermissions = registerForActivityResult(RequestMultiplePermissions()) { r -> permitted?.invoke(r.values.any { it }); permitted = null }
    private var shot: File? = null
    private var shotTypes = emptyArray<String>()
    private val takeShot = registerForActivityResult(StartActivityForResult()) { r ->
        val done = picked ?: return@registerForActivityResult
        picked = null
        done(listOfNotNull(shot?.takeIf { r.resultCode == RESULT_OK && it.length() > 0 }?.let(Uri::fromFile)))
    }
    /** Whether the page that asked for a file is private. Its copies are kept apart and erased with it. */
    private var pickedPrivately = false
    private val askRole = registerForActivityResult(StartActivityForResult()) {}

    override fun onCreate(state: Bundle?) {
        bars()
        super.onCreate(state)
        window.isNavigationBarContrastEnforced = false
        browser.host = this
        // Some phones hold new apps at 60 Hz unless they ask.
        @Suppress("DEPRECATION") windowManager.defaultDisplay.let { d ->
            val best = d.supportedModes.filter { it.physicalWidth == d.mode.physicalWidth && it.physicalHeight == d.mode.physicalHeight }.maxOf { it.refreshRate }
            window.attributes = window.attributes.apply { preferredRefreshRate = best }
        }
        if (!browser.started) holdSplash()
        if (Build.VERSION.SDK_INT >= 31) splashScreen.setOnExitAnimationListener { v ->
            // The fruit opens up as its diamonds spread across the page behind it.
            browser.revealed = true
            v.iconView?.animate()?.scaleX(1.6f)?.scaleY(1.6f)?.alpha(0f)?.setDuration(240)
            v.animate().alpha(0f).setDuration(200).withEndAction(v::remove)
        }
        setContent { BrowserScreen(browser, ::hideBars, ::conceal, ::becomeDefault) }
        // After the first frame, so the interface is on screen while the engine starts.
        window.decorView.post { 
            val link = if (state == null) textOf(intent) else null
            browser.start(link != null)
            link?.let(browser::openSent)
            if (state == null && intent.action == TransferService.SHOW) browser.showDownloads = true
            if (state == null && intent.action == PRIVATE) goPrivate(intent)
        }
    }

    private fun bars() {
        val dark = app.pineapple.ui.night(this)
        val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(style, style)
    }

    /** The activity stays alive when the phone turns dark, so what was drawn for light is replaced by hand. */
    override fun recolor() { bars(); window.isNavigationBarContrastEnforced = false; window.setBackgroundDrawable(ColorDrawable(if (Build.VERSION.SDK_INT >= 31 || app.pineapple.ui.hour == app.pineapple.ui.Hour.PHONE) getColor(R.color.canvas) else if (app.pineapple.ui.night(this)) 0xFF141210.toInt() else Color.WHITE)) }
    override fun onConfigurationChanged(c: android.content.res.Configuration) { super.onConfigurationChanged(c); recolor() }

    /** Starting the engine holds up the main thread, so the opening screen stays until that is over instead of stuttering through it. */
    private fun holdSplash() {
        browser.revealed = false
        val until = SystemClock.uptimeMillis() + 2000
        val view = window.decorView
        view.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val ready = browser.started || SystemClock.uptimeMillis() > until
                if (ready) {
                    view.viewTreeObserver.removeOnPreDrawListener(this)
                    // Older phones, and some ways of launching, have no opening screen to wait for.
                    view.postDelayed({ browser.revealed = true }, if (Build.VERSION.SDK_INT >= 31) 300L else 0L)
                }
                return ready
            }
        })
    }

    /** The next opening uses the color of the space it will open in. */
    private fun colorSplash() {
        if (Build.VERSION.SDK_INT >= 31) splashScreen.setSplashScreenTheme(SPLASH[browser.spaceOf().color.coerceIn(SPLASH.indices)])
    }

    override fun onPause() { browser.capture(); super.onPause() }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); if (intent.action == PRIVATE) goPrivate(intent); if (intent.action == TransferService.SHOW) browser.showDownloads = true; textOf(intent)?.let(browser::openSent) }

    /** The address or search another app sent, if any. */
    private fun textOf(intent: Intent): String? = when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
            Intent.ACTION_WEB_SEARCH -> intent.getStringExtra(SearchManager.QUERY)
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.let { t -> Regex("https?://\\S+").find(t)?.value ?: t }
            else -> null
        }?.takeIf { it.isNotBlank() }

    override fun onStart() { super.onStart(); browser.visible(true) }
    override fun onStop() { browser.visible(false); browser.flush(); colorSplash(); super.onStop() }
    override fun onDestroy() { if (browser.host == this) browser.host = null; super.onDestroy() }
    override fun onTrimMemory(level: Int) { super.onTrimMemory(level); @Suppress("DEPRECATION") if (level >= TRIM_MEMORY_BACKGROUND) browser.trimMemory(level >= TRIM_MEMORY_COMPLETE) }

    private fun hideBars(on: Boolean) = WindowCompat.getInsetsController(window, window.decorView).run {
        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (on) hide(WindowInsetsCompat.Type.systemBars()) else show(WindowInsetsCompat.Type.systemBars())
    }

    /** With a link, opens it privately; without one, shows the private start page. */
    private fun goPrivate(intent: Intent) { val link = intent.dataString?.takeIf { it.startsWith("https://", true) || it.startsWith("http://", true) }; if (link != null) browser.open(link, true) else browser.startPrivate() }

    /** Keeps private tabs out of screenshots and the recent apps view. */
    private fun conceal(on: Boolean) = if (on) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)

    override fun unlock(done: (Boolean) -> Unit) {
        val prompt = BiometricPrompt.Builder(this).setTitle("Unlock private tabs").apply {
            if (Build.VERSION.SDK_INT >= 30) setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            else @Suppress("DEPRECATION") setDeviceCredentialAllowed(true)
        }.build()
        prompt.authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = done(true)
            // Without a screen lock there is nothing to check against, and the tabs must not be lost.
            override fun onAuthenticationError(code: Int, message: CharSequence) = done(code == BiometricPrompt.BIOMETRIC_ERROR_NO_DEVICE_CREDENTIAL)
        })
    }

    private fun becomeDefault() {
        val roles = getSystemService(RoleManager::class.java)
        if (roles.isRoleHeld(RoleManager.ROLE_BROWSER)) browser.notice = "Pineapple is already your default browser"
        else askRole.launch(roles.createRequestRoleIntent(RoleManager.ROLE_BROWSER))
    }

    // Host

    override fun fileContext() = this

    override fun pickFiles(mimeTypes: Array<String>, multiple: Boolean, capture: Boolean, done: (List<Uri>) -> Unit) {
        picked = done
        pickedPrivately = browser.current?.info?.private == true
        val types = Uploads.pickerTypes(mimeTypes.toList()) { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it) }
        if (!capture || !browser.switches.camera.on || !Uploads.camera(types)) return pickFrom(types, multiple)
        shotTypes = types.toTypedArray()
        // An app that declares the camera permission must hold it before it may ask the camera app for a picture.
        requestPermissions(arrayOf(Manifest.permission.CAMERA)) { ok -> if (!ok || !openCamera(types.first().startsWith("video/"))) pickFrom(types, multiple) }
    }

    private fun pickFrom(types: List<String>, multiple: Boolean) {
        runCatching { if (multiple) pickMany.launch(types.toTypedArray()) else pickOne.launch(types.toTypedArray()) }.onFailure { deliver(emptyList()) }
    }

    private fun uploads() = File(cacheDir, if (pickedPrivately) "uploads-private" else "uploads")

    private fun openCamera(video: Boolean): Boolean = runCatching {
        val file = File(uploads(), UUID.randomUUID().toString()).apply { mkdirs() }.resolve(if (video) "video.mp4" else "photo.jpg")
        shot = file
        val to = FileProvider.getUriForFile(this, "$packageName.files", file)
        takeShot.launch(Intent(if (video) MediaStore.ACTION_VIDEO_CAPTURE else MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, to)
            .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION).apply { clipData = ClipData.newRawUri("", to) })
    }.isSuccess

    override fun leave() { moveTaskToBack(true) }

    /** The engine reads files by path, so picked documents are copied to private storage first. */
    private fun deliver(uris: List<Uri>) {
        val done = picked ?: return
        picked = null
        lifecycleScope.launch {
            val files = withContext(Dispatchers.IO) {
                val root = uploads()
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
