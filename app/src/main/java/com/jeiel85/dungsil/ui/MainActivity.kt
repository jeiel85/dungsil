package com.jeiel85.dungsil.ui

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.jeiel85.dungsil.R
import com.jeiel85.dungsil.core.Book
import com.jeiel85.dungsil.core.Course
import com.jeiel85.dungsil.core.Flight
import com.jeiel85.dungsil.core.TICK
import kotlin.math.sin

class MainActivity : ComponentActivity() {
    private lateinit var sound: Sound
    /** How many times the game has gone out of sight: a flight on its way waits from then on. A count and not a yes or no, because the screen may not be looked at again
     *  until the game is back in sight, and would then see no change. */
    private val pauses = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sound = Sound(this)
        val sp = getSharedPreferences("play", Context.MODE_PRIVATE)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        setContent {
            val book = remember { Book(sp.getString("book", "").orEmpty()) }
            var on by remember { mutableStateOf(sp.getBoolean("sound", true)) }
            sound.on = on
            MaterialTheme(darkColorScheme(primary = CREAM, onPrimary = Color(0xFF1B2A4E), surface = Color(0xFF16213F), onSurface = CREAM)) {
                Sky(book, sound, on, pauses.intValue, setSound = { on = !on; sp.edit { putBoolean("sound", on) } }, save = { sp.edit { putString("book", it) } })
            }
        }
    }
    override fun onPause() { pauses.intValue++; sound.flame(false); super.onPause() }  // the flame's sound goes on by itself, so it is put out here and not left to the next frame
    override fun onDestroy() { sound.release(); super.onDestroy() }
}

/** Where a flight is: waiting to rise, on its way, stopped in the middle, or at its end. */
private enum class Phase { READY, FLYING, WAITING, DONE }

/**
 * The whole game: one course at a time, flown by holding a finger down.
 * `ahead` and `listed` are asked for by the previews only: a flight already flown some ticks by the course's own pilot, and the list of nights open.
 */
