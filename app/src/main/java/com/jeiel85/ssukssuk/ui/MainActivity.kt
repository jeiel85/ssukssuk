package com.jeiel85.ssukssuk.ui

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.jeiel85.ssukssuk.core.Growing
import com.jeiel85.ssukssuk.core.Patch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

class MainActivity : ComponentActivity() {
    private lateinit var sound: Sound
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sound = Sound(this)
        val sp = getSharedPreferences("play", Context.MODE_PRIVATE)
        setContent {
            var number by remember { mutableIntStateOf(sp.getInt("patch", 1)) }
            var album by rememberSaveable { mutableStateOf(false) }
            var on by remember { mutableStateOf(sp.getBoolean("sound", true)) }
            val growing = remember(number) { Growing(Patch(number), sp.getString("log", "").orEmpty()) }
            val hour = if (album) SKIES[0] else growing.patch.sky
            sound.on = on
            LaunchedEffect(hour) { (if (hour.ground.luminance() < .4f) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)).let { enableEdgeToEdge(it, it) } }
            MaterialTheme(lightColorScheme(primary = hour.ink, surface = hour.ground, onSurface = hour.ink)) {
                Box(Modifier.fillMaxSize().background(hour.ground)) {
                    if (album) Album(if (growing.done) number else number - 1, hour) { album = false }
                    else key(number) {
                        Play(growing, sound, on, { on = !on; sp.edit { putBoolean("sound", on) } }, { sp.edit { putString("log", it) } }, { album = true }) {
                            sp.edit { putInt("patch", number + 1); putString("log", "") }; number++
                        }
                    }
                }
            }
        }
    }
    override fun onDestroy() { sound.release(); super.onDestroy() }
}

private val WORDS = listOf("작은 것이 모여 큰 것이 돼요.", "천천히 밀어도 자라요.", "막히면 바람이 도와줘요.", "오늘도 한 뼘 자랐어요.", "기다린 만큼 푸르러요.")
private val PUSHES = listOf("위로 밀기", "오른쪽으로 밀기", "아래로 밀기", "왼쪽으로 밀기")
private val GROWN = listOf("", "씨앗이", "새싹이", "잎이", "꽃봉오리가", "꽃이", "열매가", "나무가", "큰 나무가")

/** A thing on its way to become one with another, or blown off by the wind: where it was shown, where it goes, and how far it has got from 0 to 1. */
private class Ghost(val size: Int, val from: Offset, val to: Offset, val blown: Boolean) { var t = 0f }
private class Mote(var at: Offset, val speed: Offset, var life: Float, val size: Float, val beat: Float)

