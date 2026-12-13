package com.blooddonor.app

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ================================================================ subtle sound effects (made in code, no audio files)

object Sfx {
    @Volatile
    var enabled = true

    private const val RATE = 22050

    private class Note(val f: Float, val ms: Int, val gain: Float)

    private fun render(vararg notes: Note): ShortArray {
        val total = notes.sumOf { it.ms } * RATE / 1000
        val out = ShortArray(total)
        var pos = 0
        for (note in notes) {
            val n = note.ms * RATE / 1000
            for (i in 0 until n) {
                if (pos + i >= total) break
                val t = i / RATE.toFloat()
                val env = min(1f, i / (0.004f * RATE)) * exp(-5f * i / n)
                val v = sin(2.0 * PI * note.f * t).toFloat() * env * note.gain
                out[pos + i] = (v * Short.MAX_VALUE).toInt().toShort()
            }
            pos += n
        }
        return out
    }

    private val tapSound by lazy { render(Note(1250f, 45, 0.10f)) }
    private val okSound by lazy { render(Note(1047f, 80, 0.16f), Note(1319f, 80, 0.16f), Note(1568f, 170, 0.16f)) }
    private val errSound by lazy { render(Note(330f, 110, 0.18f), Note(262f, 170, 0.18f)) }
    private val beatSound by lazy { render(Note(85f, 90, 0.35f), Note(0f, 70, 0f), Note(70f, 130, 0.28f)) }

    fun tap() = play(tapSound)
    fun success() = play(okSound)
    fun error() = play(errSound)
    fun beat() = play(beatSound)

    private fun play(samples: ShortArray) {
        if (!enabled) return
        Thread {
            try {
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(samples.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(samples, 0, samples.size)
                track.play()
                Thread.sleep(samples.size * 1000L / RATE + 150)
                track.release()
            } catch (e: Exception) {
                // sound is optional, ignore any problem
            }
        }.start()
    }
}

// ================================================================ splash

@Composable
fun SplashScreen(onDone: () -> Unit) {
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        show = true
        Sfx.beat()
        delay(2400)
        onDone()
    }
    val fade by animateFloatAsState(if (show) 1f else 0f, tween(1000), label = "fade")
    val rise by animateFloatAsState(if (show) 0f else 24f, tween(1000, easing = FastOutSlowInEasing), label = "rise")

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF5C0610), Color(0xFF9D0B1A))))) {
        CuteHearts(Modifier.fillMaxSize())
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(contentAlignment = Alignment.Center) {
                CutePulse(Modifier.size(280.dp))
                CuteDrop(130.dp)
            }
            Spacer(Modifier.height(20.dp))
            Column(
                Modifier.graphicsLayer { this.alpha = fade; translationY = rise.dp.toPx() },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("BloodLink", color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Black, letterSpacing = (-1.5).sp)
                Text("Give the gift of life", color = Color.White.copy(alpha = 0.85f), fontSize = 16.sp)
            }
        }
        CuteEcg(
            Color.White.copy(alpha = 0.7f),
            Modifier.align(Alignment.BottomCenter).padding(bottom = 90.dp).fillMaxWidth().height(50.dp)
        )
    }
}

// ================================================================ welcome slides

@Composable
private fun welcomePhase(ms: Int): Float {
    val t = rememberInfiniteTransition(label = "welcome")
    val p by t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(ms, easing = LinearEasing), RepeatMode.Restart),
        label = "p"
    )
    return p
}

@Composable
private fun WelcomeCross() {
    val p = welcomePhase(2400)
    val pulse = 1f + 0.05f * sin(2f * PI.toFloat() * p)
    Canvas(Modifier.size(130.dp)) {
        val w = size.width
        scale(pulse) {
            drawRoundRect(Color.White, Offset.Zero, Size(w, w), CornerRadius(w * 0.24f))
            drawRoundRect(Color(0xFFC1121F), Offset(w * 0.40f, w * 0.20f), Size(w * 0.20f, w * 0.60f), CornerRadius(w * 0.05f))
            drawRoundRect(Color(0xFFC1121F), Offset(w * 0.20f, w * 0.40f), Size(w * 0.60f, w * 0.20f), CornerRadius(w * 0.05f))
        }
    }
}

