package com.blooddonor.app

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Night = Color(0xFF23030A)
private val Ruby = Color(0xFFE0293F)
private val Blush = Color(0xFFFF8E98)

/** A blood drop whose round part is centred on c with radius r. */
private fun dropPath(c: Offset, r: Float) = Path().apply {
    moveTo(c.x, c.y - r * 1.9f)
    cubicTo(c.x + r * .35f, c.y - r * 1.3f, c.x + r, c.y - r * .7f, c.x + r, c.y)
    arcTo(Rect(c, r), 0f, 180f, false)
    cubicTo(c.x - r, c.y - r * .7f, c.x - r * .35f, c.y - r * 1.3f, c.x, c.y - r * 1.9f)
    close()
}

private fun DrawScope.glossyDrop(c: Offset, r: Float, alpha: Float = 1f) {
    drawPath(
        dropPath(c, r),
        Brush.radialGradient(listOf(Blush, Ruby, Crimson, Deep), c + Offset(-r * .4f, -r * .5f), r * 2.1f),
        alpha = alpha
    )
    drawOval(
        Color.White.copy(alpha = .45f * alpha),
        c + Offset(-r * .62f, -r * .45f),
        androidx.compose.ui.geometry.Size(r * .28f, r * .6f)
    )
}

/** One heartbeat across the full width. */
private fun heartbeat(w: Float, y: Float, a: Float) = Path().apply {
    moveTo(0f, y)
    listOf(.30f to 0f, .36f to -.2f, .41f to 0f, .46f to .25f, .52f to -1f,
        .58f to .55f, .63f to 0f, .73f to -.3f, .80f to 0f, 1f to 0f)
        .forEach { (x, dy) -> lineTo(w * x, y + a * dy) }
}

/** Big sign-in artwork: floating drops and a heartbeat that draws itself. */
@Composable
fun AuthHero() {
    val t = rememberInfiniteTransition(label = "hero")
    val beat by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "beat")
    val float by t.animateFloat(-1f, 1f, infiniteRepeatable(tween(3200), RepeatMode.Reverse), label = "float")

    Box(
        Modifier.fillMaxWidth().height(310.dp)
            .clip(RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp))
            .background(Brush.linearGradient(listOf(Night, Deep, Crimson)))
    ) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val big = Offset(w * .74f, h * .46f + float * 6.dp.toPx())
            drawCircle(Brush.radialGradient(listOf(Ruby.copy(alpha = .55f), Color.Transparent), big, w * .55f), w * .55f, big)
            listOf(1.5f, 2.1f, 2.7f).forEach {
                drawCircle(Color.White.copy(alpha = .07f), 54.dp.toPx() * it, big, style = Stroke(1.dp.toPx()))
            }
            glossyDrop(big, 54.dp.toPx())
            glossyDrop(Offset(w * .50f, h * .24f - float * 9.dp.toPx()), 13.dp.toPx(), .85f)
            glossyDrop(Offset(w * .92f, h * .20f + float * 7.dp.toPx()), 9.dp.toPx(), .7f)
            glossyDrop(Offset(w * .14f, h * .30f + float * 5.dp.toPx()), 7.dp.toPx(), .5f)

            val line = heartbeat(w, h * .58f, 38.dp.toPx())
            drawPath(line, Color.White.copy(alpha = .12f), style = Stroke(2.dp.toPx()))
            clipRect(right = w * beat) {
                drawPath(line, Color.White.copy(alpha = .9f), style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
            }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(28.dp)) {
            Text("BloodLink", color = Color.White, fontSize = 44.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
            Text("Find a verified donor in minutes, not hours.", color = Color.White.copy(alpha = .85f), fontSize = 15.sp)
        }
    }
}

/** Artwork behind the donor card. */
fun Modifier.heroArt(): Modifier = this
    .background(Brush.linearGradient(listOf(Night, Deep, Crimson)))
    .drawBehind {
        val c = Offset(size.width * .92f, size.height * .72f)
        drawPath(dropPath(c, size.height * .45f), Color.White.copy(alpha = .08f))
        drawCircle(Ruby.copy(alpha = .25f), size.height * .6f, Offset(size.width * .8f, 0f))
        drawPath(heartbeat(size.width, size.height * .86f, 16.dp.toPx()), Color.White.copy(alpha = .3f), style = Stroke(1.5.dp.toPx()))
    }

/** Illustration for empty screens. */
@Composable
fun EmptyArt(text: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(150.dp, 120.dp)) {
            val c = Offset(size.width / 2, size.height * .62f)
            drawCircle(Ruby.copy(alpha = .10f), size.height * .5f, Offset(c.x, size.height / 2))
            glossyDrop(c, 28.dp.toPx())
            drawPath(heartbeat(size.width, c.y + 4.dp.toPx(), 18.dp.toPx()), Blush, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        }
        Spacer(Modifier.height(10.dp))
        Text(text, color = Muted, textAlign = TextAlign.Center, fontSize = 14.sp)
    }
}
