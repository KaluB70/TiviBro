/* The player for TiviBro on this phone (local/Local.kt): the picture at the top of its screen with the tabs under it
   ([LocalPlayer]), and the same picture across the whole screen, turned sideways ([LocalFull]).  Tap the picture for its
   controls ([Player]).  They are the TV's own: TiviBro does what it does there. */
package app.tivibro.phone.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.unit.sp
import app.tivibro.phone.local.LocalTime
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch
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
import app.tivibro.phone.proto.HereAsk
import org.json.JSONObject
import android.app.Activity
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
    TurnToFull(model, play.open && !play.audio && !pip)
    Player(model, e, play, false, full || pip, { model.localFull(true) }, { e.stopPlay() }, modifier.fillMaxWidth().aspectRatio(16f / 9f))
}

/** The player over everything, sideways ([LocalTurn]), without Android's own bars.  Back returns to the small one. */
@Composable
fun LocalFull(model: AppModel) {
    val e = Local.engine ?: return
    val play by e.play.collectAsStateWithLifecycle()
    val pip by model.pip.collectAsStateWithLifecycle()
    val a = activityOf(LocalContext.current)
    BackHandler { model.localFull(false) }
    DisposableEffect(a) {
        val bars = a?.let { WindowCompat.getInsetsController(it.window, it.window.decorView) }
        bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { bars?.show(WindowInsetsCompat.Type.systemBars()); e.crop(false) }
    }
    // Nothing on any more (a movie at its end, the sleep timer): back to the app, not a black screen.
    LaunchedEffect(play.on || play.open) { if (!play.on && !play.open) { delay(1500); model.localFull(false) } }
    Player(model, e, play, true, pip, { model.localFull(false) }, { model.localFull(false); e.stopPlay() }, Modifier.fillMaxSize())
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

/** Asked before a TV is stopped to free the one connection a login allows (AppModel.claim), over whatever screen is open. */
@Composable
fun ConnQuestion(model: AppModel) {
    val q = model.connAsk.collectAsStateWithLifecycle().value ?: return
    AlertDialog(
        onDismissRequest = { model.answerConn(q, false) }, containerColor = Panel,
        title = { Text(tr("Stop {x}?", "x" to q.names)) },
        text = { Text(tr("{x} is playing with this login, and your provider allows one connection at a time.  It has to stop there before this can play.", "x" to q.names)) },
        confirmButton = { TextButton(onClick = { model.answerConn(q, true) }) { Text(tr("Stop and play")) } },
        dismissButton = { TextButton(onClick = { model.answerConn(q, false) }) { Text(tr("Cancel")) } },
    )
}

/* What TiviBro asks (state.dialog): its own page is hidden here, so its PIN box, menus and Who's watching show as the
   app's own.  [onLeave]: Who's watching left without an answer, so This phone's screens are left too. */
@Composable
fun LocalDialog(q: HereAsk?, onAnswer: (Int, JSONObject) -> Unit, onLeave: () -> Unit) {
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

/* The picture with its controls over it, which go away by themselves after four seconds: stop; back and forward, the
   channel before and after, play or pause; the bar with where it is (moved where there is something to go back to);
   and the sound alone, subtitles, the last channel, the channel list (full screen), More (the TV's quick buttons) and
   full screen.  [elsewhere]: the picture is on the full screen (or in picture in picture) now, so this one stays black. */
@Composable
private fun Player(model: AppModel, e: LocalEngine, play: LocalPlay, full: Boolean, elsewhere: Boolean, onFull: () -> Unit, onStop: () -> Unit, modifier: Modifier) {
    var buttons by remember { mutableStateOf(true) }
    var touched by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf("") }          // "subs", "more" or "channels"
    val time by e.time.collectAsStateWithLifecycle()
    val lock by model.localLock.collectAsStateWithLifecycle()
    val locked = full && lock
    val ctx = LocalContext.current
    val levels = remember(ctx) { Levels(activityOf(ctx)) }
    var level by remember { mutableFloatStateOf(0f) }
    var levelOf by remember { mutableStateOf<Boolean?>(null) }          // the brightness (true) or the volume being set
    var levelN by remember { mutableIntStateOf(0) }
    LaunchedEffect(levelN) { if (levelOf != null) { delay(900); levelOf = null } }
    var skipped by remember { mutableIntStateOf(0) }                    // seconds skipped by these taps, back when negative
    var skipN by remember { mutableIntStateOf(0) }
    LaunchedEffect(skipN) { if (skipped != 0) { delay(800); skipped = 0 } }
    var crop by remember { mutableStateOf(full && e.cropped(ctx)) }
    if (full) {
        LaunchedEffect(crop) { e.crop(crop) }
        DisposableEffect(levels) { onDispose { levels.reset() } }
        if (locked) BackHandler { buttons = true; touched++ }
    }
    fun cropTo(on: Boolean) { if (on != crop) { crop = on; e.keepCropped(ctx, on) } }
    // Where a double tap can go: back where there is something to go back to, ahead where it isn't live.
    fun canSkip(back: Boolean) = !locked && open != "channels" && time?.let { it.seek && (back || it.kind != "live" || it.behind > 0) } == true
    fun skipBy(back: Boolean, times: Int) {
        val by = (time?.skip ?: 30) * (if (back) -1 else 1)
        if (skipped != 0 && (skipped < 0) != back) skipped = 0
        repeat(times) { e.skip(by) }; skipped += by * times; skipN++
    }
    fun toggle() { if (open == "channels") open = "" else buttons = !buttons }
    val tap by rememberUpdatedState { x: Float, times: Int ->
        val back = x < 0.5f
        // A double tap skips once, and each tap after it on the same side once more.
        val going = skipped != 0 && (skipped < 0) == back
        if (canSkip(back) && (times == 2 || going)) { buttons = false; skipBy(back, if (going) times else 1) } else if (times == 1) toggle()
    }
    val slide by rememberUpdatedState { left: Boolean, by: Float ->
        if (!locked && open.isEmpty()) {
            if (by.isNaN()) level = levels.get(left) else { level = (level + by * 1.3f).coerceIn(0f, 1f); levels.set(left, level) }
            levelOf = left; levelN++
        }
    }
    val pinch by rememberUpdatedState { apart: Boolean -> if (!locked && open.isEmpty()) cropTo(apart) }
    // Without anything to skip a tap answers at once, not after the wait for a second one.
    val twice = time?.seek == true && !locked
    LaunchedEffect(buttons, touched, play.playing) { if (buttons && play.playing) { delay(4000); buttons = false } }
    fun act(f: () -> Unit) { touched++; f() }
    Box(modifier.background(Color.Black).semantics { onClick { toggle(); true } }
        .pointerInput(twice) { detectTapGestures(onDoubleTap = if (twice) ({ at -> tap(at.x / size.width, 2) }) else null) { at -> tap(at.x / size.width, 1) } }
        .then(if (full) Modifier.pointerInput(Unit) { slides({ l, by -> slide(l, by) }, { pinch(it) }) } else Modifier)) {
        if (!elsewhere) AndroidView(factory = { FrameLayout(it).apply { clipChildren = true } }, update = { e.show(it) }, onRelease = { e.hide(it) }, modifier = Modifier.fillMaxSize())
        // The sound alone: said where the picture was, whose last frame would look stuck.
        if (play.audio) Column(Modifier.fillMaxSize().background(Color.Black), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            if (!buttons) { Icon(Icons.Rounded.Headphones, null, tint = Color.White, modifier = Modifier.size(40.dp)); Text(tr("Audio only"), color = Color.White, modifier = Modifier.padding(top = 8.dp)) }
        }
        if (!elsewhere && !play.audio) Captions(e, full, Modifier.align(Alignment.BottomCenter).padding(24.dp, if (buttons) 84.dp else 14.dp))
        if (play.error.isNotBlank() && !play.playing) Text(play.error, color = Color.White, textAlign = TextAlign.Center, maxLines = if (buttons) 2 else 5, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.align(if (buttons) Alignment.TopCenter else Alignment.BottomCenter).padding(24.dp, if (buttons) 44.dp else 12.dp))
        else if (play.buffering && !buttons) CircularProgressIndicator(Modifier.align(Alignment.Center).size(40.dp), color = Color.White, strokeWidth = 3.dp)
        // Said on the side it was tapped, and the level being set at the top.
        if (skipped != 0) Pill(if (skipped < 0) Icons.Rounded.FastRewind else Icons.Rounded.FastForward, Modifier.align(if (skipped < 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = if (full) 72.dp else 24.dp)) {
            Text(if (skipped < 0) tr("{n} s back", "n" to -skipped) else tr("{n} s ahead", "n" to skipped), color = Color.White, style = MaterialTheme.typography.labelLarge)
        }
        levelOf?.let { light -> Pill(if (light) Icons.Rounded.BrightnessMedium else Icons.AutoMirrored.Rounded.VolumeUp, Modifier.align(Alignment.TopCenter).padding(top = 24.dp)) {
            LinearProgressIndicator(progress = { level }, color = Color.White, trackColor = Color(0x55FFFFFF), modifier = Modifier.width(140.dp))
        } }
        if (buttons && locked) PlayerButton(Icons.Rounded.LockOpen, tr("Unlock"), 30.dp, Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp).size(60.dp).background(Color(0x99000000), RoundedCornerShape(30.dp))) { model.localLock(false); touched++ }
        else if (buttons) Box(Modifier.fillMaxSize().background(Color(0x80000000)).then(if (full) Modifier.windowInsetsPadding(WindowInsets.displayCutout) else Modifier)) {
            Column(Modifier.align(Alignment.TopStart).padding(16.dp, 10.dp, 56.dp, 0.dp)) {
                Text(play.title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (play.sub.isNotBlank()) Text(play.sub, color = Color(0xCCFFFFFF), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            PlayerButton(Icons.Rounded.Close, tr("Stop"), 24.dp, Modifier.align(Alignment.TopEnd), onStop)
            val t = time
            Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(if (full) 28.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (t?.seek == true) PlayerButton(Icons.Rounded.FastRewind, tr("{n} s back", "n" to t.skip), 30.dp) { act { e.skip(-t.skip) } }
                if (play.live) PlayerButton(Icons.Rounded.SkipPrevious, tr("Channel down"), 34.dp) { act { e.press("chdown") } }
                // While it loads the ring goes round the button, which still works.
                Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                    if (play.buffering) CircularProgressIndicator(Modifier.size(70.dp), color = Color.White, strokeWidth = 3.dp)
                    PlayerButton(if (play.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, if (play.paused) tr("Play") else tr("Pause"), if (play.buffering) 40.dp else 52.dp, Modifier.size(64.dp)) { act { e.go(play.paused) } }
                }
                if (play.live) PlayerButton(Icons.Rounded.SkipNext, tr("Channel up"), 34.dp) { act { e.press("chup") } }
                if (t?.seek == true && (t.kind != "live" || t.behind > 0)) PlayerButton(Icons.Rounded.FastForward, tr("{n} s ahead", "n" to t.skip), 30.dp) { act { e.skip(t.skip) } }
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = if (full) 20.dp else 4.dp)) {
                if (t != null) TimeBar(t, onMove = { touched++ }, onLive = { act { e.live() } }) { to -> act { e.seekTo(to) } }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PlayerButton(if (play.audio) Icons.Rounded.Videocam else Icons.Rounded.Headphones, if (play.audio) tr("Show the picture") else tr("Audio only"), 24.dp) { act { e.audio(!play.audio) } }
                    PlayerButton(Icons.Rounded.Subtitles, tr("Subtitles"), 24.dp) { open = "subs" }
                    if (play.live) PlayerButton(Icons.Rounded.SwapHoriz, tr("Last channel"), 24.dp) { act { e.press("last") } }
                    if (full && play.live) PlayerButton(Icons.AutoMirrored.Rounded.List, tr("Channels"), 24.dp) { open = "channels"; buttons = false }
                    PlayerButton(Icons.Rounded.MoreHoriz, tr("More"), 24.dp) { open = "more" }
                    if (full) {
                        PlayerButton(if (crop) Icons.Rounded.FitScreen else Icons.Rounded.ZoomOutMap, if (crop) tr("Whole picture") else tr("Fill the screen"), 24.dp) { act { cropTo(!crop) } }
                        PlayerButton(Icons.Rounded.Lock, tr("Lock the buttons"), 24.dp) { model.localLock(true); buttons = false }
                    }
                    Spacer(Modifier.weight(1f))
                    PlayerButton(if (full) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, if (full) tr("Leave full screen") else tr("Full screen"), 28.dp, onClick = onFull)
                }
            }
        }
        val id = model.tvs.collectAsStateWithLifecycle().value.firstOrNull { it.tv.local }?.tv?.id
        if (id != null && open == "channels" && full) {
            BackHandler { open = "" }
            Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(380.dp).background(Ink.copy(alpha = 0.94f)).clickable(remember { MutableInteractionSource() }, null) { }) {
                val lineup by model.lineup.collectAsStateWithLifecycle()
                val note by model.lineupNote.collectAsStateWithLifecycle()
                val now by model.nowState.collectAsStateWithLifecycle()
                LaunchedEffect(Unit) { model.loadLineup(id) }
                Channels(lineup, note, now?.channelKey.orEmpty(), System.currentTimeMillis(), onPlay = { c -> open = ""; model.playOnTv(id, c.k, c.name) },
                    onOpen = { model.loadLineup(id, true) }, onRetry = { model.loadLineup(id, true) }, onFav = { c, on -> model.favorite(id, c.k, on) }, onOptions = { })
            }
        } else if (id != null && (open == "subs" || open == "more")) PlayerSheets(model, id, open) { open = it }
    }
}

/* The bar with where playback is: the programme or the movie, its times at the ends.  Moved with a finger where there is
   something to go back to ([LocalTime.seek]); behind live, a button goes back to it. */
@Composable
private fun TimeBar(t: LocalTime, onMove: () -> Unit, onLive: () -> Unit, onSeek: (Long) -> Unit) {
    var held by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(t.at) { if (held != null) { delay(1500); held = null } }          // let go: the bar stays there until TiviBro is
    val vod = t.kind == "vod"
    val clock = remember { DateFormat.getTimeInstance(DateFormat.SHORT) }
    fun say(ms: Long) = if (vod) (ms / 1000).let { s -> if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) } else clock.format(Date(ms))
    val span = (t.to - t.from).coerceAtLeast(1)
    val at = held ?: ((t.at - t.from).toFloat() / span).coerceIn(0f, 1f)
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(say(if (vod || held != null || t.kind == "catchup") t.from + (at * span).toLong() else t.from), color = Color.White, style = MaterialTheme.typography.labelMedium)
        if (t.seek) Slider(at, { held = it; onMove() }, onValueChangeFinished = { held?.let { h ->
            val to = t.from + (h * span).toLong()
            onSeek(if (vod) to else to.coerceIn(minOf(t.floor, t.now), maxOf(t.floor, t.now)))
        } }, colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Accent, inactiveTrackColor = Color(0x66FFFFFF)), modifier = Modifier.weight(1f).height(30.dp).padding(horizontal = 10.dp))
        else LinearProgressIndicator(progress = { at }, color = Accent, trackColor = Color(0x66FFFFFF), modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
        if (t.behind > 0 || t.kind == "catchup") TextButton(onClick = onLive) { Text(tr("Back to live"), color = Color.White) }
        else Text(say(t.to), color = Color.White, style = MaterialTheme.typography.labelMedium)
    }
}

