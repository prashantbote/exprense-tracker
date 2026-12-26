package com.example.expense_tracker_app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.sqrt

// The design is drawn 390 units wide. Scenes keep those units and scale to the phone.

private val cache = HashMap<String, Path>()
private fun path(d: String) = cache.getOrPut(d) { PathParser().parsePathString(d).toPath() }
private fun DrawScope.fill(d: String, color: Long, alpha: Float = 1f) = drawPath(path(d), Color(color), alpha)

/** A pine: a trunk and three stacked triangles. [w] sets its width when that differs from its height. */
private fun DrawScope.pine(x: Float, bottom: Float, h: Float, color: Color, w: Float = h) {
    val top = bottom - h
    drawRect(color, Offset(x - .037f * w, bottom - .19f * h), Size(.074f * w, .19f * h))
    fun tri(from: Float, to: Float, half: Float) = drawPath(
        Path().apply { moveTo(x, top + from * h); lineTo(x + half * w, top + to * h); lineTo(x - half * w, top + to * h); close() }, color,
    )
    tri(0f, .405f, .156f); tri(.194f, .652f, .213f); tri(.423f, .88f, .26f)
}

private fun DrawScope.tent(x: Float, y: Float, s: Float) = withTransform({ translate(x, y); scale(s, s, Offset.Zero) }) {
    fill("M0 0L22 -34L50 0z", 0xFFF4B673); fill("M22 -34L50 0H30z", 0xFFD9863F); fill("M12 0L22 -34L25 0z", 0xFFFFF0D2)
}

@Composable
private fun Scene(height: Int, description: String, draw: DrawScope.() -> Unit) {
    val top = WindowInsets.statusBars.getTop(LocalDensity.current)
    Canvas(Modifier.fillMaxWidth().height(units(height) + topInset()).semantics { contentDescription = description }) {
        drawRect(SkyTop)
        val k = size.width / 390f
        withTransform({ translate(0f, top.toFloat()); scale(k, k, Offset.Zero) }) { draw() }
    }
}

@Composable
fun units(value: Int): Dp = (value * LocalConfiguration.current.screenWidthDp / 390f).dp

@Composable
fun topInset(): Dp = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toDp() }

private fun DrawScope.sky(height: Float) = drawRect(Brush.verticalGradient(listOf(SkyTop, SkyBottom), 0f, height), Offset.Zero, Size(390f, height + 60f))

/** Sun over the mountains. It sinks along its arc as today's money is spent. */
@Composable
fun HomeScene(fractionLeft: Float, description: String) = Scene(440, description) {
    sky(420f)
    fill("M150 214h56.0a8.8 8.8 0 0 0 -6.4 -16.0a13.6 13.6 0 0 0 -24.8 -5.6a10.4 10.4 0 0 0 -17.6 7.2a7.2 7.2 0 0 0 -7.2 14.4z", 0xFFFFFFFF, .6f)
    drawPath(path("M232 72Q330 92 352 290"), Color.White, style = Stroke(2.5f, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(.1f, 10f))))
    val sunY = 72f + (1 - fractionLeft) * 218f
    val t = (-40f + sqrt(1600f + 712f * (sunY - 72f))) / 356f
    val sun = Offset((1 - t) * (1 - t) * 232f + 2 * t * (1 - t) * 330f + t * t * 352f, sunY)
    drawCircle(Color(0xFFFFF3D6), 40f, sun, .6f)
    drawCircle(Color(0xFFFFC979), 26f, sun)
    fill("M0 270L50 222L88 250L140 200L190 244L232 214L290 262L340 226L390 258V420H0z", 0xFFAECBD9)
    fill("M180 350L300 196L390 312V420H180z", 0xFFF0B77F)
    fill("M300 196L390 312V420H336L314 304L324 262L300 238z", 0xFFDB9150)
    fill("M300 196L274 229L288 224L300 240L310 226L324 227z", 0xFFFFF6E6)
    fill("M-40 352L84 212L214 352z", 0xFF7BA7BD)
    fill("M84 212L214 352H116L98 284L106 252L86 240z", 0xFF5A8AA5)
    fill("M84 212L60 239L74 235L86 246L95 233L108 238z", 0xFFF4FAFC)
    fill("M0 322C70 290 140 302 210 324C280 346 330 320 390 306V420H0z", 0xFF3E7591)
    val far = Color(0xFF2F6480)
    pine(176f, 322f, 38f, far); pine(196f, 328f, 48f, far); pine(236f, 336f, 42f, far); pine(352f, 322f, 46f, far); pine(374f, 316f, 56f, far); pine(20f, 318f, 40f, far)
    fill("M0 356C90 328 170 346 240 360C300 372 350 352 390 342V420H0z", 0xFF1E4560)
    pine(16f, 362f, 62f, Navy); pine(44f, 356f, 44f, Navy); pine(300f, 372f, 54f, Navy); pine(326f, 368f, 72f, Navy); pine(356f, 362f, 50f, Navy)
    tent(92f, 351f, .9f)
    drawRect(Navy, Offset(0f, 410f), Size(390f, 30f))
}

