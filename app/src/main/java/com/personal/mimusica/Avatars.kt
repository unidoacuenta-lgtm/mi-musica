package com.personal.mimusica

import androidx.compose.animation.core.LinearEasing
import androidx.compose.runtime.State
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// =====================================================================
//  Avatares animados: aparecen en la tarjeta de la letra cuando la canción
//  no tiene letra sincronizada (o si activas "mostrar avatar siempre").
// =====================================================================

/**
 * Un avatar del catálogo.
 * - [asset]: para cambiar el dibujo por una animación propia, pon aquí un GIF o WebP animado
 *   (p. ej. "file:///android_asset/avatars/lofi.webp" o una dirección https://…). Si es null se usa el dibujo.
 * - [lottie]: reservado para animaciones Lottie (.json); requiere agregar la librería de Lottie.
 */
data class AvatarStyle(
    val id: String,
    val name: String,
    val style: String,
    val accent: Color,
    val bpm: Int,
    val asset: String? = null,
    val lottie: String? = null,
)

object Avatars {
    const val AUTO = "auto"

    val CHIBI = AvatarStyle("chibi", "Chibi Anime", "Pop · Electrónica", Color(0xFFFF7EB6), bpm = 128)
    val LOFI = AvatarStyle("lofi", "Chica Lo-Fi", "Chill · R&B · Indie", Color(0xFFB39DFF), bpm = 80)
    val NEON_BOT = AvatarStyle("neon_bot", "Bot Neón", "Trap · Hip-Hop · Urbano", Color(0xFF3DF5FF), bpm = 140)
    val PIXEL_CAT = AvatarStyle("pixel_cat", "Gato DJ Pixel", "Retro · Instrumental", Color(0xFFFFC94D), bpm = 120)

    /** Tu propio GIF (con el fondo quitado). */
    val CUSTOM = AvatarStyle("custom", "Tu GIF", "Tu propio avatar", Color(0xFF8B7CFF), bpm = 120)

    val ALL = listOf(CHIBI, LOFI, NEON_BOT, PIXEL_CAT)
    fun byId(id: String?): AvatarStyle? = if (id == CUSTOM.id) CUSTOM.takeIf { CustomAvatar.frames != null } else ALL.firstOrNull { it.id == id }
}

/**
 * Elige el avatar según el género de la canción (o del artista).
 * Hip-Hop/Trap/Urbano → Bot Neón · Lo-Fi/R&B/Indie → Chica Lo-Fi · Pop/EDM → Chibi · lo demás → Gato DJ.
 */
fun getAvatarByGenre(genre: String?): AvatarStyle {
    val g = genre.orEmpty().lowercase()
    fun has(vararg k: String) = k.any { g.contains(it) }
    return when {
        has("hip hop", "hip-hop", "rap", "trap", "urban", "urbano", "drill", "reggaeton", "reggaetón", "dembow", "corrido", "grime", "phonk") -> Avatars.NEON_BOT
        has("lo-fi", "lofi", "chill", "r&b", "rnb", "indie", "soul", "bedroom", "acoustic", "acústic", "jazz", "alternative", "alternativ") -> Avatars.LOFI
        has("pop", "edm", "electro", "dance", "house", "techno", "trance", "k-pop", "j-pop", "anime", "vocaloid", "dubstep", "disco") -> Avatars.CHIBI
        has("retro", "instrumental", "synthwave", "8-bit", "8 bit", "chiptune", "video game", "videojuego", "soundtrack", "classical", "clásic", "ambient") -> Avatars.PIXEL_CAT
        else -> Avatars.PIXEL_CAT
    }
}

/** Si el servicio no da el género, una pista por el título (p. ej. "lofi beats", "freestyle", "remix"). */
fun guessGenreFromText(text: String): String? {
    val x = text.lowercase()
    return when {
        listOf("lofi", "lo-fi", "chill", "study", "relax").any { x.contains(it) } -> "lofi"
        listOf("freestyle", "rap", "trap", "drill", "bzrp", "session", "corrido").any { x.contains(it) } -> "rap"
        listOf("remix", "edm", "house", "techno", "mix", "dance").any { x.contains(it) } -> "edm"
        listOf("instrumental", "8 bit", "8-bit", "ost", "soundtrack", "piano").any { x.contains(it) } -> "instrumental"
        else -> null
    }
}

// ======================= Tarjeta =======================

private val CardColor = Color(0xFF16161C)
private val Faint = Color(0x99FFFFFF)

/**
 * Tarjeta del avatar (va donde normalmente está la letra): texto sutil arriba, el personaje al centro
 * y un visualizador de ritmo debajo.
 */
