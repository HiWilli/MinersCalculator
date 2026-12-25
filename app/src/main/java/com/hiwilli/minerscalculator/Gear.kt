package com.hiwilli.minerscalculator

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Подложки «по сути предмета»: не рисунок, а силуэт, по которому угадывается вещь.
 * ROCK — гранёный обломок, LASER — корпус с сужением к излучателю, MODULE — микросхема с выводами,
 * GADGET — переносное устройство с ручкой, POD — капсула-контейнер с бандажами.
 */
enum class Gear { ROCK, LASER, MODULE, ACTIVE, EMPTY, GADGET, POD }

/** Цвет подложки по типу предмета (для руды — цвет редкости задаётся отдельно). */
fun Gear.tint(): Color = when (this) {
    Gear.ROCK -> Nyx.Muted
    Gear.LASER -> Nyx.Atmos
    Gear.MODULE -> Nyx.Lavender
    Gear.ACTIVE -> Nyx.Peach
    Gear.EMPTY -> Nyx.Muted
    Gear.GADGET -> Nyx.Mint
    Gear.POD -> Nyx.Mint
}

private class Geom(val gear: Gear, val w: Float, val h: Float, val u: Float, val seed: Int) {
    val handleH = if (gear == Gear.GADGET) 5f * u else 0f
    val pinL = if (gear == Gear.MODULE || gear == Gear.ACTIVE || gear == Gear.EMPTY) 2.5f * u else 0f

    fun body(): Path = Path().apply {
        when (gear) {
            Gear.ROCK -> rock()
            Gear.LASER -> {
                val t = h * 0.22f
                moveTo(0f, t); lineTo(h * 0.14f, 0f)
                lineTo(w - h * 0.75f, 0f); lineTo(w - h * 0.42f, t)
                lineTo(w, t); lineTo(w, h - t)
                lineTo(w - h * 0.42f, h - t); lineTo(w - h * 0.75f, h)
                lineTo(h * 0.14f, h); lineTo(0f, h - t); close()
            }
            Gear.MODULE, Gear.ACTIVE, Gear.EMPTY -> cut(0f, pinL, w, h - pinL, 4f * u)
            Gear.GADGET -> cut(0f, handleH, w, h, 3f * u)
            Gear.POD -> addRoundRect(RoundRect(0f, 0f, w, h, CornerRadius(h / 2, h / 2)))
        }
    }

    private fun Path.cut(l: Float, t: Float, r: Float, b: Float, c: Float) {
        moveTo(l + c, t); lineTo(r - c, t); lineTo(r, t + c); lineTo(r, b - c)
        lineTo(r - c, b); lineTo(l + c, b); lineTo(l, b - c); lineTo(l, t + c); close()
    }

    /** Неровный многоугольник: у каждой руды свой, но стабильный (зависит от seed). */
    private fun Path.rock() {
        val rnd = java.util.Random(seed.toLong())
        fun j(a: Float) = rnd.nextFloat() * a
        val e = h * 0.42f
        val n = ((w - 2 * e) / (h * 1.3f)).toInt().coerceIn(1, 6)
        moveTo(0f, h * (0.38f + j(0.2f)))
        lineTo(e * 0.3f, h * (0.08f + j(0.12f)))
        lineTo(e + j(e * 0.4f), 0f)
        for (i in 1..n) lineTo(e + (w - 2 * e) * i / (n + 1) + j(h * 0.25f), if (i % 2 == 1) h * (0.08f + j(0.12f)) else j(h * 0.04f))
        lineTo(w - e * 0.9f, j(h * 0.06f))
        lineTo(w - e * 0.2f, h * (0.12f + j(0.14f)))
        lineTo(w, h * (0.45f + j(0.18f)))
        lineTo(w - e * 0.35f, h * (0.86f + j(0.1f)))
        lineTo(w - e - j(e * 0.4f), h)
        for (i in n downTo 1) lineTo(e + (w - 2 * e) * i / (n + 1) - j(h * 0.25f), h - if (i % 2 == 0) h * (0.08f + j(0.12f)) else j(h * 0.04f))
        lineTo(e * 0.75f, h - j(h * 0.05f))
        lineTo(e * 0.12f, h * (0.74f + j(0.12f)))
        close()
    }

