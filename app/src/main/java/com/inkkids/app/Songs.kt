package com.inkkids.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import java.io.File
import kotlin.math.max

/** All songs: the bundled ones, then the user's own. */
class SongListScreen(act: MainActivity) : Screen(act) {
    override fun fresh() = SongListScreen(act)

    private val songs = Content.songs(act)
    private val grid = Settings.grid(act)
    private val pager = PagedGrid(act, grid.first, grid.second, songs.size) { i ->
        val song = songs[i]
        Card(act).apply {
            pic.emoji = song.icon
            py.visibility = View.GONE
            title.text = song.title
            title.textSize = 24f * Settings.captionScale(act)
            sub.text = song.subtitle
            sub.textSize = 15f * Settings.captionScale(act)
            sub.ellipsize = android.text.TextUtils.TruncateAt.END
            sub.visibility = if (song.subtitle.isEmpty()) View.GONE else View.VISIBLE
            setOnClickListener { act.push(SongPlayScreen(act, song)) }
        }
    }

    override val view: View = Ui.column(act).apply {
        addView(topBar(this@SongListScreen, "儿歌"), Ui.lp(MATCH_PARENT, WRAP_CONTENT))
        addView(pager.view, Ui.lp(MATCH_PARENT, 0, 1f))
        val dir = Content.userSongDir(act)?.path ?: ""
        addView(
            Ui.label(act, "添加自己的儿歌：把「歌名」文件夹（一个音频 + 若干图片）放到\n$dir", 14f),
            Ui.lp(MATCH_PARENT, WRAP_CONTENT, margin = Ui.dp(act, 6)),
        )
    }

    init {
        pager.rebuild()
    }
}

/**
 * Plays one song on repeat while its pictures change every 5, 10 or 20 seconds. Three modes, never
 * mixed: music only, or each new picture's lyric line read aloud over the (turned down) music in
 * Chinese, or in English.
 */
class SongPlayScreen(act: MainActivity, private val song: Song) : Screen(act) {
    private val handler = Handler(Looper.getMainLooper())
    private val tick: Runnable = object : Runnable {
        override fun run() {
            // Let a lyric line finish before moving on, even if it runs past the interval.
            if (act.speaker.busy) handler.postDelayed(this, 400) else step(1)
        }
    }
    private var player: MediaPlayer? = null
    private var playing = false
    private var index = 0
    private var seconds = act.prefs.getInt(PREF_SECONDS, 10)
    private var mode = act.prefs.getInt(PREF_MODE, MODE_ZH)

    private val pic = PictureView(act)
    private val lyricPy = Ui.label(act, "", 26f)
    private val lyric = Ui.label(act, "", 40f, bold = true)
    private val lyricEn = Ui.label(act, "", 26f)
    private val counter = Ui.label(act, "", 22f)
    private val playBtn: TextView = Ui.button(act, "", 26f) { if (playing) pause() else play() }
    private val modeBtns = listOf(MODE_MUSIC to "纯音乐", MODE_ZH to "中文+音乐", MODE_EN to "英文+音乐")
        .associate { (m, name) -> m to Ui.button(act, name) { setMode(m) } }
    private val secondsBtns = CHOICES.associateWith { s -> Ui.button(act, "$s 秒", 24f) { setSeconds(s) } }

    override val view: View = Ui.column(act).apply {
        val m = Ui.dp(act, 7)
        addView(topBar(this@SongPlayScreen, song.title, counter, *modeBtns.values.toTypedArray()), Ui.lp(MATCH_PARENT, WRAP_CONTENT))

        val frame = Ui.column(act).apply {
            background = Ui.box(act)
            val p = Ui.dp(act, 24)
            setPadding(p, p, p, p)
            isSoundEffectsEnabled = false
            setOnClickListener { speak(force = true) } // tap the picture to hear the line again
            addView(pic, Ui.lp(MATCH_PARENT, 0, 1f))
            addView(lyricPy, Ui.lp(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = Ui.dp(act, 16) })
            addView(lyric, Ui.lp(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = Ui.dp(act, 6) })
            addView(lyricEn, Ui.lp(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = Ui.dp(act, 10) })
        }
        addView(frame, Ui.lp(MATCH_PARENT, 0, 1f, m))

        val controls = Ui.row(act).apply {
            addView(Ui.iconButton(act, R.drawable.ic_chevron_left, "上一张", 26f) { step(-1) }, Ui.lp(0, WRAP_CONTENT, 1f, m))
            addView(playBtn, Ui.lp(0, WRAP_CONTENT, 1f, m))
            addView(Ui.iconButton(act, R.drawable.ic_chevron_right, "下一张", 26f, atEnd = true) { step(1) }, Ui.lp(0, WRAP_CONTENT, 1f, m))
        }
        addView(controls, Ui.lp(MATCH_PARENT, WRAP_CONTENT))

        val every = Ui.row(act).apply {
            addView(Ui.label(act, "换图间隔", 24f), Ui.lp(0, WRAP_CONTENT, 1f, m))
            for (b in secondsBtns.values) addView(b, Ui.lp(0, WRAP_CONTENT, 1f, m))
        }
        addView(every, Ui.lp(MATCH_PARENT, WRAP_CONTENT))
    }

