package com.inkkids.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ImageSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Small view-building helpers. Everything is black on white with hard borders: it is an e-ink UI. */
object Ui {
    fun dp(c: Context, v: Int): Int = (v * c.resources.displayMetrics.density + 0.5f).toInt()

    fun box(c: Context, stroke: Int = 2, fill: Int = Color.WHITE, radius: Int = 18) =
        GradientDrawable().apply {
            setColor(fill)
            if (stroke > 0) setStroke(dp(c, stroke), Color.BLACK)
            cornerRadius = dp(c, radius).toFloat()
        }

    fun label(c: Context, text: String, sp: Float, bold: Boolean = false) = TextView(c).apply {
        this.text = text
        textSize = sp
        setTextColor(Color.BLACK)
        gravity = Gravity.CENTER
        if (bold) typeface = Typeface.DEFAULT_BOLD
        includeFontPadding = false
    }

    fun button(c: Context, text: String, sp: Float = 22f, onClick: () -> Unit) =
        label(c, text, sp, bold = true).apply {
            val h = dp(c, 22)
            val v = dp(c, 14)
            setPadding(h, v, h, v)
            minWidth = dp(c, 96)
            background = box(c)
            isSoundEffectsEnabled = false
            setOnClickListener { onClick() }
        }

    /** A button showing a Lucide icon, alone or beside [text] (after it when [atEnd]). */
    fun iconButton(c: Context, icon: Int, text: String = "", sp: Float = 22f, atEnd: Boolean = false, onClick: () -> Unit) =
        button(c, "", sp, onClick).also { setIconText(it, icon, text, atEnd) }

    /**
     * Sets the label to an icon plus [text]. The icon is drawn inline, as tall as the text and in
     * its colour, so it stays next to the words however wide the button is.
     */
    fun setIconText(tv: TextView, icon: Int, text: String, atEnd: Boolean = false) {
        val drawable = tv.context.getDrawable(icon)!!.mutate()
        val size = (tv.textSize * 1.15f).toInt()
        drawable.setBounds(0, 0, size, size)
        drawable.setTint(tv.currentTextColor)
        val label = SpannableStringBuilder()
        if (atEnd && text.isNotEmpty()) label.append(text).append("  ")
        val at = label.length
        label.append("\uFFFC")
        label.setSpan(ImageSpan(drawable, ImageSpan.ALIGN_CENTER), at, at + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (!atEnd && text.isNotEmpty()) label.append("  ").append(text)
        tv.text = label
        tv.tag = drawable // kept so that setInverted can recolour it
    }

    /** Black-on-white normally, white-on-black when [on]: the "selected" look. */
    fun setInverted(tv: TextView, on: Boolean) {
        val ink = if (on) Color.WHITE else Color.BLACK
        tv.background = box(tv.context, fill = if (on) Color.BLACK else Color.WHITE)
        tv.setTextColor(ink)
        (tv.tag as? Drawable)?.setTint(ink)
        tv.invalidate()
    }

    fun lp(w: Int, h: Int, weight: Float = 0f, margin: Int = 0) =
        LinearLayout.LayoutParams(w, h, weight).apply { setMargins(margin, margin, margin, margin) }

    fun row(c: Context) = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    fun column(c: Context) = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }

    /** A fixed [cols] x [rows] grid of equal cells; missing cells are left blank. */
    fun grid(c: Context, cols: Int, rows: Int, cells: List<View>): LinearLayout {
        val gap = dp(c, 7)
        val grid = column(c)
        for (r in 0 until rows) {
            val line = row(c)
            for (col in 0 until cols) {
                val cell = cells.getOrNull(r * cols + col) ?: View(c)
                line.addView(cell, lp(0, MATCH_PARENT, 1f, gap))
            }
            grid.addView(line, lp(MATCH_PARENT, 0, 1f))
        }
        return grid
    }
}

/** A picture + caption tile. Used for categories, items and songs. */
class Card(c: Context) : LinearLayout(c) {
    val pic = PictureView(c)

    /** Pinyin, shown above the Chinese [title]. */
    val py = Ui.label(c, "", 19f)
    val title = Ui.label(c, "", 28f, bold = true)
    val sub = Ui.label(c, "", 18f)

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        val p = Ui.dp(c, 14)
        setPadding(p, p, p, p)
        addView(pic, Ui.lp(MATCH_PARENT, 0, 1f))
        addView(py, Ui.lp(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = Ui.dp(c, 8) })
        addView(title, Ui.lp(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = Ui.dp(c, 3) })
        addView(sub, Ui.lp(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = Ui.dp(c, 4) })
        py.maxLines = 1
        title.maxLines = 1
        sub.maxLines = 1
        isSoundEffectsEnabled = false
        highlight(false)
    }

    fun highlight(on: Boolean) {
        background = Ui.box(context, stroke = if (on) 9 else 2)
    }
}

