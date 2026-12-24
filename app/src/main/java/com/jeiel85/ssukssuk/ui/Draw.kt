package com.jeiel85.ssukssuk.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.jeiel85.ssukssuk.core.Patch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The light a patch lies in. */
class Sky(val name: String, ground: Long, soil: Long, ink: Long) { val ground = Color(ground); val soil = Color(soil); val ink = Color(ink) }
val SKIES = listOf(Sky("아침 화단", 0xFFF1F6E6, 0xFFC9A982, 0xFF33492B), Sky("한낮 화단", 0xFFE4F2EE, 0xFFC4A584, 0xFF1F4640), Sky("노을 화단", 0xFFF9E9DC, 0xFFC79F7C, 0xFF5A3421), Sky("달밤 화단", 0xFF1B2636, 0xFF4A4352, 0xFFE8EEF7))
val Patch.sky get() = SKIES[(number - 1) % SKIES.size]
/** What grows, by its size, as a screen reader says it. */
val NAMES = listOf("", "씨앗", "새싹", "잎", "꽃봉오리", "꽃", "열매", "나무", "큰 나무")
private val TINTS = listOf(0xFFF3E8D4, 0xFFF3E8D4, 0xFFE6EFCF, 0xFFD6EAC3, 0xFFF8E1E6, 0xFFFAD3DD, 0xFFFCE2BD, 0xFFCDE7C6, 0xFFBEE2D4).map { Color(it) }
private val GREEN = Color(0xFF58B368); private val STEM = Color(0xFF3E8E4E); private val BARK = Color(0xFF8A5A36)

/** Where the cells of a patch lie in [area]; the same for the screen and the touches. */
class Plot(val patch: Patch, area: Rect, most: Float) {
    /** A split screen can leave no room at all; the cells are then small, never of no size. */
    val c = minOf(area.width / (patch.side + .3f), area.height / (patch.side + .3f), most).coerceAtLeast(4f)
    val left = area.center.x - patch.side * c / 2
    val top = area.center.y - patch.side * c / 2
    val board = Rect(left, top, left + patch.side * c, top + patch.side * c)
    /** The middle of the cell in column [x] and row [y], which need not be whole while a thing slides. */
    fun middle(x: Float, y: Float) = Offset(left + (x + .5f) * c, top + (y + .5f) * c)
    fun middle(cell: Int) = middle((cell % patch.side).toFloat(), (cell / patch.side).toFloat())
}

/** The bed of soil with a hollow for every cell. */
fun DrawScope.bed(plot: Plot, sky: Sky) {
    val c = plot.c; val rim = c * .13f; val b = plot.board
    drawRoundRect(lerp(sky.soil, Color.Black, .25f), b.topLeft - Offset(rim, rim - c * .07f), Size(b.width + rim * 2, b.height + rim * 2), CornerRadius(c * .22f))
    drawRoundRect(sky.soil, b.topLeft - Offset(rim, rim), Size(b.width + rim * 2, b.height + rim * 2), CornerRadius(c * .22f))
    val hollow = lerp(sky.soil, Color.Black, .12f)
    for (cell in 0 until plot.patch.cells) { val m = plot.middle(cell); drawRoundRect(hollow, m - Offset(c * .44f, c * .44f), Size(c * .88f, c * .88f), CornerRadius(c * .16f)) }
}

/** The rock that never moves. */
fun DrawScope.rock(at: Offset, c: Float) {
    drawOval(Color.Black.copy(alpha = .16f), at + Offset(-c * .36f, -c * .2f), Size(c * .72f, c * .58f))
    drawOval(Color(0xFF8D949B), at + Offset(-c * .36f, -c * .3f), Size(c * .72f, c * .58f)); drawOval(Color(0xFFA9B0B6), at + Offset(-c * .3f, -c * .28f), Size(c * .46f, c * .3f))
    drawOval(Color(0xFFC6CCD1), at + Offset(-c * .2f, -c * .22f), Size(c * .16f, c * .08f))
}

/** A thing of [size] on its tile, with its middle at [at]. [alpha] fades it and [grow] scales it. */
fun DrawScope.thing(at: Offset, c: Float, size: Int, alpha: Float = 1f, grow: Float = 1f) {
    if (alpha <= 0f || c <= 0f || grow <= 0f || size !in 1..Patch.TOP) return
    val s = c * .88f * grow; val round = CornerRadius(s * .18f); val tint = TINTS[size]
    drawRoundRect(lerp(tint, Color.Black, .2f).copy(alpha = alpha), Offset(at.x - s / 2, at.y - s / 2 + s * .06f), Size(s, s), round)
    drawRoundRect(tint.copy(alpha = alpha), Offset(at.x - s / 2, at.y - s / 2), Size(s, s), round)
    picture(at, s * .86f, size, alpha)
}

