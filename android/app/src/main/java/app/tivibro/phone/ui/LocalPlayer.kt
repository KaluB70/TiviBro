/* The player for TiviBro on this phone (local/Local.kt): the picture at the top of its screen with the tabs under it
   ([LocalPlayer]), and the same picture across the whole screen, turned sideways ([LocalFull]).  Tap the picture for its
   buttons: play or pause, the channel before and after, the sound alone, full screen, and stop.  The buttons are the TV remote's own keys,
   so TiviBro does what it does on a TV. */
package app.tivibro.phone.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.tivibro.phone.proto.TvDialog
import org.json.JSONObject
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

/** The player across the top of This phone's screen (and on its card on the home screen), there while something plays. */
@Composable
fun LocalPlayer(model: AppModel, modifier: Modifier = Modifier) {
    val e = Local.engine ?: return
    val play by e.play.collectAsStateWithLifecycle()
    val full by model.localFull.collectAsStateWithLifecycle()
    val pip by model.pip.collectAsStateWithLifecycle()
    if (!play.on && !play.open) return
    Player(e, play, false, full || pip, { model.localFull(true) }, { e.stopPlay() }, modifier.fillMaxWidth().aspectRatio(16f / 9f))
}

/** The player over everything, sideways, without Android's own bars.  Back returns to the small one. */
@Composable
fun LocalFull(model: AppModel) {
    val e = Local.engine ?: return
    val play by e.play.collectAsStateWithLifecycle()
    val pip by model.pip.collectAsStateWithLifecycle()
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
    Player(e, play, true, pip, { model.localFull(false) }, { model.localFull(false); e.stopPlay() }, Modifier.fillMaxSize())
}

/** Picture in picture: the picture and nothing else (Android puts its own buttons over it). */
@Composable
fun LocalPip() {
    val e = Local.engine ?: return
    Box(Modifier.fillMaxSize().background(Color.Black)) { AndroidView(factory = { FrameLayout(it) }, update = { e.show(it) }, onRelease = { e.hide(it) }, modifier = Modifier.fillMaxSize()) }
}

/** Asked before a channel plays over mobile data (PhoneEngine holds it until the answer), over whatever screen is open. */
@Composable
fun LocalData() {
    val e = Local.engine ?: return
    val play by e.play.collectAsStateWithLifecycle()
    if (!play.askData) return
    AlertDialog(
        onDismissRequest = { e.answerData(false, false) }, containerColor = Panel,
        title = { Text(tr("Play over mobile data?")) },
        text = { Text(tr("Watching TV can use several gigabytes an hour.")) },
        confirmButton = { TextButton(onClick = { e.answerData(true, false) }) { Text(tr("Play")) } },
        dismissButton = {
            Row {
                TextButton(onClick = { e.answerData(true, true) }) { Text(tr("Don't ask again")) }
                TextButton(onClick = { e.answerData(false, false) }) { Text(tr("Cancel")) }
            }
        },
    )
}

/* What TiviBro asks (state.dialog): its own page is hidden here, so its PIN box, menus and Who's watching show as the
   app's own.  [onLeave]: Who's watching left without an answer, so This phone's screens are left too. */