@Composable
private fun Play(growing: Growing, sound: Sound, soundOn: Boolean, setSound: () -> Unit, save: (String) -> Unit, album: () -> Unit, next: () -> Unit) {
    val patch = growing.patch; val sky = patch.sky; val side = patch.side
    val haptic = LocalHapticFeedback.current; val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    var time by remember { mutableFloatStateOf(0f) }
    var finished by remember { mutableStateOf(growing.done) }
    // Where every thing is shown, by its number, in cells: it glides to the cell it lies on.
    val shown = remember { HashMap<Int, Offset>() }
    // Things that have just come up or grown, by number: below 0 they wait for those that made them to arrive, then they swell to 1.
    val pops = remember { HashMap<Int, Float>() }
    val ghosts = remember { ArrayList<Ghost>() }
    val motes = remember { ArrayList<Mote>() }
    // Seconds the patch is still moving after a push; it is done only when this has run out.
    var busy by remember { mutableFloatStateOf(0f) }
    // A push that moved nothing gives the whole patch a small nudge that way: the way, and how far it has got from 0 to 1.
    var nudge by remember { mutableIntStateOf(-1) }; var nudged by remember { mutableFloatStateOf(1f) }
    var winds by remember { mutableIntStateOf(0) }; var telling by remember { mutableStateOf(false) }
    LaunchedEffect(winds) { if (winds > 0) { telling = true; delay(2800); telling = false } }
    // The help is worked out beside the game; while it is, another press waits.
    var thinking by remember { mutableStateOf(false) }

    fun spot(cell: Int) = Offset((cell % side).toFloat(), (cell / side).toFloat())
    /** Everything is shown where it lies, at once. */
    fun settle() { shown.clear(); pops.clear(); ghosts.clear(); for (cell in 0 until patch.cells) { val id = growing.id(cell); if (id >= 0) shown[id] = spot(cell) } }
    remember { settle(); 0 }

    /** Pushes everything [way], and the screen follows; a push that moves nothing only nudges. */
    fun push(way: Int) {
        if (growing.done) return
        val made = growing.push(way)
        if (made == null) { nudge = way; nudged = 0f; sound.tok(.1f); return }
        for (s in made.slides) if (s.into >= 0) { ghosts += Ghost(s.size, shown[s.id] ?: spot(s.from), spot(s.to), false); shown.remove(s.id) }
        for ((id, cell, _) in made.grown) { shown[id] = spot(cell); pops[id] = -.55f }
        made.sown?.let { (id, cell, _) -> shown[id] = spot(cell); pops[id] = -.7f }
        for (cell in made.swept) { val at = spot(cell); ghosts += Ghost(made.sweptSize, at, at + Offset(1.6f, -.5f), true) }
        // What the wind took is no longer on the patch: its picture is with the ghosts.
        shown.keys.retainAll((0 until patch.cells).map { growing.id(it) }.filter { it >= 0 }.toSet())
        if (made.swept.isNotEmpty()) winds++
        busy = .5f; version++; save(growing.log)
        if (made.grown.isNotEmpty()) { sound.place(made.grown.maxOf { it.third }); haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) } else sound.tok(.12f)
    }

    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val px = LocalDensity.current.density
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        val wide = w > h; val bar = 60 * px; val gap = 12 * px
        // On a screen wider than tall the patch takes the whole height and the bars stand in the column beside it.
        val area = if (wide) Rect(gap, gap, w * .58f, h - gap) else Rect(gap, bar + 48 * px, w - gap, h - bar - 4 * px)
        val plot = remember(w, h) { Plot(patch, area, 96 * px) }
        val c = plot.c

        LaunchedEffect(w, h) {
            var last = 0L
            while (true) withFrameNanos { t ->
                val dt = if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(.04f); last = t
                var moving = false
                for (cell in 0 until patch.cells) {
                    val id = growing.id(cell); if (id < 0) continue
                    val to = spot(cell); val at = shown[id] ?: to
                    if (abs(at.x - to.x) > .004f || abs(at.y - to.y) > .004f) { shown[id] = at + (to - at) * minOf(1f, dt * 22f); moving = true } else shown[id] = to
                }
                // The patch is drawn anew only while something on it moves.
                if (moving || ghosts.isNotEmpty() || pops.isNotEmpty() || nudged < 1f || busy > 0f || finished || motes.isNotEmpty()) time += dt
                ghosts.removeAll { g -> g.t += dt / (if (g.blown) .6f else .13f); g.t >= 1f }
                for (id in pops.keys.toList()) { val v = pops.getValue(id) + dt / .16f; if (v >= 1f) pops.remove(id) else pops[id] = v }
                if (nudged < 1f) nudged = (nudged + dt / .22f).coerceAtMost(1f)
                if (busy > 0f) busy -= dt
                if (growing.done && busy <= 0f && !finished) { finished = true; sound.bowl(); haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                motes.removeAll { f -> f.at += f.speed * dt; f.life -= dt * .14f; f.life <= 0 }
                if (finished && motes.size < 26 && Random.nextFloat() < dt * 5) motes += Mote(Offset(Random.nextFloat() * w, h * (.1f + Random.nextFloat() * .7f)), Offset((Random.nextFloat() - .5f) * 24 * px, -(10 + Random.nextFloat() * 22) * px), 1f, (1.8f + Random.nextFloat() * 2.2f) * px, Random.nextFloat() * 6f)
            }
        }

        val saying = if (version >= 0 && finished) "${patch.number}번째 화단에 ${GROWN[patch.goal]} 자랐어요" else "${patch.number}번째 화단, 가로세로 ${side}칸, ${NAMES[patch.goal]}까지 키워요. 지금 가장 큰 것은 ${NAMES[growing.best]}"
        val actions = if (version >= 0 && !growing.done) (0..3).map { way -> androidx.compose.ui.semantics.CustomAccessibilityAction(PUSHES[way]) { push(way); true } } else emptyList()
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = saying; customActions = actions }.pointerInput(w, h) {
            val reach = 22 * px
            awaitEachGesture {
                val down = awaitFirstDown(); down.consume(); var pushed = false
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    // A touch that the system takes away comes as a lift already used up: it pushes nothing.
                    val taken = !change.pressed && change.isConsumed
                    change.consume()
                    // One push a stroke, as soon as the finger has gone far enough one way; a quick stroke may come as nothing but its lift.
                    val d = change.position - down.position
                    if (!pushed && !taken && maxOf(abs(d.x), abs(d.y)) > reach) { pushed = true; push(if (abs(d.x) > abs(d.y)) (if (d.x > 0) Patch.RIGHT else Patch.LEFT) else (if (d.y > 0) Patch.DOWN else Patch.UP)) }
                    if (!change.pressed) break
                }
            }
        }) {
            time; version
            bed(plot, sky)
            // A push that moved nothing leans everything a little that way and back.
            val lean = if (nudged < 1f && nudge >= 0) listOf(Offset(0f, -1f), Offset(1f, 0f), Offset(0f, 1f), Offset(-1f, 0f))[nudge] * (sin(Math.PI.toFloat() * nudged) * .06f) else Offset.Zero
            if (patch.rock >= 0) rock(plot.middle(patch.rock), c)
            for (g in ghosts) if (!g.blown) { val at = g.from + (g.to - g.from) * g.t; thing(plot.middle(at.x, at.y), c, g.size) }
            for (cell in 0 until patch.cells) {
                val id = growing.id(cell); if (id < 0) continue
                val at = (shown[id] ?: spot(cell)) + lean; val pop = pops[id]
                if (pop != null && pop < 0f) continue
                // Something new swells a little past its size and settles.
                thing(plot.middle(at.x, at.y), c, growing.at(cell), grow = if (pop == null) 1f else .4f + .6f * pop + .18f * sin(Math.PI.toFloat() * pop))
            }
            for (g in ghosts) if (g.blown) { val at = g.from + (g.to - g.from) * (g.t * g.t); thing(plot.middle(at.x, at.y), c, g.size, alpha = 1f - g.t, grow = 1f - .3f * g.t) }
            for (f in motes) { val a = (f.life * 3).coerceAtMost(1f); drawCircle(Color.White.copy(alpha = .85f * a), f.size * (.8f + .2f * sin(time * 3f + f.beat)), f.at + Offset(sin(time * 1.3f + f.beat) * 6 * px, 0f)) }
        }
        // The patch as a screen reader meets it, cell by cell.
        if (version >= 0) for (cell in 0 until patch.cells) {
            val size = growing.at(cell)
            val words = "${cell / side + 1}행 ${cell % side + 1}열 " + when (size) { 0 -> "빈 칸"; Growing.ROCK -> "돌"; else -> NAMES[size] }
            val m = plot.middle(cell)
            Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset((m.x - c / 2).roundToInt(), (m.y - c / 2).roundToInt()) }.size((c / px).dp).semantics { contentDescription = words })
        }
        Column(Modifier.align(Alignment.TopEnd).fillMaxWidth(if (wide) .42f else 1f)) {
            Row(Modifier.fillMaxWidth().height(60.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${patch.number}번째 화단", fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = sky.ink, maxLines = 1, softWrap = false)
                    Text(if (version >= 0) "${growing.count}번 밀기 · ${NAMES[patch.goal]}까지" else "", color = sky.ink, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
                Tool(if (soundOn) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff, if (soundOn) "소리 끄기" else "소리 켜기", sky.ink, setSound)
                Tool(Icons.Outlined.GridView, "가꾼 화단 보기", sky.ink, album)
            }
            // What grows into what, up to what this patch asks for; what has grown already stands out.
            val told = "차례: " + (1..patch.goal).joinToString(", ") { NAMES[it] }
            Row(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 18.dp).semantics(mergeDescendants = true) { contentDescription = told }, verticalAlignment = Alignment.CenterVertically) {
                val best = if (version >= 0) growing.best else 0
                for (size in 1..patch.goal) Canvas(Modifier.weight(1f, fill = false).size(34.dp)) { picture(center, this.size.minDimension, size, alpha = if (size <= best) 1f else .32f) }
            }
        }
        if (!finished) Row(Modifier.align(if (wide) Alignment.BottomEnd else Alignment.BottomCenter).fillMaxWidth(if (wide) .42f else 1f).height(60.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (telling) "움직일 곳이 없어 바람이 작은 것들을 데려갔어요" else if (patch.number < 3) "밀면 모두 한쪽으로 가요. 같은 것 둘이 만나면 한 뼘 자라요" else "",
                Modifier.weight(1f).padding(start = 4.dp), color = sky.ink, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Tool(Icons.AutoMirrored.Outlined.Undo, "하나 되돌리기", sky.ink) { if (growing.undo()) { settle(); busy = 0f; version++; save(growing.log); sound.tok(.18f) } }
            Tool(Icons.Outlined.Lightbulb, "하나 밀어 주기", sky.ink) {
                if (thinking || growing.done) return@Tool
                // The push is looked for away from the screen's own work, and made only if nothing was pushed meanwhile.
                thinking = true; val log = growing.log
                scope.launch {
                    val way = try { withContext(Dispatchers.Default) { Growing.suggest(patch, log) } } finally { thinking = false }
                    if (way != null && log == growing.log) push(way)
                }
            }
        }
        // On a wide screen the panel stays under the top bar, so the sound and album buttons can still be pressed; a window too low for both gives the panel all of its height.
        AnimatedVisibility(finished, Modifier.align(if (wide) Alignment.CenterEnd else Alignment.BottomCenter).padding(top = if (wide && h / px >= 360) 104.dp else 0.dp).fillMaxWidth(if (wide) .42f else 1f), enter = slideInVertically { it / 2 } + fadeIn()) {
            Column(Modifier.verticalScroll(rememberScrollState()).background(sky.ground.copy(alpha = .9f)).padding(24.dp)) {
                Text("${growing.count}번 밀어\n${GROWN[patch.goal]} 자랐어요", color = sky.ink, fontSize = 30.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold)
                Text((if (growing.winds == 0) "바람 없이 키웠어요. " else "바람이 ${growing.winds}번 도와줬어요. ") + WORDS[patch.number % WORDS.size], Modifier.padding(top = 8.dp, bottom = 20.dp), color = sky.ink, fontSize = 16.sp)
                Button(next, Modifier.widthIn(max = 360.dp).fillMaxWidth().height(56.dp), shape = RoundedCornerShape(28.dp), colors = ButtonDefaults.buttonColors(sky.ink, sky.ground)) { Text("다음 화단으로", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun Tool(icon: ImageVector, name: String, ink: Color, onClick: () -> Unit) = IconButton(onClick) { Icon(icon, name, tint = ink) }

@Composable
private fun Album(done: Int, hour: Sky, back: () -> Unit) {
    BackHandler(onBack = back)
    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = WindowInsets.safeDrawing.add(WindowInsets(16.dp, 0.dp, 16.dp, 24.dp)).asPaddingValues(), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(bottom = 8.dp)) {
                IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로", tint = hour.ink) }
                Text(if (done == 0) "아직 가꾼 화단이\n없어요" else "가꾼 화단\n${done}곳", fontSize = 28.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold, color = hour.ink)
            }
        }
        items(done) { k ->
            val i = done - k
            // Drawn once and off the main thread, so that scrolling only moves pictures.
            val card by produceState<Pair<Patch, ImageBitmap>?>(null, i) { value = withContext(Dispatchers.Default) { Patch(i).let { it to portrait(it) } } }
            val light = card?.first?.sky ?: hour
            Column(Modifier.clip(RoundedCornerShape(20.dp)).background(if (card == null) hour.ink.copy(alpha = .08f) else lerpGround(light))) {
                Canvas(Modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = "${i}번째 화단" }) {
                    card?.let { drawImage(it.second, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Medium) }
                }
                Text("${i}번째 · ${light.name}", Modifier.padding(start = 14.dp, bottom = 12.dp), color = if (card == null) hour.ink else light.ink, fontSize = 14.sp)
            }
        }
    }
}

/** A card is a little apart from the page it lies on, also when both have the same light. */
private fun lerpGround(hour: Sky) = androidx.compose.ui.graphics.lerp(hour.ground, hour.ink, .07f)
