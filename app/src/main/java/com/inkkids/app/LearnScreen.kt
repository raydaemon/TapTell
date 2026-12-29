package com.inkkids.app

import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.TextView

/**
 * A category as a paged grid of pictures.
 *  - 点读: tap a picture to hear its name, in the one language chosen with the switch.
 *  - 找一找: the app asks for one of the pictures on the page and the child taps it.
 */
class LearnScreen(act: MainActivity, private val cat: Category) : Screen(act) {
    private var quiz = false
    private var lang = Lang.get(act)
    private var selected: Card? = null
    private var target: Item? = null
    private val found = HashSet<String>()
    private var stars = 0

    private val langBtn: TextView = Ui.button(act, "") { cycleLang() }
    private val modeBtn: TextView = Ui.button(act, "") { toggleQuiz() }
    private val quizBtn: TextView = Ui.button(act, "", 24f) { target?.let { act.speaker.play(findClips(it)) } }
    private val grid = Settings.grid(act)
    private val pager = PagedGrid(act, grid.first, grid.second, cat.items.size) { makeCard(cat.items[it]) }

    override val view: View = Ui.column(act).apply {
        addView(topBar(this@LearnScreen, cat.zh, langBtn, modeBtn), Ui.lp(MATCH_PARENT, WRAP_CONTENT))
        addView(pager.view, Ui.lp(MATCH_PARENT, 0, 1f))
    }

    init {
        pager.onPage = {
            selected = null
            found.clear()
            if (quiz) nextTarget() else act.speaker.stop()
        }
        refresh()
    }

    override fun onHide() = act.speaker.stop()

    override fun fresh() = LearnScreen(act, cat)

    private fun refresh() {
        Ui.setIconText(langBtn, R.drawable.ic_languages, if (lang == Lang.EN) "English" else "中文")
        if (quiz) Ui.setIconText(modeBtn, R.drawable.ic_search, "找一找") else Ui.setIconText(modeBtn, R.drawable.ic_pointer, "点读")
        Ui.setInverted(modeBtn, quiz)
        Ui.setIconText(quizBtn, R.drawable.ic_volume_2, "再听一遍    ★ $stars")
        pager.center.removeAllViews()
        pager.center.addView(if (quiz) quizBtn else pager.indicator)
        selected = null
        pager.rebuild()
    }

    private fun makeCard(item: Item) = Card(act).apply {
        pic.emoji = item.emoji
        pic.shape = item.shape
        pic.count = item.count
        pic.unit = item.unit
        val scale = Settings.captionScale(act)
        py.textSize = 19f * scale
        title.textSize = 28f * scale
        py.text = item.py
        py.visibility = if (lang == Lang.EN) View.GONE else View.VISIBLE
        title.text = if (lang == Lang.EN) item.en else item.zh
        sub.visibility = View.GONE // one language at a time: Chinese with pinyin, or English
        if (quiz) showCaption(this, item.id in found)
        highlight(quiz && item.id in found)
        setOnClickListener { onTap(item, this) }
    }

    /** In the quiz the names stay hidden until found: the child goes by the sound alone. */
    private fun showCaption(card: Card, show: Boolean) {
        val v = if (show) View.VISIBLE else View.INVISIBLE
        card.title.visibility = v
        if (lang != Lang.EN) card.py.visibility = v
    }

    private fun onTap(item: Item, card: Card) {
        if (!quiz) {
            selected?.highlight(false)
            card.highlight(true)
            selected = card
            act.speaker.play(nameClips(item))
            return
        }
        val want = target ?: return // praise is still playing
        if (item.id == want.id) {
            target = null
            found.add(item.id)
            stars++
            Ui.setIconText(quizBtn, R.drawable.ic_volume_2, "再听一遍    ★ $stars")
            card.highlight(true)
            showCaption(card, true)
            act.speaker.play(listOf(fx("right${(1..3).random()}")) + nameClips(item)) { nextTarget() }
        } else {
            act.speaker.play(listOf(fx("wrong")) + findClips(want))
        }
    }

    private fun nextTarget() {
        val onPage = pager.range().map { cat.items[it] }
        var left = onPage.filter { it.id !in found }
        if (left.isEmpty()) { // whole page found: start it over
            found.clear()
            pager.rebuild()
            left = onPage
        }
        val next = left.random()
        target = next
        act.speaker.play(findClips(next))
    }

    private fun toggleQuiz() {
        quiz = !quiz
        found.clear()
        target = null
        act.speaker.stop()
        refresh()
        if (quiz) nextTarget()
    }

    private fun cycleLang() {
        lang = Lang.toggle(act)
        refresh()
        target?.let { act.speaker.play(findClips(it)) }
    }

    private fun perLang(zh: String, en: String) = listOf(if (lang == Lang.EN) en else zh)

    private fun nameClips(item: Item) = perLang("audio/zh/${item.id}.m4a", "audio/en/${item.id}.m4a")
    private fun findClips(item: Item) = perLang("audio/find_zh/${item.id}.m4a", "audio/find_en/${item.id}.m4a")
    private fun fx(name: String) = if (lang == Lang.EN) "audio/fx_en/$name.m4a" else "audio/fx_zh/$name.m4a"

}
