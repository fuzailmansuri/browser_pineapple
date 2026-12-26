package app.pineapple.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.view.MenuItem
import android.view.MotionEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import android.view.ViewConfiguration
import org.mozilla.geckoview.BasicSelectionActionDelegate
import org.mozilla.geckoview.GeckoSession.SelectionActionDelegate
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.PanZoomController
import kotlin.math.abs

/** The engine's view, plus pulling down at the top of a page. The engine says whether the page itself wants the touch, so maps and inner lists keep theirs. */
@SuppressLint("ViewConstructor")
class PageView(context: Context, private val onPull: (Float) -> Unit, private val onLetGo: (Boolean) -> Unit, onSearch: (String) -> Unit = {}) : GeckoView(context) {
    /** The menu over chosen words. */
    val words = (context as? Activity)?.let { Words(it, onSearch) }

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    /** When the page was last touched, moved or not. */
    var stirred by mutableLongStateOf(0L)
    private var touch = 0
    private var atTop = false
    private var pulling = false
    private var x = 0f
    private var y = 0f

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        stirred = e.eventTime
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val turn = ++touch
                atTop = false; x = e.x; y = e.y
                onTouchEventForDetailResult(e).accept({ r ->
                    if (turn == touch && r != null) atTop = r.handledResult() != PanZoomController.INPUT_RESULT_HANDLED_CONTENT &&
                        r.scrollableDirections() and PanZoomController.SCROLLABLE_FLAG_TOP == 0 && r.overscrollDirections() and PanZoomController.OVERSCROLL_FLAG_VERTICAL != 0
                }, {})
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> end(false)
            MotionEvent.ACTION_MOVE -> if (atTop) {
                val down = e.y - y
                // Sideways or upwards first means it was never a pull.
                if (!pulling && (down < -slop || abs(e.x - x) > slop && abs(e.x - x) > down)) atTop = false
                if (atTop && down > slop * 2) pulling = true
                if (pulling) onPull(maxOf(0f, down - slop * 2))
            }
            MotionEvent.ACTION_UP -> end(true)
            MotionEvent.ACTION_CANCEL -> end(false)
        }
        return super.onTouchEvent(e)
    }

    private fun end(done: Boolean) { touch++; atTop = false; if (pulling) { pulling = false; onLetGo(done) } }
}

/** The usual copy menu with a search of our own. Nothing is sent until it is tapped. */
class Words(activity: Activity, private val onSearch: (String) -> Unit) : BasicSelectionActionDelegate(activity) {
    private val SEARCH = "app.pineapple.SEARCH"

    override fun getAllActions(): Array<String> = super.getAllActions().toMutableList().apply { add(indexOf(SelectionActionDelegate.ACTION_COPY) + 1, SEARCH) }.toTypedArray()

    override fun isActionAvailable(id: String): Boolean = if (id != SEARCH) super.isActionAvailable(id) else
        selection?.run { !text.isNullOrBlank() && flags and SelectionActionDelegate.FLAG_IS_PASSWORD == 0 } == true

    override fun prepareAction(id: String, item: MenuItem) { if (id == SEARCH) item.title = "Search" else super.prepareAction(id, item) }

    override fun performAction(id: String, item: MenuItem): Boolean {
        if (id != SEARCH) return super.performAction(id, item)
        val text = selection?.text.orEmpty()
        clearSelection()
        onSearch(text)
        return true
    }
}