@Composable
fun AvatarCard(
    avatar: AvatarStyle,
    playing: Boolean,
    caption: String,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
    onChange: () -> Unit,
    footer: (@Composable () -> Unit)? = null,
    onEnableReactive: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(18.dp)
    Box(modifier.clip(shape).background(CardColor.copy(alpha = 0.86f)).border(1.dp, Color.White.copy(alpha = 0.07f), shape)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(caption, color = Faint, fontSize = 11.sp, letterSpacing = 0.6.sp, textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 20.dp))
            AvatarFigure(avatar, playing, Modifier.weight(1f).fillMaxWidth())
            if (onEnableReactive != null && !AudioReactive.active) {
                Text("🎧 Que se mueva con la música", color = avatar.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = 4.dp).clip(CircleShape).background(avatar.accent.copy(alpha = 0.12f))
                        .clickable(onClick = onEnableReactive).padding(horizontal = 10.dp, vertical = 4.dp))
            }
            RhythmVisualizer(playing, avatar.accent, avatar.bpm, Modifier.fillMaxWidth().height(26.dp).padding(horizontal = 6.dp))
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.06f)).clickable(onClick = onChange)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(avatar.accent))
                Spacer(Modifier.width(6.dp))
                Text(avatar.name, color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            footer?.invoke()
        }
        if (onClose != null) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(6.dp).size(26.dp).clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.06f)).clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Close, "Cerrar", tint = Faint, modifier = Modifier.size(15.dp)) }
        }
    }
}

/** El personaje: animación propia (GIF/WebP) si el avatar tiene [AvatarStyle.asset], o el dibujo animado. */
@Composable
fun AvatarFigure(avatar: AvatarStyle, playing: Boolean, modifier: Modifier) {
    if (avatar.id == Avatars.CUSTOM.id) { CustomAvatarPlayer(playing, modifier); return }
    if (avatar.asset != null) {
        val ctx = LocalContext.current
        AsyncImage(avatar.asset, avatar.name, AnimatedImages.loader(ctx), modifier, contentScale = ContentScale.Fit)
        return
    }
    val d = rememberDance(playing, avatar.bpm)
    Canvas(modifier) {
        when (avatar.id) {
            Avatars.CHIBI.id -> drawChibi(d, avatar.accent)
            Avatars.LOFI.id -> drawLofi(d, avatar.accent)
            Avatars.NEON_BOT.id -> drawNeonBot(d, avatar.accent)
            else -> drawPixelCat(d, avatar.accent)
        }
    }
}

/** Barras de ritmo sutiles (siguen el tempo del avatar; se calman en pausa). */
@Composable
fun RhythmVisualizer(playing: Boolean, color: Color, bpm: Int, modifier: Modifier, bars: Int = 26) {
    val d = rememberDance(playing, bpm)
    Canvas(modifier) {
        val p = d.phase.value; val a = d.amp.value; val s = d.slow.value
        val real = if (AudioReactive.active) AudioReactive.bands else null
        val gap = size.width / bars
        val w = gap * 0.55f
        for (i in 0 until bars) {
            val k = i.toFloat()
            val beat = if (real != null && real.isNotEmpty()) real[(i * real.size / bars).coerceIn(0, real.size - 1)]
                else abs(sin(p + k * 0.55f)) * (0.55f + 0.45f * abs(sin(s * 2 + k * 1.7f)))
            val h = size.height * (0.12f + 0.88f * beat * (if (real != null) 1f else a) + 0.06f * (1 - a) * abs(sin(s + k)))
            val x = i * gap + (gap - w) / 2
            drawRoundRect(
                Brush.verticalGradient(listOf(color.copy(alpha = 0.85f), color.copy(alpha = 0.25f)), startY = size.height - h, endY = size.height),
                topLeft = Offset(x, size.height - h), size = Size(w, h), cornerRadius = CornerRadius(w / 2),
            )
        }
    }
}

// ======================= Menú para elegir avatar =======================

