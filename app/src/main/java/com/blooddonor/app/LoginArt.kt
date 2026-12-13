package com.blooddonor.app

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

// One looping clock (0..1) that every animation below is built from.
@Composable
private fun cutePhase(ms: Int): Float {
    val t = rememberInfiniteTransition(label = "cute")
    val p by t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(ms, easing = LinearEasing), RepeatMode.Restart),
        label = "phase"
    )
    return p
}

private fun cuteBump(c: Float, center: Float, width: Float): Float {
    val d = (c - center) / width
    return exp(-d * d)
}

private fun cuteDropPath(w: Float, h: Float): Path = Path().apply {
    moveTo(w * 0.5f, 0f)
    cubicTo(w * 0.5f, 0f, w * 0.98f, h * 0.48f, w * 0.98f, h * 0.68f)
    cubicTo(w * 0.98f, h * 0.88f, w * 0.76f, h, w * 0.5f, h)
    cubicTo(w * 0.24f, h, w * 0.02f, h * 0.88f, w * 0.02f, h * 0.68f)
    cubicTo(w * 0.02f, h * 0.48f, w * 0.5f, 0f, w * 0.5f, 0f)
    close()
}

private fun cuteHeartPath(cx: Float, cy: Float, s: Float): Path = Path().apply {
    moveTo(cx, cy + s * 0.9f)
    cubicTo(cx - s * 1.6f, cy - s * 0.2f, cx - s * 0.9f, cy - s * 1.3f, cx, cy - s * 0.45f)
    cubicTo(cx + s * 0.9f, cy - s * 1.3f, cx + s * 1.6f, cy - s * 0.2f, cx, cy + s * 0.9f)
    close()
}

/** A cute blood-drop mascot that bobs, blinks and beats like a heart. */
@Composable
fun CuteDrop(dotSize: Dp, modifier: Modifier = Modifier) {
    val p = cutePhase(4000)
    val twoPi = 2f * PI.toFloat()
    val bob = sin(twoPi * p * 2f)
    val c = (p * 3f) % 1f
    val beat = cuteBump(c, 0.10f, 0.05f) + 0.6f * cuteBump(c, 0.28f, 0.05f)
    val blinkT = (p - 0.90f) / 0.05f
    val eye = if (blinkT in 0f..1f) 1f - 0.92f * sin(PI.toFloat() * blinkT) else 1f
    val ink = Color(0xFF2B0A0E)

    Canvas(
        modifier
            .size(width = dotSize, height = dotSize * 1.3f)
            .graphicsLayer { translationY = bob * 5.dp.toPx() }
    ) {
        val w = size.width
        val h = size.height * 0.80f
        drawOval(
            Color.Black.copy(alpha = 0.18f),
            Offset(w * 0.2f, size.height * 0.9f),
            Size(w * (0.6f + 0.05f * bob), size.height * 0.07f)
        )
        scale(1f + 0.07f * beat, Offset(w / 2f, h * 0.62f)) {
            drawPath(
                path = cuteDropPath(w, h),
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFFF6B73), Color(0xFFC1121F)),
                    startY = 0f,
                    endY = h
                )
            )
            drawOval(Color.White.copy(alpha = 0.35f), Offset(w * 0.2f, h * 0.45f), Size(w * 0.1f, h * 0.2f))
            val ey = h * 0.62f
            for (ex in listOf(0.36f, 0.64f)) {
                val rw = w * 0.085f
                val rh = w * 0.115f * eye
                drawOval(ink, Offset(w * ex - rw / 2f, ey - rh / 2f), Size(rw, rh))
                if (eye > 0.5f) drawCircle(Color.White, w * 0.016f, Offset(w * ex + rw * 0.15f, ey - rh * 0.2f))
            }
            drawCircle(Color(0xFFFFA3AB).copy(alpha = 0.75f), w * 0.05f, Offset(w * 0.25f, h * 0.73f))
            drawCircle(Color(0xFFFFA3AB).copy(alpha = 0.75f), w * 0.05f, Offset(w * 0.75f, h * 0.73f))
            drawArc(
                ink, 20f, 140f, false,
                Offset(w * 0.42f, h * 0.66f), Size(w * 0.16f, h * 0.1f),
                style = Stroke(width = w * 0.028f, cap = StrokeCap.Round)
            )
        }
    }
}

