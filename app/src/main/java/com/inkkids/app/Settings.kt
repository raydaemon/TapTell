package com.inkkids.app

import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/** What a parent sets once: how fast the voice speaks, how big the picture cards are, and how bright the front light is. */
object Settings {
    private const val PREF_SPEED = "speech_speed"
    private const val PREF_LIGHT = "brightness"

    /** Playback speeds of the spoken clips; pitch is kept. */
    val SPEEDS = listOf(0.6f to "很慢", 0.8f to "慢", 1.0f to "正常")
    private const val DEFAULT_SPEED = 0.8f // unhurried enough for a toddler

    /** Picture cards per page, as columns x rows. Fewer cards are bigger cards. */
    val PAGE_SIZES = listOf(2 to (1 to 2), 4 to (2 to 2), 8 to (2 to 4), 12 to (3 to 4))
    private const val PREF_PER_PAGE = "cards_per_page"

    fun perPage(act: MainActivity) = act.prefs.getInt(PREF_PER_PAGE, 12).takeIf { n -> PAGE_SIZES.any { it.first == n } } ?: 12

    fun setPerPage(act: MainActivity, n: Int) = act.prefs.edit().putInt(PREF_PER_PAGE, n).apply()

    /** Columns and rows of the picture card grid. */
    fun grid(act: MainActivity): Pair<Int, Int> = PAGE_SIZES.first { it.first == perPage(act) }.second

    /** Front light steps; [FOLLOW_SYSTEM] leaves the tablet's own setting alone. */
    const val LIGHT_STEPS = 10
    const val FOLLOW_SYSTEM = -1

    fun speed(act: MainActivity) = act.prefs.getFloat(PREF_SPEED, DEFAULT_SPEED)

    fun setSpeed(act: MainActivity, speed: Float) = act.prefs.edit().putFloat(PREF_SPEED, speed).apply()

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
    private val speedBtns = Settings.SPEEDS.associate { (speed, name) -> speed to Ui.button(act, name, 28f) { pickSpeed(speed) } }
    private val sizeBtns = Settings.PAGE_SIZES.associate { (n, _) -> n to Ui.button(act, "$n 个", 28f) { Settings.setPerPage(act, n); render() } }
    private val lightLevel = Ui.label(act, "", 28f)
    private val systemBtn: TextView = Ui.button(act, "跟随系统", 24f) { setLight(Settings.FOLLOW_SYSTEM) }

    override val view: View = Ui.column(act).apply {
        val m = Ui.dp(act, 7)
        addView(topBar(this@SettingsScreen, "设置"), Ui.lp(MATCH_PARENT, WRAP_CONTENT))

        addView(section("语速", "选一个就会读一遍，听听快慢"))
        val speeds = Ui.row(act)
        for (b in speedBtns.values) speeds.addView(b, Ui.lp(0, WRAP_CONTENT, 1f, m))
        addView(speeds, Ui.lp(MATCH_PARENT, WRAP_CONTENT))

        addView(section("图片大小", "识数、识图每页显示几个，越少越大"))
        val sizes = Ui.row(act)
        for (b in sizeBtns.values) sizes.addView(b, Ui.lp(0, WRAP_CONTENT, 1f, m))
        addView(sizes, Ui.lp(MATCH_PARENT, WRAP_CONTENT))

        addView(section("亮度", "只在点读乐园里生效"))
        val light = Ui.row(act).apply {
            gravity = Gravity.CENTER
            addView(Ui.button(act, "－", 28f) { stepLight(-1) }, Ui.lp(WRAP_CONTENT, WRAP_CONTENT, margin = m))
            addView(lightLevel, Ui.lp(0, WRAP_CONTENT, 1f, m))
            addView(Ui.button(act, "＋", 28f) { stepLight(1) }, Ui.lp(WRAP_CONTENT, WRAP_CONTENT, margin = m))
            addView(systemBtn, Ui.lp(WRAP_CONTENT, WRAP_CONTENT, margin = m))
        }
        addView(light, Ui.lp(MATCH_PARENT, WRAP_CONTENT))
        addView(View(act), Ui.lp(MATCH_PARENT, 0, 1f))
    }

    init {
        render()
    }

    override fun onHide() = act.speaker.stop()

    private fun section(title: String, hint: String): LinearLayout = Ui.column(act).apply {
        val p = Ui.dp(act, 7)
        setPadding(p, Ui.dp(act, 40), p, Ui.dp(act, 8))
        addView(Ui.label(act, title, 34f, bold = true).apply { gravity = Gravity.START })
        addView(Ui.label(act, hint, 20f).apply { gravity = Gravity.START })
    }

    private fun pickSpeed(speed: Float) {
        Settings.setSpeed(act, speed)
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
        val speed = Settings.speed(act)
        for ((s, b) in speedBtns) Ui.setInverted(b, s == speed)
        for ((n, b) in sizeBtns) Ui.setInverted(b, n == Settings.perPage(act))
        val level = Settings.light(act)
        lightLevel.text = if (level == Settings.FOLLOW_SYSTEM) "跟随系统" else "■".repeat(level) + "□".repeat(Settings.LIGHT_STEPS - level)
        Ui.setInverted(systemBtn, level == Settings.FOLLOW_SYSTEM)
    }

    private companion object {
        const val SAMPLE = "audio/story_zh/tortoise_hare_1.m4a"
    }
}