/* The subtitle or caption lines on now: TiviBro draws them on its own page, which isn't seen here. */
@Composable
private fun Captions(e: LocalEngine, full: Boolean, modifier: Modifier) {
    val text by e.captions.collectAsStateWithLifecycle()
    if (text.isNotBlank()) Text(text, color = Color.White, textAlign = TextAlign.Center, fontSize = if (full) 20.sp else 14.sp, lineHeight = if (full) 26.sp else 18.sp,
        modifier = modifier.background(Color(0x99000000)).padding(8.dp, 2.dp))
}

/* Subtitles, and More: the TV's quick buttons (QuickButtons.kt) for what plays, each opening its choices or acting at once. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerSheets(model: AppModel, id: String, open: String, set: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val link = remember(id) { QuickLink(model, id) }
    var sheet by remember { mutableStateOf<QuickItem?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { model.say(runCatching { model.sendSubtitles(id, uri) }.getOrElse { it.message ?: tr("Couldn't send it.") }) }
        set("")
    }
    if (open == "subs") { SubsSheet(model, id, onSendFile = { runCatching { pick.launch(arrayOf("*/*")) } }, onDismiss = { set("") }); return }
    sheet?.let { q -> key(q.id) { QuickSheet(link, q, onOther = { o -> sheet = link.now?.items?.firstOrNull { it.id == o } ?: QuickItem(o, QuickPrefs.name(o), "", false) }, onDismiss = { sheet = null; set("") }) }; return }
    LaunchedEffect(Unit) { while (true) { link.ask(); delay(4000) } }
    // Asked first, then opened at its full height: a sheet that grew while it slid in stayed as low as its first line.
    val items = link.now?.items
    if (items == null) {
        BackHandler { set("") }
        Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) { set("") }, contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(40.dp), color = Color.White, strokeWidth = 3.dp) }
        return
    }
    ModalBottomSheet(onDismissRequest = { set("") }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Panel) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp, 0.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { q -> QuickTileButton(q, Modifier.weight(1f)) {
                        when {
                            q.id == "subs" -> set("subs")
                            q.id in QUICK_SHEETS || q.id == "rec" && q.on -> sheet = q
                            else -> scope.launch { link.ask(JSONObject().put("id", q.id).put("run", true)); if (q.id == "info" || q.id == "versions") set("") }
                        }
                    } }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/* A few words or a level over the picture, for a moment. */
@Composable
private fun Pill(icon: ImageVector, modifier: Modifier, what: @Composable () -> Unit) {
    Row(modifier.background(Color(0xB3000000), RoundedCornerShape(24.dp)).padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp)); what()
    }
}

@Composable
private fun PlayerButton(icon: ImageVector, label: String, size: Dp, modifier: Modifier = Modifier, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = modifier) { Icon(icon, label, tint = Color.White, modifier = Modifier.size(size)) }
}
