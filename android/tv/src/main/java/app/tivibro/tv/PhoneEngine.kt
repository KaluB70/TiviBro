package app.tivibro.tv

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Color
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.webkit.WebViewAssetLoader
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/** What the phone's player does now: [open] a video is on, [error] what TiviBro says when it doesn't play, [on] a channel
 *  or movie is chosen (also between two tries), [title] and [sub] its names, [audio] the sound alone, [askData] waiting
 *  for a yes to mobile data, [w] and [h] the picture's size, [paused] by the person (not a video that loads). */
data class PhonePlay(val open: Boolean = false, val playing: Boolean = false, val buffering: Boolean = false, val error: String = "",
                     val on: Boolean = false, val title: String = "", val sub: String = "", val live: Boolean = true, val audio: Boolean = false,
                     val askData: Boolean = false, val w: Int = 0, val h: Int = 0, val paused: Boolean = false)

/** Where playback is (views.js phoneTime), in ms: of the file for a movie ([kind] vod), else the clock's (live, catchup). */
data class PhoneTime(val kind: String, val from: Long, val to: Long, val at: Long, val floor: Long, val now: Long, val seek: Boolean, val skip: Int, val behind: Int)

/**
 * TiviBro itself on a phone, for the phone app's own screens (the phone app is then both the remote for a TV and a
 * player).  The TV page (app/) runs in a WebView behind the phone app's screen, never seen or touched, with the network
 * helper beside it (HelperService).  The phone app talks to it as it talks to a TV (service/companion.js, on 127.0.0.1),
 * and shows the picture (BoxPlayer) wherever it likes: [show].
 *
 * The WebView is one for the whole app and moves to the activity on screen ([start]).  While it is in a visible window
 * the page runs at full speed.  When the app is left ([stop]) one of two things happens:
 *   - the sound goes on: Audio only is on, or the screen was locked.  The page must not notice (Android would hide it,
 *     and it would close the stream), so it is kept as if in view, and only the picture's decoding stops.
 *   - otherwise the page is hidden: it closes the stream and opens it again on return, as on a TV (app.js wentHidden).
 * After [IDLE] away with nothing playing the page and the helper end, so nothing is left running in the phone.
 * PhonePlayService holds the notification and the lock screen's buttons while something is on.
 * Everything here runs on the main thread.
 */
object PhoneEngine {
    private const val TAG = "TiviBroPhone"
    private const val PAGE = "https://appassets.androidplatform.net/web/index.html"
    // The page's own 1920x1080 at half size: nobody sees it, so it needn't be drawn sharp.
    private const val W = 960
    private const val H = 540
    private const val IDLE = 10 * 60_000L
    private const val PREFS = "tivibro-phone"

    private val main = Handler(Looper.getMainLooper())
    @SuppressLint("StaticFieldLeak")          // made with the application's context
    private var web: WebView? = null
    @SuppressLint("StaticFieldLeak")
    private var stage: FrameLayout? = null
    private var box: BoxPlayer? = null
    private var activity: Activity? = null
    private var bound = false
    private var awake = false
    private var error = ""
    private var about = JSONObject()          // what the page says is on (phone.js brief), read every second
    private var audioOnly = false
    private var away = false                  // the app is left and the sound goes on
    private val _play = MutableStateFlow(PhonePlay())
    val play: StateFlow<PhonePlay> = _play
    private val _time = MutableStateFlow<PhoneTime?>(null)
    /** Apart from [play], as it changes every second. */
    val time: StateFlow<PhoneTime?> = _time
    private val _captions = MutableStateFlow("")
    /** The subtitle lines on screen now. */
    val captions: StateFlow<String> = _captions

    /** The helper's { port, ctl, key } once it listens, else null.  Any thread. */
    fun helper(c: Context): JSONObject? = try {
        HelperService.readyFile(c).takeIf { it.exists() }?.let { JSONObject(it.readText()) }
    } catch (e: Exception) { null }

