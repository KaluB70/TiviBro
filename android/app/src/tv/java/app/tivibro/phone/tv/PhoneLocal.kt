package app.tivibro.phone.tv

import android.app.Activity
import android.widget.FrameLayout
import app.tivibro.phone.local.LocalEngine
import app.tivibro.phone.local.LocalHelper
import app.tivibro.phone.local.LocalPlay
import app.tivibro.tv.PhoneEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** TiviBro on this phone (android/tv PhoneEngine) as the app's screens use it (local/Local.kt finds it by name). */
class PhoneLocal : LocalEngine {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    @Volatile private var app: android.content.Context? = null
    override val play: StateFlow<LocalPlay> = PhoneEngine.play.map { LocalPlay(it.open, it.playing, it.buffering, it.error) }
        .stateIn(scope, SharingStarted.Eagerly, LocalPlay())
    override fun start(a: Activity) { app = a.applicationContext; PhoneEngine.start(a) }
    override fun stop(a: Activity) = PhoneEngine.stop(a)
    override fun helper(): LocalHelper? = app?.let { PhoneEngine.helper(it) }?.let { j -> j.optInt("port").takeIf { it > 0 }?.let { LocalHelper(it, j.optString("ctl")) } }
    override fun show(into: FrameLayout) = PhoneEngine.show(into)
    override fun hide(from: FrameLayout) = PhoneEngine.hide(from)
    override fun stopPlay() = PhoneEngine.stopPlay()
}