/** Menú inferior: Automático (recomendado) + los 4 avatares con vista previa. La elección se guarda. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AvatarSelectorSheet(
    choice: String,
    autoResolved: AvatarStyle,
    always: Boolean,
    onPick: (String) -> Unit,
    onAlways: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    importing: Float? = null,
    onPickGif: () -> Unit = {},
    onCustomBg: (Boolean) -> Unit = {},
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = state,
        containerColor = Color(0xFF121218), contentColor = Color.White,
        scrimColor = Color.Black.copy(alpha = 0.55f),
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).navigationBarsPadding().padding(bottom = 14.dp)) {
            Text("Avatar cuando no hay letra", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("Baila en la tarjeta de la letra. Se guarda tu elección.", color = Faint, fontSize = 13.sp)
            Spacer(Modifier.height(14.dp))

            AvatarOption(
                selected = choice == Avatars.AUTO, accent = autoResolved.accent,
                title = "Automático (Según el género)", subtitle = "Ahora: ${autoResolved.name} · cambia con cada canción",
                badge = "Recomendado", onClick = { onPick(Avatars.AUTO) },
            ) {
                Box(Modifier.size(58.dp).clip(RoundedCornerShape(14.dp)).background(CardColor), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = autoResolved.accent, modifier = Modifier.size(28.dp))
                }
            }
            Avatars.ALL.forEach { a ->
                AvatarOption(
                    selected = choice == a.id, accent = a.accent, title = a.name, subtitle = "Ideal para ${a.style}",
                    badge = null, onClick = { onPick(a.id) },
                ) {
                    Box(Modifier.size(58.dp).clip(RoundedCornerShape(14.dp)).background(CardColor)) {
                        AvatarFigure(a, playing = true, modifier = Modifier.fillMaxSize().padding(3.dp))
                    }
                }
            }
            // ---- Tu propio GIF (p. ej. tu avatar de Roblox bailando) ----
            Spacer(Modifier.height(8.dp))
            Text("Tu propio avatar", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text("Sube un GIF o un video (por ejemplo tu avatar de Roblox bailando) y la app le quita el fondo.", color = Faint, fontSize = 12.sp)
            val custom = CustomAvatar.frames
            if (importing != null) {
                Spacer(Modifier.height(8.dp))
                Text("Quitando el fondo… ${(importing * 100).toInt()}%", color = Faint, fontSize = 12.sp)
                androidx.compose.material3.LinearProgressIndicator(progress = { importing }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    color = Avatars.CUSTOM.accent, trackColor = Color.White.copy(alpha = 0.08f))
            } else if (custom != null) {
                AvatarOption(
                    selected = choice == Avatars.CUSTOM.id, accent = Avatars.CUSTOM.accent, title = if (CustomAvatar.isVideo) "Tu video" else "Tu GIF",
                    subtitle = when (custom.method) { "liso" -> "Fondo quitado"; "ia" -> "Fondo quitado con IA"; "sin-ia" -> "No se pudo quitar el fondo"; else -> "Con su fondo original" },
                    badge = null, onClick = { onPick(Avatars.CUSTOM.id) },
                ) {
                    Box(Modifier.size(58.dp).clip(RoundedCornerShape(14.dp)).background(CardColor)) {
                        CustomAvatarPlayer(playing = true, modifier = Modifier.fillMaxSize().padding(3.dp))
                    }
                }
                if (custom.method == "liso") {
                    // Recorte: más = quita también sombras y bordes parecidos al fondo (se aplica al soltar)
                    val ctx = LocalContext.current
                    var tol by remember { mutableIntStateOf(CustomAvatar.tolerance(ctx)) }
                    Text("Recorte: más quita también sombras y bordes parecidos al fondo", color = Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                    androidx.compose.material3.Slider(
                        value = tol.toFloat(), onValueChange = { tol = it.toInt() }, valueRange = 15f..170f,
                        onValueChangeFinished = { CustomAvatar.setTolerance(ctx, tol); onCustomBg(true) },
                        colors = androidx.compose.material3.SliderDefaults.colors(thumbColor = Avatars.CUSTOM.accent, activeTrackColor = Avatars.CUSTOM.accent),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallAction("Cambiar GIF o video", onPickGif)
                    if (custom.removedBg) SmallAction("Dejar el fondo") { onCustomBg(false) } else SmallAction("Quitar el fondo") { onCustomBg(true) }
                }
            } else {
                Spacer(Modifier.height(8.dp))
                SmallAction("+ Subir un GIF o video", onPickGif)
            }

            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CardColor).clickable { onAlways(!always) }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Mostrar el avatar aunque haya letra", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text("Modo avatar: en la tarjeta de la letra siempre baila el avatar", color = Faint, fontSize = 12.sp)
                }
                Switch(always, onAlways, colors = SwitchDefaults.colors(checkedTrackColor = autoResolved.accent, checkedThumbColor = Color.White))
            }
        }
    }
}

@Composable
private fun SmallAction(label: String, onClick: () -> Unit) {
    Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(vertical = 4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f))
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp))
}

/** Reproduce los cuadros del GIF propio; con música real, va más rápido cuando hay más energía. */
@Composable
fun CustomAvatarPlayer(playing: Boolean, modifier: Modifier) {
    val f = CustomAvatar.frames ?: return
    var i by remember(f) { mutableIntStateOf(0) }
    LaunchedEffect(f, playing) {
        while (playing && f.frames.size > 1) {
            val speed = if (AudioReactive.active) (0.7f + AudioReactive.level * 0.8f) else 1f
            delay((f.delays[i] / speed).toLong().coerceAtLeast(16))
            i = (i + 1) % f.frames.size
        }
    }
    androidx.compose.foundation.Image(f.frames[i.coerceIn(0, f.frames.lastIndex)], "Tu avatar", modifier, contentScale = ContentScale.Fit)
}

