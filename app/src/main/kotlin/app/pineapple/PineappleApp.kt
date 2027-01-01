package app.pineapple

import app.pineapple.browser.*
import android.app.Application
import app.pineapple.browser.Browser
import app.pineapple.browser.Engine
import app.pineapple.browser.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class PineappleApp : Application() {
    /** Lazy because the engine's page processes also create this class and must not start a browser. */
    val browser by lazy { Browser(this, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate), Store(this)) { Engine(this) } }
}