/** A grid split into pages with previous/next buttons: paging refreshes e-ink far better than scrolling. */
class PagedGrid(
    private val c: Context,
    private val cols: Int,
    private val rows: Int,
    private val count: Int,
    private val makeCell: (Int) -> View,
) {
    var page = 0
        private set
    private val perPage = cols * rows
    val pages = max(1, (count + perPage - 1) / perPage)

    /** Called after the user turned the page. */
    var onPage: (() -> Unit)? = null

    val indicator = Ui.label(c, "", 22f)

    /** Middle of the bottom bar; holds the page indicator unless the screen puts something else there. */
    val center = FrameLayout(c)
    private val holder = FrameLayout(c)
    private val prev = Ui.iconButton(c, R.drawable.ic_chevron_left, "上一页") { go(page - 1) }
    private val next = Ui.iconButton(c, R.drawable.ic_chevron_right, "下一页", atEnd = true) { go(page + 1) }

    val view: LinearLayout = Ui.column(c).apply {
        addView(holder, Ui.lp(MATCH_PARENT, 0, 1f))
        val bar = Ui.row(c)
        val m = Ui.dp(c, 7)
        bar.addView(prev, Ui.lp(WRAP_CONTENT, WRAP_CONTENT, margin = m))
        bar.addView(center, Ui.lp(0, WRAP_CONTENT, 1f, m))
        bar.addView(next, Ui.lp(WRAP_CONTENT, WRAP_CONTENT, margin = m))
        addView(bar, Ui.lp(MATCH_PARENT, WRAP_CONTENT))
        center.addView(indicator)
    }

    /** Indices shown on the current page. */
    fun range(): IntRange = page * perPage until min(count, (page + 1) * perPage)

    fun rebuild() {
        holder.removeAllViews()
        holder.addView(Ui.grid(c, cols, rows, range().map(makeCell)))
        prev.visibility = if (page > 0) View.VISIBLE else View.INVISIBLE
        next.visibility = if (page < pages - 1) View.VISIBLE else View.INVISIBLE
        indicator.text = if (pages > 1) "${page + 1} / $pages" else ""
    }

    private fun go(p: Int) {
        if (p !in 0 until pages) return
        page = p
        rebuild()
        onPage?.invoke()
    }
}

/**
 * How pictures are drawn. With [lineArt] on, emoji come from the bundled monochrome Noto Emoji
 * font and shapes are outlines: pure black line drawings, which an e-ink screen shows crisply
 * where colour emoji turn into greys.
 */
object Pictures {
    var lineArt = false

    private var font: Typeface? = null

    fun lineFont(c: Context): Typeface =
        font ?: Typeface.createFromAsset(c.assets, "fonts/NotoEmoji.ttf").also { font = it }

    /**
     * [emoji] without its "colour presentation" marks. The line font has no entries for them, and
     * with one present Android would pick the system colour emoji instead.
     */
    fun plain(emoji: String) = emoji.replace("\uFE0F", "")
}

/**
 * Draws one picture, scaled to fit: a bitmap, a named geometric shape, or a line of emoji.
 * With [count] set it draws a number to count: the digits on top and that many [unit]s below.
 */