@Composable
private fun AvatarOption(
    selected: Boolean, accent: Color, title: String, subtitle: String, badge: String?,
    onClick: () -> Unit, preview: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.padding(vertical = 5.dp).fillMaxWidth().clip(shape)
            .background(if (selected) accent.copy(alpha = 0.12f) else CardColor)
            .border(1.dp, if (selected) accent.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.06f), shape)
            .clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        preview()
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (badge != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(badge, color = Color(0xFF0E0E12), fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(CircleShape).background(accent).padding(horizontal = 8.dp, vertical = 2.dp))
                }
            }
            Text(subtitle, color = Faint, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (selected) Icon(Icons.Rounded.Check, "Elegido", tint = accent)
    }
}

// ======================= Animación compartida =======================

private const val TWO_PI = (2 * Math.PI).toFloat()

/** phase: un ciclo cada 2 tiempos del bpm · slow: respiración lenta · amp: 1 sonando, 0 en pausa. */
private class Dance(val phase: State<Float>, val slow: State<Float>, val amp: State<Float>)

@Composable
private fun rememberDance(playing: Boolean, bpm: Int): Dance {
    val tr = rememberInfiniteTransition(label = "dance")
    val period = (120_000 / bpm.coerceIn(60, 200))
    val phase = tr.animateFloat(0f, TWO_PI, infiniteRepeatable(tween(period, easing = LinearEasing)), label = "phase")
    val slow = tr.animateFloat(0f, TWO_PI, infiniteRepeatable(tween(3600, easing = LinearEasing)), label = "slow")
    val base = animateFloatAsState(if (playing) 1f else 0f, tween(500), label = "amp")
    val amp = remember(base) {
        derivedStateOf {
            if (!AudioReactive.active) base.value
            else base.value * (0.25f + 1.05f * AudioReactive.level + 0.35f * AudioReactive.kick).coerceIn(0f, 1.6f)
        }
    }
    return Dance(phase, slow, amp)
}

private val Skin = Color(0xFFFFE3CC)
private val Ink = Color(0xFF14102B)

private fun DrawScope.unit() = min(size.width, size.height) / 200f

