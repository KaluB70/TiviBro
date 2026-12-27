/* TiviBro on this phone itself, beside the TVs it is paired with: what the app's screens need of it (the engine is
   android/tv PhoneEngine, reached through src/tv's PhoneLocal, both only in an APK built with the TV face).  Without
   it [Local.engine] is null, and the app is the companion it always was. */
package app.tivibro.phone.local

import android.app.Activity
import android.widget.FrameLayout
import app.tivibro.phone.BuildConfig
import kotlinx.coroutines.flow.StateFlow

/** [open]: a video is on.  [error]: why it doesn't play, in TiviBro's words. */
data class LocalPlay(val open: Boolean = false, val playing: Boolean = false, val buffering: Boolean = false, val error: String = "")

/** Where the helper on this phone listens for its own TiviBro, and the key for its control routes. */
data class LocalHelper(val port: Int, val ctl: String)

interface LocalEngine {
    val play: StateFlow<LocalPlay>
    /** TiviBro runs behind this activity's screen from now until [stop].  Safe to call again. */
    fun start(a: Activity)
    fun stop(a: Activity)
    /** Null until the helper is up. */
    fun helper(): LocalHelper?
    /** The picture put into a view of the app's, or taken out of it again. */
    fun show(into: FrameLayout)
    fun hide(from: FrameLayout)
    fun stopPlay()
}

object Local {
    /** The app's own TiviBro, or null in the companion-only build. */
    val engine: LocalEngine? by lazy {
        if (!BuildConfig.TV_FACE) null
        else try { Class.forName("app.tivibro.phone.tv.PhoneLocal").getDeclaredConstructor().newInstance() as LocalEngine } catch (e: Exception) { null }
    }
}
