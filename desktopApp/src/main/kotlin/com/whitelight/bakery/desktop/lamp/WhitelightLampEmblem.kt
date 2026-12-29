package com.whitelight.bakery.desktop.lamp

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * `WHITE LIGHT BAKERY` emblem ported from the prototype SVG.
 *
 * Everything is drawn in the original 300x300 viewBox scaled to the available
 * size, so the emblem keeps its 1:1 aspect ratio. [accent] recolours the ring,
 * lettering, laurels, banner and windows; [lit] adds the rays, steam and lit
 * shop windows of the switched-on lamp. When off the whole mark falls back to
 * a dimmed brass silhouette.
 */
@Composable
fun WhitelightLampEmblem(
    accent: Color,
    lit: Boolean,
    modifier: Modifier = Modifier,
    reveal: Float = 1f,
) {
    val measurer = rememberTextMeasurer()
    val phase = rememberLampFloatPhase()
    val illumination = if (lit && reveal.isFinite()) reveal.coerceIn(0f, 1f) else 0f
    val glowBrush = remember(accent) {
        Brush.radialGradient(
            colors = listOf(
                Color.Transparent,
                accent.copy(alpha = 0.35f),
                accent,
            ),
            center = Offset.Zero,
            radius = 1f,
        )
    }
    Canvas(
        modifier = modifier.graphicsLayer {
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
        },
    ) {
        val unit = minOf(size.width, size.height) / 300f
        if (unit <= 0f) return@Canvas
        val tint = if (lit) {
            accent.copy(alpha = 0.55f + 0.45f * illumination)
        } else {
            accent.copy(alpha = 0.68f)
        }
        val discFill = LampRoom.DiscFill
        val ink = if (lit) LampRoom.InkOnAccent else LampRoom.DiscFill

        // --- disc, ring, band, inner circle -------------------------------
        drawCircle(discFill, radius = 146f * unit, center = Offset(150f, 150f) * unit)
        if (lit && illumination > 0f) {
            // Keep the glow in the cached draw pass; the breathing scale is
            // animated on the graphics layer so this complex emblem never
            // re-records its paths and text every frame.
            val glow = 0.22f * illumination
            val radius = 146f * unit
            withTransform({
                translate(150f * unit, 150f * unit)
                scale(radius, radius, Offset.Zero)
            }) {
                drawCircle(
                    brush = glowBrush,
                    radius = 1f,
                    center = Offset.Zero,
                    alpha = glow,
                )
            }
        }
        drawCircle(tint, radius = 146f * unit, center = Offset(150f, 150f) * unit, style = Stroke(3.5f * unit))
        drawCircle(
            tint.copy(alpha = tint.alpha * 0.55f),
            radius = 139f * unit,
            center = Offset(150f, 150f) * unit,
            style = Stroke(1f * unit),
        )
        drawCircle(tint.copy(alpha = tint.alpha * 0.09f), radius = 138f * unit, center = Offset(150f, 150f) * unit)
        drawCircle(LampRoom.DiscInner, radius = 90f * unit, center = Offset(150f, 150f) * unit)
        drawCircle(tint, radius = 90f * unit, center = Offset(150f, 150f) * unit, style = Stroke(2.2f * unit))

        // --- curved WHITE LIGHT lettering --------------------------------
        drawArcText(
            measurer = measurer,
            text = "WHITE LIGHT",
            pivot = Offset(150f, 150f) * unit,
            baselineRadius = 108f * unit,
            color = tint,
            style = TextStyle(
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Medium,
                fontSize = (32f * unit).toSp(),
                letterSpacing = (1.8f * unit).toSp(),
            ),
        )

        // --- laurel wreaths ---------------------------------------------
        drawLaurel(tint, unit, mirrored = false)
        drawLaurel(tint, unit, mirrored = true)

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
            val steam = Path().apply {
                moveTo(171f * unit, 120f * unit)
                cubicTo(165f * unit, 115f * unit, 176f * unit, 111f * unit, 171f * unit, 106f * unit)
                cubicTo(166f * unit, 101f * unit, 175f * unit, 98f * unit, 171f * unit, 94f * unit)
            }
            drawPath(
                steam,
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
        val roof = Path().apply {
            moveTo(112f * unit, 152f * unit)
            lineTo(150f * unit, 122f * unit)
            lineTo(188f * unit, 152f * unit)
            close()
        }
        drawPath(roof, tint, style = line)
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
        val door = Path().apply {
            moveTo(143f * unit, 192f * unit)
            lineTo(143f * unit, 180f * unit)
            arcTo(
                rect = androidx.compose.ui.geometry.Rect(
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
        drawPath(door, windowFill)
        drawPath(door, tint, style = Stroke(1.5f * unit))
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
        val banner = Path().apply {
            moveTo(58f * unit, 210f * unit)
            lineTo(242f * unit, 210f * unit)
            lineTo(233f * unit, 224f * unit)
            lineTo(242f * unit, 238f * unit)
            lineTo(58f * unit, 238f * unit)
            lineTo(67f * unit, 224f * unit)
            close()
        }
        drawPath(banner, tint)
        drawCircle(ink, radius = 2.4f * unit, center = Offset(80f, 224f) * unit)
        drawCircle(ink, radius = 2.4f * unit, center = Offset(220f, 224f) * unit)
        drawBaselineText(
            measurer = measurer,
            text = "BAKERY",
            centerX = 151f * unit,
            baselineY = 231f * unit,
            color = ink,
            style = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.ExtraBold,
                fontSize = (21f * unit).toSp(),
                letterSpacing = (4.5f * unit).toSp(),
            ),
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
            measurer = measurer,
            text = "EST. 2019",
            centerX = 150f * unit,
            baselineY = 267f * unit,
            color = tint,
            style = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = (11f * unit).toSp(),
                letterSpacing = (2.2f * unit).toSp(),
            ),
            maxWidth = 86f * unit,
        )
    }
}

/** Lays a run of glyphs along the top arc of the emblem, baseline on the arc. */
private fun DrawScope.drawArcText(
    measurer: TextMeasurer,
    text: String,
    pivot: Offset,
    baselineRadius: Float,
    color: Color,
    style: TextStyle,
) {
    if (baselineRadius <= 0f) return
    val layouts = text.map { measurer.measure(AnnotatedString(it.toString()), style = style) }
    val totalWidth = layouts.sumOf { it.size.width.toDouble() }.toFloat()
    if (totalWidth <= 0f) return
    var angle = -(totalWidth / baselineRadius) / 2f
    layouts.forEach { layout ->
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
    measurer: TextMeasurer,
    text: String,
    centerX: Float,
    baselineY: Float,
    color: Color,
    style: TextStyle,
    maxWidth: Float = Float.POSITIVE_INFINITY,
) {
    val layout = measurer.measure(AnnotatedString(text), style = style)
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
 * right half of the emblem.
 */
private fun DrawScope.drawLaurel(accent: Color, unit: Float, mirrored: Boolean) {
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
    drawPath(stem, accent, style = Stroke(1.6f * unit, cap = StrokeCap.Round))

    val leafFill = accent.copy(alpha = accent.alpha * 0.88f)
    for (step in 1..7) {
        val t = step / 8f
        val a = pointAt(t)
        val b = pointAt(t + 0.02f)
        val tangent = kotlin.math.atan2(b.y - a.y, b.x - a.x) * 180f / PI.toFloat()
        for (side in intArrayOf(-1, 1)) {
            val rotation = tangent + side * 38f
            val radians = rotation * PI.toFloat() / 180f
            val center = Offset(a.x + 6f * cos(radians), a.y + 6f * sin(radians))
            val (placedCenter, placedRotation) = placed(center, rotation)
            rotate(degrees = placedRotation, pivot = placedCenter) {
                drawOval(
                    color = leafFill,
                    topLeft = Offset(placedCenter.x - 7f * unit, placedCenter.y - 2.7f * unit),
                    size = Size(14f * unit, 5.4f * unit),
                )
            }
        }
    }
}