/** A trail up a mountain, climbed as far as the goal is saved. */
@Composable
fun PlanScene(progress: Float, description: String) = Scene(380, description) {
    sky(360f)
    fill("M20 196h49.0a7.7 7.7 0 0 0 -5.6 -14.0a11.9 11.9 0 0 0 -21.7 -4.9a9.1 9.1 0 0 0 -15.4 6.3a6.3 6.3 0 0 0 -6.3 12.6z", 0xFFFFFFFF, .6f)
    fill("M0 262L56 214L110 256L160 220L230 280L390 220V360H0z", 0xFFAECBD9)
    fill("M50 330L292 104L460 330z", 0xFF7BA7BD)
    fill("M292 104L460 330H350L322 230L330 176L296 146z", 0xFF5A8AA5)
    fill("M292 104L246 147L268 142L292 156L308 140L322 144z", 0xFFF4FAFC)
    val trail = path("M96 300L214 284L168 252L276 232L226 198L304 178L268 146L292 112")
    val measure = PathMeasure().apply { setPath(trail, false) }
    val at = measure.length * progress.coerceIn(0f, 1f)
    drawPath(trail, Color.White, style = Stroke(3f, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(.1f, 9f))))
    val climbed = Path()
    if (measure.getSegment(0f, at, climbed, true)) drawPath(climbed, Color(0xFFFFC979), style = Stroke(5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawLine(Ink, Offset(292f, 106f), Offset(292f, 72f), 2.5f, StrokeCap.Round)
    fill("M293 73L316 81L293 90z", 0xFFE58B3F)
    val here = measure.getPosition(at)
    drawCircle(Color.White, 10f, here); drawCircle(Color(0xFFE58B3F), 6f, here)
    fill("M0 304C90 280 170 306 240 316C300 324 350 306 390 298V360H0z", 0xFF1E4560)
    pine(18f, 308f, 56f, Navy); pine(42f, 304f, 40f, Navy); pine(338f, 316f, 46f, Navy); pine(364f, 310f, 62f, Navy)
    tent(66f, 302f, .7f)
    drawRect(Navy, Offset(0f, 350f), Size(390f, 30f))
}

data class Tree(val label: String, val amount: String, val value: Long)

/** Spending by category as a row of pines. Height is in proportion to the amount; the biggest is orange. */
@Composable
fun InsightsScene(trees: List<Tree>, description: String) {
    val measurer = rememberTextMeasurer()
    Scene(420, description) {
        sky(420f)
        fill("M268 128h63.0a9.9 9.9 0 0 0 -7.2 -18.0a15.3 15.3 0 0 0 -27.9 -6.3a11.7 11.7 0 0 0 -19.8 8.1a8.1 8.1 0 0 0 -8.1 16.2z", 0xFFFFFFFF, .7f)
        fill("M196 176h42.0a6.6 6.6 0 0 0 -4.8 -12.0a10.2 10.2 0 0 0 -18.6 -4.2a7.8 7.8 0 0 0 -13.2 5.4a5.4 5.4 0 0 0 -5.4 10.8z", 0xFFFFFFFF, .5f)
        fill("M0 262L70 206L130 250L200 196L270 254L330 214L390 250V420H0z", 0xFFC3D9E3)
        drawRect(Navy, Offset(0f, 340f), Size(390f, 80f))
        val max = trees.maxOfOrNull { it.value } ?: return@Scene
        // Inside the scaled scene one unit is one pixel, so text is sized in units, not in sp.
        val unit = 13f / (density * fontScale)
        trees.forEachIndexed { i, tree ->
            val x = if (trees.size == 1) 195f else 52f + i * (286f / (trees.size - 1).coerceAtLeast(4)) + if (trees.size < 5) (5 - trees.size) * 35.75f else 0f
            val h = (150f * tree.value / max).coerceAtLeast(12f)
            pine(x, 342f, h, if (i == 0) Color(0xFFE58B3F) else Color(0xFF2F6480), 100f)
            fun label(text: String, y: Float, color: Color, weight: FontWeight) {
                val shown = measurer.measure(text, TextStyle(fontFamily = Poppins, fontSize = unit.sp, fontWeight = weight, color = color), maxLines = 1)
                drawText(shown, topLeft = Offset(x - shown.size.width / 2f, y))
            }
            label(tree.amount, 342f - h - 24f, Ink, FontWeight.SemiBold)
            label(tree.label, 352f, Color.White, FontWeight.Normal)
        }
    }
}

/** The quiet hills behind the transaction list. */
@Composable
fun HillsScene(modifier: Modifier) = Canvas(modifier) {
    drawRect(Brush.verticalGradient(listOf(Color(0xFFC9E1EC), SkyBottom)))
    val k = size.width / 390f
    withTransform({ translate(0f, size.height - 130f * k); scale(k, k, Offset.Zero) }) {
        fill("M0 60C60 34 120 40 190 58C260 76 330 50 390 36V130H0z", 0xFFA9C8D7)
        fill("M0 92C80 64 160 78 240 92C300 102 350 84 390 74V130H0z", 0xFF5F90AA)
        val c = Color(0xFF3E7591)
        pine(26f, 86f, 44f, c); pine(48f, 84f, 32f, c); pine(330f, 94f, 40f, c); pine(356f, 88f, 54f, c); pine(378f, 86f, 36f, c)
    }
}
