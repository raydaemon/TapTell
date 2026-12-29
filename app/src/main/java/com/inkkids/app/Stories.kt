package com.inkkids.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.TextView
import kotlin.math.max

/**
 * The reading-language switch shared by the picture cards and the stories: Chinese (with pinyin) or
 * English, never both at once.
 */
object Lang {
    private const val PREF = "lang"
    const val ZH = 1
    const val EN = 2

    fun get(act: MainActivity) = if (act.prefs.getInt(PREF, ZH) == EN) EN else ZH

    /** Switches to the other language and returns it. */
    fun toggle(act: MainActivity): Int {
        val next = if (get(act) == EN) ZH else EN
        act.prefs.edit().putInt(PREF, next).apply()
        return next
    }
}

/**
 * Chinese text with the pinyin of every character printed right above it, wrapped and centred.
 * A plain pinyin line above a paragraph stops lining up as soon as the paragraph wraps.
 */
class RubyTextView(c: Context) : View(c) {
    private var chars: List<String> = emptyList()
    private var ruby: List<String> = emptyList()
    private var lines: List<IntRange> = emptyList()
    private var cell = FloatArray(0)

    private fun sp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)

    private val base = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = sp(34f)
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = sp(16f)
        textAlign = Paint.Align.CENTER
    }
    private val rubyHeight get() = small.textSize * 1.3f
    private val lineHeight get() = rubyHeight + base.textSize * 1.35f

    /** [pinyin] holds one entry per character of [text]; "" for punctuation. */
    fun set(text: String, pinyin: List<String>) {
        chars = text.map { it.toString() }
        ruby = if (pinyin.size == chars.size) pinyin else List(chars.size) { "" }
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        wrap(w)
        setMeasuredDimension(w, (lines.size * lineHeight + base.textSize * 0.2f).toInt())
    }

    private fun wrap(width: Int) {
        val gap = small.textSize * 0.35f
        cell = FloatArray(chars.size) { max(base.measureText(chars[it]), small.measureText(ruby[it]) + gap) }
        // One character of slack on the right, so closing punctuation can hang instead of starting a line.
        val room = width - base.textSize * 1.2f
        val out = ArrayList<IntRange>()
        var start = 0
        var used = 0f
        for (i in chars.indices) {
            if (i > start && used + cell[i] > room && chars[i] !in NO_LINE_START) {
                out.add(start until i)
                start = i
                used = 0f
            }
            used += cell[i]
        }
        if (start < chars.size) out.add(start until chars.size)
        lines = out
    }

    override fun onDraw(canvas: Canvas) {
        var top = 0f
        for (line in lines) {
            var x = (width - line.sumOf { cell[it].toDouble() }.toFloat()) / 2
            for (i in line) {
                val cx = x + cell[i] / 2
                if (ruby[i].isNotEmpty()) canvas.drawText(ruby[i], cx, top + small.textSize, small)
                canvas.drawText(chars[i], cx, top + rubyHeight + base.textSize, base)
                x += cell[i]
            }
            top += lineHeight
        }
    }

    private companion object {
        val NO_LINE_START = setOf("，", "。", "！", "？", "：", "；", "、", "”", "）")
    }
}

/** The stories of one kind (fables, fairy tales or myths). */
class StoryListScreen(act: MainActivity, private val type: StoryType) : Screen(act) {
    override fun fresh() = StoryListScreen(act, type)

    private val stories = Content.stories.filter { it.type == type.id }
    private val grid = Settings.grid(act)
    private val pager = PagedGrid(act, grid.first, grid.second, stories.size) { i ->
        val story = stories[i]
        Card(act).apply {
            pic.emoji = story.icon
            py.visibility = View.GONE
            title.text = story.zh
            title.textSize = 24f * Settings.captionScale(act)
            sub.text = story.en
            sub.textSize = 15f * Settings.captionScale(act)
            sub.ellipsize = TextUtils.TruncateAt.END
            setOnClickListener { act.push(StoryScreen(act, story)) }
        }
    }

    override val view: View = Ui.column(act).apply {
        addView(topBar(this@StoryListScreen, type.zh), Ui.lp(MATCH_PARENT, WRAP_CONTENT))
        addView(pager.view, Ui.lp(MATCH_PARENT, 0, 1f))
    }

    init {
        pager.rebuild()
    }
}

/**
 * Tells one story page by page: a picture, the text (Chinese with pinyin, or English) and its
 * narration. With auto page turning on, the next page follows when the narration ends.
 */
