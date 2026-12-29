package com.whitelight.bakery.desktop.lamp

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

private class LaurelGeometry(
    val stem: Path,
    val leaves: List<Pair<Offset, Float>>,
)

/**
 * Static, size-dependent emblem artwork: measured text layouts, paths and the
 * radial glow brush. Built once per size/accent inside [drawWithCache] so the
 * per-frame breath animation only replays cached draw calls.
 */
private class EmblemGeometry(
    val unit: Float,
    val arcGlyphs: List<TextLayoutResult>,
    val arcTotalWidth: Float,
    val bannerLayout: TextLayoutResult,
    val estLayout: TextLayoutResult,
    val steam: Path,
    val roof: Path,
    val door: Path,
    val banner: Path,
    val leftLaurel: LaurelGeometry,
    val rightLaurel: LaurelGeometry,
    val glowBrush: Brush,
)

/**
 * `WHITE LIGHT BAKERY` emblem ported from the prototype SVG.
 *
 * Everything is drawn in the original 300x300 viewBox scaled to the available
 * size, so the emblem keeps its 1:1 aspect ratio. [accent] recolours the ring,
 * lettering, laurels, banner and windows; [lit] adds the rays, steam and lit
 * shop windows of the switched-on lamp. When off the whole mark falls back to
 * a dimmed brass silhouette.
 *
 * Text measurement and path construction are cached per size (they used to
 * run on every frame of the breathing loop), and the animated phase/reveal are
 * read inside the draw lambda so the emblem never recomposes per frame.
 */
@Composable
fun WhitelightLampEmblem(
    accent: Color,
    lit: Boolean,
    modifier: Modifier = Modifier,
    reveal: () -> Float = { 1f },
) {
    val measurer = rememberTextMeasurer()
    val phase = rememberLampFloatPhase()
    Spacer(
        modifier
            .graphicsLayer {
                val illumination = if (lit) {
                    reveal().let { if (it.isFinite()) it.coerceIn(0f, 1f) else 0f }
                } else {
                    0f
                }
                val safePhase = phase.value.takeIf { it.isFinite() } ?: 0f
                val breath = ((sin(safePhase) + 1f) * 0.5f).coerceIn(0f, 1f)
                val scale = (1f + 0.015f * illumination * breath).coerceIn(0.9f, 1.1f)
                scaleX = scale
                scaleY = scale
                // Blackout keeps the logo visible but dimmed until the cord is pulled.
                alpha = if (lit) {
                    (0.78f + 0.22f * illumination).coerceIn(0f, 1f)
                } else {
                    0.68f
                }
            }
            .drawWithCache {
                val unit = minOf(size.width, size.height) / 300f
                val geometry = if (unit > 0f && unit.isFinite()) {
                    buildEmblemGeometry(measurer = measurer, unit = unit, accent = accent)
                } else {
                    null
                }
                onDrawBehind {
                    if (geometry == null) return@onDrawBehind
                    val illumination = if (lit) {
                        reveal().let { if (it.isFinite()) it.coerceIn(0f, 1f) else 0f }
                    } else {
                        0f
                    }
                    drawEmblem(
                        geometry = geometry,
                        accent = accent,
                        lit = lit,
                        illumination = illumination,
                    )
                }
            },
    )
}