/** The picture of a thing of [size] in a square of side [s] about [o], without its tile. */
fun DrawScope.picture(o: Offset, s: Float, size: Int, alpha: Float = 1f) {
    fun p(x: Float, y: Float) = Offset(o.x + x * s, o.y + y * s)
    val green = GREEN.copy(alpha = alpha); val stem = STEM.copy(alpha = alpha); val bark = BARK.copy(alpha = alpha)
    /** A leaf from [from] bending out to [tip]. */
    fun leaf(from: Offset, tip: Offset, colour: Color = green) {
        val mid = (from + tip) / 2f; val out = Offset(-(tip.y - from.y), tip.x - from.x) * .32f
        drawPath(Path().apply { moveTo(from.x, from.y); quadraticTo(mid.x + out.x, mid.y + out.y, tip.x, tip.y); quadraticTo(mid.x - out.x, mid.y - out.y, from.x, from.y); close() }, colour)
    }
    fun stalk(top: Float) = drawLine(stem, p(0f, .4f), p(0f, top), s * .055f, StrokeCap.Round)
    when (size) {
        1 -> { // a seed lying in the soil
            drawOval(Color(0xFF9A6B43).copy(alpha = alpha), p(-.17f, -.1f), Size(s * .34f, s * .26f)); drawOval(Color(0xFFC49A6C).copy(alpha = alpha), p(-.1f, -.06f), Size(s * .13f, s * .07f))
        }
        2 -> { stalk(.02f); leaf(p(0f, .04f), p(-.26f, -.16f)); leaf(p(0f, .04f), p(.26f, -.16f)) } // a sprout: two small leaves
        3 -> { stalk(-.22f); leaf(p(0f, .2f), p(-.32f, .02f)); leaf(p(0f, .2f), p(.32f, .02f)); leaf(p(0f, -.04f), p(-.26f, -.26f)); leaf(p(0f, -.04f), p(.26f, -.26f)); leaf(p(0f, -.2f), p(0f, -.44f)) }
        4 -> { // a bud, still closed
            stalk(-.12f); leaf(p(0f, .22f), p(-.3f, .06f)); leaf(p(0f, .22f), p(.3f, .06f))
            drawOval(Color(0xFFEF7FA8).copy(alpha = alpha), p(-.13f, -.42f), Size(s * .26f, s * .36f)); leaf(p(0f, -.08f), p(-.12f, -.26f), stem); leaf(p(0f, -.08f), p(.12f, -.26f), stem)
        }
        5 -> { // a flower
            stalk(-.1f); leaf(p(0f, .24f), p(-.3f, .1f)); leaf(p(0f, .24f), p(.3f, .1f))
            for (k in 0 until 5) { val a = -PI.toFloat() / 2 + k * 2 * PI.toFloat() / 5; drawCircle(Color(0xFFEF7FA8).copy(alpha = alpha), s * .13f, p(cos(a) * .17f, -.16f + sin(a) * .17f)) }
            drawCircle(Color(0xFFF7D154).copy(alpha = alpha), s * .1f, p(0f, -.16f))
        }
        6 -> { // a fruit
            drawCircle(Color(0xFFE8623D).copy(alpha = alpha), s * .3f, p(0f, .06f)); drawCircle(Color(0xFFF39A6F).copy(alpha = alpha), s * .08f, p(-.12f, -.06f))
            drawLine(bark, p(0f, -.2f), p(.03f, -.38f), s * .05f, StrokeCap.Round); leaf(p(.03f, -.3f), p(.28f, -.4f))
        }
        7 -> { // a tree
            drawRoundRect(bark, p(-.07f, .04f), Size(s * .14f, s * .4f), CornerRadius(s * .04f))
            drawCircle(stem, s * .2f, p(-.16f, -.06f)); drawCircle(stem, s * .2f, p(.16f, -.06f)); drawCircle(green, s * .26f, p(0f, -.2f))
        }
        else -> { // a great tree in fruit
            drawRoundRect(bark, p(-.09f, .02f), Size(s * .18f, s * .42f), CornerRadius(s * .05f)); drawLine(bark, p(0f, .16f), p(-.2f, 0f), s * .06f, StrokeCap.Round); drawLine(bark, p(0f, .16f), p(.2f, 0f), s * .06f, StrokeCap.Round)
            drawCircle(stem, s * .24f, p(-.22f, -.06f)); drawCircle(stem, s * .24f, p(.22f, -.06f)); drawCircle(green, s * .3f, p(0f, -.2f)); drawCircle(green, s * .18f, p(-.2f, -.26f)); drawCircle(green, s * .18f, p(.2f, -.26f))
            for ((x, y) in listOf(-.22f to -.1f, .04f to -.32f, .24f to -.06f, -.04f to -.08f)) drawCircle(Color(0xFFE8623D).copy(alpha = alpha), s * .055f, p(x, y))
        }
    }
}

/** A patch that has been tended, as a picture for the album: its bed, its rock, and what grew there. */
fun portrait(patch: Patch, side: Int = 420) = ImageBitmap(side, side).also {
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(it), Size(side.toFloat(), side.toFloat())) {
        val plot = Plot(patch, Rect(0f, 0f, side.toFloat(), side.toFloat()).deflate(side * .03f), side.toFloat())
        bed(plot, patch.sky)
        if (patch.rock >= 0) rock(plot.middle(patch.rock), plot.c)
        thing(plot.board.center, plot.c * 2f, patch.goal)
    }
}
