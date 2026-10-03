package com.workoutwarden.celebration.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import com.workoutwarden.celebration.Cap
import com.workoutwarden.celebration.CharacterDef
import com.workoutwarden.celebration.Dash
import com.workoutwarden.celebration.Join
import com.workoutwarden.celebration.Layer
import com.workoutwarden.celebration.Shape
import com.workoutwarden.celebration.WHITE
import com.workoutwarden.celebration.track

// Draws celebration Layers on a Compose DrawScope (RN render/LayerView.tsx + CharacterView.tsx).
// Every layer's anim(t, clock) is evaluated per frame; static layers just draw. The sticker
// border is the body drawn once more underneath with fat white strokes — identical to the
// prototype's feMorphology dilate, no image filter.

/** Extra stroke width of the white sticker border (≈ 6 px each side). */
const val OUTLINE_EXTRA = 12.0

enum class DrawMode { NORMAL, OUTLINE }

/** Parsed SVG paths, shared by every frame: a character is ~100 shapes, drawn twice. */
object PathCache {
    private val cache = HashMap<String, Path>()

    fun get(d: String): Path = synchronized(cache) { cache.getOrPut(d) { PathParser().parsePathString(d).toPath() } }
}

/** Marching-dash phase: dashes travel [Dash.speed] px per ms of clock. */
fun dashPhase(dash: Dash, clock: Double): Double {
    val period = dash.on + dash.off
    return if (period > 0) period - (clock * dash.speed) % period else 0.0
}

private val EVERYWHERE = Rect(-8192f, -8192f, 8192f, 8192f)

/** Group opacity composited once through an offscreen layer, so overlapping shapes (and the
 * white outline strokes under the body) don't show through each other while a layer fades —
 * the approved SVG prototype's look. RN Skia multiplied the alpha into each paint instead;
 * the two differ only on partial-opacity frames. Full opacity draws directly. */
fun DrawScope.withAlpha(alpha: Double, block: DrawScope.() -> Unit) {
    if (alpha >= 1.0) {
        block()
        return
    }
    val canvas = drawContext.canvas
    canvas.saveLayer(EVERYWHERE, Paint().apply { this.alpha = alpha.toFloat() })
    try {
        block()
    } finally {
        canvas.restore()
    }
}

/** back scenery → white sticker outline of the body → body → front overlays. */
fun DrawScope.drawCharacter(def: CharacterDef, t: Double, clock: Double) {
    drawLayers(def.back, t, clock, DrawMode.NORMAL)
    drawLayers(def.body, t, clock, DrawMode.OUTLINE)
    drawLayers(def.body, t, clock, DrawMode.NORMAL)
    drawLayers(def.front, t, clock, DrawMode.NORMAL)
}

fun DrawScope.drawLayers(layers: List<Layer>, t: Double, clock: Double, mode: DrawMode) {
    for (l in layers) drawLayer(l, t, clock, mode)
}

/** Rotate + scale about (ox, oy), then translate — RN's transform list, same order. */
fun DrawScope.drawLayer(layer: Layer, t: Double, clock: Double, mode: DrawMode) {
    val anim = layer.anim ?: return drawBody(layer, t, clock, mode)
    val s = anim(t, clock)
    if (s.opacity <= 0.0) return
    withTransform({
        translate((s.tx + s.ox).toFloat(), (s.ty + s.oy).toFloat())
        rotate(s.rot.toFloat(), Offset.Zero)
        scale(s.sx.toFloat(), s.sy.toFloat(), Offset.Zero)
        translate(-s.ox.toFloat(), -s.oy.toFloat())
    }) {
        withAlpha(s.opacity) { drawBody(layer, t, clock, mode) }
    }
}

private fun DrawScope.drawBody(layer: Layer, t: Double, clock: Double, mode: DrawMode) {
    val clip = layer.clip
    if (clip == null) drawContent(layer, t, clock, mode) else clipPath(PathCache.get(clip)) { drawContent(layer, t, clock, mode) }
}

private fun DrawScope.drawContent(layer: Layer, t: Double, clock: Double, mode: DrawMode) {
    for (s in layer.shapes) drawShape(s, t, clock, mode)
    for (c in layer.children) drawLayer(c, t, clock, mode)
}

private fun Cap?.toStrokeCap(): StrokeCap = when (this) {
    Cap.ROUND -> StrokeCap.Round
    Cap.SQUARE -> StrokeCap.Square
    Cap.BUTT, null -> StrokeCap.Butt
}

private fun Join?.toStrokeJoin(): StrokeJoin = when (this) {
    Join.MITER -> StrokeJoin.Miter
    Join.BEVEL -> StrokeJoin.Bevel
    Join.ROUND, null -> StrokeJoin.Round
}

/** The first [end] fraction of [src]'s length (Skia `end`); single-contour paths only. */
private fun trimmed(src: Path, end: Double): Path {
    if (end >= 1.0) return src
    val out = Path()
    if (end <= 0.0) return out
    val pm = PathMeasure()
    pm.setPath(src, false)
    pm.getSegment(0f, (pm.length * end).toFloat(), out, true)
    return out
}

private fun DrawScope.drawShape(shape: Shape, t: Double, clock: Double, mode: DrawMode) {
    // Dashed / trimmed shapes are strokes only (RN AnimatedShape).
    val animated = shape.dash != null || shape.trimEnd != null
    val base = PathCache.get(shape.d)
    val path = shape.trimEnd?.let { trimmed(base, track(it, t)) } ?: base
    if (mode == DrawMode.OUTLINE) {
        if (shape.noOutline) return
        if (!animated && shape.fill != null) drawPath(path, WHITE)
        val strokeWidth = if (animated || shape.stroke != null) shape.sw ?: 1.0 else 0.0
        drawPath(path, WHITE, style = Stroke((strokeWidth + OUTLINE_EXTRA).toFloat(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        return
    }
    val alpha = (shape.opacity ?: 1.0).toFloat()
    if (!animated) shape.fill?.let { drawPath(path, it, alpha) }
    val stroke = if (animated) shape.stroke ?: WHITE else shape.stroke
    if (stroke != null) {
        val effect = shape.dash?.let { PathEffect.dashPathEffect(floatArrayOf(it.on.toFloat(), it.off.toFloat()), dashPhase(it, clock).toFloat()) }
        drawPath(
            path,
            stroke,
            alpha,
            style = Stroke((shape.sw ?: 1.0).toFloat(), cap = shape.cap.toStrokeCap(), join = shape.join.toStrokeJoin(), pathEffect = effect),
        )
    }
}
