package dev.sentinela.app

import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Fundo com duas luzes suaves. [tint] muda com o risco. */
fun Modifier.aurora(tint: Color = Mint): Modifier = drawBehind {
    drawRect(Ink)
    drawRect(Brush.radialGradient(listOf(tint.copy(alpha = 0.16f), Color.Transparent), Offset(size.width * 0.15f, 0f), size.width * 1.1f))
    drawRect(Brush.radialGradient(listOf(Sky.copy(alpha = 0.10f), Color.Transparent), Offset(size.width, size.height * 0.28f), size.width * 0.9f))
}

/** Entra subindo de leve, um depois do outro. Só na primeira vez. */
fun Modifier.appear(index: Int): Modifier = composed {
    var shown by rememberSaveable { mutableStateOf(false) }
    val t by animateFloatAsState(if (shown) 1f else 0f, tween(420, 45 * index, FastOutSlowInEasing), label = "entrada")
    LaunchedEffect(Unit) { shown = true }
    graphicsLayer { alpha = t; translationY = (1 - t) * 28.dp.toPx() }
}

/** Toque com leve encolhida. */
fun Modifier.press(onClick: () -> Unit): Modifier = composed {
    val touch = remember { MutableInteractionSource() }; val down by touch.collectIsPressedAsState()
    val s by animateFloatAsState(if (down) 0.97f else 1f, spring(stiffness = Spring.StiffnessMedium), label = "toque")
    graphicsLayer { scaleX = s; scaleY = s }.clip(RoundedCornerShape(24.dp)).clickable(touch, ripple(), role = Role.Button, onClick = onClick)
}

@Composable
fun Panel(modifier: Modifier = Modifier, edge: Color = Hairline, padding: Dp = 20.dp, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.verticalGradient(listOf(PanelHigh.copy(alpha = 0.72f), Panel.copy(alpha = 0.92f)))).border(BorderStroke(1.dp, edge), RoundedCornerShape(24.dp)).padding(padding), content = content)

@Composable
fun IconBadge(icon: Int, tint: Color = Mint, size: Dp = 44.dp) = Box(Modifier.size(size).clip(RoundedCornerShape(size / 3)).background(tint.copy(alpha = 0.14f)), Alignment.Center) { Icon(painterResource(icon), null, Modifier.size(size / 2), tint) }

@Composable
fun Pill(text: String, color: Color) = Text(text, Modifier.clip(CircleShape).background(color.copy(alpha = 0.14f)).padding(horizontal = 12.dp, vertical = 5.dp), color, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)

@Composable
fun SectionTitle(text: String, end: @Composable () -> Unit = {}) = Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) { Text(text, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge); end() }

@Composable
fun BackHeader(title: String, onBack: (() -> Unit)?) = Row(verticalAlignment = Alignment.CenterVertically) {
    if (onBack != null) IconButton(onBack, Modifier.offset(x = (-12).dp)) { Icon(painterResource(R.drawable.ic_back), "Voltar") }
    Text(title, style = MaterialTheme.typography.headlineSmall)
}

/**
 * Escudo cercado por um arco para cada guarda: aceso quando ativa. Com [progress], o arco mostra o andamento da verificação.
 */
@Composable
fun ShieldRing(on: List<Boolean>, color: Color, modifier: Modifier = Modifier, progress: Float? = null, alert: Boolean = false) {
    val loop = rememberInfiniteTransition(label = "escudo")
    val wave by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(3200, easing = LinearEasing)), label = "onda")
    val turn by loop.animateFloat(0f, 360f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "giro")
    val fill by animateFloatAsState(progress ?: 1f, tween(300), label = "andamento")
    val lit = on.mapIndexed { i, o -> animateFloatAsState(if (o) 1f else 0f, tween(700, 150 * i), label = "guarda").value }
    Box(modifier, Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2; val ring = r * 0.72f; val w = r * 0.055f; val at = Offset(center.x - ring, center.y - ring); val box = Size(ring * 2, ring * 2)
            drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.26f), Color.Transparent), center, r), r)
            for (k in 0..1) { val t = (wave + k * 0.5f) % 1f; drawCircle(color.copy(alpha = (1 - t) * 0.22f), ring + (r - ring) * t, style = Stroke(1.5.dp.toPx())) }
            if (progress != null) {
                drawCircle(Hairline, ring, style = Stroke(w)); drawArc(color, -90f, 360 * fill, false, at, box, style = Stroke(w, cap = StrokeCap.Round))
                drawArc(Color.White.copy(alpha = 0.55f), turn, 14f, false, at, box, style = Stroke(w * 0.5f, cap = StrokeCap.Round))
            } else {
                val gap = 14f; val each = 360f / on.size
                lit.forEachIndexed { i, l -> val a = -90f + i * each + gap / 2; drawArc(Hairline, a, each - gap, false, at, box, style = Stroke(w, cap = StrokeCap.Round)); if (l > 0f) drawArc(Brush.linearGradient(listOf(color, if (color == Mint) Sky else color)), a, (each - gap) * l, false, at, box, style = Stroke(w, cap = StrokeCap.Round)) }
            }
        }
        Icon(painterResource(if (alert) R.drawable.ic_shield_alert else R.drawable.ic_shield), null, Modifier.fillMaxSize(0.36f), color)
    }
}

/** Três pontos que pulsam enquanto a IA pensa. */
@Composable
fun Dots() {
    val loop = rememberInfiniteTransition(label = "pensando")
    Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(3) { i -> val a by loop.animateFloat(0.25f, 1f, infiniteRepeatable(tween(520), RepeatMode.Reverse, StartOffset(170 * i)), label = "ponto"); Box(Modifier.size(8.dp).graphicsLayer { alpha = a }.background(Mint, CircleShape)) }
    }
}

/** Moldura com linha de leitura sobre a câmera. */
@Composable
fun ScanFrame(onBack: () -> Unit) = Box(Modifier.fillMaxSize()) {
    val y by rememberInfiniteTransition(label = "leitura").animateFloat(0f, 1f, infiniteRepeatable(tween(1900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "linha")
    Canvas(Modifier.fillMaxSize()) {
        val s = size.width * 0.7f; val o = Offset((size.width - s) / 2, (size.height - s) / 2); val round = CornerRadius(28.dp.toPx()); val dim = Color.Black.copy(alpha = 0.45f)
        drawRect(dim, size = Size(size.width, o.y)); drawRect(dim, Offset(0f, o.y + s), Size(size.width, size.height - o.y - s)); drawRect(dim, Offset(0f, o.y), Size(o.x, s)); drawRect(dim, Offset(o.x + s, o.y), Size(o.x, s))
        drawRoundRect(Mint, o, Size(s, s), round, Stroke(3.dp.toPx()))
        val ly = o.y + 18.dp.toPx() + (s - 36.dp.toPx()) * y; drawRect(Brush.verticalGradient(listOf(Color.Transparent, Mint.copy(alpha = 0.35f)), ly - 40.dp.toPx(), ly), Offset(o.x + 12, ly - 40.dp.toPx()), Size(s - 24, 40.dp.toPx())); drawLine(Mint, Offset(o.x + 12, ly), Offset(o.x + s - 12, ly), 2.dp.toPx())
    }
    IconButton(onBack, Modifier.padding(12.dp)) { Icon(painterResource(R.drawable.ic_back), "Voltar", tint = Color.White) }
    Text("Aponte para o QR code. Nada abre sem você confirmar.", Modifier.align(Alignment.BottomCenter).padding(24.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 18.dp, vertical = 10.dp), Color.White, style = MaterialTheme.typography.bodyMedium)
}
