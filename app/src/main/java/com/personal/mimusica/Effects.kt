package com.personal.mimusica

import android.content.Context
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.foundation.layout.fillMaxSize
import coil.ImageLoader
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Efectos animados sobre el fondo. */
enum class Effect(val label: String) {
    NONE("Ninguno"), RAIN("🌧 Lluvia"), SNOW("❄️ Nieve"), PETALS("🌸 Pétalos"), LEAVES("🍂 Hojas"),
    STARS("✨ Estrellas"), BUBBLES("🫧 Burbujas"), HEARTS("💗 Corazones"), FIREFLIES("🌟 Luciérnagas"), CONFETTI("🎉 Confeti"),
}

private class Particle(val x: Float, val y: Float, val v: Float, val s: Float, val ph: Float, val rot: Float, val hue: Float)

/** Cargador de imágenes que también anima GIF y WebP animados (para el fondo). */
object AnimatedImages {
    @Volatile private var loader: ImageLoader? = null
    fun loader(ctx: Context): ImageLoader = loader ?: synchronized(this) {
        loader ?: ImageLoader.Builder(ctx.applicationContext).components {
            if (Build.VERSION.SDK_INT >= 28) add(ImageDecoderDecoder.Factory()) else add(GifDecoder.Factory())
        }.build().also { loader = it }
    }
}

/**
 * Capa de partículas. Cada partícula se calcula a partir del tiempo (no se guarda estado por cuadro),
 * y solo se redibuja el lienzo: el resto de la app no se recalcula.
 */
