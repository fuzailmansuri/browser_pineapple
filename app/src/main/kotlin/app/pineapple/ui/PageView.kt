package app.pineapple.ui

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.ViewConfiguration
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.PanZoomController
import kotlin.math.abs

/** The engine's view, plus pulling down at the top of a page. The engine says whether the page itself wants the touch, so maps and inner lists keep theirs. */
@SuppressLint("ViewConstructor")
class PageView(context: Context, private val onPull: (Float) -> Unit, private val onLetGo: (Boolean) -> Unit) : GeckoView(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var touch = 0
    private var atTop = false
    private var pulling = false
    private var x = 0f
    private var y = 0f

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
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