class StoryScreen(act: MainActivity, private val story: Story) : Screen(act) {
    private val handler = Handler(Looper.getMainLooper())
    private val turn = Runnable { if (index < story.pages.lastIndex) go(index + 1) }
    private var index = 0
    private var lang = Lang.get(act)
    private var auto = act.prefs.getBoolean(PREF_AUTO, true)

    private val pic = PictureView(act)
    private val zh = RubyTextView(act)
    private val en = Ui.label(act, "", 32f)
    private val counter = Ui.label(act, "", 22f)
    private val autoBtn: TextView = Ui.button(act, "") { toggleAuto() }
    private val langBtn: TextView = Ui.button(act, "") { cycleLang() }
    private val prevBtn: TextView = Ui.iconButton(act, R.drawable.ic_chevron_left, "上一页", 26f) { go(index - 1) }
    private val nextBtn: TextView = Ui.iconButton(act, R.drawable.ic_chevron_right, "下一页", 26f, atEnd = true) { go(index + 1) }

    override val view: View = Ui.column(act).apply {
        val m = Ui.dp(act, 7)
        addView(topBar(this@StoryScreen, story.zh, counter, autoBtn, langBtn), Ui.lp(MATCH_PARENT, WRAP_CONTENT))

        val frame = Ui.column(act).apply {
            background = Ui.box(act)
            val p = Ui.dp(act, 24)
            setPadding(p, p, p, p)
            isSoundEffectsEnabled = false
            setOnClickListener { read() } // tap the page to hear it again
            addView(pic, Ui.lp(MATCH_PARENT, 0, 1f))
            addView(zh, Ui.lp(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = Ui.dp(act, 16) })
            addView(en, Ui.lp(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = Ui.dp(act, 12) })
        }
        addView(frame, Ui.lp(MATCH_PARENT, 0, 1f, m))

        val controls = Ui.row(act).apply {
            addView(prevBtn, Ui.lp(0, WRAP_CONTENT, 1f, m))
            addView(Ui.iconButton(act, R.drawable.ic_volume_2, "再读一遍", 26f) { read() }, Ui.lp(0, WRAP_CONTENT, 1f, m))
            addView(nextBtn, Ui.lp(0, WRAP_CONTENT, 1f, m))
        }
        addView(controls, Ui.lp(MATCH_PARENT, WRAP_CONTENT))
    }

    init {
        render()
    }

    override fun onShow() {
        act.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        read()
    }

    override fun onHide() {
        stop()
        act.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onPause() = stop()

    private fun stop() {
        handler.removeCallbacks(turn)
        act.speaker.stop()
    }

    private fun go(to: Int) {
        if (to !in story.pages.indices) return
        index = to
        render()
        read()
    }

    private fun read() {
        handler.removeCallbacks(turn)
        val page = story.pages[index]
        val clips = listOf(if (lang == Lang.EN) page.enClip else page.zhClip)
        act.speaker.play(clips) { if (auto) handler.postDelayed(turn, PAUSE_MS) }
    }

    private fun toggleAuto() {
        auto = !auto
        act.prefs.edit().putBoolean(PREF_AUTO, auto).apply()
        render()
        if (auto && !act.speaker.busy) handler.postDelayed(turn, PAUSE_MS) else if (!auto) handler.removeCallbacks(turn)
    }

    private fun cycleLang() {
        lang = Lang.toggle(act)
        render()
        read()
    }

    private fun render() {
        val page = story.pages[index]
        pic.emoji = page.emoji
        zh.set(page.zh, page.py)
        zh.visibility = if (lang == Lang.EN) View.GONE else View.VISIBLE
        en.text = page.en
        en.visibility = if (lang == Lang.EN) View.VISIBLE else View.GONE
        counter.text = "${index + 1} / ${story.pages.size}"
        prevBtn.visibility = if (index > 0) View.VISIBLE else View.INVISIBLE
        nextBtn.visibility = if (index < story.pages.lastIndex) View.VISIBLE else View.INVISIBLE
        Ui.setIconText(autoBtn, R.drawable.ic_book_open, if (auto) "自动翻页：开" else "自动翻页：关")
        Ui.setInverted(autoBtn, auto)
        Ui.setIconText(langBtn, R.drawable.ic_languages, if (lang == Lang.EN) "English" else "中文")
    }

    private companion object {
        const val PREF_AUTO = "story_auto"
        const val PAUSE_MS = 2500L // time to look at the picture before the page turns
    }
}