@Composable
fun EffectsLayer(active: Boolean = true) {
    val effect = Look.effect
    if (effect == Effect.NONE || !active) return
    val count = (12 + Look.effAmount * 228).toInt()
    val parts = remember(effect, count) {
        val r = Random(effect.ordinal * 7919 + count)
        List(count) { Particle(r.nextFloat(), r.nextFloat(), 0.6f + r.nextFloat() * 0.8f, 0.55f + r.nextFloat() * 0.9f,
            r.nextFloat() * 6.2832f, r.nextFloat() * 360f, r.nextFloat()) }
    }
    var timeMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(effect) {
        val start = withFrameMillis { it }
        while (true) withFrameMillis { timeMs = it - start }
    }
    val heart = remember {
        // Corazón de tamaño 1 centrado en (0,0)
        Path().apply {
            moveTo(0f, 0.35f)
            cubicTo(-0.55f, -0.05f, -0.45f, -0.55f, 0f, -0.25f)
            cubicTo(0.45f, -0.55f, 0.55f, -0.05f, 0f, 0.35f)
            close()
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val t = timeMs / 1000f * Look.effSpeed
        val w = size.width; val h = size.height
        val u = size.minDimension / 400f * Look.effSize
        val op = Look.effOpacity
        val tint: Color? = if (Look.effAccent) Look.accent else null
        val margin = 40f * u

        fun fall(p: Particle, speed: Float) = ((p.y + t * speed * p.v) % 1f) * (h + 2 * margin) - margin
        fun rise(p: Particle, speed: Float) = h + margin - ((p.y + t * speed * p.v) % 1f) * (h + 2 * margin)

        when (effect) {
            Effect.RAIN -> parts.forEach { p ->
                val len = 22f * u * p.s * (0.7f + Look.effSpeed * 0.3f)
                val y = fall(p, 1.1f); val x = p.x * (w + 60f * u) - 30f * u
                drawLine((tint ?: Color(0xFFCFE3FF)).copy(alpha = 0.38f * op), Offset(x, y), Offset(x - len * 0.18f, y + len),
                    strokeWidth = 1.3f * u, cap = StrokeCap.Round)
            }
            Effect.SNOW -> parts.forEach { p ->
                val y = fall(p, 0.07f); val x = p.x * w + sin(t * 0.9f + p.ph) * 14f * u
                drawCircle((tint ?: Color.White).copy(alpha = 0.85f * op * (0.5f + p.s / 3)), radius = 2.4f * u * p.s, center = Offset(x, y))
            }
            Effect.PETALS, Effect.LEAVES, Effect.CONFETTI -> parts.forEach { p ->
                val speed = when (effect) { Effect.PETALS -> 0.055f; Effect.LEAVES -> 0.065f; else -> 0.11f }
                val y = fall(p, speed); val x = p.x * w + sin(t * 1.1f + p.ph) * 26f * u
                val angle = p.rot + t * 70f * p.v
                val c = tint ?: when (effect) {
                    Effect.PETALS -> Color.hsv(335f + p.hue * 25f, 0.35f + p.hue * 0.2f, 1f)
                    Effect.LEAVES -> Color.hsv(10f + p.hue * 35f, 0.75f, 0.75f + p.hue * 0.2f)
                    else -> Color.hsv(p.hue * 360f, 0.7f, 1f)
                }
                rotate(angle, Offset(x, y)) {
                    when (effect) {
                        Effect.CONFETTI -> {
                            val flip = cos(t * 4f * p.v + p.ph)
                            drawRect(c.copy(alpha = 0.9f * op), Offset(x - 3f * u * p.s * flip, y - 5f * u * p.s),
                                Size(6f * u * p.s * kotlin.math.abs(flip).coerceAtLeast(0.15f), 10f * u * p.s))
                        }
                        else -> {
                            val sw = if (effect == Effect.LEAVES) 11f else 9f
                            val sh = if (effect == Effect.LEAVES) 5.5f else 6f
                            drawOval(c.copy(alpha = 0.85f * op), Offset(x - sw * u * p.s / 2, y - sh * u * p.s / 2), Size(sw * u * p.s, sh * u * p.s))
                        }
                    }
                }
            }
            Effect.BUBBLES -> parts.forEach { p ->
                val y = rise(p, 0.06f); val x = p.x * w + sin(t * 0.8f + p.ph) * 16f * u
                val r = 7f * u * p.s
                drawCircle((tint ?: Color(0xFFBFE8FF)).copy(alpha = 0.45f * op), radius = r, center = Offset(x, y), style = Stroke(1.4f * u))
                drawCircle(Color.White.copy(alpha = 0.35f * op), radius = r * 0.22f, center = Offset(x - r * 0.35f, y - r * 0.35f))
            }
            Effect.HEARTS -> parts.forEach { p ->
                val y = rise(p, 0.05f); val x = p.x * w + sin(t * 1.2f + p.ph) * 18f * u
                val c = tint ?: Color.hsv(340f + p.hue * 20f, 0.55f, 1f)
                translate(x, y) { scale(16f * u * p.s, 16f * u * p.s, Offset.Zero) { drawPath(heart, c.copy(alpha = 0.75f * op)) } }
            }
            Effect.STARS -> parts.forEach { p ->
                val x = p.x * w; val y = p.y * h + sin(t * 0.1f + p.ph) * 4f * u
                val a = (0.25f + 0.75f * ((sin(t * 2f * p.v + p.ph) + 1f) / 2f)) * op
                val c = tint ?: Color(0xFFFFF6D8)
                val r = 1.4f * u * p.s
                drawCircle(c.copy(alpha = a), radius = r, center = Offset(x, y))
                drawLine(c.copy(alpha = a * 0.6f), Offset(x - r * 3, y), Offset(x + r * 3, y), strokeWidth = 0.8f * u)
                drawLine(c.copy(alpha = a * 0.6f), Offset(x, y - r * 3), Offset(x, y + r * 3), strokeWidth = 0.8f * u)
            }
            Effect.FIREFLIES -> parts.forEach { p ->
                val x = p.x * w + sin(t * 0.35f * p.v + p.ph) * 46f * u
                val y = p.y * h + cos(t * 0.28f * p.v + p.ph * 1.3f) * 46f * u
                val a = (0.2f + 0.8f * ((sin(t * 1.6f * p.v + p.ph) + 1f) / 2f)) * op
                val c = tint ?: Color(0xFFD9FF66)
                val r = 10f * u * p.s
                drawCircle(Brush.radialGradient(listOf(c.copy(alpha = a * 0.55f), Color.Transparent), center = Offset(x, y), radius = r),
                    radius = r, center = Offset(x, y))
                drawCircle(c.copy(alpha = a), radius = 1.6f * u * p.s, center = Offset(x, y))
            }
            Effect.NONE -> {}
        }
    }
}