class PictureView(c: Context) : View(c) {
    var emoji: String? = null
        set(v) { field = v; invalidate() }
    var shape: String? = null
        set(v) { field = v; invalidate() }
    var bitmap: Bitmap? = null
        set(v) { field = v; invalidate() }
    var count: Int? = null
        set(v) { field = v; invalidate() }
    var unit: String? = null
        set(v) { field = v; invalidate() }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { color = Color.BLACK }
    private val path = Path()
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val bmp = bitmap
        val shp = shape
        val txt = emoji
        when {
            bmp != null -> {
                val s = min(w / bmp.width, h / bmp.height)
                val bw = bmp.width * s
                val bh = bmp.height * s
                rect.set((w - bw) / 2, (h - bh) / 2, (w + bw) / 2, (h + bh) / 2)
                canvas.drawBitmap(bmp, null, rect, paint)
            }
            shp != null -> drawShape(canvas, shp, w / 2, h / 2, min(w, h) * 0.42f)
            count != null && !txt.isNullOrEmpty() -> drawCount(canvas, txt, count ?: 0, w, h)
            !txt.isNullOrEmpty() -> drawFitted(canvas, txt, 0f, 0f, w, h)
        }
    }

    /** [text] as large as fits the box at ([left], [top]) of size [w] x [h], centred in it. */
    private fun drawFitted(canvas: Canvas, raw: String, left: Float, top: Float, w: Float, h: Float) {
        // Digits and other plain text keep the system font; only emoji become line drawings.
        val line = Pictures.lineArt && raw.any { it.code > 0xFF }
        val text = if (line) Pictures.plain(raw) else raw
        paint.typeface = if (line) Pictures.lineFont(context) else null
        paint.textSize = 100f
        val fm = paint.fontMetrics
        val scale = min(w * 0.92f / paint.measureText(text), h * 0.92f / (fm.descent - fm.ascent))
        paint.textSize = 100f * scale
        val m = paint.fontMetrics
        canvas.drawText(text, left + (w - paint.measureText(text)) / 2, top + h / 2 - (m.ascent + m.descent) / 2, paint)
    }

    /**
     * A number made countable: the digits, and under them [n] things in rows of five (five apples
     * for 5). Past twenty the things become rows of ten dots, which still show how much it is.
     */
    private fun drawCount(canvas: Canvas, digits: String, n: Int, w: Float, h: Float) {
        if (n <= 0) {
            drawFitted(canvas, digits, 0f, 0f, w, h)
            return
        }
        val digitsH = h * if (n <= 5) 0.55f else 0.4f
        drawFitted(canvas, digits, 0f, 0f, w, digitsH)
        val cols = if (n > 20) 10 else min(n, 5)
        val rows = (n + cols - 1) / cols
        val cell = min(w / cols, (h - digitsH) / rows)
        val left = (w - cell * cols) / 2
        val top = digitsH + (h - digitsH - cell * rows) / 2
        val thing = unit
        for (i in 0 until n) {
            val x = left + (i % cols) * cell
            val y = top + (i / cols) * cell
            if (n > 20 || thing.isNullOrEmpty()) canvas.drawCircle(x + cell / 2, y + cell / 2, cell * 0.32f, paint)
            else drawFitted(canvas, thing, x, y, cell, cell)
        }
    }

    /** Black shape centred on ([cx], [cy]) inside a circle of radius [r]: solid, or an outline as line art. */
    private fun drawShape(canvas: Canvas, name: String, cx: Float, cy: Float, r: Float) {
        path.reset()
        when (name) {
            "circle" -> path.addCircle(cx, cy, r, Path.Direction.CW)
            "oval" -> path.addOval(cx - r, cy - r * 0.62f, cx + r, cy + r * 0.62f, Path.Direction.CW)
            "square" -> path.addRect(cx - r * 0.85f, cy - r * 0.85f, cx + r * 0.85f, cy + r * 0.85f, Path.Direction.CW)
            "rectangle" -> path.addRect(cx - r, cy - r * 0.58f, cx + r, cy + r * 0.58f, Path.Direction.CW)
            "triangle" -> polygon(cx, cy + r * 0.12f, r * 1.05f, 3)
            "pentagon" -> polygon(cx, cy + r * 0.05f, r, 5)
            "hexagon" -> polygon(cx, cy, r, 6, startDeg = 0f)
            "star" -> polygon(cx, cy + r * 0.05f, r * 1.05f, 5, inner = 0.4f)
            "diamond" -> points(cx, cy - r, cx + r * 0.68f, cy, cx, cy + r, cx - r * 0.68f, cy)
            "trapezoid" -> points(
                cx - r * 0.55f, cy - r * 0.6f, cx + r * 0.55f, cy - r * 0.6f,
                cx + r, cy + r * 0.6f, cx - r, cy + r * 0.6f,
            )
            "semicircle" -> {
                rect.set(cx - r, cy - r * 0.5f, cx + r, cy + r * 1.5f)
                path.addArc(rect, 180f, 180f)
                path.close()
            }
            "heart" -> {
                path.moveTo(cx, cy + r * 0.95f)
                path.cubicTo(cx - r * 1.75f, cy - r * 0.15f, cx - r * 0.75f, cy - r * 1.35f, cx, cy - r * 0.5f)
                path.cubicTo(cx + r * 0.75f, cy - r * 1.35f, cx + r * 1.75f, cy - r * 0.15f, cx, cy + r * 0.95f)
                path.close()
            }
        }
        if (Pictures.lineArt) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = r * 0.09f
            paint.strokeJoin = Paint.Join.ROUND
        }
        canvas.drawPath(path, paint)
        paint.style = Paint.Style.FILL
    }

    /** Regular polygon, first corner pointing up; with [inner] > 0 it becomes a star. */
    private fun polygon(cx: Float, cy: Float, r: Float, n: Int, startDeg: Float = -90f, inner: Float = 0f) {
        val steps = if (inner > 0) n * 2 else n
        for (i in 0 until steps) {
            val a = Math.toRadians((startDeg + 360.0 * i / steps))
            val rad = if (inner > 0 && i % 2 == 1) r * inner else r
            val x = cx + rad * cos(a).toFloat()
            val y = cy + rad * sin(a).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
    }

    private fun points(vararg xy: Float) {
        path.moveTo(xy[0], xy[1])
        for (i in 2 until xy.size step 2) path.lineTo(xy[i], xy[i + 1])
        path.close()
    }
}