    private val link = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {}
        override fun onServiceDisconnected(name: ComponentName?) {
            Log.w(TAG, "the helper ended")
            main.postDelayed({ revive() }, 1000)
        }
    }

    /** TiviBro runs for this activity, from its onStart (or later) until [stop].  Safe to call again. */
    fun start(a: Activity) {
        if (activity !== a) { activity?.let { stop(it) }; activity = a }
        val app = a.applicationContext
        main.removeCallbacks(idle)
        val was = away; away = false
        web?.onResume()
        if (was) box?.video(!audioOnly)
        if (!bound) {
            val gone = web != null && !HelperService.alive(app)
            begin(app)
            bound = try { app.bindService(Intent(app, HelperService::class.java), link, Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT) } catch (e: Exception) { false }
            // Android ended the helper while the app was away: the page starts again with the new one.
            if (gone) web?.reload()
        }
        if (web == null) make(app)
        attach(a)
        keepAwake(awake)
        watchNet(app)
        main.removeCallbacks(look); main.post(look)
    }

    /** The activity is left (onStop) or gone: the sound goes on, or the page is hidden and the helper let go. */
    fun stop(a: Activity) {
        if (activity !== a) return
        val app = a.applicationContext
        val awake0 = (app.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager).isInteractive
        away = _play.value.on && (audioOnly || !awake0)
        if (away) { box?.video(false); Log.i(TAG, "left: the sound goes on") }
        else letGo(app)
        // The page stays in this window until the activity closes ([closed]) or another shows it: taken out it counts as
        // hidden whatever is said, and neither the sound nor Play on the notification ([wake]) would work.
        a.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        activity = null
    }

    private fun detach() { (web?.parent as? ViewGroup)?.let { host -> host.removeView(web); (host.parent as? ViewGroup)?.removeView(host) } }
    /** The activity is closed for good (onDestroy; swiped away): what played with the app left ends with it. */
    fun closed(a: Activity) {
        if (activity != null && activity !== a) return
        if (((web?.parent as? View)?.parent as? View)?.context !== a && activity !== a) return
        if (!a.isChangingConfigurations) {
            stopPlay()
            // Nothing is on any more, also for the notification: its Play has no page to wake.
            about = JSONObject(); box?.stop(); tell()
            if (away) letGo(a.applicationContext)
        }
        detach(); activity = null
    }

    // Nothing plays behind other apps: the page hidden, the helper no longer held, and both ended after a while.
    private fun letGo(app: Context) {
        away = false; cleared = false
        main.removeCallbacks(look)
        web?.onPause()
        if (bound) { try { app.unbindService(link) } catch (e: Exception) {}; bound = false }
        main.removeCallbacks(idle); // (A test doesn't wait ten minutes: adb shell setprop log.tag.TiviBroIdle VERBOSE.)
        main.postDelayed(idle, if (Log.isLoggable("TiviBroIdle", Log.VERBOSE)) 15_000L else IDLE)
    }
    private val idle = Runnable {
        val app = web?.context ?: return@Runnable
        if (activity != null || (away && (_play.value.playing || _play.value.buffering))) return@Runnable
        Log.i(TAG, "not used for a while: ended")
        away = false
        main.removeCallbacks(look)
        dropPage()
        if (bound) { try { app.unbindService(link) } catch (e: Exception) {}; bound = false }
        HelperService.end(app)
    }

    /* ---------- the sound alone ---------- */

    /** Plays the sound without the picture, also with the app left; off brings the picture back. */
    fun audio(on: Boolean) { audioOnly = on; if (!away) box?.video(!on); tell() }

    /** A button of TiviBro's remote, from the notification, the lock screen or headphones. */
    fun press(key: String) {
        if (activity == null && !away && web != null) wake()
        val k = JSONObject.quote(key)
        web?.evaluateJavascript(if (key == "last") "window.Views&&Views.runAction('last','player')" else "window.UI&&UI.press($k)", null)
        look(400)
    }

    private var crop = false
    /** The full screen's picture cut to fill it (BoxPlayer.crop), and that choice kept for the next time. */
    fun crop(on: Boolean) { crop = on; box?.crop(on) }
    fun cropped(c: Context): Boolean = prefs(c).getBoolean("crop", false)
    fun keepCropped(c: Context, on: Boolean) = prefs(c).edit().putBoolean("crop", on).apply()

    private var asked: Boolean? = null        // play or pause just asked for, shown until the page says the same
    private val forget = Runnable { asked = null; tell() }
    /** Play or pause, as asked: never the other way round, however often it is tapped or while the video loads. */
    fun go(on: Boolean) {
        asked = on; main.removeCallbacks(forget); main.postDelayed(forget, 3000); tell()
        // Play on the notification of a channel paused before the app was left: the page wakes, and goes on by itself.
        if (activity == null && !away && web != null) { if (on) { wanted = true; wake() }; return }
        web?.evaluateJavascript("window.Views&&Views.phonePlay($on)", null)
        look(50)
    }

    // The sound again with the app left: the page as if in view, the helper held.
    private fun wake() {
        val app = web?.context ?: return
        away = true
        main.removeCallbacks(idle)
        val gone = !HelperService.alive(app)
        begin(app)
        if (!bound) bound = try { app.bindService(Intent(app, HelperService::class.java), link, Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT) } catch (e: Exception) { false }
        box?.video(false)
        if (gone) web?.reload()
        web?.onResume()
        look(300)
    }

    /** Back or forward by seconds, to a place in [time], and back to live. */
    fun skip(sec: Int) { web?.evaluateJavascript("window.Views&&Views.phoneSkip($sec)", null); look(50) }
    fun seekTo(t: Long) { web?.evaluateJavascript("window.Views&&Views.phoneSeek($t)", null); look(50) }
    fun live() { web?.evaluateJavascript("window.Views&&Views.phoneLive()", null); look(300) }
    private fun look(ms: Long) { if (activity == null && !away) return; main.removeCallbacks(look); main.postDelayed(look, ms) }

    /** The words on the notification's buttons, in the phone app's language (PhoneLocal). */
    @Volatile var words: (String) -> String = { it }

    /* ---------- mobile data ---------- */

    private var dataOk = false                // said yes, until the app's process ends
    @Volatile private var asking = false
    @Volatile private var held: Pair<String, String>? = null
    private var net: android.net.ConnectivityManager.NetworkCallback? = null
    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun dataAlways(c: Context): Boolean = prefs(c).getBoolean("dataAlways", false)
    fun setDataAlways(c: Context, on: Boolean) { prefs(c).edit().putBoolean("dataAlways", on).apply(); if (!on) dataOk = false }

    // On a mobile network that counts what is used (also through a VPN, which carries the network under it).
    private fun onMobile(c: Context): Boolean = try {
        val cm = c.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val n = cm.getNetworkCapabilities(cm.activeNetwork)
        n != null && n.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) && !n.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) &&
            !n.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    } catch (e: Exception) { false }
    private fun mustAsk(c: Context) = !dataOk && !dataAlways(c) && onMobile(c)

    /** Asked before a stream opens, for a login that allows one (AppModel): `mine` when the person just pressed Play for
     *  it; its answer, always given, says whether it may. */
    @Volatile var beforeOpen: ((mine: Boolean, go: (Boolean) -> Unit) -> Unit)? = null
    private var cleared = false               // asked since something started, or since the app was left
    private var clearing = false              // waiting for that answer
    private var wanted = false                // Play on the notification
    private fun clear(ask: (Boolean, (Boolean) -> Unit) -> Unit) {
        clearing = true
        val mine = wanted; wanted = false
        ask(mine) { yes -> main.post {
            if (!clearing) return@post
            clearing = false
            val h = held; held = null
            if (!yes) stopPlay()
            else {
                cleared = true
                if (h != null) { box?.open(h.first, h.second); keepAwake(awake) }
                else web?.evaluateJavascript("window.Player&&Player.retryNow()", null)          // the page gave up waiting
            }
            tell()
        } }
    }

    // A video about to open: held back until the person says yes to mobile data ([answerData]).
    private fun open(url: String, opts: String) {
        val b = box ?: return
        val app = web?.context ?: return
        if (mustAsk(app)) { b.stop(); held = url to opts; asking = true; tell(); return }
        asking = false; held = null
        val ask = beforeOpen
        if (ask != null && !cleared) { b.stop(); held = url to opts; tell(); if (!clearing) clear(ask); return }
        b.open(url, opts); keepAwake(awake)
    }
    /** The person's answer to mobile data: yes (from now on when [always]), or no, which stops what was to play. */
    fun answerData(yes: Boolean, always: Boolean) {
        val app = web?.context ?: return
        val h = held; val b = box
        asking = false; held = null
        if (!yes) { stopPlay(); tell(); return }
        dataOk = true
        if (always) setDataAlways(app, true)
        if (h != null) open(h.first, h.second)
        else if (_play.value.open) b?.play()
        else web?.evaluateJavascript("window.Player&&Player.retryNow()", null)          // the page gave up waiting
        tell()
    }
    // Wi-Fi lost while something plays: paused and asked, rather than going on over mobile data unnoticed.
    private fun watchNet(app: Context) {
        if (net != null) return
        val cb = object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(n: android.net.Network, c: android.net.NetworkCapabilities) {
                main.post { if (!asking && _play.value.open && mustAsk(app)) { asking = true; box?.pause(); tell() } }
            }
        }
        try { (app.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager).registerDefaultNetworkCallback(cb); net = cb } catch (e: Exception) { Log.w(TAG, "no network watch", e) }
    }

    private fun begin(c: Context) = try { HelperService.begin(c) } catch (e: Exception) { Log.w(TAG, "the helper did not start", e); Unit }
    private fun revive() { if (activity == null && !away) return; val app = web?.context ?: return; begin(app); web?.reload() }

    // The page behind everything on the activity's screen, in a frame that takes no touches and no focus.
    private fun attach(a: Activity) {
        val w = web ?: return
        val content = a.findViewById<ViewGroup>(android.R.id.content)
        if ((w.parent as? View)?.parent === content) return
        (w.parent as? ViewGroup)?.removeView(w)
        val host = object : FrameLayout(a) {
            override fun dispatchTouchEvent(ev: android.view.MotionEvent?) = false
            override fun requestSendAccessibilityEvent(child: View, event: android.view.accessibility.AccessibilityEvent) = false
        }
        host.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        host.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        host.addView(w, FrameLayout.LayoutParams(W, H))
        content.addView(host, 0, ViewGroup.LayoutParams(-1, -1))
    }

    // The WebView with the TV page in it (as TvActivity makes it), and the player with its picture's frame.
    @SuppressLint("SetJavaScriptEnabled")
    private fun make(app: Context) {
        if (app.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) WebView.setWebContentsDebuggingEnabled(true)
        /* Nothing of the page for a screen reader: it would read out a screen nobody sees, and the page's changes came as
           a stream of events that kept Android's accessibility busy without end. */
        val w = object : WebView(app) {
            override fun getAccessibilityNodeProvider(): android.view.accessibility.AccessibilityNodeProvider? = null
            // Always in view for the page while it runs: [stop] says when it is hidden (onPause), not the window it is in.
            override fun onWindowVisibilityChanged(visibility: Int) = super.onWindowVisibilityChanged(View.VISIBLE)
        }
        w.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        w.setBackgroundColor(Color.BLACK)
        w.isVerticalScrollBarEnabled = false; w.isHorizontalScrollBarEnabled = false
        w.isFocusable = false
        val files = WebViewAssetLoader.AssetsPathHandler(app)
        val assets = WebViewAssetLoader.Builder().addPathHandler("/web/") { path -> files.handle("web/$path") }.build()
        w.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            useWideViewPort = true
            loadWithOverviewMode = true
            textZoom = 100
            mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        }
        w.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? = assets.shouldInterceptRequest(request.url)
            // Android ended the page's process (short of memory): a new page, not the whole app closing.
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                Log.w(TAG, "the page's process ended, crashed=${detail.didCrash()}")
                main.post { val a = activity; val on = away; dropPage(); if (a != null) start(a) else if (on) letGo(app) }
                return true
            }
        }
        val st = object : FrameLayout(app) {
            override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) { super.onSizeChanged(w, h, oldw, oldh); post { box?.resized() } }
        }
        st.setBackgroundColor(Color.BLACK)
        stage = st
        box = BoxPlayer(null, st, w, phone = true, cut = { main.post { go(false) } }) { tell() }.also { it.crop(crop) }
        w.addJavascriptInterface(Bridge(app), "TiviBroAndroid")
        w.setInitialScale(W * 100 / 1920)
        w.loadUrl(PAGE)
        web = w
    }

    private fun dropPage() {
        box?.stop(); box?.tilesStop(); box = null
        (stage?.parent as? ViewGroup)?.removeView(stage); stage = null
        web?.let { w -> (w.parent as? ViewGroup)?.let { h -> h.removeView(w); (h.parent as? ViewGroup)?.removeView(h) }; w.destroy() }
        web = null; error = ""; about = JSONObject(); asking = false; held = null; clearing = false; cleared = false; _time.value = null; _captions.value = ""; _play.value = PhonePlay()
    }

    /** The picture put into [into], from wherever it was. */
    fun show(into: FrameLayout) {
        val st = stage ?: return
        if (st.parent === into) return
        (st.parent as? ViewGroup)?.removeView(st)
        into.addView(st, FrameLayout.LayoutParams(-1, -1))
    }
    /** The picture taken out of [from], if it is still there. */
    fun hide(from: FrameLayout) { if (stage?.parent === from) from.removeView(stage) }

    /** Stops what plays, as closing the player does. */
    fun stopPlay() { web?.evaluateJavascript("window.Views&&Views.stopAll()", null) }

    // What the player does now, for the phone app's screen (after every change, BoxPlayer told).
    private fun tell() {
        val s = try { JSONObject(box?.snapshot ?: "{}") } catch (e: Exception) { JSONObject() }
        val state = s.optString("state")
        val open = state.isNotEmpty() && state != "idle"; val playing = s.optBoolean("playing"); val on = about.optBoolean("on")
        if (!on && !open && held == null) cleared = false
        val paused = asked?.not() ?: (about.optInt("paused") == 1)
        // Loading: chosen and not paused, but nothing moves yet (also between two tries, and while the page fills up its buffer).
        val now = PhonePlay(open = open, playing = playing, buffering = !playing && !paused && (state == "buffering" || on && !open || open && !s.optBoolean("want", true)), error = error, paused = paused,
            on = on, title = about.optString("t"), sub = about.optString("s"), live = about.optBoolean("live", true), audio = audioOnly,
            askData = asking, w = s.optInt("w"), h = s.optInt("h"))
        if (now == _play.value) return
        _play.value = now
        val app = web?.context ?: return
        // Started from the app's own screen, where Android allows it; it ends by itself when nothing is on.
        if ((now.on || now.open) && activity != null && !PhonePlayService.running) PhonePlayService.start(app)
        // The sound stopped for good with the app left (Stop on the lock screen): nothing keeps running.
        if (away && !now.on && !now.open) letGo(app)
        // Paused on the lock screen: not kept for ever either.
        else if (away) { main.removeCallbacks(idle); if (!now.playing && !now.buffering) main.postDelayed(idle, IDLE) }
    }

    /* What the page has on and the message it shows over the picture when a channel doesn't play (phone.js brief): only on
       the hidden page, so it is read from there every second and shown by the phone app. */
    private val look = object : Runnable {
        override fun run() {
            web?.evaluateJavascript("window.Phone&&Phone.brief?Phone.brief():''") { r ->
                val t = try { JSONObject(org.json.JSONTokener(r ?: "").nextValue() as String) } catch (e: Exception) { null }
                if (t != null) {
                    about = t; error = t.optString("err")
                    if (asked == (t.optInt("paused") != 1)) { asked = null; main.removeCallbacks(forget) }
                    _time.value = t.optJSONObject("time")?.let { PhoneTime(it.optString("k"), it.optLong("from"), it.optLong("to"), it.optLong("at"), it.optLong("floor", it.optLong("from")), it.optLong("now"), it.optInt("seek") == 1, it.optInt("skip", 30), it.optInt("behind")) }
                    box?.shape(t.optString("shape")); if (asking && !t.optBoolean("on")) { asking = false; held = null }; tell()
                }
            }
            main.postDelayed(this, 1000)
        }
    }

    private fun keepAwake(on: Boolean) {
        awake = on
        val w = activity?.window ?: return
        // Only for a video: the page asks for it while TiviBro is in use at all, which would keep a phone on.
        if (on && _play.value.open && !audioOnly) w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    /** What the page can ask on a phone (window.TiviBroAndroid): the part of TvActivity.Bridge that makes sense with no
     *  screen of its own.  What isn't here the page does without (platform.js).  Called on the WebView's own thread. */
    private class Bridge(private val app: Context) {
        private fun ui(f: (BoxPlayer) -> Unit) { main.post { box?.let(f) } }

        /** The page is hidden behind a phone app's screens (platform.js phone). */
        @JavascriptInterface fun phone(): Boolean = true
        @JavascriptInterface fun startHelper() { begin(app) }
        @JavascriptInterface fun helperInfo(): String { val f = HelperService.readyFile(app); return if (f.exists()) f.readText() else "" }
        @JavascriptInterface fun device(): String {
            val mem = android.app.ActivityManager.MemoryInfo().also { (app.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager).getMemoryInfo(it) }
            return JSONObject().put("manufacturer", android.os.Build.MANUFACTURER).put("model", android.os.Build.MODEL)
                .put("android", android.os.Build.VERSION.RELEASE).put("sdk", android.os.Build.VERSION.SDK_INT).put("memMB", mem.totalMem / 1048576).toString()
        }
        @JavascriptInterface fun version(): String = try { app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: "" } catch (e: Exception) { "" }
        @JavascriptInterface fun updatedAt(): Double = try { app.packageManager.getPackageInfo(app.packageName, 0).lastUpdateTime.toDouble() } catch (e: Exception) { 0.0 }
        @JavascriptInterface fun keepAwake(on: Boolean) { main.post { PhoneEngine.keepAwake(on) } }
        /** The page's Exit means nothing here: the phone app is left as any app is. */
        @JavascriptInterface fun exit() {}

        @JavascriptInterface fun boxOpen(url: String, opts: String) = ui { PhoneEngine.open(url, opts) }
        @JavascriptInterface fun boxPlay() = ui { if (!asking) it.play() }
        @JavascriptInterface fun boxPause() = ui { it.pause() }
        @JavascriptInterface fun boxSeek(sec: Double) = ui { it.seek(sec) }
        @JavascriptInterface fun boxRate(r: Double) = ui { it.rate(r.toFloat()) }
        @JavascriptInterface fun boxVolume(v: Double) = ui { it.volume(v.toFloat()) }
        @JavascriptInterface fun boxStop() = ui { if (clearing) held = null; it.stop(); PhoneEngine.keepAwake(awake) }
        @JavascriptInterface fun boxAudio(id: String) = ui { it.audio(id) }
        @JavascriptInterface fun boxText(id: String) = ui { it.text(id) }
        @JavascriptInterface fun boxSound(on: Boolean) = ui { it.sound(on) }
        /** The subtitle lines on screen now (phone.js captions). */
        @JavascriptInterface fun captions(t: String) { _captions.value = t }
        /** Where the picture is on the page: not used, the phone app places it. */
        @JavascriptInterface fun boxRect(x: Double, y: Double, w: Double, h: Double, pageWidth: Double) {}
        @JavascriptInterface fun boxCaps(): String = BoxPlayer.caps(app)
        @JavascriptInterface fun boxState(): String = if (held != null) "{\"state\":\"buffering\",\"want\":true}" else box?.snapshot ?: "{}"
    }
}