private fun Density.buildEmblemGeometry(
    measurer: TextMeasurer,
    unit: Float,
    accent: Color,
): EmblemGeometry {
    val arcStyle = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Medium,
        fontSize = (32f * unit).toSp(),
        letterSpacing = (1.8f * unit).toSp(),
    )
    val arcGlyphs = "WHITE LIGHT".map { char ->
        measurer.measure(AnnotatedString(char.toString()), style = arcStyle)
    }
    val arcTotalWidth = arcGlyphs.sumOf { it.size.width.toDouble() }.toFloat()

    val bannerLayout = measurer.measure(
        AnnotatedString("BAKERY"),
        style = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.ExtraBold,
            fontSize = (21f * unit).toSp(),
            letterSpacing = (4.5f * unit).toSp(),
        ),
    )
    val estLayout = measurer.measure(
        AnnotatedString("EST. 2019"),
        style = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.SemiBold,
            fontSize = (11f * unit).toSp(),
            letterSpacing = (2.2f * unit).toSp(),
        ),
    )

    val steam = Path().apply {
        moveTo(171f * unit, 120f * unit)
        cubicTo(165f * unit, 115f * unit, 176f * unit, 111f * unit, 171f * unit, 106f * unit)
        cubicTo(166f * unit, 101f * unit, 175f * unit, 98f * unit, 171f * unit, 94f * unit)
    }
    val roof = Path().apply {
        moveTo(112f * unit, 152f * unit)
        lineTo(150f * unit, 122f * unit)
        lineTo(188f * unit, 152f * unit)
        close()
    }
    val door = Path().apply {
        moveTo(143f * unit, 192f * unit)
        lineTo(143f * unit, 180f * unit)
        arcTo(
            rect = Rect(
                offset = Offset(143f, 173f) * unit,
                size = Size(14f, 14f) * unit,
            ),
            startAngleDegrees = 180f,
            sweepAngleDegrees = 180f,
            forceMoveTo = false,
        )
        lineTo(157f * unit, 192f * unit)
        close()
    }
    val banner = Path().apply {
        moveTo(58f * unit, 210f * unit)
        lineTo(242f * unit, 210f * unit)
        lineTo(233f * unit, 224f * unit)
        lineTo(242f * unit, 238f * unit)
        lineTo(58f * unit, 238f * unit)
        lineTo(67f * unit, 224f * unit)
        close()
    }

    val glowBrush = Brush.radialGradient(
        colors = listOf(
            Color.Transparent,
            accent.copy(alpha = 0.35f),
            accent.copy(alpha = 1f),
        ),
        center = Offset(150f, 150f) * unit,
        radius = 146f * unit,
    )

    return EmblemGeometry(
        unit = unit,
        arcGlyphs = arcGlyphs,
        arcTotalWidth = arcTotalWidth,
        bannerLayout = bannerLayout,
        estLayout = estLayout,
        steam = steam,
        roof = roof,
        door = door,
        banner = banner,
        leftLaurel = buildLaurel(unit, mirrored = false),
        rightLaurel = buildLaurel(unit, mirrored = true),
        glowBrush = glowBrush,
    )
}

