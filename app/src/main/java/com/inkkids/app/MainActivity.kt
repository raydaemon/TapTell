package com.inkkids.app

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.widget.TextView

/** One full-screen page. Screens are swapped inside a single activity so nothing ever animates. */
abstract class Screen(val act: MainActivity) {
    abstract val view: View

    /** The screen became the visible one (first time, or again after the screen above it closed). */
    open fun onShow() {}

    /** The screen stopped being the visible one: release players, stop timers. */
    open fun onHide() {}

    /** The app went to the background while this screen was visible. */
    open fun onPause() {}
}

/** Plays a queue of short clips from assets one after another, at the speech speed from the settings. */
class Speaker(private val ctx: Context, private val speed: () -> Float) {
    private var player: MediaPlayer? = null
    private val queue = ArrayDeque<String>()
    private var onDone: (() -> Unit)? = null

    /** True from [play] until the queue has finished or [stop] was called. */
    var busy = false
        private set

    /** Replaces whatever is playing. [onDone] runs only if the whole queue played to the end. */
    fun play(clips: List<String>, onDone: (() -> Unit)? = null) {
        stop()
        queue.addAll(clips)
        this.onDone = onDone
        busy = true
        next()
    }

    fun stop() {
        queue.clear()
        onDone = null
        busy = false
        player?.release()
        player = null
    }

    private fun next() {
        val clip = queue.removeFirstOrNull()
        if (clip == null) {
            val done = onDone
            onDone = null
            busy = false
            done?.invoke()
            return
        }
        try {
            val mp = MediaPlayer()
            ctx.assets.openFd(clip).use { mp.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            mp.setOnCompletionListener {
                it.release()
                if (player === it) {
                    player = null
                    next()
                }
            }
            mp.prepare()
            val rate = speed()
            if (rate != 1f) mp.playbackParams = mp.playbackParams.setSpeed(rate) // keeps the pitch
            mp.start()
            player = mp
        } catch (e: Exception) {
            Log.w("InkKids", "cannot play $clip", e)
            next()
        }
    }
}

class MainActivity : Activity() {
    lateinit var speaker: Speaker
        private set
    lateinit var prefs: SharedPreferences
        private set

    private lateinit var root: FrameLayout
    private lateinit var audio: AudioManager
    private lateinit var volumeLevel: TextView
    private val stack = ArrayList<Screen>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC
        prefs = getSharedPreferences("inkkids", MODE_PRIVATE)
        speaker = Speaker(this) { Settings.speed(this) }
        Settings.applyLight(this)
        Content.load(this)
        Content.userSongDir(this) // creates the folder so it is there to copy songs into

        audio = getSystemService(AudioManager::class.java)
        root = FrameLayout(this)
        val page = Ui.column(this)
        val pad = Ui.dp(this, 12)
        page.setPadding(pad, pad, pad, pad)
        page.addView(root, Ui.lp(MATCH_PARENT, 0, 1f))
        page.addView(volumeBar(), Ui.lp(MATCH_PARENT, WRAP_CONTENT))
        setContentView(page)
        push(HomeScreen(this))
    }

    /** Always on screen, below every page: a child-proof way to set the volume without the side keys. */
    private fun volumeBar(): View = Ui.row(this).apply {
        gravity = Gravity.CENTER
        val m = Ui.dp(context, 6)
        volumeLevel = Ui.label(context, "", 22f)
        addView(Ui.label(context, "音量", 20f), Ui.lp(WRAP_CONTENT, WRAP_CONTENT, margin = m))
        addView(Ui.button(context, "－", 22f) { changeVolume(AudioManager.ADJUST_LOWER) }, Ui.lp(WRAP_CONTENT, WRAP_CONTENT, margin = m))
        addView(volumeLevel, Ui.lp(WRAP_CONTENT, WRAP_CONTENT, margin = m))
        addView(Ui.button(context, "＋", 22f) { changeVolume(AudioManager.ADJUST_RAISE) }, Ui.lp(WRAP_CONTENT, WRAP_CONTENT, margin = m))
    }

    private fun changeVolume(direction: Int) {
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
        showVolume()
    }

    private fun showVolume() {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val now = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        volumeLevel.text = "■".repeat(now) + "□".repeat(max - now)
    }

    override fun onResume() {
        super.onResume()
        showVolume()
    }

    /** Keeps the bar in step with the hardware volume keys. */
    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) root.postDelayed({ showVolume() }, 150)
        return super.onKeyUp(keyCode, event)
    }

    fun push(screen: Screen) {
        stack.lastOrNull()?.onHide()
        stack.add(screen)
        show()
    }

    fun pop() {
        if (stack.size <= 1) {
            finish()
            return
        }
        stack.removeAt(stack.lastIndex).onHide()
        show()
    }

    private fun show() {
        val top = stack.last()
        root.removeAllViews()
        root.addView(top.view)
        top.onShow()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = pop()

    override fun onPause() {
        super.onPause()
        speaker.stop()
        stack.lastOrNull()?.onPause()
    }

    override fun onDestroy() {
        stack.lastOrNull()?.onHide()
        speaker.stop()
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        // Hide only the status bar; the navigation bar stays so there is always a way out.
        window.insetsController?.let {
            it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            it.hide(WindowInsets.Type.statusBars())
        }
    }
}
