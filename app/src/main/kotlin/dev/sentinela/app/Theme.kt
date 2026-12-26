package dev.sentinela.app

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.sentinela.core.RiskLevel

val Ink = Color(0xFF070B14); val Panel = Color(0xFF101828); val PanelHigh = Color(0xFF1A2540); val Hairline = Color(0x14FFFFFF)
val Mint = Color(0xFF3DDC97); val Sky = Color(0xFF38BDF8); val Snow = Color(0xFFEDF2FB); val Mist = Color(0xFF97A5BD)

private val Colors = darkColorScheme(
    primary = Mint, onPrimary = Color(0xFF04281A), primaryContainer = Color(0xFF12382D), onPrimaryContainer = Color(0xFFB9F5DA), secondary = Sky, onSecondary = Color(0xFF042231),
    secondaryContainer = Color(0xFF16352F), onSecondaryContainer = Color(0xFFB9F5DA), background = Ink, onBackground = Snow, surface = Ink, onSurface = Snow, surfaceVariant = Panel, onSurfaceVariant = Mist,
    surfaceContainerLowest = Ink, surfaceContainerLow = Panel, surfaceContainer = Panel, surfaceContainerHigh = PanelHigh, surfaceContainerHighest = PanelHigh, outline = Color(0xFF33415C), outlineVariant = Color(0xFF1F2B44), error = Color(0xFFFB7185),
)

private fun style(size: Int, line: Int, weight: FontWeight, spacing: Double = 0.0) = TextStyle(fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = spacing.sp)
private val Type = Typography(
    headlineMedium = style(28, 34, FontWeight.Bold, -0.6), headlineSmall = style(24, 30, FontWeight.Bold, -0.4), titleLarge = style(20, 26, FontWeight.SemiBold, -0.2), titleMedium = style(16, 22, FontWeight.SemiBold),
    bodyLarge = style(16, 24, FontWeight.Normal), bodyMedium = style(14, 20, FontWeight.Normal), labelLarge = style(14, 20, FontWeight.SemiBold), labelMedium = style(12, 16, FontWeight.Medium, 0.2),
)

val RiskLevel.color get() = when (this) { RiskLevel.SAFE -> Mint; RiskLevel.SUSPICIOUS -> Color(0xFFFBBF24); RiskLevel.DANGEROUS -> Color(0xFFFB7185) }

/** "Sem sinais de risco" em vez de "seguro": nenhum detector pode prometer segurança. */
val RiskLevel.title get() = when (this) { RiskLevel.SAFE -> "Sem sinais de risco"; RiskLevel.SUSPICIOUS -> "Desconfie"; RiskLevel.DANGEROUS -> "Provável golpe" }

@Composable fun SentinelaTheme(content: @Composable () -> Unit) = MaterialTheme(Colors, Shapes(medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(28.dp)), Type, content)