// ---------- Chibi Anime (pop): saltitos, manos arriba y brillitos ----------
private fun DrawScope.drawChibi(d: Dance, accent: Color) {
    val u = unit(); val p = d.phase.value; val a = d.amp.value; val s = d.slow.value
    val hair = Color(0xFFFF9ACB); val hairDark = Color(0xFFE56FA8)
    val cx = size.width / 2
    val ground = size.height / 2 + 88f * u
    val bounce = abs(sin(p)) * 14f * u * a + sin(s) * 1.5f * u * (1 - a)
    val bodyTop = ground - 58f * u - bounce
    val headC = Offset(cx + sin(p) * 4f * u * a, bodyTop - 34f * u)

    drawOval(Color.Black.copy(alpha = 0.25f), Offset(cx - 30f * u, ground - 3f * u), Size(60f * u, 9f * u))
    // Piernitas
    val kick = sin(p) * 6f * u * a
    drawLine(Skin, Offset(cx - 9f * u, bodyTop + 40f * u), Offset(cx - 11f * u - kick, ground - 4f * u), 8f * u, StrokeCap.Round)
    drawLine(Skin, Offset(cx + 9f * u, bodyTop + 40f * u), Offset(cx + 11f * u - kick, ground - 4f * u), 8f * u, StrokeCap.Round)
    drawCircle(accent, 6f * u, Offset(cx - 11f * u - kick, ground - 3f * u)); drawCircle(accent, 6f * u, Offset(cx + 11f * u - kick, ground - 3f * u))
    // Vestido
    val dress = Path().apply {
        moveTo(cx - 14f * u, bodyTop); lineTo(cx + 14f * u, bodyTop)
        lineTo(cx + 28f * u, bodyTop + 44f * u); lineTo(cx - 28f * u, bodyTop + 44f * u); close()
    }
    drawPath(dress, Brush.verticalGradient(listOf(accent, accent.copy(alpha = 0.7f)), startY = bodyTop, endY = bodyTop + 44f * u))
    // Brazos arriba alternando ("kawaii")
    val up = sin(p) * a
    val lHand = Offset(cx - 30f * u - up * 4f * u, bodyTop - 14f * u - (1 + up) * 12f * u * a + (1 - a) * 30f * u)
    val rHand = Offset(cx + 30f * u - up * 4f * u, bodyTop - 14f * u - (1 - up) * 12f * u * a + (1 - a) * 30f * u)
    drawLine(Skin, Offset(cx - 12f * u, bodyTop + 6f * u), lHand, 7f * u, StrokeCap.Round)
    drawLine(Skin, Offset(cx + 12f * u, bodyTop + 6f * u), rHand, 7f * u, StrokeCap.Round)
    // Cabeza grande con chonguitos
    rotate(sin(p) * 9f * a, pivot = Offset(cx, bodyTop)) {
        drawCircle(hairDark, 46f * u, headC + Offset(0f, 4f * u))
        drawCircle(hair, 15f * u, headC + Offset(-34f * u, -34f * u)); drawCircle(hair, 15f * u, headC + Offset(34f * u, -34f * u))
        drawCircle(Skin, 38f * u, headC + Offset(0f, 6f * u))
        // Fleco
        drawArc(hair, 180f, 180f, true, headC + Offset(-44f * u, -40f * u), Size(88f * u, 70f * u))
        drawArc(Skin, 20f, 140f, true, headC + Offset(-14f * u, -12f * u), Size(28f * u, 16f * u))
        // Ojos grandes con brillo (parpadean)
        val blink = if (sin(s * 3) > 0.97f) 0.15f else 1f
        for (dx in listOf(-15f, 15f)) {
            val e = headC + Offset(dx * u, 12f * u)
            drawOval(Ink, Offset(e.x - 7f * u, e.y - 9f * u * blink), Size(14f * u, 18f * u * blink))
            if (blink > 0.5f) { drawCircle(Color.White, 3.2f * u, e + Offset(2.5f * u, -4f * u)); drawCircle(accent.copy(alpha = 0.8f), 2f * u, e + Offset(-2f * u, 4f * u)) }
        }
        drawOval(Color(0x66FF6B9A), Offset(headC.x - 30f * u, headC.y + 22f * u), Size(12f * u, 6f * u))
        drawOval(Color(0x66FF6B9A), Offset(headC.x + 18f * u, headC.y + 22f * u), Size(12f * u, 6f * u))
        drawArc(Ink, 20f, 140f, false, Offset(headC.x - 6f * u, headC.y + 24f * u), Size(12f * u, 8f * u), style = Stroke(2.5f * u, cap = StrokeCap.Round))
    }
    // Brillitos ✦
    if (a > 0.05f) for (k in 0 until 4) {
        val tw = (sin(p * 2 + k * 1.6f) + 1) / 2 * a
        val c = Offset(cx + listOf(-62f, 60f, -50f, 66f)[k] * u, headC.y + listOf(-30f, -20f, 30f, 36f)[k] * u)
        star(c, (5f + 4f * tw) * u, Color.White.copy(alpha = 0.35f + 0.65f * tw))
    }
}

private fun DrawScope.star(c: Offset, r: Float, color: Color) {
    val path = Path().apply {
        moveTo(c.x, c.y - r); quadraticBezierTo(c.x, c.y, c.x + r, c.y); quadraticBezierTo(c.x, c.y, c.x, c.y + r)
        quadraticBezierTo(c.x, c.y, c.x - r, c.y); quadraticBezierTo(c.x, c.y, c.x, c.y - r); close()
    }
    drawPath(path, color)
}

