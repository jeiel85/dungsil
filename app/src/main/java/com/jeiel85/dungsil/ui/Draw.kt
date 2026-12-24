package com.jeiel85.dungsil.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.jeiel85.dungsil.core.BODY
import com.jeiel85.dungsil.core.Course
import com.jeiel85.dungsil.core.HIGH
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** The colours of a night: the sky from top to bottom, the three rows of hills from far to near, and the edge of light on the nearest. */
class Look(val top: Color, val low: Color, val far: Color, val mid: Color, val near: Color, val rim: Color)

/** Four nights that come round: dusk, deep night, a green moonlit night, and the hour before dawn. */
val LOOKS = listOf(
    Look(Color(0xFF2A2559), Color(0xFFE39A78), Color(0xFF7A5578), Color(0xFF4B3866), Color(0xFF261F45), Color(0xFFF0B48A)),
    Look(Color(0xFF0B1433), Color(0xFF2E4F88), Color(0xFF233A6E), Color(0xFF172850), Color(0xFF0C1836), Color(0xFF6F8FCB)),
    Look(Color(0xFF08222E), Color(0xFF3B8089), Color(0xFF226069), Color(0xFF15434E), Color(0xFF0A2932), Color(0xFF8CCFC8)),
    Look(Color(0xFF2B2A60), Color(0xFFF2B0A6), Color(0xFF8A6C96), Color(0xFF574674), Color(0xFF2C2650), Color(0xFFFFD0B8)),
)
val CREAM = Color(0xFFFFF4DC)
val GLOW = Color(0xFFFFC56B)

/**
 * How the course lies on a screen. The sky is HIGH paces from the lowest ground to its top, and at least 75 paces of the way are seen across:
 * on a tall screen the sky does not fill the height, and what is left over is ground below and more sky above (which the lantern does not reach).
 * The lantern stays a little left of the middle and the course moves past it.
 */
class View(val w: Float, val h: Float, head: Float = 0f) {
    /** `head`: how much of the top is taken by words and buttons. The sky that can be flown in lies below it. */
    val scale = min((h - head) / HIGH, w / 75f)
    /** Where the lowest ground is on the screen. */
    val base = h - (h - head - HIGH * scale) * .45f
    val lantern = w * .3f
    fun x(pace: Float, camera: Float, share: Float = 1f) = lantern + (pace - camera * share) * scale
    fun y(pace: Float) = base - pace * scale
    /** The place along the way that is seen at a point of the screen. */
    fun pace(x: Float, camera: Float) = camera + (x - lantern) / scale
}

/** What of a flight is drawn. */
class Scene(val camera: Float, val y: Float, val rising: Float, val flame: Boolean, val got: BooleanArray, val popped: FloatArray, val clock: Float, val shake: Float)