/** Soft rings that spread out from behind the mascot. */
@Composable
fun CutePulse(modifier: Modifier = Modifier) {
    val p = cutePhase(3000)
    Canvas(modifier) {
        val maxR = size.minDimension / 2f
        for (i in 0..2) {
            val t = (p + i / 3f) % 1f
            drawCircle(
                Color.White.copy(alpha = 0.22f * (1f - t)),
                radius = maxR * (0.35f + 0.65f * t),
                style = Stroke(width = 2.dp.toPx())
            )
        }
    }
}

/** Little hearts that float upwards. */
@Composable
fun CuteHearts(modifier: Modifier = Modifier) {
    val p = cutePhase(9000)
    val twoPi = 2f * PI.toFloat()
    Canvas(modifier) {
        val xs = floatArrayOf(0.08f, 0.22f, 0.38f, 0.55f, 0.70f, 0.84f, 0.95f)
        val sizes = floatArrayOf(7f, 10f, 6f, 9f, 12f, 7f, 8f)
        for (i in xs.indices) {
            val life = (p * (1 + i % 2) + i * 0.37f) % 1f
            val y = size.height * (1.05f - 1.1f * life)
            val x = size.width * xs[i] + sin(twoPi * (life * 2f + i)) * 10.dp.toPx()
            val alpha = sin(PI.toFloat() * life).coerceAtLeast(0f) * 0.55f
            drawPath(cuteHeartPath(x, y, sizes[i].dp.toPx()), Color(0xFFFFB3BA).copy(alpha = alpha))
        }
    }
}

/** A heartbeat (ECG) line that scrolls across. */
@Composable
fun CuteEcg(color: Color, modifier: Modifier = Modifier) {
    val p = cutePhase(3600)
    Canvas(modifier) {
        val cycle = size.width / 2.2f
        val amp = size.height * 0.42f
        val mid = size.height / 2f
        val pts = listOf(
            0f to 0f, 0.28f to 0f, 0.34f to -0.14f, 0.40f to 0f, 0.46f to 0f, 0.49f to 0.16f,
            0.53f to -1f, 0.57f to 0.42f, 0.61f to 0f, 0.72f to 0f, 0.79f to -0.26f, 0.86f to 0f, 1f to 0f
        )
        val path = Path()
        var first = true
        for (k in -1..3) {
            for ((fx, fy) in pts) {
                val x = (k + fx - p) * cycle
                val y = mid + fy * amp
                if (first) { path.moveTo(x, y); first = false } else path.lineTo(x, y)
            }
        }
        drawPath(
            path,
            Brush.horizontalGradient(listOf(Color.Transparent, color, color, Color.Transparent)),
            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

/**
 * The login header. If you add a photo named donation_camp.jpg (or .png) to
 * app/src/main/res/drawable, it is shown behind the animation automatically.
 */
@Composable
fun CuteLoginHero(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val photoId = remember { ctx.resources.getIdentifier("donation_camp", "drawable", ctx.packageName) }
    Box(
        modifier.fillMaxWidth().height(330.dp)
            .background(Brush.verticalGradient(listOf(Color(0xFF5C0610), Color(0xFF9D0B1A))))
    ) {
        if (photoId != 0) {
            Image(painterResource(photoId), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(
                Modifier.fillMaxSize()
                    .background(Brush.verticalGradient(listOf(Color(0x80300308), Color(0xF25C0610))))
            )
        }
        CutePulse(Modifier.align(Alignment.TopEnd).padding(top = 43.dp).offset(x = 7.dp).size(190.dp))
        CuteHearts(Modifier.fillMaxSize())
        CuteDrop(96.dp, Modifier.align(Alignment.TopEnd).padding(top = 76.dp, end = 40.dp))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 28.dp, end = 28.dp, bottom = 74.dp)) {
            Text(
                "BloodLink", color = Color.White, fontSize = 42.sp,
                fontWeight = FontWeight.Black, letterSpacing = (-1.5).sp
            )
            Text(
                "Give the gift of life.", color = Color.White.copy(alpha = 0.95f),
                fontSize = 18.sp, fontWeight = FontWeight.SemiBold
            )
            Text(
                "Find a verified donor in minutes, not hours.", color = Color.White.copy(alpha = 0.8f),
                fontSize = 14.sp
            )
        }
        CuteEcg(
            Color.White.copy(alpha = 0.9f),
            Modifier.align(Alignment.BottomCenter).padding(bottom = 30.dp).fillMaxWidth().height(40.dp)
        )
    }
}
