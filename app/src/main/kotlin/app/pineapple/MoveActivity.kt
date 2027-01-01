package app.pineapple

import app.pineapple.browser.*
import android.app.ActivityManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Process
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import app.pineapple.ui.Button
import app.pineapple.ui.PineappleTheme
import app.pineapple.ui.TextButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDate

/**
 * Backs up or restores everything. Runs in its own process, with the browser stopped, because the engine keeps
 * its cookies and settings open and half-written while it runs.
 */
class MoveActivity : ComponentActivity() {
    private var state by mutableStateOf<State>(State.Ask)
    private var password = ""

    private sealed interface State { data object Ask : State; data object Busy : State; class Done(val text: String, val good: Boolean) : State }

    private val save = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { it?.let { u -> run(u, true) } }
    private val open = registerForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { u -> run(u, false) } }

    override fun onCreate(saved: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(saved)
        val restore = intent.getBooleanExtra("restore", false)
        setContent { PineappleTheme(0) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Screen(restore) } } }
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    private fun Screen(restore: Boolean) = Column(Modifier.verticalScroll(rememberScrollState()).safeDrawingPadding().padding(24.dp), Arrangement.spacedBy(16.dp)) {
        Text(if (restore) "Restore a backup" else "Back up everything", fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp)
        when (val s = state) {
            State.Ask -> {
                Text(if (restore) "This replaces everything now in Pineapple: tabs, spaces, favorites, history, settings and sign-ins."
                else "One file with your tabs, spaces, favorites, history, settings, ad-block rules and sign-ins. It stays wherever you save it; nothing is uploaded.")
                var text by remember { mutableStateOf("") }
                var again by remember { mutableStateOf("") }
                val field = @Composable { v: String, label: String, set: (String) -> Unit -> OutlinedTextField(v, set, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)) }
                field(text, "Backup password") { text = it }
                if (!restore) {
                    field(again, "Same password again") { again = it }
                    Text("At least 8 characters. The file can open your accounts, so it is locked with this password. A forgotten password can't be recovered.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val ready = if (restore) text.isNotEmpty() else text.length >= 8 && text == again
                Button({ if (ready) { password = text; if (restore) open.launch(arrayOf("*/*")) else save.launch("Pineapple ${LocalDate.now()}.pineapple") } }) {
                    Text(if (ready) (if (restore) "Choose backup" else "Choose where to save") else if (restore) "Enter the password" else if (text.length < 8) "Choose a password" else "Passwords don't match")
                }
                TextButton(::finish) { Text("Cancel") }
            }
            State.Busy -> { LoadingIndicator(); Text("Keep this open until it finishes.") }
            is State.Done -> { Text(s.text, style = MaterialTheme.typography.titleMedium); Button({ if (s.good) leave() else state = State.Ask }) { Text(if (s.good) "Open Pineapple" else "Try again") } }
        }
    }

    private fun run(uri: Uri, backup: Boolean) {
        state = State.Busy
        lifecycleScope.launch {
            state = withContext(Dispatchers.IO) {
                runCatching {
                    stopBrowser()
                    if (backup) contentResolver.openOutputStream(uri, "wt")!!.use { Backup.write(dataDir, it, password.toCharArray()) }
                    else contentResolver.openInputStream(uri)!!.use { Backup.restore(dataDir, it, password.toCharArray()) }
                }.fold({ State.Done(if (backup) "Your backup is saved." else "Everything is back.", true) }, { State.Done((it as? IOException)?.message ?: "Something went wrong. Nothing was changed.", false) })
            }
        }
    }

    private fun stopBrowser() {
        repeat(20) {
            val others = getSystemService(ActivityManager::class.java).runningAppProcesses.orEmpty().filter { it.uid == Process.myUid() && it.pid != Process.myPid() }
            if (others.isEmpty()) return
            others.forEach { Process.killProcess(it.pid) }
            Thread.sleep(150)
        }
        throw IOException("Pineapple is still busy. Close it and try again.")
    }

    private fun leave() { startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)); finish() }
}