// ---------- Chica Lo-Fi (chill): cabeceo lento, ojos cerrados, tacita con vapor ----------
private fun DrawScope.drawLofi(d: Dance, accent: Color) {
    val u = unit(); val p = d.phase.value; val a = d.amp.value; val s = d.slow.value
    val hoodie = accent; val beanie = Color(0xFFFF9F7A); val hairC = Color(0xFF5B3A2E)
    val cx = size.width / 2
    val baseY = size.height / 2 + 90f * u
    val nod = (sin(p) * 7f * a) + sin(s) * 1.5f
    val sway = sin(p / 2) * 3f * u * a
    // Torso con capucha
    drawRoundRect(Brush.verticalGradient(listOf(hoodie, hoodie.copy(alpha = 0.75f))),
        Offset(cx - 46f * u + sway, baseY - 70f * u), Size(92f * u, 74f * u), CornerRadius(30f * u))
    drawLine(Color.White.copy(alpha = 0.7f), Offset(cx - 8f * u + sway, baseY - 60f * u), Offset(cx - 8f * u + sway, baseY - 42f * u), 2.5f * u, StrokeCap.Round)
    drawLine(Color.White.copy(alpha = 0.7f), Offset(cx + 8f * u + sway, baseY - 60f * u), Offset(cx + 8f * u + sway, baseY - 42f * u), 2.5f * u, StrokeCap.Round)
    // Tacita en las manos
    val mug = Offset(cx + 18f * u + sway, baseY - 40f * u)
    drawRoundRect(Color(0xFFF4EFE6), mug, Size(22f * u, 24f * u), CornerRadius(5f * u))
    drawArc(Color(0xFFF4EFE6), -90f, 180f, false, mug + Offset(16f * u, 5f * u), Size(12f * u, 12f * u), style = Stroke(3.5f * u))
    drawCircle(Skin, 7f * u, mug + Offset(-2f * u, 14f * u)); drawCircle(Skin, 7f * u, mug + Offset(22f * u, 18f * u))
    // Vapor
    for (k in 0 until 3) {
        val t = ((s / TWO_PI) + k / 3f) % 1f
        val x = mug.x + 6f * u + k * 5f * u + sin(t * 9f + k) * 3f * u
        drawCircle(Color.White.copy(alpha = (1 - t) * 0.35f), (2f + t * 3f) * u, Offset(x, mug.y - 4f * u - t * 30f * u))
    }
    // Cabeza que cabecea
    val headC = Offset(cx + sway, baseY - 104f * u)
    rotate(nod, pivot = Offset(cx + sway, baseY - 72f * u)) {
        drawRoundRect(hairC, headC + Offset(-36f * u, -12f * u), Size(72f * u, 60f * u), CornerRadius(22f * u))
        drawCircle(Skin, 31f * u, headC)
        // Gorrito
        drawArc(beanie, 180f, 180f, true, headC + Offset(-34f * u, -38f * u), Size(68f * u, 62f * u))
        drawRoundRect(beanie.copy(alpha = 0.85f), headC + Offset(-36f * u, -12f * u), Size(72f * u, 10f * u), CornerRadius(5f * u))
        drawCircle(beanie, 7f * u, headC + Offset(0f, -40f * u))
        // Audífonos sobre el gorro
        drawArc(Ink, 190f, 160f, false, headC + Offset(-38f * u, -40f * u), Size(76f * u, 70f * u), style = Stroke(5f * u, cap = StrokeCap.Round))
        drawRoundRect(Ink, headC + Offset(-41f * u, -4f * u), Size(12f * u, 22f * u), CornerRadius(6f * u))
        drawRoundRect(Ink, headC + Offset(29f * u, -4f * u), Size(12f * u, 22f * u), CornerRadius(6f * u))
        // Ojos cerrados (disfrutando) y sonrisa
        drawArc(Ink, 0f, 180f, false, headC + Offset(-17f * u, 2f * u), Size(11f * u, 7f * u), style = Stroke(2.5f * u, cap = StrokeCap.Round))
        drawArc(Ink, 0f, 180f, false, headC + Offset(6f * u, 2f * u), Size(11f * u, 7f * u), style = Stroke(2.5f * u, cap = StrokeCap.Round))
        drawOval(Color(0x55FF8A80), headC + Offset(-24f * u, 10f * u), Size(10f * u, 5f * u))
        drawOval(Color(0x55FF8A80), headC + Offset(14f * u, 10f * u), Size(10f * u, 5f * u))
        drawArc(Ink, 20f, 140f, false, headC + Offset(-5f * u, 12f * u), Size(10f * u, 6f * u), style = Stroke(2f * u, cap = StrokeCap.Round))
    }
    // Notitas lentas
    notes(cx - 70f * u, headC.y, u, d, Color.White)
}

