/* The player on this phone (LocalPlayer.kt) under the fingers: turning the phone sideways and back for the full screen
   ([LocalTurn]), and on the picture a double tap to skip, a slide up or down for the brightness (left half) and the
   volume (right half), and two fingers apart or together to fill the screen or show the whole picture. */
package app.tivibro.phone.ui

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.provider.Settings
import android.view.OrientationEventListener
import android.view.WindowManager
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tivibro.phone.local.Local
import kotlin.math.abs
import kotlinx.coroutines.delay

/** What the screen is kept at: as Android turns it, sideways (the full screen button), or upright (left with the phone
 *  still held sideways). */
internal enum class Hold { FREE, SIDE, UP }

/** How the phone is held, from the sensor's degrees: sideways, upright, or null for in between, flat or upside down. */
internal fun heldSideways(deg: Int): Boolean? = when {
    deg in 70..110 || deg in 250..290 -> true
    deg in 0..20 || deg >= 340 -> false
    else -> null
}

/** Whether Android may turn the screen by itself again: the phone is now held the way the screen was kept. */
internal fun turnFree(hold: Hold, sideways: Boolean?): Boolean = hold == Hold.SIDE && sideways == true || hold == Hold.UP && sideways == false

/** The screen kept after full screen went on or off.  [wide]: it is sideways now; [auto]: Android's auto-rotate is on. */
internal fun holdAfter(full: Boolean, wide: Boolean, auto: Boolean): Hold = when {
    full -> if (wide && auto) Hold.FREE else Hold.SIDE
    wide && auto -> Hold.UP
    else -> Hold.FREE
}

private fun autoRotate(c: Context) = Settings.System.getInt(c.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
/** A phone, not a tablet, whose screens are fine sideways. */
@Composable private fun small() = LocalConfiguration.current.smallestScreenWidthDp < 600
@Composable private fun wide() = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
// A small window or half a screen has a shape of its own, whichever way the phone is held.
private fun wholeScreen(a: Activity?) = a != null && !a.isInPictureInPictureMode && !a.isInMultiWindowMode

/** The phone turned sideways while its picture is on screen: the full screen.  Part of the small player.  [on] must not
 *  follow the full screen itself: just left, the screen is still sideways, and it would open again. */
@Composable
internal fun TurnToFull(model: AppModel, on: Boolean) {
    val a = activityOf(LocalContext.current)
    val wide = wide()
    if (!small()) return
    LaunchedEffect(wide, on) {
        if (!wide || !on) return@LaunchedEffect
        delay(200)                    // a small window changes the shape a moment before Android says it is one
        if (wholeScreen(a)) model.localFull(true)
    }
}

/** Which way the screen is, around the full screen: sideways from its button until the phone is turned too, and from then
 *  on as Android turns it, so turning the phone upright leaves the full screen.  Always part of the app's screen. */
@Composable
internal fun LocalTurn(model: AppModel) {
    val c = LocalContext.current
    val a = activityOf(c) ?: return
    val full by model.localFull.collectAsStateWithLifecycle()
    val locked by model.localLock.collectAsStateWithLifecycle()
    val wide = wide(); val small = small()
    var hold by remember { mutableStateOf(Hold.FREE) }
    var was by remember { mutableStateOf(false) }
    LaunchedEffect(full) { if (full != was) { was = full; hold = if (small || full) holdAfter(full, wide && small, autoRotate(c)) else Hold.FREE } }
    LaunchedEffect(hold, locked) {
        a.requestedOrientation = when {
            hold == Hold.SIDE || full && locked -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            hold == Hold.UP -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    // Followed only until the phone is held the way the screen is, and for a moment more: let go sooner, Android could
    // still take the phone for upright and turn the picture back.
    var held by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(hold, held, full) { android.util.Log.i("TiviBroPhone", "screen: full $full, kept $hold, held sideways $held, auto-rotate ${autoRotate(c)}") }
    LaunchedEffect(hold, held) { if (turnFree(hold, held)) { delay(1000); if (autoRotate(c)) hold = Hold.FREE } }
    DisposableEffect(hold, small) {
        held = null
        val l = if (hold == Hold.FREE || !small) null else object : OrientationEventListener(c) {
            override fun onOrientationChanged(deg: Int) { held = heldSideways(deg) }
        }
        if (l?.canDetectOrientation() == true) l.enable()
        onDispose { l?.disable() }
    }
    // Turned upright by the person.  A moment later, as the screen is still upright when the button is pressed.
    LaunchedEffect(wide, full, hold, locked) {
        if (!full || wide || !small || hold != Hold.FREE || locked) return@LaunchedEffect
        delay(400)
        if (wholeScreen(a)) model.localFull(false)
    }
}

/** The screen's brightness (of this app only, until [reset]) and the phone's volume, 0 to 1. */
internal class Levels(private val a: Activity?) {
    private val audio = a?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    fun get(light: Boolean): Float = if (light) {
        val own = a?.window?.attributes?.screenBrightness ?: -1f
        if (own >= 0) own else runCatching { Settings.System.getInt(a!!.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f }.getOrDefault(0.5f).coerceIn(0f, 1f)
    } else audio?.let { it.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / it.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) } ?: 0f
    fun set(light: Boolean, v: Float) {
        if (light) a?.window?.let { w -> w.attributes = w.attributes.also { it.screenBrightness = v.coerceIn(0.01f, 1f) } }
        else audio?.let { m ->
            val to = Math.round(v * m.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
            // Refused while Do not disturb is on, on some phones.
            if (to != m.getStreamVolume(AudioManager.STREAM_MUSIC)) runCatching { m.setStreamVolume(AudioManager.STREAM_MUSIC, to, 0) }
        }
    }
    fun reset() { a?.window?.let { w -> w.attributes = w.attributes.also { it.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE } } }
}

/** Slides and pinches on the full screen's picture.  [onSlide]: the left half or not, and how far up as a part of the
 *  height, its first call of a slide with [Float.NaN].  [onPinch]: apart (true) or together, once for each pinch. */
internal suspend fun PointerInputScope.slides(onSlide: (Boolean, Float) -> Unit, onPinch: (Boolean) -> Unit) = awaitEachGesture {
    val down = awaitFirstDown()
    // From the very edge it is Android's own: its bars, or Back.
    val edge = 40.dp.toPx()
    val inside = down.position.y in edge..(size.height - edge) && down.position.x in edge..(size.width - edge)
    val left = down.position.x < size.width / 2
    var moved = Offset.Zero; var span = 0f; var pinched = false; var sliding = false
    while (true) {
        val ev = awaitPointerEvent()
        val on = ev.changes.filter { it.pressed }
        if (on.isEmpty()) break
        if (!sliding && span == 0f && ev.changes.any { it.isConsumed }) break          // a button's, or the bar's
        if (on.size >= 2 && !sliding) {
            val d = (on[0].position - on[1].position).getDistance().coerceAtLeast(1f)
            if (span == 0f) span = d
            else if (!pinched && (d > span * 1.15f || d < span * 0.87f)) { pinched = true; onPinch(d > span) }
            ev.changes.forEach { it.consume() }
        } else if (span == 0f && inside) {
            val by = on[0].positionChange()
            moved += by
            if (!sliding && moved.getDistance() > viewConfiguration.touchSlop) {
                if (abs(moved.y) < abs(moved.x) * 1.5f) break
                sliding = true; onSlide(left, Float.NaN)
            }
            if (sliding) { onSlide(left, -by.y / size.height); on.forEach { it.consume() } }
        } else if (span > 0f) ev.changes.forEach { it.consume() }
    }
}