@Composable
fun LocalDialog(q: TvDialog?, onAnswer: (Int, JSONObject) -> Unit, onLeave: () -> Unit) {
    var done by remember { mutableIntStateOf(0) }          // answered: gone at once, not when TiviBro has said so
    if (q == null || q.id == done) return
    fun say(a: JSONObject) { done = q.id; onAnswer(q.id, a) }
    fun back() { if (q.must) onLeave() else say(JSONObject()) }
    val body: @Composable () -> Unit = {
        Column {
            if (q.sub.isNotBlank()) Text(q.sub, color = Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 10.dp))
            if (q.kind == "pin") {
                var pin by remember(q.id) { mutableStateOf("") }
                val focus = remember { FocusRequester() }
                LaunchedEffect(q.id) { delay(150); runCatching { focus.requestFocus() } }
                OutlinedTextField(pin, { t -> pin = t.filter { it in '0'..'9' }.take(4); if (pin.length == 4) say(JSONObject().put("pin", pin)) }, singleLine = true, label = { Text("PIN") },
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth().focusRequester(focus))
            } else LazyColumn(Modifier.heightIn(max = 420.dp)) {
                itemsIndexed(q.items) { i, x ->
                    Column(Modifier.fillMaxWidth().then(if (x.head) Modifier else Modifier.clickable { say(JSONObject().put("at", i)) }).padding(4.dp, if (x.head) 8.dp else 13.dp)) {
                        Text(x.label, color = if (x.head) Muted else if (x.on) Accent else TextHi, style = if (x.head) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyLarge)
                        if (x.sub.isNotBlank()) Text(x.sub, color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
    // Who's watching covers the screen, so nothing of the last person's shows behind it.
    if (q.must) Dialog(onDismissRequest = { back() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Ink).padding(32.dp), contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = 420.dp)) {
                Text(q.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 16.dp))
                body()
            }
        }
    } else AlertDialog(onDismissRequest = { back() }, containerColor = Panel, title = { Text(q.title) }, text = body,
        confirmButton = { TextButton(onClick = { back() }) { Text(tr("Cancel")) } })
}

/* The picture with its buttons over it, which go away by themselves after four seconds.  [elsewhere]: the picture is on
   the full screen (or in picture in picture) now, so this one stays black. */
@Composable
private fun Player(e: LocalEngine, play: LocalPlay, full: Boolean, elsewhere: Boolean, onFull: () -> Unit, onStop: () -> Unit, modifier: Modifier) {
    var buttons by remember { mutableStateOf(true) }
    var touched by remember { mutableStateOf(0) }
    LaunchedEffect(buttons, touched, play.playing) { if (buttons && play.playing) { delay(4000); buttons = false } }
    fun key(k: String) { touched++; e.press(k) }
    Box(modifier.background(Color.Black).clickable(remember { MutableInteractionSource() }, null, onClickLabel = null) { buttons = !buttons }) {
        if (!elsewhere) AndroidView(factory = { FrameLayout(it) }, update = { e.show(it) }, onRelease = { e.hide(it) }, modifier = Modifier.fillMaxSize())
        // The sound alone: said where the picture was, whose last frame would look stuck.
        if (play.audio) Column(Modifier.fillMaxSize().background(Color.Black), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            if (!buttons) { Icon(Icons.Rounded.Headphones, null, tint = Color.White, modifier = Modifier.size(40.dp)); Text(tr("Audio only"), color = Color.White, modifier = Modifier.padding(top = 8.dp)) }
        }
        if (play.error.isNotBlank() && !play.playing) Text(play.error, color = Color.White, textAlign = TextAlign.Center, maxLines = 5, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp, 12.dp))
        else if (play.buffering && !buttons) CircularProgressIndicator(Modifier.align(Alignment.Center).size(40.dp), color = Color.White, strokeWidth = 3.dp)
        if (!buttons) return@Box
        Box(Modifier.fillMaxSize().background(Color(0x66000000)))
        Text(listOf(play.title, play.sub).filter { it.isNotBlank() }.joinToString("  ·  "), color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.TopStart).padding(16.dp, 14.dp, 56.dp, 0.dp))
        PlayerButton(Icons.Rounded.Close, tr("Stop"), 24.dp, Modifier.align(Alignment.TopEnd), onStop)
        Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
            if (play.live) PlayerButton(Icons.Rounded.SkipPrevious, tr("Channel down"), 36.dp) { key("chdown") }
            if (play.buffering) Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(44.dp), color = Color.White, strokeWidth = 3.dp) }
            else PlayerButton(if (play.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (play.playing) tr("Pause") else tr("Play"), 52.dp, Modifier.size(64.dp)) { key("playpause") }
            if (play.live) PlayerButton(Icons.Rounded.SkipNext, tr("Channel up"), 36.dp) { key("chup") }
        }
        PlayerButton(if (play.audio) Icons.Rounded.Videocam else Icons.Rounded.Headphones, if (play.audio) tr("Show the picture") else tr("Audio only"), 24.dp, Modifier.align(Alignment.BottomStart)) { touched++; e.audio(!play.audio) }
        PlayerButton(if (full) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, if (full) tr("Leave full screen") else tr("Full screen"), 28.dp, Modifier.align(Alignment.BottomEnd), onFull)
    }
}

@Composable
private fun PlayerButton(icon: ImageVector, label: String, size: Dp, modifier: Modifier = Modifier, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = modifier) { Icon(icon, label, tint = Color.White, modifier = Modifier.size(size)) }
}