// ---------- Bot Neón (trap/hip-hop): pasos marcados, visor LED y brillo neón ----------
private fun DrawScope.drawNeonBot(d: Dance, accent: Color) {
    val u = unit(); val p = d.phase.value; val a = d.amp.value; val s = d.slow.value
    val pink = Color(0xFFFF4FD8)
    val cx = size.width / 2
    val ground = size.height / 2 + 90f * u
    // Movimiento "pop-lock": poses marcadas en cada tiempo
    val step = floor((p / TWO_PI) * 4f).toInt() % 4
    val hit = (1 - ((p / TWO_PI * 4f) % 1f)).let { it * it } * a          // golpe al inicio de cada tiempo
    val dip = (if (step % 2 == 0) 8f else 3f) * u * a + hit * 4f * u
    val hipY = ground - 46f * u + dip
    val chestTop = hipY - 58f * u
    val headC = Offset(cx + (if (step == 1) 6f else if (step == 3) -6f else 0f) * u * a, chestTop - 30f * u)

    // Piso neón
    glowLine(Offset(cx - 70f * u, ground + 4f * u), Offset(cx + 70f * u, ground + 4f * u), accent.copy(alpha = 0.6f), 2f * u)
    // Piernas
    val spread = (if (step % 2 == 0) 20f else 14f) * u
    glowLine(Offset(cx - 10f * u, hipY), Offset(cx - spread, ground), accent, 5f * u)
    glowLine(Offset(cx + 10f * u, hipY), Offset(cx + spread, ground), accent, 5f * u)
    // Torso con ecualizador
    glowRect(Offset(cx - 30f * u, chestTop), Size(60f * u, 60f * u), accent, 4f * u, 14f * u)
    for (k in 0 until 3) {
        val h = (8f + 22f * abs(sin(p * 2 + k * 1.3f)) * a + 4f * (1 - a)) * u
        drawRoundRect(pink.copy(alpha = 0.9f), Offset(cx - 16f * u + k * 12f * u, chestTop + 46f * u - h), Size(7f * u, h), CornerRadius(3f * u))
    }
    // Brazos en poses
    val poses = listOf(
        Pair(-150.0, -30.0), Pair(-110.0, 20.0), Pair(-200.0, -70.0), Pair(160.0, -20.0),
    )
    val (la, ra) = if (a > 0.05f) poses[step] else Pair(110.0, 70.0)
    fun arm(from: Offset, deg: Double): Offset {
        val r = Math.toRadians(deg); return Offset(from.x + (cos(r) * 40f * u).toFloat(), from.y + (sin(r) * 40f * u).toFloat())
    }
    val ls = Offset(cx - 30f * u, chestTop + 10f * u); val rs = Offset(cx + 30f * u, chestTop + 10f * u)
    val lh = arm(ls, la); val rh = arm(rs, ra)
    glowLine(ls, lh, accent, 5f * u); glowLine(rs, rh, accent, 5f * u)
    drawCircle(pink, 5f * u, lh); drawCircle(pink, 5f * u, rh)
    // Cabeza con visor
    glowRect(headC + Offset(-30f * u, -24f * u), Size(60f * u, 48f * u), accent, 4f * u, 16f * u)
    drawRoundRect(Color(0xFF0A0A14), headC + Offset(-22f * u, -12f * u), Size(44f * u, 22f * u), CornerRadius(10f * u))
    val eyeH = (4f + 6f * hit) * u
    drawRoundRect(pink, headC + Offset(-15f * u, -1f * u - eyeH / 2), Size(10f * u, eyeH), CornerRadius(2f * u))
    drawRoundRect(pink, headC + Offset(5f * u, -1f * u - eyeH / 2), Size(10f * u, eyeH), CornerRadius(2f * u))
    // Antena que parpadea
    glowLine(headC + Offset(0f, -24f * u), headC + Offset(0f, -38f * u), accent, 3f * u)
    drawCircle(pink.copy(alpha = 0.4f + 0.6f * ((sin(s * 4) + 1) / 2)), 5f * u, headC + Offset(0f, -41f * u))
}

private fun DrawScope.glowLine(a: Offset, b: Offset, c: Color, w: Float) {
    drawLine(c.copy(alpha = 0.12f), a, b, w * 3.2f, StrokeCap.Round)
    drawLine(c.copy(alpha = 0.25f), a, b, w * 1.9f, StrokeCap.Round)
    drawLine(c, a, b, w, StrokeCap.Round)
}

private fun DrawScope.glowRect(tl: Offset, sz: Size, c: Color, w: Float, r: Float) {
    drawRoundRect(c.copy(alpha = 0.12f), tl, sz, CornerRadius(r), style = Stroke(w * 3.2f))
    drawRoundRect(c.copy(alpha = 0.25f), tl, sz, CornerRadius(r), style = Stroke(w * 1.9f))
    drawRoundRect(c, tl, sz, CornerRadius(r), style = Stroke(w))
}

// ---------- Gato DJ Pixel (retro/instrumental): cabeza en pixeles con lentes y tornamesa ----------
private val CAT = listOf(
    "..K..........K..",
    ".KOK........KOK.",
    ".KOOK......KOOK.",
    ".KOOOKKKKKKOOOK.",
    "KOOOOOOOOOOOOOOK",
    "KOGGGGOOOOGGGGOK",
    "KOGGGGGOOGGGGGOK",
    "KOOGGOOOOOOGGOOK",
    "KOOOOOOPPOOOOOOK",
    "KOWWOOKOOKOOWWOK",
    ".KOWWWWWWWWWWOK.",
    "..KKKKKKKKKKKK..",
)

