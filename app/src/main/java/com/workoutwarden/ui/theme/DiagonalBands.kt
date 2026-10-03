package com.workoutwarden.ui.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import com.workoutwarden.domain.diagonalBandStops
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Endpoints of a CSS `linear-gradient(<angle>deg, …)` line for a box of [size]: it
 * passes through the centre, pointing along the angle (0° = up, 90° = right), and is
 * just long enough for the 0 % / 100 % stops to touch the corners — so 135° runs
 * top-left → bottom-right for any aspect ratio, like the RN cells did. */
fun cssGradientLine(angleDeg: Float, size: Size): Pair<Offset, Offset> {
    val rad = Math.toRadians(angleDeg.toDouble())
    val dx = sin(rad).toFloat()
    val dy = -cos(rad).toFloat()
    val half = (abs(size.width * dx) + abs(size.height * dy)) / 2f
    val cx = size.width / 2f
    val cy = size.height / 2f
    return Offset(cx - dx * half, cy - dy * half) to Offset(cx + dx * half, cy + dy * half)
}

/** Hard-edged diagonal bands, first colour top-left — the Compose counterpart of
 * the RN `diagonalBands` CSS gradient. Callers still paint a plain background of
 * `bands[0]` underneath, so a cell degrades to one solid colour, never to nothing. */
class DiagonalBandsBrush(private val stops: List<Pair<Float, Color>>) : ShaderBrush() {
    override fun createShader(size: Size): Shader {
        val (from, to) = cssGradientLine(135f, size)
        return LinearGradientShader(from, to, stops.map { it.second }, stops.map { it.first })
    }

    override fun equals(other: Any?): Boolean = other is DiagonalBandsBrush && other.stops == stops

    override fun hashCode(): Int = stops.hashCode()
}

fun diagonalBandsBrush(colors: List<Color>): Brush? = diagonalBandStops(colors)?.let(::DiagonalBandsBrush)