@Composable
internal fun Sky(book: Book, sound: Sounds, soundOn: Boolean, pauses: Int, setSound: () -> Unit, save: (String) -> Unit, ahead: Int = 0, listed: Boolean = false) {
    val art = Art(ImageBitmap.imageResource(R.drawable.lantern), ImageBitmap.imageResource(R.drawable.moon), ImageBitmap.imageResource(R.drawable.star),
        listOf(ImageBitmap.imageResource(R.drawable.cloud_1), ImageBitmap.imageResource(R.drawable.cloud_2), ImageBitmap.imageResource(R.drawable.cloud_3)))
    // Which course, and which try at it: either changing begins a new flight.
    var number by remember { mutableIntStateOf(book.next) }
    var attempt by remember { mutableIntStateOf(0) }
    var list by remember { mutableStateOf(listed) }

    key(number, attempt) {
        val course = remember { Course(number) }
        val flight = remember { Flight(course).also { f -> repeat(ahead) { t -> f.step(course.pilot.getOrElse(t) { false }) } } }
        var phase by remember { mutableStateOf(if (flight.done) Phase.DONE else if (ahead > 0) Phase.WAITING else Phase.READY) }
        // The flight is not made of things Compose watches: whatever shows it reads this count first, and every frame raises it.
        var frame by remember { mutableIntStateOf(0) }
        /** Whether a finger is down, as the gesture below sees it; the flame burns while one is and the flight is on its way. */
        val held = remember { booleanArrayOf(ahead > 0 && course.pilot.getOrElse(ahead) { false }) }
        /** When each star was gathered, by the night's clock, for the moment it swells and fades; long ago for those not gathered yet. */
        val popped = remember { FloatArray(course.stars.size) { -9f } }
        val clock = remember { floatArrayOf(ahead * TICK, 0f) }  // seconds the night has been looked at, and the lantern's shake after a bump
        var kept by remember { mutableStateOf(if (flight.done) book.most(number) else null) }

        fun finish() { val before = book.most(number); book.keep(flight); save(book.log); kept = before; phase = Phase.DONE; sound.flame(false); sound.landed() }

        // Time: as many ticks of the flight as the frame took, so that it flies alike on a fast and on a slow screen.
        LaunchedEffect(Unit) {
            var last = withFrameNanos { it }; var owed = 0f; var burning = false
            while (true) {
                val now = withFrameNanos { it }; val took = ((now - last) / 1e9f).coerceIn(0f, .1f); last = now
                clock[0] += took; clock[1] *= .86f
                if (phase == Phase.FLYING) {
                    owed += took
                    while (owed >= TICK && !flight.done) {
                        owed -= TICK; val did = flight.step(held[0])
                        if (did.gathered > 0) { sound.star(flight.run); for (k in flight.got.indices) if (flight.got[k] && popped[k] < -1f) popped[k] = clock[0] }
                        if (did.bumped) { sound.bump(); clock[1] = 5f }
                    }
                    if (held[0] != burning) { burning = held[0]; sound.flame(burning) }
                    if (flight.done) finish()
                } else if (burning) { burning = false; sound.flame(false) }
                frame++
            }
        }
        // Out of sight, a flight waits; so it does when the list of nights is opened or back is pressed.
        LaunchedEffect(pauses, list) { if (phase == Phase.FLYING) { phase = Phase.WAITING; held[0] = false } }
        BackHandler(phase == Phase.FLYING) { phase = Phase.WAITING; held[0] = false }

        val look = LOOKS[course.season]
        BoxWithConstraints(Modifier.fillMaxSize().background(look.top)) {
            // How much of the top the words and buttons take: the sky the lantern can fly in begins below them.
            var head by remember { mutableIntStateOf(0) }
            val view = remember(constraints.maxWidth, constraints.maxHeight, head) { View(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat(), head.toFloat()) }
            val seen = frame  // read here, so that the words below follow the flight
            val words = "${number}번째 밤, 별 ${flight.gathered}/${course.stars.size}" + when (phase) { Phase.READY -> ", 누르면 떠올라요"; Phase.WAITING -> ", 멈춤"; Phase.DONE -> ", 다 날았어요"; else -> "" }
            Canvas(
                Modifier.fillMaxSize().semantics { contentDescription = words }.pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(); held[0] = true
                        if (phase == Phase.READY || phase == Phase.WAITING) phase = Phase.FLYING
                        try { do { val event = awaitPointerEvent() } while (event.changes.any { it.pressed }) } finally { held[0] = false }
                    }
                },
            ) {
                if (frame < 0) return@Canvas
                night(course, look, view, Scene(flight.x, flight.y, flight.rising, held[0] && phase == Phase.FLYING, flight.got, popped, clock[0], clock[1] * sin(clock[0] * 60f)), art)
            }

            // Above: which night, the stars gathered, and how far along the way; the sound and the list of nights.
            Column(Modifier.fillMaxWidth().onSizeChanged { head = it.height }.safeDrawingPadding().padding(start = 16.dp, end = 6.dp, top = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${number}번째 밤", color = CREAM.copy(alpha = .8f), fontSize = 13.sp, lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (seen >= 0) "별 ${flight.gathered}/${course.stars.size}" else "", color = CREAM, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    Tool(if (soundOn) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff, if (soundOn) "소리 끄기" else "소리 켜기", setSound)
                    Tool(Icons.AutoMirrored.Outlined.FormatListBulleted, "밤 고르기") { list = true }
                }
                // How far along the way: a thin line that fills.
                Box(Modifier.padding(top = 6.dp, end = 10.dp).fillMaxWidth().height(3.dp).clip(CircleShape).background(CREAM.copy(alpha = .18f))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(if (seen >= 0) (flight.x / course.length).coerceIn(0f, 1f) else 0f).background(CREAM.copy(alpha = .8f)))
                }
            }

            // Before the flight and while it waits: what a finger does.
            if (phase == Phase.READY || phase == Phase.WAITING) Column(Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = 28.dp, start = 24.dp, end = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (phase == Phase.READY) "누르고 있으면 올라가고, 떼면 내려가요" else "누르면 이어서 날아요", color = CREAM, fontSize = 16.sp, lineHeight = 22.sp, textAlign = TextAlign.Center)
                book.most(number)?.let { if (phase == Phase.READY) Text("가장 많이 모은 별 $it/${course.stars.size}", Modifier.padding(top = 4.dp), color = CREAM.copy(alpha = .7f), fontSize = 13.sp, lineHeight = 17.sp) }
            }

            // At the end: the stars of this flight, the most of any flight here, again or on to the next night.
            if (phase == Phase.DONE) Column(
                Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(16.dp).widthIn(max = 420.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0xE616213F)).border(1.dp, CREAM.copy(alpha = .25f), RoundedCornerShape(24.dp)).padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("별 ${flight.gathered}/${course.stars.size}", color = CREAM, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold)
                val before = kept
                Text(
                    "이어서 모은 별 ${flight.best}" + if (before != null) " · 지난 최고 $before" else "",
                    Modifier.padding(top = 2.dp, bottom = 14.dp), color = CREAM.copy(alpha = .75f), fontSize = 14.sp, lineHeight = 19.sp, textAlign = TextAlign.Center,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton({ book.choose(number); save(book.log); attempt++ }, Modifier.weight(1f).height(50.dp), shape = RoundedCornerShape(25.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = CREAM)) { Text("다시", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                    Button({ book.choose(number + 1); save(book.log); number = book.next; attempt++ }, Modifier.weight(1f).height(50.dp), shape = RoundedCornerShape(25.dp), colors = ButtonDefaults.buttonColors(CREAM, Color(0xFF1B2A4E))) { Text("다음 밤", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }

    if (list) Nights(book, number, back = { list = false }) { chosen -> book.choose(chosen); save(book.log); list = false; if (chosen != number) number = chosen else attempt++ }
}

/** The nights flown and the next one, to choose from. */
@Composable
private fun Nights(book: Book, current: Int, back: () -> Unit, choose: (Int) -> Unit) {
    BackHandler(onBack = back)
    Column(Modifier.fillMaxSize().background(Color(0xF20E1730)).clickable(interactionSource = null, indication = null) { }.safeDrawingPadding()) {
        Row(Modifier.height(56.dp).padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Tool(Icons.AutoMirrored.Outlined.ArrowBack, "뒤로", back)
            Text("밤 고르기", color = CREAM, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        val nights = (1..book.flown + 1).toList()
        LazyColumn(Modifier.fillMaxSize(), state = rememberLazyListState((current - 3).coerceAtLeast(0)), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(nights.size) { i ->
                val n = nights[i]; val most = book.most(n); val look = LOOKS[(n - 1) % LOOKS.size]
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp)).background(look.mid).border(if (n == current) 2.dp else 0.dp, if (n == current) CREAM else Color.Transparent, RoundedCornerShape(16.dp))
                        .clickable(role = Role.Button) { choose(n) }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${n}번째 밤", Modifier.weight(1f), color = CREAM, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(if (most != null) "별 $most/${remember(n) { Course(n).stars.size }}" else "아직 안 날아 봄", color = CREAM.copy(alpha = .8f), fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun Tool(icon: ImageVector, label: String, onClick: () -> Unit) =
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = label, role = Role.Button, onClick = onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(26.dp), CREAM)
    }