private fun DrawScope.drawEmblem(
    geometry: EmblemGeometry,
    accent: Color,
    lit: Boolean,
    illumination: Float,
) {
    val unit = geometry.unit
    val center = Offset(150f, 150f) * unit
    val tint = if (lit) {
        accent.copy(alpha = 0.55f + 0.45f * illumination)
    } else {
        accent.copy(alpha = 0.68f)
    }
    val discFill = LampRoom.DiscFill
    val ink = if (lit) LampRoom.InkOnAccent else LampRoom.DiscFill

    // --- disc, ring, band, inner circle -------------------------------
    drawCircle(discFill, radius = 146f * unit, center = center)
    if (lit && illumination > 0f) {
        // Keep the cached glow in the draw pass with a steady average energy;
        // the breathing scale is animated on the graphics layer so the emblem
        // never re-records its paths, text and glow every frame.
        val glow = (0.22f * illumination).coerceIn(0f, 1f)
        drawCircle(
            brush = geometry.glowBrush,
            radius = 146f * unit,
            center = center,
            alpha = glow,
        )
    }
    drawCircle(tint, radius = 146f * unit, center = center, style = Stroke(3.5f * unit))
    drawCircle(
        tint.copy(alpha = tint.alpha * 0.55f),
        radius = 139f * unit,
        center = center,
        style = Stroke(1f * unit),
    )
    drawCircle(tint.copy(alpha = tint.alpha * 0.09f), radius = 138f * unit, center = center)
    drawCircle(LampRoom.DiscInner, radius = 90f * unit, center = center)
    drawCircle(tint, radius = 90f * unit, center = center, style = Stroke(2.2f * unit))

    // --- curved WHITE LIGHT lettering --------------------------------
    drawArcText(
        glyphs = geometry.arcGlyphs,
        totalWidth = geometry.arcTotalWidth,
        pivot = center,
        baselineRadius = 108f * unit,
        color = tint,
    )

    // --- laurel wreaths ---------------------------------------------
    drawLaurel(geometry.leftLaurel, tint, unit)
    drawLaurel(geometry.rightLaurel, tint, unit)

    // --- rays and steam above the shop ------------------------------
    if (lit && illumination > 0f) {
        val rays = listOf(
            150f to 104f, 130f to 110f, 170f to 110f, 115f to 122f, 185f to 122f,
        )
        val ends = listOf(
            150f to 92f, 123f to 100f, 177f to 100f, 105f to 115f, 195f to 115f,
        )
        rays.forEachIndexed { index, (x1, y1) ->
            val (x2, y2) = ends[index]
            drawLine(
                tint.copy(alpha = 0.85f * illumination),
                start = Offset(x1, y1) * unit,
                end = Offset(x2, y2) * unit,
                strokeWidth = 2.2f * unit,
                cap = StrokeCap.Round,
            )
        }
        drawPath(
            geometry.steam,
            tint.copy(alpha = 0.8f * illumination),
            style = Stroke(1.8f * unit, cap = StrokeCap.Round),
        )
    }

    // --- shop ---------------------------------------------------------
    val line = Stroke(2.4f * unit, join = StrokeJoin.Round, cap = StrokeCap.Round)
    val thinLine = Stroke(1.6f * unit, join = StrokeJoin.Round, cap = StrokeCap.Round)
    drawRoundRect(
        color = tint,
        topLeft = Offset(166f, 124f) * unit,
        size = Size(10f, 20f) * unit,
        cornerRadius = CornerRadius(0f),
        style = line,
    )
    drawPath(geometry.roof, tint, style = line)
    drawRoundRect(
        color = tint,
        topLeft = Offset(122f, 150f) * unit,
        size = Size(56f, 42f) * unit,
        cornerRadius = CornerRadius(0f),
        style = line,
    )
    val windowFill = if (lit) {
        accent.copy(alpha = 0.12f + 0.43f * illumination)
    } else {
        LampRoom.WindowFill
    }
    drawCircle(windowFill, radius = 5.5f * unit, center = Offset(150f, 140f) * unit)
    drawCircle(tint, radius = 5.5f * unit, center = Offset(150f, 140f) * unit, style = Stroke(1.5f * unit))
    listOf(128f, 159f).forEach { x ->
        drawRoundRect(
            color = windowFill,
            topLeft = Offset(x, 160f) * unit,
            size = Size(13f, 15f) * unit,
            cornerRadius = CornerRadius(1.5f * unit),
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(x, 160f) * unit,
            size = Size(13f, 15f) * unit,
            cornerRadius = CornerRadius(1.5f * unit),
            style = Stroke(1.5f * unit),
        )
    }
    listOf(
        Offset(134.5f, 160f) to Offset(134.5f, 175f),
        Offset(128f, 167.5f) to Offset(141f, 167.5f),
        Offset(165.5f, 160f) to Offset(165.5f, 175f),
        Offset(159f, 167.5f) to Offset(172f, 167.5f),
    ).forEach { (start, end) ->
        drawLine(tint, start * unit, end * unit, strokeWidth = 1.6f * unit, cap = StrokeCap.Round)
    }
    drawPath(geometry.door, windowFill)
    drawPath(geometry.door, tint, style = Stroke(1.5f * unit))
    drawLine(tint, Offset(104f, 192f) * unit, Offset(196f, 192f) * unit, strokeWidth = 2.4f * unit, cap = StrokeCap.Round)

    // --- rolling pin (left) and whisk (right) --------------------------
    val toolFill = Color(0xFF0D1626)
    withTransform({
        translate(60f * unit, 202f * unit)
        rotate(40f, Offset.Zero)
    }) {
        drawRoundRect(toolFill, Offset(-24f, -8.5f) * unit, Size(48f, 17f) * unit, CornerRadius(8f * unit))
        drawRoundRect(toolFill, Offset(-24f, -8.5f) * unit, Size(48f, 17f) * unit, cornerRadius = CornerRadius(8f * unit), style = line)
        listOf(-38f, 24f).forEach { x ->
            drawRoundRect(toolFill, Offset(x, -3.5f) * unit, Size(14f, 7f) * unit, CornerRadius(3.5f * unit))
            drawRoundRect(toolFill, Offset(x, -3.5f) * unit, Size(14f, 7f) * unit, cornerRadius = CornerRadius(3.5f * unit), style = line)
        }
    }
    withTransform({
        translate(240f * unit, 202f * unit)
        rotate(-40f, Offset.Zero)
    }) {
        drawRoundRect(toolFill, Offset(-38f, -4f) * unit, Size(26f, 8f) * unit, CornerRadius(4f * unit))
        drawRoundRect(toolFill, Offset(-38f, -4f) * unit, Size(26f, 8f) * unit, cornerRadius = CornerRadius(4f * unit), style = line)
        drawRoundRect(toolFill, Offset(-13f, -5f) * unit, Size(6f, 10f) * unit, CornerRadius(2f * unit))
        drawRoundRect(toolFill, Offset(-13f, -5f) * unit, Size(6f, 10f) * unit, cornerRadius = CornerRadius(2f * unit), style = line)
        drawLine(tint, Offset(-12f, 0f) * unit, Offset(34f, 0f) * unit, strokeWidth = 1.6f * unit, cap = StrokeCap.Round)
        listOf(23f, 11f).forEach { rx ->
            drawOval(
                tint,
                topLeft = Offset(12f - rx, -rx / 2f) * unit,
                size = Size(rx * 2f, rx) * unit,
                style = thinLine,
            )
        }
    }

    // --- ribbon banner with BAKERY -------------------------------------
    drawPath(geometry.banner, tint)
    drawCircle(ink, radius = 2.4f * unit, center = Offset(80f, 224f) * unit)
    drawCircle(ink, radius = 2.4f * unit, center = Offset(220f, 224f) * unit)
    drawBaselineText(
        layout = geometry.bannerLayout,
        centerX = 151f * unit,
        baselineY = 231f * unit,
        color = ink,
        maxWidth = 148f * unit,
    )

    // --- EST. 2019 plate ------------------------------------------------
    drawRoundRect(
        color = tint.copy(alpha = tint.alpha * 0.16f),
        topLeft = Offset(98f, 252f) * unit,
        size = Size(104f, 22f) * unit,
        cornerRadius = CornerRadius(3f * unit),
    )
    drawRoundRect(
        color = tint,
        topLeft = Offset(98f, 252f) * unit,
        size = Size(104f, 22f) * unit,
        cornerRadius = CornerRadius(3f * unit),
        style = Stroke(1.5f * unit),
    )
    drawBaselineText(
        layout = geometry.estLayout,
        centerX = 150f * unit,
        baselineY = 267f * unit,
        color = tint,
        maxWidth = 86f * unit,
    )
}

