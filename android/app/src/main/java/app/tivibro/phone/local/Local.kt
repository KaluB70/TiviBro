/* TiviBro on this phone itself, beside the TVs it is paired with: what the app's screens need of it (the engine is
   android/tv PhoneEngine, reached through src/tv's PhoneLocal, both only in an APK built with the TV face).  Without
   it [Local.engine] is null, and the app is the companion it always was. */
package app.tivibro.phone.local

import android.app.Activity
import android.widget.FrameLayout
import app.tivibro.phone.BuildConfig
import kotlinx.coroutines.flow.StateFlow

/** [open]: a video is on.  [error]: why it doesn't play, in TiviBro's words.  [on]: something is chosen, also between two
 *  tries.  [title], [sub]: the channel and its programme, or the movie.  [audio]: the sound alone.  [askData]: it waits
 *  for a yes to mobile data.  [w], [h]: the picture's size.  [paused]: by the person, not a video that loads. */
data class LocalPlay(val open: Boolean = false, val playing: Boolean = false, val buffering: Boolean = false, val error: String = "",
                     val on: Boolean = false, val title: String = "", val sub: String = "", val live: Boolean = true, val audio: Boolean = false,
                     val askData: Boolean = false, val w: Int = 0, val h: Int = 0, val paused: Boolean = false)

/** Where playback is, in ms: of the file for a movie ([kind] vod), else the clock's (live, catchup).  [floor]: how far back
 *  it goes; [seek]: it can be moved; [skip]: the skip buttons' seconds; [behind]: seconds behind live. */
data class LocalTime(val kind: String, val from: Long, val to: Long, val at: Long, val floor: Long, val now: Long, val seek: Boolean, val skip: Int, val behind: Int)

/** Where the helper on this phone listens for its own TiviBro, and the key for its control routes. */
data class LocalHelper(val port: Int, val ctl: String)

interface LocalEngine {
    val play: StateFlow<LocalPlay>
    val time: StateFlow<LocalTime?>
    /** The subtitle lines on screen now. */
    val captions: StateFlow<String>
    fun skip(sec: Int)
    fun seekTo(t: Long)
    fun live()
    /** TiviBro runs behind this activity's screen from now until [stop].  Safe to call again. */
    fun start(a: Activity)
    fun stop(a: Activity)
    /** The activity is closed for good. */
    fun closed(a: Activity)
    /** Null until the helper is up. */
    fun helper(): LocalHelper?
    /** The picture put into a view of the app's, or taken out of it again. */
    fun show(into: FrameLayout)
    fun hide(from: FrameLayout)
    fun stopPlay()
    /** Once, as the app opens. */
    fun prepare(c: android.content.Context)
    /** Play or pause, as asked. */
    fun go(on: Boolean)
    /** A button of TiviBro's remote. */
    fun press(key: String)
    /** The sound without the picture, also with the app left. */
    fun audio(on: Boolean)
    /** The picture fills the whole screen, cut at its edges, whatever aspect is chosen; and whether the full screen was
     *  last left that way. */
    fun crop(on: Boolean)
    fun cropped(c: android.content.Context): Boolean
    fun keepCropped(c: android.content.Context, on: Boolean)
    /** [f] is asked before a stream opens, and answers with whether it may.  `mine`: the person just pressed Play for it. */
    fun beforeOpen(f: (mine: Boolean, go: (Boolean) -> Unit) -> Unit)
    /** The answer to [LocalPlay.askData]; [always]: not asked again. */
    fun answerData(yes: Boolean, always: Boolean)
    fun dataAlways(c: android.content.Context): Boolean
    fun setDataAlways(c: android.content.Context, on: Boolean)
}

object Local {
    /** The app's own TiviBro, or null in the companion-only build. */
    val engine: LocalEngine? by lazy {
        if (!BuildConfig.TV_FACE) null
        else try { Class.forName("app.tivibro.phone.tv.PhoneLocal").getDeclaredConstructor().newInstance() as LocalEngine } catch (e: Exception) { null }
    }
}