@Composable
private fun WelcomeShield() {
    val p = welcomePhase(2400)
    val pulse = 1f + 0.05f * sin(2f * PI.toFloat() * p)
    Canvas(Modifier.size(width = 130.dp, height = 150.dp)) {
        val w = size.width
        val h = size.height
        val shield = Path().apply {
            moveTo(w * 0.5f, 0f)
            cubicTo(w * 0.62f, h * 0.1f, w * 0.85f, h * 0.14f, w * 0.95f, h * 0.14f)
            lineTo(w * 0.95f, h * 0.5f)
            cubicTo(w * 0.95f, h * 0.78f, w * 0.7f, h * 0.93f, w * 0.5f, h)
            cubicTo(w * 0.3f, h * 0.93f, w * 0.05f, h * 0.78f, w * 0.05f, h * 0.5f)
            lineTo(w * 0.05f, h * 0.14f)
            cubicTo(w * 0.15f, h * 0.14f, w * 0.38f, h * 0.1f, w * 0.5f, 0f)
            close()
        }
        val check = Path().apply {
            moveTo(w * 0.30f, h * 0.50f)
            lineTo(w * 0.45f, h * 0.64f)
            lineTo(w * 0.72f, h * 0.34f)
        }
        scale(pulse) {
            drawPath(shield, Color.White)
            drawPath(
                check, Color(0xFFC1121F),
                style = Stroke(width = w * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}

@Composable
private fun WelcomeSlide(page: Int) {
    val title = when (page) {
        0 -> "Donate. Save lives."
        1 -> "Hospitals ask, donors answer"
        else -> "Safe and verified"
    }
    val body = when (page) {
        0 -> "One donation can help up to three people. Be the reason someone gets a tomorrow."
        1 -> "Hospitals post urgent requests and matching donors nearby are alerted right away."
        else -> "Every donor and hospital is checked by an admin, and a 90-day gap keeps donors healthy."
    }
    Column(
        Modifier.fillMaxSize().padding(horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(Modifier.size(260.dp), contentAlignment = Alignment.Center) {
            CutePulse(Modifier.fillMaxSize())
            when (page) {
                0 -> CuteDrop(120.dp)
                1 -> WelcomeCross()
                else -> WelcomeShield()
            }
        }
        Spacer(Modifier.height(24.dp))
        Text(
            title, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Black,
            textAlign = TextAlign.Center, letterSpacing = (-0.5).sp
        )
        Spacer(Modifier.height(10.dp))
        Text(body, color = Color.White.copy(alpha = 0.85f), fontSize = 16.sp, textAlign = TextAlign.Center)
    }
}

@Composable
fun WelcomeScreen(onDone: () -> Unit) {
    val pager = rememberPagerState(pageCount = { 3 })
    val scope = rememberCoroutineScope()
    LaunchedEffect(pager.currentPage) { if (pager.currentPage > 0) Sfx.tap() }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF5C0610), Color(0xFF9D0B1A))))) {
        CuteHearts(Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().padding(24.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDone) { Text("Skip", color = Color.White.copy(alpha = 0.8f)) }
            }
            HorizontalPager(pager, Modifier.weight(1f)) { page -> WelcomeSlide(page) }
            Row(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalArrangement = Arrangement.Center) {
                repeat(3) { i ->
                    val on = pager.currentPage == i
                    val w by animateDpAsState(if (on) 26.dp else 8.dp, label = "dot")
                    Box(
                        Modifier.padding(horizontal = 4.dp).height(8.dp).width(w).clip(CircleShape)
                            .background(Color.White.copy(alpha = if (on) 1f else 0.4f))
                    )
                }
            }
            Button(
                onClick = {
                    if (pager.currentPage < 2) scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                    else onDone()
                },
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF9D0B1A))
            ) {
                Text(if (pager.currentPage < 2) "Next" else "Get started", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
    }
}