/** Lays a run of glyphs along the top arc of the emblem, baseline on the arc. */
private fun DrawScope.drawArcText(
    glyphs: List<TextLayoutResult>,
    totalWidth: Float,
    pivot: Offset,
    baselineRadius: Float,
    color: Color,
) {
    if (baselineRadius <= 0f || totalWidth <= 0f) return
    var angle = -(totalWidth / baselineRadius) / 2f
    glyphs.forEach { layout ->
        val width = layout.size.width.toFloat()
        val sweep = width / baselineRadius
        angle += sweep / 2f
        val baselinePoint = Offset(
            pivot.x + baselineRadius * sin(angle),
            pivot.y - baselineRadius * cos(angle),
        )
        rotate(degrees = angle * 180f / PI.toFloat(), pivot = baselinePoint) {
            drawText(
                textLayoutResult = layout,
                color = color,
                topLeft = Offset(
                    baselinePoint.x - width / 2f,
                    baselinePoint.y - layout.firstBaseline,
                ),
            )
        }
        angle += sweep / 2f
    }
}

/** Draws a single line of text centred on [centerX] and sitting on [baselineY]. */
private fun DrawScope.drawBaselineText(
    layout: TextLayoutResult,
    centerX: Float,
    baselineY: Float,
    color: Color,
    maxWidth: Float = Float.POSITIVE_INFINITY,
) {
    val textWidth = layout.size.width.toFloat()
    val safeMaxWidth = maxWidth.takeIf { it.isFinite() && it > 0f } ?: Float.POSITIVE_INFINITY
    val fit = if (textWidth > safeMaxWidth && textWidth > 0f) {
        (safeMaxWidth / textWidth).coerceIn(0.5f, 1f)
    } else {
        1f
    }
    // Keep banner/plate lettering inside its inner shape even when the system
    // font reports wider glyph metrics than expected on small emblems.
    withTransform({
        scale(fit, 1f, pivot = Offset(centerX, baselineY))
    }) {
        drawText(
            textLayoutResult = layout,
            color = color,
            topLeft = Offset(centerX - textWidth / 2f, baselineY - layout.firstBaseline),
        )
    }
}

