package com.inkkids.app

import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/** What a parent sets once: speech speed, card size, picture style and front-light brightness. Volume lives on the same page. */
object Settings {
    private const val PREF_SPEED = "speech_speed_level"
    private const val PREF_LIGHT = "brightness"

    /** Playback speeds of the spoken clips; pitch is kept. */
    /** 0.1x to 4x: three very slow steps, then quarters. */
    private val SPEEDS: List<Float> = listOf(0.1f, 0.2f) + (1..16).map { it / 4f }
    val SPEED_STEPS = SPEEDS.lastIndex
    private val DEFAULT_STEP = SPEEDS.indexOf(0.75f) // unhurried enough for a toddler

    /** Cards per page, as columns x rows. Fewer cards are bigger cards. */
    val PAGE_SIZES = listOf(2 to (1 to 2), 4 to (2 to 2), 8 to (2 to 4), 12 to (3 to 4))
    private const val PREF_PER_PAGE = "cards_per_page"

    fun perPage(act: MainActivity) = act.prefs.getInt(PREF_PER_PAGE, 12).takeIf { n -> PAGE_SIZES.any { it.first == n } } ?: 12

    fun setPerPage(act: MainActivity, n: Int) = act.prefs.edit().putInt(PREF_PER_PAGE, n).apply()

    private const val PREF_LINE_ART = "line_art"

    /** Pictures as pure black line drawings instead of colour emoji and solid shapes. */
    fun lineArt(act: MainActivity) = act.prefs.getBoolean(PREF_LINE_ART, false)

    fun setLineArt(act: MainActivity, on: Boolean) {
        act.prefs.edit().putBoolean(PREF_LINE_ART, on).apply()
        Pictures.lineArt = on
    }

    /** How much bigger the captions get on the bigger cards of a smaller grid. */
    fun captionScale(act: MainActivity) = when (perPage(act)) { 2 -> 2.0f; 4 -> 1.6f; 8 -> 1.3f; else -> 1f }

    /** Columns and rows of every card grid: home, picture cards, song list, story lists. */
    fun grid(act: MainActivity): Pair<Int, Int> = PAGE_SIZES.first { it.first == perPage(act) }.second

    /** Front light steps; [FOLLOW_SYSTEM] leaves the tablet's own setting alone. */
    const val LIGHT_STEPS = 10
    const val FOLLOW_SYSTEM = -1

    /** Speed as a step from 0 (slowest) to [SPEED_STEPS]. */
    fun speedStep(act: MainActivity) = act.prefs.getInt(PREF_SPEED, DEFAULT_STEP).coerceIn(0, SPEED_STEPS)

    fun speed(act: MainActivity) = SPEEDS[speedStep(act)]

    fun setSpeed(act: MainActivity, step: Int) = act.prefs.edit().putInt(PREF_SPEED, step.coerceIn(0, SPEED_STEPS)).apply()

    fun light(act: MainActivity) = act.prefs.getInt(PREF_LIGHT, FOLLOW_SYSTEM)

    fun setLight(act: MainActivity, level: Int) {
        act.prefs.edit().putInt(PREF_LIGHT, level).apply()
        applyLight(act)
    }

    /** Brightness is set on the app's own window, so it needs no permission and ends with the app. */
    fun applyLight(act: MainActivity) {
        val level = light(act)
        act.window.attributes = act.window.attributes.apply {
            screenBrightness = if (level == FOLLOW_SYSTEM) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            else level.toFloat() / LIGHT_STEPS
        }
    }
}

class SettingsScreen(act: MainActivity) : Screen(act) {
    private val speedLevel = Ui.label(act, "", 22f)
    private val sizeBtns = Settings.PAGE_SIZES.associate { (n, _) -> n to Ui.button(act, "$n 个", 28f) { Settings.setPerPage(act, n); render() } }
    /** Picture style: the emoji as they are (greys on e-ink), or pure black line drawings. */
    private val styleBtns = listOf(false to "灰度画", true to "线条画").map { (line, name) ->
        line to Ui.button(act, name, 28f) { Settings.setLineArt(act, line); render() }
    }
    private val lightLevel = Ui.label(act, "", 28f)
    private val volumeLevel = Ui.label(act, "", 28f)
    private val systemBtn: TextView = Ui.button(act, "跟随系统", 24f) { setLight(Settings.FOLLOW_SYSTEM) }

