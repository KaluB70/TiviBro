package app.tivibro.phone.tv

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.widget.FrameLayout
import app.tivibro.phone.local.LocalEngine
import app.tivibro.phone.local.LocalHelper
import app.tivibro.phone.local.LocalPlay
import app.tivibro.phone.local.LocalTime
import app.tivibro.phone.tr
import app.tivibro.tv.HelperService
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
    override val play: StateFlow<LocalPlay> = PhoneEngine.play.map { LocalPlay(it.open, it.playing, it.buffering, it.error, it.on, it.title, it.sub, it.live, it.audio, it.askData, it.w, it.h, it.paused) }
        .stateIn(scope, SharingStarted.Eagerly, LocalPlay())
    override val time: StateFlow<LocalTime?> = PhoneEngine.time.map { t -> t?.let { LocalTime(it.kind, it.from, it.to, it.at, it.floor, it.now, it.seek, it.skip, it.behind) } }
        .stateIn(scope, SharingStarted.Eagerly, null)
    override val captions: StateFlow<String> = PhoneEngine.captions
    override fun skip(sec: Int) = PhoneEngine.skip(sec)
    override fun seekTo(t: Long) = PhoneEngine.seekTo(t)
    override fun live() = PhoneEngine.live()
    override fun start(a: Activity) { app = a.applicationContext; PhoneEngine.start(a) }
    override fun stop(a: Activity) = PhoneEngine.stop(a)
    override fun closed(a: Activity) = PhoneEngine.closed(a)
    override fun helper(): LocalHelper? = app?.let { PhoneEngine.helper(it) }?.let { j -> j.optInt("port").takeIf { it > 0 }?.let { LocalHelper(it, j.optString("ctl")) } }
    override fun show(into: FrameLayout) = PhoneEngine.show(into)
    override fun hide(from: FrameLayout) = PhoneEngine.hide(from)
    override fun stopPlay() = PhoneEngine.stopPlay()
    /* The box's own screen is no use on a phone, and it answers tivibro: links too, so Android asked which of the two
       should open a pairing link. */
    override fun prepare(c: Context) {
        PhoneEngine.words = { tr(it) }
        if (!HelperService.onPhone(c)) return
        runCatching { c.packageManager.setComponentEnabledSetting(ComponentName(c, "app.tivibro.tv.TvActivity"), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP) }
    }
    override fun go(on: Boolean) = PhoneEngine.go(on)
    override fun press(key: String) = PhoneEngine.press(key)
    override fun audio(on: Boolean) = PhoneEngine.audio(on)
    override fun crop(on: Boolean) = PhoneEngine.crop(on)
    override fun cropped(c: Context) = PhoneEngine.cropped(c)
    override fun keepCropped(c: Context, on: Boolean) = PhoneEngine.keepCropped(c, on)
    override fun beforeOpen(f: (mine: Boolean, go: (Boolean) -> Unit) -> Unit) { PhoneEngine.beforeOpen = f }
    override fun answerData(yes: Boolean, always: Boolean) = PhoneEngine.answerData(yes, always)
    override fun dataAlways(c: Context) = PhoneEngine.dataAlways(c)
    override fun setDataAlways(c: Context, on: Boolean) = PhoneEngine.setDataAlways(c, on)
}
