package com.hiwilli.minerscalculator

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Оформление в духе патча Star Citizen Alpha 5.0 «New Horizons»: ключевой арт — Nyx I с орбиты.
 * Глубокий космос, голубое свечение атмосферы, сиреневые облака, персиковый закатный свет.
 * Фон панелей — #0A1D29, как на robertsspaceindustries.com. Шрифт — Exo 2 (SIL OFL, есть кириллица).
 */
object Nyx {
    val Space = Color(0xFF060A12)      // космос над горизонтом
    val Deep = Color(0xFF0A1D29)       // фон сайта RSI
    val Panel = Color(0xFF0C1825)      // карточки
    val Panel2 = Color(0xFF12233A)     // плитки, вложенные блоки
    val Line = Color(0xFF22374F)       // тонкие линии
    val Atmos = Color(0xFF5AB4F0)      // свечение атмосферы — основной акцент
    val AtmosGlow = Color(0xFF9FD6FF)  // светлый край атмосферы — заголовки
    val Lavender = Color(0xFFAFA3D6)   // облака — второй акцент
    val Peach = Color(0xFFF0A98C)      // закат — предупреждения
    val Mint = Color(0xFF6FD6B5)       // «можно»
    val Rose = Color(0xFFFF7A8A)       // «нельзя»
    val Text = Color(0xFFE7EEF7)
    val Muted = Color(0xFFB9C8DC)  // вторичный текст — светлый, читаемый
}

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun exo(w: Int) = Font(R.font.exo2, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))

val Exo2 = FontFamily(exo(400), exo(500), exo(600), exo(700), exo(800))

private val base = Typography()
private fun TextStyle.exo() = copy(fontFamily = Exo2)
val NyxTypography = Typography(
    displayLarge = base.displayLarge.exo(), displayMedium = base.displayMedium.exo(), displaySmall = base.displaySmall.exo(),
    headlineLarge = base.headlineLarge.exo(), headlineMedium = base.headlineMedium.exo(), headlineSmall = base.headlineSmall.exo(),
    titleLarge = base.titleLarge.exo(), titleMedium = base.titleMedium.exo(), titleSmall = base.titleSmall.exo(),
    bodyLarge = base.bodyLarge.exo(), bodyMedium = base.bodyMedium.exo(), bodySmall = base.bodySmall.exo(),
    labelLarge = base.labelLarge.exo(), labelMedium = base.labelMedium.exo(), labelSmall = base.labelSmall.exo(),
)

val NyxColors = darkColorScheme(
    primary = Nyx.Atmos, onPrimary = Nyx.Space,
    secondary = Nyx.Lavender, onSecondary = Nyx.Space,
    tertiary = Nyx.Peach,
    background = Nyx.Space, onBackground = Nyx.Text,
    surface = Nyx.Space, onSurface = Nyx.Text,
    surfaceVariant = Nyx.Panel, onSurfaceVariant = Nyx.Muted,
    secondaryContainer = Nyx.Panel2, onSecondaryContainer = Nyx.Text,
    surfaceContainerHigh = Nyx.Panel, surfaceContainer = Nyx.Panel,
    outline = Nyx.Line, outlineVariant = Nyx.Line,
    error = Nyx.Rose,
)

@Composable
fun NyxTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = NyxColors, typography = NyxTypography, content = content)

/** Фон: космос сверху переходит в синеву, в правом верхнем углу — отсвет атмосферы, как на ключевом арте. */
@Composable
fun NyxBackground(content: @Composable BoxScope.() -> Unit) {
    Box(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Nyx.Space, Color(0xFF0A1424), Nyx.Deep)))
            .drawBehind {
                drawCircle(Brush.radialGradient(listOf(Nyx.Atmos.copy(alpha = 0.14f), Color.Transparent), center = Offset(size.width, 0f), radius = size.width * 0.9f),
                    radius = size.width * 0.9f, center = Offset(size.width, 0f))
            },
    ) {
        // Без Surface цвет текста по умолчанию — чёрный; задаём светлый для всего приложения.
        CompositionLocalProvider(LocalContentColor provides Nyx.Text) { content() }
    }
}

/** HUD-рамка: тонкий контур и яркие уголки-скобки, как в интерфейсах mobiGlas. */
fun Modifier.hudFrame(color: Color = Nyx.Atmos, corner: Float = 14f): Modifier = drawBehind {
    val s = 1.dp.toPx()
    drawRect(color.copy(alpha = 0.22f), style = Stroke(s), size = Size(size.width, size.height))
    val c = corner.dp.toPx()
    val w = 2.dp.toPx()
    val col = color.copy(alpha = 0.9f)
    // левый верхний
    drawLine(col, Offset(0f, 0f), Offset(c, 0f), w); drawLine(col, Offset(0f, 0f), Offset(0f, c), w)
    // правый верхний
    drawLine(col, Offset(size.width, 0f), Offset(size.width - c, 0f), w); drawLine(col, Offset(size.width, 0f), Offset(size.width, c), w)
    // левый нижний
    drawLine(col, Offset(0f, size.height), Offset(c, size.height), w); drawLine(col, Offset(0f, size.height), Offset(0f, size.height - c), w)
    // правый нижний
    drawLine(col, Offset(size.width, size.height), Offset(size.width - c, size.height), w); drawLine(col, Offset(size.width, size.height), Offset(size.width, size.height - c), w)
}