    override val view: View = Ui.column(act).apply {
        val m = Ui.dp(act, 7)
        addView(topBar(this@SettingsScreen, "设置"), Ui.lp(MATCH_PARENT, WRAP_CONTENT))

        addView(section(R.drawable.ic_volume_2, "音量", "也可以按机身的音量键"))
        val volume = Ui.row(act).apply {
            gravity = Gravity.CENTER
            addView(Ui.iconButton(act, R.drawable.ic_minus, sp = 28f) { stepVolume(false) }, Ui.lp(WRAP_CONTENT, WRAP_CONTENT, margin = m))
            addView(volumeLevel, Ui.lp(0, WRAP_CONTENT, 1f, m))
            addView(Ui.iconButton(act, R.drawable.ic_plus, sp = 28f) { stepVolume(true) }, Ui.lp(WRAP_CONTENT, WRAP_CONTENT, margin = m))
        }
        addView(volume, Ui.lp(MATCH_PARENT, WRAP_CONTENT))

        addView(section(R.drawable.ic_gauge, "语速", "每按一下会读一遍，听听快慢"))
        val speeds = Ui.row(act).apply {
            gravity = Gravity.CENTER
            addView(Ui.iconButton(act, R.drawable.ic_minus, sp = 28f) { stepSpeed(-1) }, Ui.lp(WRAP_CONTENT, WRAP_CONTENT, margin = m))
            addView(speedLevel, Ui.lp(0, WRAP_CONTENT, 1f, m))
            addView(Ui.iconButton(act, R.drawable.ic_plus, sp = 28f) { stepSpeed(1) }, Ui.lp(WRAP_CONTENT, WRAP_CONTENT, margin = m))
        }
        addView(speeds, Ui.lp(MATCH_PARENT, WRAP_CONTENT))

        addView(section(R.drawable.ic_layout_grid, "图片", "每页显示几个方块，越少越大；画法选灰度画或纯黑的线条画"))
        val sizes = Ui.row(act)
        for (b in sizeBtns.values) sizes.addView(b, Ui.lp(0, WRAP_CONTENT, 1f, m))
        addView(sizes, Ui.lp(MATCH_PARENT, WRAP_CONTENT))
        val styles = Ui.row(act)
        for ((_, b) in styleBtns) styles.addView(b, Ui.lp(0, WRAP_CONTENT, 1f, m))
        addView(styles, Ui.lp(MATCH_PARENT, WRAP_CONTENT))

        addView(section(R.drawable.ic_sun, "亮度", "只在点读乐园里生效"))
        val light = Ui.row(act).apply {
            gravity = Gravity.CENTER
            addView(Ui.iconButton(act, R.drawable.ic_minus, sp = 28f) { stepLight(-1) }, Ui.lp(WRAP_CONTENT, WRAP_CONTENT, margin = m))
            addView(lightLevel, Ui.lp(0, WRAP_CONTENT, 1f, m))
            addView(Ui.iconButton(act, R.drawable.ic_plus, sp = 28f) { stepLight(1) }, Ui.lp(WRAP_CONTENT, WRAP_CONTENT, margin = m))
            addView(systemBtn, Ui.lp(WRAP_CONTENT, WRAP_CONTENT, margin = m))
        }
        addView(light, Ui.lp(MATCH_PARENT, WRAP_CONTENT))
        addView(View(act), Ui.lp(MATCH_PARENT, 0, 1f))
    }

    init {
        render()
    }

    override fun onShow() {
        act.onVolumeKey = { render() }
        render()
    }

    override fun onHide() {
        act.onVolumeKey = null
        act.speaker.stop()
    }

    /** Plays the sample after each step, so the new loudness is heard straight away. */
    private fun stepVolume(up: Boolean) {
        act.changeVolume(up)
        render()
        act.speaker.play(listOf(SAMPLE))
    }

    private fun section(icon: Int, title: String, hint: String): LinearLayout = Ui.column(act).apply {
        val p = Ui.dp(act, 7)
        setPadding(p, Ui.dp(act, 30), p, Ui.dp(act, 8))
        addView(Ui.label(act, "", 34f, bold = true).apply { gravity = Gravity.START; Ui.setIconText(this, icon, title) })
        addView(Ui.label(act, hint, 20f).apply { gravity = Gravity.START })
    }

    /** Moves one step along the speed scale; the sample is replayed at the new speed. */
    private fun stepSpeed(by: Int) {
        Settings.setSpeed(act, Settings.speedStep(act) + by)
        render()
        act.speaker.play(listOf(SAMPLE))
    }

    /** From "follow system" the first press starts in the middle, where either direction is visible. */
    private fun stepLight(by: Int) {
        val now = Settings.light(act)
        setLight(if (now == Settings.FOLLOW_SYSTEM) Settings.LIGHT_STEPS / 2 else (now + by).coerceIn(0, Settings.LIGHT_STEPS))
    }

    private fun setLight(level: Int) {
        Settings.setLight(act, level)
        render()
    }

    private fun render() {
        val step = Settings.speedStep(act)
        speedLevel.text = "■".repeat(step) + "□".repeat(Settings.SPEED_STEPS - step) + "  %.2f 倍".format(Settings.speed(act))
        for ((n, b) in sizeBtns) Ui.setInverted(b, n == Settings.perPage(act))
        for ((line, b) in styleBtns) Ui.setInverted(b, line == Settings.lineArt(act))
        volumeLevel.text = act.volumeText()
        val level = Settings.light(act)
        lightLevel.text = if (level == Settings.FOLLOW_SYSTEM) "跟随系统" else "■".repeat(level) + "□".repeat(Settings.LIGHT_STEPS - level)
        Ui.setInverted(systemBtn, level == Settings.FOLLOW_SYSTEM)
    }

    private companion object {
        const val SAMPLE = "audio/story_zh/tortoise_hare_1.m4a"
    }
}
