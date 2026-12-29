package com.inkkids.app

import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * The settings button. It opens only after five quick taps in a row, so that a small child poking
 * at the screen does not end up in the settings; the first tap says how.
 */
internal fun settingsButton(act: MainActivity, text: String): TextView {
    var taps = 0
    var lastTap = 0L
    return Ui.iconButton(act, R.drawable.ic_settings, text) {
        val now = SystemClock.uptimeMillis()
        taps = if (now - lastTap <= SETTINGS_TAP_GAP_MS) taps + 1 else 1
        lastTap = now
        if (taps >= SETTINGS_TAPS) {
            taps = 0
            act.push(SettingsScreen(act))
        } else if (taps == 1) {
            Toast.makeText(act, "连按 $SETTINGS_TAPS 下打开设置", Toast.LENGTH_SHORT).show()
        }
    }
}

private const val SETTINGS_TAPS = 5
private const val SETTINGS_TAP_GAP_MS = 800L // longest pause between two taps of the run

/** Back button, title, the screen's own buttons, and the settings button at the far right. */
internal fun topBar(screen: Screen, title: String, vararg right: View): LinearLayout {
    val act = screen.act
    val m = Ui.dp(act, 5)
    return Ui.row(act).apply {
        addView(Ui.iconButton(act, R.drawable.ic_chevron_left, "返回") { act.pop() }, Ui.lp(WRAP_CONTENT, WRAP_CONTENT, margin = m))
        val heading = Ui.label(act, title, 34f, bold = true).apply {
            maxLines = 1 // shrinks instead of wrapping when the bar is full of buttons
            setAutoSizeTextTypeUniformWithConfiguration(16, 34, 1, TypedValue.COMPLEX_UNIT_SP)
        }
        addView(heading, Ui.lp(0, WRAP_CONTENT, 1f, m))
        for (v in right) addView(v, Ui.lp(WRAP_CONTENT, WRAP_CONTENT, margin = m))
        if (screen !is SettingsScreen) {
            val gear = settingsButton(act, "")
            gear.minWidth = 0
            addView(gear, Ui.lp(WRAP_CONTENT, WRAP_CONTENT, margin = m))
        }
    }
}

/**
 * The start page: one big tile per category, nursery rhymes, and one per kind of story. It follows
 * the cards-per-page setting like every other grid, so it is rebuilt each time it is shown.
 */
class HomeScreen(act: MainActivity) : Screen(act) {
    private class Entry(val emoji: String?, val shape: String?, val zh: String, val py: String, val en: String, val open: () -> Unit)

    private val entries: List<Entry> = Content.categories.map { cat ->
        Entry(cat.icon, cat.shapeIcon, cat.zh, cat.py, cat.en) { act.push(LearnScreen(act, cat)) }
    } + Entry("🎵", null, "儿歌", "ér gē", "Songs") { act.push(SongListScreen(act)) } +
        Content.storyTypes.map { t -> Entry(t.icon, null, t.zh, t.py, t.en) { act.push(StoryListScreen(act, t)) } } +
        Entry("🎨", null, "涂鸦", "tú yā", "Doodle") { act.push(DrawScreen(act)) }

    private val body = FrameLayout(act)

    override val view: View = Ui.column(act).apply {
        val header = FrameLayout(act).apply {
            addView(Ui.label(act, "点读乐园", 46f, bold = true), FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER))
            addView(
                settingsButton(act, "设置"),
                FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.END or Gravity.CENTER_VERTICAL),
            )
        }
        addView(header, Ui.lp(MATCH_PARENT, WRAP_CONTENT, margin = Ui.dp(act, 10)))
        addView(body, Ui.lp(MATCH_PARENT, 0, 1f))
    }

    override fun onShow() {
        body.removeAllViews()
        if (Settings.perPage(act) >= entries.size) {
            // Everything fits on one page: two columns fill the screen better than the 3 x 4 grid.
            body.addView(Ui.grid(act, 2, (entries.size + 1) / 2, entries.map { tile(it, 1.15f) }))
        } else {
            val (cols, rows) = Settings.grid(act)
            val pager = PagedGrid(act, cols, rows, entries.size) { tile(entries[it], Settings.captionScale(act)) }
            pager.rebuild()
            body.addView(pager.view)
        }
    }

    private fun tile(entry: Entry, scale: Float) = Card(act).apply {
        val p = Ui.dp(act, 16)
        setPadding(p, p, p, p)
        pic.emoji = entry.emoji
        pic.shape = entry.shape
        py.text = entry.py
        py.textSize = 18f * scale
        title.text = entry.zh
        title.textSize = 28f * scale
        sub.text = entry.en
        sub.textSize = 16f * scale
        setOnClickListener { entry.open() }
    }
}
