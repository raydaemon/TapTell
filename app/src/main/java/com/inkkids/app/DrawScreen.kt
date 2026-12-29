package com.inkkids.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.TextView
import kotlin.math.max
import kotlin.math.min

/** A doodle board: draw with a finger or the stylus, in three pen widths, with eraser and undo. */
class DrawScreen(act: MainActivity) : Screen(act) {
    private val board = DrawView(act)
    private val penBtn: TextView = Ui.iconButton(act, R.drawable.ic_pencil, "画笔") { pick(erase = false) }
    private val eraserBtn: TextView = Ui.iconButton(act, R.drawable.ic_eraser, "橡皮") { pick(erase = true) }
    private val widthBtns = WIDTHS.map { (dp, name) -> dp to Ui.button(act, name) { pickWidth(dp) } }

    override val view: View = Ui.column(act).apply {
        val m = Ui.dp(act, 5)
        addView(topBar(this@DrawScreen, "涂鸦"), Ui.lp(MATCH_PARENT, WRAP_CONTENT))
        addView(board, Ui.lp(MATCH_PARENT, 0, 1f, m))
        val tools = Ui.row(act).apply {
            addView(penBtn, Ui.lp(0, WRAP_CONTENT, 1.4f, m))
            addView(eraserBtn, Ui.lp(0, WRAP_CONTENT, 1.4f, m))
            for ((_, b) in widthBtns) {
                b.minWidth = 0
                addView(b, Ui.lp(0, WRAP_CONTENT, 1f, m))
            }
        }
        addView(tools, Ui.lp(MATCH_PARENT, WRAP_CONTENT))
        val actions = Ui.row(act).apply {
            addView(Ui.iconButton(act, R.drawable.ic_undo_2, "撤销") { board.undo() }, Ui.lp(0, WRAP_CONTENT, 1f, m))
            addView(clearButton(), Ui.lp(0, WRAP_CONTENT, 1f, m))
        }
        addView(actions, Ui.lp(MATCH_PARENT, WRAP_CONTENT))
        render()
    }

    /** Clearing cannot be undone, so it takes a second tap; any other tap on it later starts over. */
    private fun clearButton(): TextView {
        var armedAt = 0L
        lateinit var button: TextView
        button = Ui.iconButton(act, R.drawable.ic_trash_2, "清空") {
            val now = android.os.SystemClock.uptimeMillis()
            if (now - armedAt <= 3000) {
                armedAt = 0
                board.clear()
                Ui.setIconText(button, R.drawable.ic_trash_2, "清空")
            } else {
                armedAt = now
                Ui.setIconText(button, R.drawable.ic_trash_2, "再按一下清空")
                button.postDelayed({ if (armedAt == now) Ui.setIconText(button, R.drawable.ic_trash_2, "清空") }, 3000)
            }
        }
        return button
    }

    private fun pick(erase: Boolean) {
        board.erasing = erase
        render()
    }

    private fun pickWidth(dp: Int) {
        board.penDp = dp
        board.erasing = false
        render()
    }

    private fun render() {
        Ui.setInverted(penBtn, !board.erasing)
        Ui.setInverted(eraserBtn, board.erasing)
        for ((dp, b) in widthBtns) Ui.setInverted(b, dp == board.penDp)
    }

    private companion object {
        val WIDTHS = listOf(4 to "细", 10 to "中", 22 to "粗")
    }
}

/**
 * The drawing surface. Finished strokes are kept on a bitmap, so a touch only redraws the part of
 * the view around the new segment; that keeps an e-ink screen from refreshing the whole page. The
 * strokes are also kept as a list, which is replayed for undo and when the view changes size.
 */
class DrawView(c: Context) : View(c) {
    private class Stroke(val path: Path, val width: Float, val erase: Boolean)

    var penDp = 10
    var erasing = false

    private val strokes = ArrayList<Stroke>()
    private var current: Stroke? = null
    private var bitmap: Bitmap? = null
    private var canvas: Canvas? = null
    private var lastX = 0f
    private var lastY = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    init {
        background = Ui.box(c)
    }

    fun undo() {
        if (strokes.isEmpty()) return
        strokes.removeAt(strokes.lastIndex)
        replay()
    }

    fun clear() {
        strokes.clear()
        replay()
    }

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        if (w <= 0 || h <= 0) return
        bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        canvas = Canvas(bitmap!!)
        replay()
    }

    private fun replay() {
        val target = canvas ?: return
        bitmap?.eraseColor(Color.TRANSPARENT)
        for (stroke in strokes) target.drawPath(stroke.path, ink(stroke))
        invalidate()
    }

    private fun ink(stroke: Stroke) = paint.apply {
        strokeWidth = stroke.width
        color = if (stroke.erase) Color.WHITE else Color.BLACK
    }

    override fun onDraw(c: Canvas) {
        // Inset by the border, so that the eraser cannot rub out the frame.
        val edge = Ui.dp(context, 3).toFloat()
        c.clipRect(edge, edge, width - edge, height - edge)
        bitmap?.let { c.drawBitmap(it, 0f, 0f, null) }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent.requestDisallowInterceptTouchEvent(true)
                val width = Ui.dp(context, if (erasing) penDp * 3 + 12 else penDp).toFloat()
                val stroke = Stroke(Path().apply { moveTo(e.x, e.y) }, width, erasing)
                current = stroke
                lastX = e.x
                lastY = e.y
                segment(stroke, e.x + 0.1f, e.y + 0.1f) // a tap leaves a dot
            }
            MotionEvent.ACTION_MOVE -> current?.let { stroke ->
                for (i in 0 until e.historySize) segment(stroke, e.getHistoricalX(i), e.getHistoricalY(i))
                segment(stroke, e.x, e.y)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> current?.let { stroke ->
                strokes.add(stroke)
                current = null
            }
        }
        return true
    }

    /** Extends the stroke to (x, y), paints that piece on the bitmap and redraws only around it. */
    private fun segment(stroke: Stroke, x: Float, y: Float) {
        stroke.path.lineTo(x, y)
        canvas?.drawLine(lastX, lastY, x, y, ink(stroke))
        val pad = (stroke.width / 2 + 2).toInt()
        invalidate(
            min(lastX, x).toInt() - pad, min(lastY, y).toInt() - pad,
            max(lastX, x).toInt() + pad, max(lastY, y).toInt() + pad,
        )
        lastX = x
        lastY = y
    }
}
