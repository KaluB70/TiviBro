/* The player for TiviBro on this phone (local/Local.kt): the picture at the top of its screen with the tabs under it
   ([LocalPlayer]), and the same picture across the whole screen, turned sideways ([LocalFull]).  Tap the picture for its
   buttons: play or pause, the channel before and after, full screen, and stop.  The buttons are the TV remote's own keys,
   so TiviBro does what it does on a TV. */
package app.tivibro.phone.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tivibro.phone.local.Local
import app.tivibro.phone.local.LocalEngine
import app.tivibro.phone.local.LocalPlay
import app.tivibro.phone.proto.NowState
import app.tivibro.phone.tr
import kotlinx.coroutines.delay

/** The activity a composable is drawn in (its context may be wrapped). */
internal fun activityOf(c: android.content.Context): Activity? = generateSequence(c) { (it as? android.content.ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()

/** Whether the screen around is TiviBro on this phone's (TvScreen), so its words don't speak of a TV. */
internal val LocalHere = staticCompositionLocalOf { false }
/** Beside the channel that plays now. */
@Composable internal fun onTvWord() = if (LocalHere.current) tr("Playing") else tr("On the TV")
/** The button that plays a channel. */
@Composable internal fun watchWord() = if (LocalHere.current) tr("Play") else tr("Watch on TV")

/** The player across the top of This phone's screen, there while something plays. */
@Composable
fun LocalPlayer(model: AppModel, st: NowState?, onKey: (String) -> Unit) {
    val e = Local.engine ?: return
    val play by e.play.collectAsStateWithLifecycle()
    val full by model.localFull.collectAsStateWithLifecycle()
    if (!play.open && play.error.isBlank()) return
    Player(e, play, st, false, full, onKey, { model.localFull(true) }, { e.stopPlay() }, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
}

/** The player over everything, sideways, without Android's own bars.  Back returns to the small one. */
@Composable
fun LocalFull(model: AppModel, st: NowState?, onKey: (String) -> Unit) {
    val e = Local.engine ?: return
    val play by e.play.collectAsStateWithLifecycle()
    val a = activityOf(LocalContext.current)
    BackHandler { model.localFull(false) }
    DisposableEffect(a) {
        val bars = a?.let { WindowCompat.getInsetsController(it.window, it.window.decorView) }
        a?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            a?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            bars?.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    Player(e, play, st, true, false, onKey, { model.localFull(false) }, { model.localFull(false); e.stopPlay() }, Modifier.fillMaxSize())
}

/* The picture with its buttons over it, which go away by themselves after four seconds.  [elsewhere]: the picture is on
   the full screen now, so this one stays black. */
@Composable
private fun Player(e: LocalEngine, play: LocalPlay, st: NowState?, full: Boolean, elsewhere: Boolean, onKey: (String) -> Unit, onFull: () -> Unit, onStop: () -> Unit, modifier: Modifier) {
    var buttons by remember { mutableStateOf(true) }
    var touched by remember { mutableStateOf(0) }
    LaunchedEffect(buttons, touched, play.playing) { if (buttons && play.playing) { delay(4000); buttons = false } }
    fun key(k: String) { touched++; onKey(k) }
    Box(modifier.background(Color.Black).clickable(remember { MutableInteractionSource() }, null, onClickLabel = null) { buttons = !buttons }) {
        if (!elsewhere) AndroidView(factory = { FrameLayout(it) }, update = { e.show(it) }, onRelease = { e.hide(it) }, modifier = Modifier.fillMaxSize())
        if (play.error.isNotBlank() && !play.playing) Text(play.error, color = Color.White, textAlign = TextAlign.Center, maxLines = 5, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp, 12.dp))
        else if (play.buffering && !buttons) CircularProgressIndicator(Modifier.align(Alignment.Center).size(40.dp), color = Color.White, strokeWidth = 3.dp)
        if (!buttons) return@Box
        Box(Modifier.fillMaxSize().background(Color(0x66000000)))
        val title = st?.vodTitle?.ifBlank { null } ?: listOfNotNull(st?.channel?.ifBlank { null }, st?.now?.title).joinToString("  ·  ")
        Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.TopStart).padding(16.dp, 14.dp, 56.dp, 0.dp))
        PlayerButton(Icons.Rounded.Close, tr("Stop"), 24.dp, Modifier.align(Alignment.TopEnd), onStop)
        val live = st?.vodTitle.isNullOrBlank()
        Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
            if (live) PlayerButton(Icons.Rounded.SkipPrevious, tr("Channel down"), 36.dp) { key("chdown") }
            if (play.buffering) Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(44.dp), color = Color.White, strokeWidth = 3.dp) }
            else PlayerButton(if (play.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (play.playing) tr("Pause") else tr("Play"), 52.dp, Modifier.size(64.dp)) { key("playpause") }
            if (live) PlayerButton(Icons.Rounded.SkipNext, tr("Channel up"), 36.dp) { key("chup") }
        }
        PlayerButton(if (full) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, if (full) tr("Leave full screen") else tr("Full screen"), 28.dp, Modifier.align(Alignment.BottomEnd), onFull)
    }
}

@Composable
private fun PlayerButton(icon: ImageVector, label: String, size: Dp, modifier: Modifier = Modifier, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = modifier) { Icon(icon, label, tint = Color.White, modifier = Modifier.size(size)) }
}