    init {
        if (seconds !in CHOICES) seconds = 10
        render()
        markSeconds()
        Ui.setIconText(playBtn, R.drawable.ic_play, "播放")
        // The user's own songs have no lyric lines to read or translate: nothing to choose.
        if (song.scenes.none { it.clips.isNotEmpty() }) for (b in modeBtns.values) b.visibility = View.GONE
    }

    override fun onShow() {
        openPlayer()
        play()
    }

    override fun onHide() {
        pause()
        player?.release()
        player = null
        pic.bitmap = null
    }

    override fun onPause() = pause()

    private fun openPlayer() {
        if (player != null) return
        try {
            val mp = MediaPlayer()
            if (song.asset != null) {
                act.assets.openFd(song.asset).use { mp.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            } else {
                mp.setDataSource(song.file!!.path)
            }
            mp.isLooping = true
            mp.prepare()
            player = mp
        } catch (e: Exception) {
            Log.w("InkKids", "cannot open ${song.title}", e)
            Toast.makeText(act, "这首歌的音频无法播放", Toast.LENGTH_LONG).show()
        }
    }

    private fun play() {
        playing = true
        player?.start()
        Ui.setIconText(playBtn, R.drawable.ic_pause, "暂停")
        act.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        speak()
        schedule()
    }

    private fun pause() {
        playing = false
        hush()
        player?.let { if (it.isPlaying) it.pause() }
        Ui.setIconText(playBtn, R.drawable.ic_play, "播放")
        act.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        handler.removeCallbacks(tick)
    }

    /** (Re)starts the countdown to the next picture; pictures only advance while playing. */
    private fun schedule() {
        handler.removeCallbacks(tick)
        if (playing && song.scenes.size > 1) handler.postDelayed(tick, seconds * 1000L)
    }

    private fun step(by: Int) {
        val n = song.scenes.size
        index = ((index + by) % n + n) % n
        render()
        speak()
        schedule()
    }

    /** Reads the current lyric line over the music, which is turned down meanwhile. */
    private fun speak(force: Boolean = false) {
        val clips = song.scenes[index].clips
        if (clips.isEmpty() || mode == MODE_MUSIC || !(force || playing)) return
        player?.setVolume(DUCKED, DUCKED)
        act.speaker.play(listOf(clips[if (mode == MODE_EN) 1 else 0])) { player?.setVolume(1f, 1f) }
    }

    private fun hush() {
        act.speaker.stop()
        player?.setVolume(1f, 1f)
    }

    private fun setMode(m: Int) {
        mode = m
        act.prefs.edit().putInt(PREF_MODE, m).apply()
        hush()
        render()
        speak()
    }

    private fun setSeconds(s: Int) {
        seconds = s
        act.prefs.edit().putInt(PREF_SECONDS, s).apply()
        markSeconds()
        schedule()
    }

    private fun markSeconds() {
        for ((s, b) in secondsBtns) Ui.setInverted(b, s == seconds)
    }

    private fun render() {
        val scene = song.scenes[index]
        pic.bitmap = scene.image?.let { decode(it) }
        pic.emoji = if (scene.image == null) scene.emoji else null
        // English mode shows only the English line; the other two show Chinese with pinyin.
        val english = mode == MODE_EN && scene.en.isNotEmpty()
        for ((label, text) in listOf(lyricPy to scene.py, lyric to scene.text, lyricEn to scene.en)) {
            label.text = text
            label.visibility = if (text.isEmpty() || english != (label === lyricEn)) View.GONE else View.VISIBLE
        }
        lyricEn.textSize = 36f
        for ((m, b) in modeBtns) Ui.setInverted(b, m == mode)
        counter.text = "${index + 1} / ${song.scenes.size}"
    }

    /** Decodes a user picture at roughly screen resolution, whatever its original size. */
    private fun decode(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val longest = max(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (longest / (sample * 2) >= 1400) sample *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private companion object {
        const val PREF_SECONDS = "seconds"
        const val PREF_MODE = "song_mode"
        const val MODE_MUSIC = 0
        const val MODE_ZH = 1
        const val MODE_EN = 2
        const val DUCKED = 0.15f
        val CHOICES = listOf(5, 10, 20)
    }
}
