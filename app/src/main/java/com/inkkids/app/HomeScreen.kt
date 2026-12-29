package com.inkkids.app

import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout

internal fun topBar(screen: Screen, title: String, vararg right: View): LinearLayout {
    val act = screen.act
    val m = Ui.dp(act, 7)
    return Ui.row(act).apply {
        addView(Ui.button(act, "◀ 返回") { act.pop() }, Ui.lp(WRAP_CONTENT, WRAP_CONTENT, margin = m))
        addView(Ui.label(act, title, 34f, bold = true), Ui.lp(0, WRAP_CONTENT, 1f, m))
        for (v in right) addView(v, Ui.lp(WRAP_CONTENT, WRAP_CONTENT, margin = m))
    }
}

/** The start page: one big tile per category, nursery rhymes, and one per kind of story. */
class HomeScreen(act: MainActivity) : Screen(act) {
    override val view: View = Ui.column(act).apply {
        val header = FrameLayout(act).apply {
            addView(Ui.label(act, "点读乐园", 46f, bold = true), FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER))
            addView(
                Ui.button(act, "⚙ 设置") { act.push(SettingsScreen(act)) },
                FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.END or Gravity.CENTER_VERTICAL),
            )
        }
        addView(header, Ui.lp(MATCH_PARENT, WRAP_CONTENT, margin = Ui.dp(act, 10)))
        val tiles = Content.categories.map { cat ->
            tile(cat.icon, cat.shapeIcon, cat.zh, cat.py, cat.en) { act.push(LearnScreen(act, cat)) }
        } + tile("🎵", null, "儿歌", "ér gē", "Songs") { act.push(SongListScreen(act)) } +
            Content.storyTypes.map { t -> tile(t.icon, null, t.zh, t.py, t.en) { act.push(StoryListScreen(act, t)) } }
        addView(Ui.grid(act, 2, (tiles.size + 1) / 2, tiles), Ui.lp(MATCH_PARENT, 0, 1f))
    }

    private fun tile(emoji: String?, shape: String?, zh: String, pinyin: String, en: String, onClick: () -> Unit) =
        Card(act).apply {
            val p = Ui.dp(act, 16)
            setPadding(p, p, p, p)
            pic.emoji = emoji
            pic.shape = shape
            py.text = pinyin
            py.textSize = 20f
            title.text = zh
            title.textSize = 32f
            sub.text = en
            sub.textSize = 19f
            setOnClickListener { onClick() }
        }
}
