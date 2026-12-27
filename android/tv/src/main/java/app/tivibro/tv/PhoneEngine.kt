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

/** What the phone's player does now: [open] a video is on, [error] what TiviBro says when it doesn't play. */
data class PhonePlay(val open: Boolean = false, val playing: Boolean = false, val buffering: Boolean = false, val error: String = "")

/**
 * TiviBro itself on a phone, for the phone app's own screens (the phone app is then both the remote for a TV and a
 * player).  The TV page (app/) runs in a WebView behind the phone app's screen, never seen or touched, with the network
 * helper beside it (HelperService).  The phone app talks to it as it talks to a TV (service/companion.js, on 127.0.0.1),
 * and shows the picture (BoxPlayer) wherever it likes: [show].
 *
 * The WebView is one for the whole app and moves to the activity on screen ([start]).  While it is in a visible window
 * the page runs at full speed; once the app is left Android hides it, and the page then closes the stream and opens it
 * again on return, as on a TV (app.js wentHidden).  Everything here runs on the main thread.
 */
object PhoneEngine {
    private const val TAG = "TiviBroPhone"
    private const val PAGE = "https://appassets.androidplatform.net/web/index.html"
    // The page's own 1920x1080 at half size: nobody sees it, so it needn't be drawn sharp.
    private const val W = 960
    private const val H = 540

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
    private val _play = MutableStateFlow(PhonePlay())
    val play: StateFlow<PhonePlay> = _play

    /** The helper's { port, ctl, key } once it listens, else null.  Any thread. */
    fun helper(c: Context): JSONObject? = try {
        HelperService.readyFile(c).takeIf { it.exists() }?.let { JSONObject(it.readText()) }
    } catch (e: Exception) { null }

    private val link = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {}
        override fun onServiceDisconnected(name: ComponentName?) {
            Log.w(TAG, "the helper ended")
            main.postDelayed({ if (activity != null) revive() }, 1000)
        }
    }

    /** TiviBro runs for this activity, from its onStart (or later) until [stop].  Safe to call again. */
    fun start(a: Activity) {
        if (activity !== a) { activity?.let { stop(it) }; activity = a }
        val app = a.applicationContext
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
        main.removeCallbacks(look); main.post(look)
    }

    /** The activity is left (onStop) or gone: the helper is let go, and the page is hidden with the activity. */
    fun stop(a: Activity) {
        if (activity !== a) return
        main.removeCallbacks(look)
        if (bound) { try { a.applicationContext.unbindService(link) } catch (e: Exception) {}; bound = false }
        (web?.parent as? ViewGroup)?.let { host -> host.removeView(web); (host.parent as? ViewGroup)?.removeView(host) }
        a.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        activity = null
    }

    private fun begin(c: Context) = try { HelperService.begin(c) } catch (e: Exception) { Log.w(TAG, "the helper did not start", e); Unit }
    private fun revive() { val a = activity ?: return; begin(a.applicationContext); web?.reload() }

    // The page behind everything on the activity's screen, in a frame that takes no touches and no focus.
    private fun attach(a: Activity) {
        val w = web ?: return
        val content = a.findViewById<ViewGroup>(android.R.id.content)
        if ((w.parent as? View)?.parent === content) return
        (w.parent as? ViewGroup)?.removeView(w)
        val host = object : FrameLayout(a) {
            override fun dispatchTouchEvent(ev: android.view.MotionEvent?) = false
            override fun requestSendAccessibilityEvent(child: View?, event: android.view.accessibility.AccessibilityEvent?) = false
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
                main.post { dropPage(); activity?.let { start(it) } }
                return true
            }
        }
        val st = object : FrameLayout(app) {
            override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) { super.onSizeChanged(w, h, oldw, oldh); post { box?.resized() } }
        }
        st.setBackgroundColor(Color.BLACK)
        stage = st
        box = BoxPlayer(null, st, w, phone = true) { tell() }
        w.addJavascriptInterface(Bridge(app), "TiviBroAndroid")
        w.setInitialScale(W * 100 / 1920)
        w.loadUrl(PAGE)
        web = w
    }

    private fun dropPage() {
        box?.stop(); box?.tilesStop(); box = null
        (stage?.parent as? ViewGroup)?.removeView(stage); stage = null
        web?.let { w -> (w.parent as? ViewGroup)?.let { h -> h.removeView(w); (h.parent as? ViewGroup)?.removeView(h) }; w.destroy() }
        web = null; error = ""; _play.value = PhonePlay()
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
        _play.value = PhonePlay(open = state.isNotEmpty() && state != "idle", playing = s.optBoolean("playing"), buffering = state == "buffering", error = error)
    }

    /* The message the page shows over the picture when a channel doesn't play: it is only on the hidden page, so it is
       read from there every second and shown by the phone app. */
    private val look = object : Runnable {
        override fun run() {
            web?.evaluateJavascript("(function(){var e=document.getElementById('vidError');return e&&!e.classList.contains('hidden')?String(e.innerText||''):''})()") { r ->
                val t = try { org.json.JSONTokener(r ?: "").nextValue() as? String } catch (e: Exception) { null }
                if (t != null && t != error) { error = t; tell() }
            }
            main.postDelayed(this, 1000)
        }
    }

    private fun keepAwake(on: Boolean) {
        awake = on
        val w = activity?.window ?: return
        // Only for a video: the page asks for it while TiviBro is in use at all, which would keep a phone on.
        if (on && _play.value.open) w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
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

        @JavascriptInterface fun boxOpen(url: String, opts: String) = ui { it.open(url, opts); PhoneEngine.keepAwake(awake) }
        @JavascriptInterface fun boxPlay() = ui { it.play() }
        @JavascriptInterface fun boxPause() = ui { it.pause() }
        @JavascriptInterface fun boxSeek(sec: Double) = ui { it.seek(sec) }
        @JavascriptInterface fun boxRate(r: Double) = ui { it.rate(r.toFloat()) }
        @JavascriptInterface fun boxVolume(v: Double) = ui { it.volume(v.toFloat()) }
        @JavascriptInterface fun boxStop() = ui { it.stop(); PhoneEngine.keepAwake(awake) }
        @JavascriptInterface fun boxAudio(id: String) = ui { it.audio(id) }
        @JavascriptInterface fun boxText(id: String) = ui { it.text(id) }
        @JavascriptInterface fun boxSound(on: Boolean) = ui { it.sound(on) }
        /** Where the picture is on the page: not used, the phone app places it. */
        @JavascriptInterface fun boxRect(x: Double, y: Double, w: Double, h: Double, pageWidth: Double) {}
        @JavascriptInterface fun boxCaps(): String = BoxPlayer.caps(app)
        @JavascriptInterface fun boxState(): String = box?.snapshot ?: "{}"
    }
}