/** The whole night: sky, moon, far hills, clouds, the ground of the course, its stars and the lantern. */
fun DrawScope.night(course: Course, look: Look, view: View, scene: Scene, art: Art) {
    val w = view.w; val h = view.h; val s = view.scale; val cam = scene.camera
    drawRect(Brush.verticalGradient(listOf(look.top, look.low), 0f, view.base - 6 * s))
    // Small far stars, the same for a course every time, drifting very slowly and winking.
    val random = Random(course.number * 31L); val span = w * 1.6f
    repeat(70) { k ->
        val x = ((random.nextFloat() * span - cam * s * .03f) % span + span) % span - w * .3f; val y = random.nextFloat() * view.base * .8f; val size = (.6f + random.nextFloat() * 1.1f) * s * .22f
        drawCircle(CREAM.copy(alpha = (.35f + .3f * sin(scene.clock * (1f + k % 5 * .3f) + k)) * (1f - y / view.base * .7f)), max(size, 1.2f), Offset(x, y))
    }
    // The moon, high on the right, almost still.
    val moon = min(w, h) * .2f; val moonAt = Offset(w * .78f - cam * s * .012f, max(moon * .9f, h * .16f))
    drawCircle(Brush.radialGradient(listOf(CREAM.copy(alpha = .28f), Color.Transparent), moonAt, moon * 1.5f), moon * 1.5f, moonAt)
    picture(art.moon, moonAt, moon)
    // Two rows of far hills, slower than the ground.
    hills(view, look.far, cam, .22f) { x -> 30f + 13f * sin(x * .013f + course.number) + 7f * sin(x * .031f + 1.7f) }
    // Clouds between the hills.
    val clouds = Random(course.number * 53L + 7)
    repeat(7) { k ->
        val at = k * 115f + clouds.nextFloat() * 70f; val high = 58f + clouds.nextFloat() * 34f; val wide = (24f + clouds.nextFloat() * 20f) * s; val which = art.clouds[clouds.nextInt(art.clouds.size)]
        val x = view.x(at, cam, .4f) + w * .2f
        if (x > -wide && x < w + wide) picture(which, Offset(x, view.y(high)), wide, alpha = .5f + clouds.nextFloat() * .3f)
    }
    hills(view, look.mid, cam, .5f) { x -> 17f + 9f * sin(x * .021f + 2f + course.number) + 5f * sin(x * .047f) }
    // The ground of the course itself, with a line of light along its edge.
    val edge = Path(); val ground = Path().apply { moveTo(0f, h) }
    var x = 0f
    while (x <= w + 6f) { val y = view.y(course.ground(view.pace(x, cam))); ground.lineTo(x, y); if (x == 0f) edge.moveTo(x, y) else edge.lineTo(x, y); x += 6f }
    ground.lineTo(w, h); ground.close()
    drawPath(ground, look.near); drawPath(edge, look.rim.copy(alpha = .55f), style = Stroke(max(1.5f, s * .35f)))
    // Where the course ends: a faint pillar of light.
    val end = view.x(course.length, cam); if (end < w + 40f) drawRect(Brush.horizontalGradient(listOf(Color.Transparent, CREAM.copy(alpha = .16f), Color.Transparent), end - 9 * s, end + 9 * s), Offset(end - 9 * s, 0f), Size(18 * s, view.y(course.ground(course.length))))
    // The stars to gather; one just gathered swells and fades.
    val size = max(5.5f * s, 20f)
    for ((k, star) in course.stars.withIndex()) {
        val sx = view.x(star.x, cam); if (sx < -size || sx > w + size) continue
        val at = Offset(sx, view.y(star.y + .6f * sin(scene.clock * 2.2f + k)))
        if (!scene.got[k]) { drawCircle(Brush.radialGradient(listOf(GLOW.copy(alpha = .3f), Color.Transparent), at, size), size, at); picture(art.star, at, size) }
        else { val t = (scene.clock - scene.popped[k]) / .35f; if (t in 0f..1f) picture(art.star, Offset(at.x, at.y - t * size * .6f), size * (1f + t * .8f), alpha = 1f - t) }
    }
    // The lantern: its light, brighter while the flame burns, and itself, leaning a little the way it goes.
    val body = 2 * BODY * 1.3f * s; val at = Offset(view.lantern + scene.shake, view.y(scene.y))
    val light = body * (if (scene.flame) 1.9f else 1.35f) * (1f + .04f * sin(scene.clock * 9f))
    drawCircle(Brush.radialGradient(listOf(GLOW.copy(alpha = if (scene.flame) .5f else .26f), Color.Transparent), at, light), light, at)
    picture(art.lantern, at, body * art.lantern.width / art.lantern.height, turn = (-scene.rising * .25f).coerceIn(-7f, 7f))
}

/** A row of hills filling the screen below a line that is given in paces, moving at a share of the ground's speed. */
private fun DrawScope.hills(view: View, colour: Color, camera: Float, share: Float, high: (Float) -> Float) {
    val path = Path().apply { moveTo(0f, view.h) }; var x = 0f
    while (x <= view.w + 8f) { path.lineTo(x, view.y(high(camera * share + (x - view.lantern) / view.scale))); x += 8f }
    path.lineTo(view.w, view.h); path.close(); drawPath(path, colour)
}

/** The pictures of the game. */
class Art(val lantern: ImageBitmap, val moon: ImageBitmap, val star: ImageBitmap, val clouds: List<ImageBitmap>)

/** A picture drawn with its middle at a place, as wide as asked (its height follows), turned by some degrees. */
fun DrawScope.picture(image: ImageBitmap, middle: Offset, width: Float, turn: Float = 0f, alpha: Float = 1f) {
    val height = width * image.height / image.width
    rotate(turn, middle) {
        drawImage(image, dstOffset = IntOffset((middle.x - width / 2).toInt(), (middle.y - height / 2).toInt()), dstSize = IntSize(max(1, width.toInt()), max(1, height.toInt())), alpha = alpha)
    }
}