    fun DrawScope.decor(color: Color) {
        val line = color.copy(alpha = 0.55f)
        val sw = 1.1f * u
        when (gear) {
            Gear.ROCK -> { // грань: тонкий излом у левого края
                drawLine(line.copy(alpha = 0.35f), Offset(h * 0.42f, h * 0.05f), Offset(h * 0.62f, h * 0.5f), sw)
                drawLine(line.copy(alpha = 0.35f), Offset(h * 0.62f, h * 0.5f), Offset(h * 0.36f, h * 0.92f), sw)
            }
            Gear.LASER -> { // рёбра охлаждения у казённой части и свечение излучателя
                listOf(0.42f, 0.62f).forEach { x -> drawLine(line, Offset(h * x, h * 0.26f), Offset(h * x, h * 0.74f), sw) }
                drawLine(Nyx.AtmosGlow, Offset(w - u, h * 0.26f), Offset(w - u, h * 0.74f), 2f * u)
            }
            Gear.MODULE, Gear.ACTIVE, Gear.EMPTY -> { // выводы микросхемы
                val pin = color.copy(alpha = if (gear == Gear.EMPTY) 0.35f else 0.85f)
                var x = 8f * u
                while (x < w - 7f * u) {
                    drawLine(pin, Offset(x, 0f), Offset(x, pinL), 1.4f * u)
                    drawLine(pin, Offset(x, h - pinL), Offset(x, h), 1.4f * u)
                    x += 7f * u
                }
            }
            Gear.GADGET -> { // ручка сверху и рифление по бокам
                val half = minOf(11f * u, w * 0.3f)
                val cx = w / 2
                val p = Path().apply {
                    moveTo(cx - half, handleH); lineTo(cx - half + 2.5f * u, u)
                    lineTo(cx + half - 2.5f * u, u); lineTo(cx + half, handleH)
                }
                drawPath(p, color.copy(alpha = 0.95f), style = Stroke(1.6f * u))
                listOf(3.5f * u, w - 3.5f * u).forEach { x ->
                    drawLine(line, Offset(x, handleH + 3.5f * u), Offset(x, h - 3.5f * u), sw)
                }
            }
            Gear.POD -> { // бандажи контейнера
                listOf(h * 0.55f, w - h * 0.55f).forEach { x -> drawLine(line, Offset(x, u), Offset(x, h - u), sw) }
            }
        }
    }
}

private fun DrawScope.drawGear(gear: Gear, color: Color, seed: Int, fill: Float = 0.26f) {
    val g = Geom(gear, size.width, size.height, 1.dp.toPx(), seed)
    val p = g.body()
    if (gear != Gear.EMPTY) drawPath(p, color.copy(alpha = fill))
    drawPath(p, color.copy(alpha = if (gear == Gear.EMPTY) 0.5f else 0.95f),
        style = Stroke(1.2.dp.toPx(), pathEffect = if (gear == Gear.EMPTY) PathEffect.dashPathEffect(floatArrayOf(6f, 5f)) else null))
    with(g) { decor(color) }
}

/** Форма для обрезки нажатия по силуэту. */
private data class GearShape(val gear: Gear, val seed: Int) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(Geom(gear, size.width, size.height, density.density, seed).body())
}

/** Плашка-предмет: силуэт вместо прямоугольного тега. */
@Composable
fun GearChip(text: String, gear: Gear, color: Color = gear.tint(), seed: Int = text.hashCode(), onClick: (() -> Unit)? = null) {
    val (s, e) = when (gear) {
        Gear.ROCK -> 11.dp to 11.dp
        Gear.LASER -> 14.dp to 17.dp
        Gear.POD -> 15.dp to 15.dp
        else -> 9.dp to 9.dp
    }
    val top = when (gear) { Gear.GADGET -> 7.dp; Gear.ROCK -> 4.dp; Gear.MODULE, Gear.ACTIVE, Gear.EMPTY -> 5.dp; else -> 3.dp }
    val bottom = when (gear) { Gear.ROCK -> 4.dp; Gear.MODULE, Gear.ACTIVE, Gear.EMPTY -> 5.dp; else -> 3.dp }
    Box(
        Modifier.padding(end = 5.dp, bottom = 5.dp)
            .drawBehind { drawGear(gear, color, seed) }
            .clip(GearShape(gear, seed))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(start = s, end = e, top = top, bottom = bottom)
    ) { Text(text, fontSize = 12.sp, color = if (gear == Gear.EMPTY) Nyx.Muted else Color.White, maxLines = 1) }
}

/** Маленький значок-силуэт перед названием (справочник, заголовки, списки). */
@Composable
fun GearGlyph(gear: Gear, color: Color = gear.tint(), seed: Int = 7, modifier: Modifier = Modifier) {
    val tall = gear == Gear.GADGET || gear == Gear.MODULE || gear == Gear.ACTIVE || gear == Gear.EMPTY
    Canvas(modifier.size(width = 26.dp, height = if (tall) 17.dp else 13.dp)) { drawGear(gear, color, seed, fill = 0.35f) }
}

fun Module.gear(): Gear = if (active) Gear.ACTIVE else Gear.MODULE

/** Значок для карточки предмета. */
fun Item.gear(): Gear? = when (this) {
    is Item.L, is Item.GL -> Gear.LASER
    is Item.M -> module.gear()
    is Item.G -> Gear.GADGET
    is Item.P -> Gear.POD
    is Item.S -> null
}