private fun DrawScope.drawPixelCat(d: Dance, accent: Color) {
    val u = unit(); val p = d.phase.value; val a = d.amp.value; val s = d.slow.value
    val px = 6f * u
    val cx = size.width / 2
    val deckTop = size.height / 2 + 34f * u
    // Cabeza que sube y baja en "pasos" de pixel
    val bob = (if (sin(p) > 0) 1 else 0) * px * a
    val tilt = (if (sin(p / 2) > 0) 1 else -1) * px * 0.5f * a
    val headW = 16 * px
    val left = cx - headW / 2 + tilt
    val top = deckTop - 12 * px - 2 * px + bob
    val colors = mapOf('K' to Ink, 'O' to accent, 'G' to Color(0xFF0B0B10), 'W' to Color(0xFFFFF5E6), 'P' to Color(0xFFFF7A9C))
    CAT.forEachIndexed { row, line ->
        line.forEachIndexed { col, ch ->
            colors[ch]?.let { drawRect(it, Offset(left + col * px, top + row * px), Size(px + 0.5f, px + 0.5f)) }
        }
    }
    // Brillo en los lentes
    drawRect(Color.White.copy(alpha = 0.7f), Offset(left + 3 * px, top + 5 * px), Size(px, px))
    drawRect(Color.White.copy(alpha = 0.7f), Offset(left + 11 * px, top + 5 * px), Size(px, px))
    // Tornamesa
    val deck = Offset(cx - 56f * u, deckTop)
    drawRoundRect(Color(0xFF22222C), deck, Size(112f * u, 40f * u), CornerRadius(8f * u))
    drawRect(accent.copy(alpha = 0.6f), deck + Offset(0f, 36f * u), Size(112f * u, 4f * u))
    for (side in listOf(-1, 1)) {
        val c = Offset(cx + side * 30f * u, deckTop + 18f * u)
        drawCircle(Color(0xFF0B0B10), 15f * u, c)
        drawCircle(accent, 4f * u, c)
        val ang = (p * 2 + side) * (if (a > 0.05f) 1f else 0f) + s * 0.1f
        drawLine(Color.White.copy(alpha = 0.5f), c, Offset(c.x + cos(ang) * 13f * u, c.y + sin(ang) * 13f * u), 1.5f * u)
    }
    // Patitas que "scratchean"
    val scr = sin(p * 2) * 6f * u * a
    drawRect(accent, Offset(cx - 40f * u + scr, deckTop - 4f * u), Size(2 * px, 2 * px))
    drawRect(accent, Offset(cx + 28f * u - scr, deckTop - 4f * u), Size(2 * px, 2 * px))
    // Notas en pixeles
    if (a > 0.05f) for (k in 0 until 3) {
        val t = ((p / TWO_PI) * 0.5f + k / 3f) % 1f
        val x = cx + (if (k % 2 == 0) -1 else 1) * (64f + 8f * k) * u
        val y = top + 20f * u - t * 70f * u
        val c = Color.White.copy(alpha = (1 - t) * a)
        drawRect(c, Offset(x, y), Size(px, px)); drawRect(c, Offset(x + px * 0.8f, y - 3 * px), Size(px * 0.5f, 3 * px))
    }
}

/** Notas musicales que suben (compartidas). */
private fun DrawScope.notes(x0: Float, y0: Float, u: Float, d: Dance, color: Color) {
    val a = d.amp.value; if (a < 0.05f) return
    val p = d.phase.value; val s = d.slow.value
    for (k in 0 until 3) {
        val t = ((p / TWO_PI) * 0.35f + k / 3f + s / TWO_PI * 0.3f) % 1f
        val nx = x0 + (if (k % 2 == 0) 0f else 140f * u) + sin(t * 6.28f + k) * 6f * u
        val ny = y0 + 10f * u - t * 80f * u
        val c = color.copy(alpha = (1f - t) * a * 0.8f)
        drawCircle(c, 4.5f * u, Offset(nx, ny))
        drawLine(c, Offset(nx + 4f * u, ny), Offset(nx + 4f * u, ny - 14f * u), 2.2f * u)
        drawLine(c, Offset(nx + 4f * u, ny - 14f * u), Offset(nx + 10f * u, ny - 10f * u), 2.2f * u, StrokeCap.Round)
    }
}