/**
 * Laurel wreath around the shop: one stem with fourteen leaves, mirrored on the
 * right half of the emblem. Geometry is precomputed once per size.
 */
private fun buildLaurel(unit: Float, mirrored: Boolean): LaurelGeometry {
    val controls = listOf(
        Offset(118f, 190f),
        Offset(90f, 178f),
        Offset(84f, 146f),
        Offset(106f, 118f),
    )

    fun pointAt(t: Float): Offset {
        val u = 1f - t
        val x = u * u * u * controls[0].x + 3 * u * u * t * controls[1].x +
            3 * u * t * t * controls[2].x + t * t * t * controls[3].x
        val y = u * u * u * controls[0].y + 3 * u * u * t * controls[1].y +
            3 * u * t * t * controls[2].y + t * t * t * controls[3].y
        return Offset(x, y)
    }

    fun placed(offset: Offset, angleDegrees: Float): Pair<Offset, Float> = if (mirrored) {
        Offset(300f - offset.x, offset.y) * unit to 180f - angleDegrees
    } else {
        offset * unit to angleDegrees
    }

    val stem = Path().apply {
        val start = placed(pointAt(0f), 0f).first
        moveTo(start.x, start.y)
        val c1 = placed(controls[1], 0f).first
        val c2 = placed(controls[2], 0f).first
        val end = placed(controls[3], 0f).first
        cubicTo(c1.x, c1.y, c2.x, c2.y, end.x, end.y)
    }

    val leaves = ArrayList<Pair<Offset, Float>>(14)
    for (step in 1..7) {
        val t = step / 8f
        val a = pointAt(t)
        val b = pointAt(t + 0.02f)
        val tangent = atan2(b.y - a.y, b.x - a.x) * 180f / PI.toFloat()
        for (side in intArrayOf(-1, 1)) {
            val rotation = tangent + side * 38f
            val radians = rotation * PI.toFloat() / 180f
            val center = Offset(a.x + 6f * cos(radians), a.y + 6f * sin(radians))
            leaves.add(placed(center, rotation))
        }
    }
    return LaurelGeometry(stem = stem, leaves = leaves)
}

private fun DrawScope.drawLaurel(laurel: LaurelGeometry, accent: Color, unit: Float) {
    drawPath(laurel.stem, accent, style = Stroke(1.6f * unit, cap = StrokeCap.Round))
    val leafFill = accent.copy(alpha = accent.alpha * 0.88f)
    laurel.leaves.forEach { (center, rotation) ->
        rotate(degrees = rotation, pivot = center) {
            drawOval(
                color = leafFill,
                topLeft = Offset(center.x - 7f * unit, center.y - 2.7f * unit),
                size = Size(14f * unit, 5.4f * unit),
            )
        }
    }
}
