package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.DetectedSignal
import com.example.domain.ThreatLevel
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.RadarCyan
import com.example.ui.theme.SafeEmerald
import com.example.ui.theme.WarnAmber
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun RadarCanvas(
    signals: List<DetectedSignal>,
    perimeterMeters: Float,
    isShieldActive: Boolean,
    selectedSignalId: String?,
    headingDegrees: Float?,
    onSelectSignal: (DetectedSignal) -> Unit,
    modifier: Modifier = Modifier
) {
    var focusPerimeterOnly by remember { mutableStateOf(true) }
    var useCompassRotation by remember { mutableStateOf(true) }
    var is3DMode by remember { mutableStateOf(false) }

    val infiniteTransition = rememberInfiniteTransition(label = "radar_sweep")
    val sweepAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweep_angle"
    )
    val pulseRadius by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_radius"
    )

    val textMeasurer: TextMeasurer = rememberTextMeasurer()
    val maxRadarMeters = if (focusPerimeterOnly) {
        (perimeterMeters * 1.06f).coerceAtLeast(15f)
    } else {
        (perimeterMeters * 1.5f).coerceAtLeast(100f)
    }
    val headingOffset = if (useCompassRotation && headingDegrees != null) -headingDegrees else 0f

    val surfaceColor = MaterialTheme.colorScheme.surface
    val outlineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.42f)
    val labelStyle = TextStyle(
        fontFamily = JetBrainsMonoFamily,
        fontSize = 10.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    val calloutStyle = TextStyle(
        fontFamily = JetBrainsMonoFamily,
        fontSize = 9.sp,
        fontWeight = FontWeight.Medium,
        color = Color.White
    )

    val inRangeSignals = signals.filter { it.distanceMeters <= perimeterMeters }
    val hasThreatInRange = inRangeSignals.any { it.isCameraThreat() }
    val primaryAccent = if (hasThreatInRange) AlertCrimson else RadarCyan

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.02f)
                .semantics {
                    contentDescription = "59-meter relative location radar showing ${inRangeSignals.size} devices in perimeter"
                },
            contentAlignment = Alignment.Center
        ) {
            if (is3DMode) {
                Radar3DCanvas(
                    signals = signals,
                    perimeterMeters = perimeterMeters,
                    isShieldActive = isShieldActive,
                    selectedSignalId = selectedSignalId,
                    headingDegrees = headingDegrees,
                    onSelectSignal = onSelectSignal
                )
            } else {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(6.dp)
                    .pointerInput(signals, maxRadarMeters, headingOffset) {
                        detectTapGestures { tapOffset ->
                            val center = Offset(size.width / 2f, size.height / 2f)
                            val maxRadius = min(size.width, size.height) / 2f * 0.86f
                            val tapped = signals.minByOrNull { signal ->
                                val pos = computeBlipPosition(
                                    center = center,
                                    maxRadius = maxRadius,
                                    distanceMeters = signal.distanceMeters,
                                    maxRadarMeters = maxRadarMeters,
                                    bearingDegrees = signal.bearingDegrees,
                                    headingOffsetDegrees = headingOffset
                                )
                                hypot(tapOffset.x - pos.x, tapOffset.y - pos.y)
                            }
                            if (tapped != null) {
                                val pos = computeBlipPosition(
                                    center = center,
                                    maxRadius = maxRadius,
                                    distanceMeters = tapped.distanceMeters,
                                    maxRadarMeters = maxRadarMeters,
                                    bearingDegrees = tapped.bearingDegrees,
                                    headingOffsetDegrees = headingOffset
                                )
                                if (hypot(tapOffset.x - pos.x, tapOffset.y - pos.y) <= 60f) {
                                    onSelectSignal(tapped)
                                }
                            }
                        }
                    }
            ) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val maxRadius = min(size.width, size.height) / 2f * 0.86f
                val perimeterRadius = maxRadius * (perimeterMeters / maxRadarMeters).coerceIn(0.15f, 0.96f)

                // Background radial field
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primaryAccent.copy(alpha = if (isShieldActive) 0.16f else 0.05f),
                            surfaceColor.copy(alpha = 0.94f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = maxRadius * 1.08f
                    ),
                    radius = maxRadius * 1.04f,
                    center = center
                )

                // Subtle tinted perimeter zone fill (inside 59m radius)
                drawCircle(
                    color = primaryAccent.copy(alpha = if (hasThreatInRange) 0.08f else 0.04f),
                    radius = perimeterRadius,
                    center = center
                )

                // Forward phone field-of-view cone (top 0 deg)
                drawArc(
                    color = SafeEmerald.copy(alpha = 0.08f),
                    startAngle = -110f,
                    sweepAngle = 40f,
                    useCenter = true,
                    topLeft = Offset(center.x - perimeterRadius, center.y - perimeterRadius),
                    size = Size(perimeterRadius * 2, perimeterRadius * 2)
                )

                // 8-sector radial azimuth lines (every 45 degrees)
                for (deg in 0 until 360 step 45) {
                    val rad = (deg + headingOffset - 90f) * (PI / 180.0)
                    val end = Offset(
                        center.x + (maxRadius * cos(rad)).toFloat(),
                        center.y + (maxRadius * sin(rad)).toFloat()
                    )
                    val isCardinal = deg % 90 == 0
                    drawLine(
                        color = outlineColor.copy(alpha = if (isCardinal) 0.5f else 0.25f),
                        start = center,
                        end = end,
                        strokeWidth = if (isCardinal) 1.dp.toPx() else 0.8.dp.toPx(),
                        pathEffect = if (isCardinal) null else PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                    )
                }

                // Cardinal labels (N, E, S, W)
                val cardinals = listOf(0f to "N", 90f to "E", 180f to "S", 270f to "W")
                cardinals.forEach { (angleDeg, letter) ->
                    val rad = (angleDeg + headingOffset - 90f) * (PI / 180.0)
                    val labelR = maxRadius + 11.dp.toPx()
                    val lx = center.x + (labelR * cos(rad)).toFloat()
                    val ly = center.y + (labelR * sin(rad)).toFloat()
                    val measured = textMeasurer.measure(letter, style = labelStyle)
                    drawText(
                        textLayoutResult = measured,
                        topLeft = Offset(lx - measured.size.width / 2f, ly - measured.size.height / 2f)
                    )
                }

                // Concentric range rings
                val ringSteps = listOf(15f, 30f, 45f, 75f, 90f)
                ringSteps.forEach { meters ->
                    if (meters < maxRadarMeters && kotlin.math.abs(meters - perimeterMeters) > 3.5f) {
                        val r = maxRadius * (meters / maxRadarMeters)
                        drawCircle(
                            color = outlineColor,
                            radius = r,
                            center = center,
                            style = Stroke(width = 0.9.dp.toPx())
                        )
                        drawText(
                            textMeasurer = textMeasurer,
                            text = "${meters.toInt()}m",
                            topLeft = Offset(center.x + 4.dp.toPx(), center.y - r + 2.dp.toPx()),
                            style = labelStyle
                        )
                    }
                }

                // Active 59m Perimeter Ring
                drawCircle(
                    color = primaryAccent.copy(alpha = if (isShieldActive) 0.9f else 0.45f),
                    radius = perimeterRadius,
                    center = center,
                    style = Stroke(
                        width = 2.2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 7f), 0f)
                    )
                )
                drawText(
                    textMeasurer = textMeasurer,
                    text = "${perimeterMeters.roundToInt()}m ZONE",
                    topLeft = Offset(center.x + 5.dp.toPx(), center.y - perimeterRadius - 14.dp.toPx()),
                    style = labelStyle.copy(color = primaryAccent, fontWeight = FontWeight.Bold)
                )

                // Outer scope ring
                drawCircle(
                    color = outlineColor.copy(alpha = 0.6f),
                    radius = maxRadius,
                    center = center,
                    style = Stroke(width = 1.4.dp.toPx())
                )

                // Animated sonar sweep & pulse when Shield is active
                if (isShieldActive) {
                    drawCircle(
                        color = primaryAccent.copy(alpha = (1f - pulseRadius) * 0.28f),
                        radius = perimeterRadius * pulseRadius,
                        center = center,
                        style = Stroke(width = 1.6.dp.toPx())
                    )

                    val sweepRad = (sweepAngle - 90f) * (PI / 180.0)
                    val endX = center.x + (maxRadius * cos(sweepRad)).toFloat()
                    val endY = center.y + (maxRadius * sin(sweepRad)).toFloat()

                    drawArc(
                        brush = Brush.sweepGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Transparent,
                                primaryAccent.copy(alpha = 0.25f)
                            ),
                            center = center
                        ),
                        startAngle = sweepAngle - 90f - 50f,
                        sweepAngle = 50f,
                        useCenter = true,
                        topLeft = Offset(center.x - maxRadius, center.y - maxRadius),
                        size = Size(maxRadius * 2, maxRadius * 2)
                    )

                    drawLine(
                        color = primaryAccent.copy(alpha = 0.92f),
                        start = center,
                        end = Offset(endX, endY),
                        strokeWidth = 2.dp.toPx()
                    )
                }

                // Highlight vector to selected target or closest threat inside perimeter
                val highlightedTarget = signals.firstOrNull { it.id == selectedSignalId }
                    ?: inRangeSignals.firstOrNull { it.isCameraThreat() }
                if (highlightedTarget != null) {
                    val targetPos = computeBlipPosition(
                        center = center,
                        maxRadius = maxRadius,
                        distanceMeters = highlightedTarget.distanceMeters,
                        maxRadarMeters = maxRadarMeters,
                        bearingDegrees = highlightedTarget.bearingDegrees,
                        headingOffsetDegrees = headingOffset
                    )
                    val vecColor = if (highlightedTarget.threatLevel == ThreatLevel.CAMERA_MATCH) AlertCrimson else WarnAmber
                    drawLine(
                        color = vecColor.copy(alpha = 0.65f),
                        start = center,
                        end = targetPos,
                        strokeWidth = 1.4.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                    )
                }

                // Plot all discovered devices as spatial blips
                var labeledCount = 0
                signals.take(45).forEach { signal ->
                    val pos = computeBlipPosition(
                        center = center,
                        maxRadius = maxRadius,
                        distanceMeters = signal.distanceMeters,
                        maxRadarMeters = maxRadarMeters,
                        bearingDegrees = signal.bearingDegrees,
                        headingOffsetDegrees = headingOffset
                    )
                    val insidePerimeter = signal.distanceMeters <= perimeterMeters
                    val isSelected = signal.id == selectedSignalId

                    val blipColor = when (signal.threatLevel) {
                        ThreatLevel.CAMERA_MATCH -> AlertCrimson
                        ThreatLevel.SUSPICIOUS_IOT -> WarnAmber
                        ThreatLevel.GENERAL_SIGNAL ->
                            if (insidePerimeter) RadarCyan else RadarCyan.copy(alpha = 0.42f)
                    }

                    if (signal.isCameraThreat() || isSelected) {
                        drawCircle(
                            color = blipColor.copy(alpha = if (isSelected) 0.48f else 0.22f),
                            radius = if (isSelected) 16.dp.toPx() else 11.dp.toPx(),
                            center = pos
                        )
                    }

                    when (signal.threatLevel) {
                        ThreatLevel.CAMERA_MATCH -> {
                            drawDiamondMarker(
                                center = pos,
                                radiusPx = if (isSelected) 8.dp.toPx() else 6.5.dp.toPx(),
                                color = blipColor
                            )
                        }
                        ThreatLevel.SUSPICIOUS_IOT -> {
                            drawTriangleMarker(
                                center = pos,
                                radiusPx = if (isSelected) 7.dp.toPx() else 5.5.dp.toPx(),
                                color = blipColor
                            )
                        }
                        ThreatLevel.GENERAL_SIGNAL -> {
                            drawCircle(
                                color = blipColor,
                                radius = if (isSelected) 5.dp.toPx() else 3.5.dp.toPx(),
                                center = pos
                            )
                        }
                    }

                    // Draw compact distance/name tag for selected target or up to 4 closest threats in range
                    val shouldLabel = isSelected || (signal.isCameraThreat() && insidePerimeter && labeledCount < 4)
                    if (shouldLabel) {
                        labeledCount += 1
                        val shortName = signal.displayName.take(11)
                        val tagText = "$shortName ${String.format(Locale.US, "%.0fm", signal.distanceMeters)}"
                        val measured = textMeasurer.measure(tagText, style = calloutStyle)
                        val padH = 4.dp.toPx()
                        val padV = 2.dp.toPx()
                        val boxW = measured.size.width + padH * 2
                        val boxH = measured.size.height + padV * 2
                        val tagX = (pos.x + 8.dp.toPx()).coerceAtMost(size.width - boxW - 4.dp.toPx())
                        val tagY = (pos.y - boxH / 2f).coerceIn(4.dp.toPx(), size.height - boxH - 4.dp.toPx())
                        drawRoundRect(
                            color = Color(0xCC09111E),
                            topLeft = Offset(tagX, tagY),
                            size = Size(boxW, boxH),
                            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                        )
                        drawText(
                            textLayoutResult = measured,
                            topLeft = Offset(tagX + padH, tagY + padV)
                        )
                    }
                }

                // Center device marker
                drawCircle(
                    color = if (isShieldActive) SafeEmerald else outlineColor,
                    radius = 6.5.dp.toPx(),
                    center = center
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.9f),
                    radius = 2.5.dp.toPx(),
                    center = center
                )
            }
            }

            // Top-left HUD: Heading / Compass toggle + 2D/3D view mode toggle
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .clickable { useCompassRotation = !useCompassRotation }
                        .testTag("radar_compass_toggle")
                ) {
                    val headingText = if (useCompassRotation && headingDegrees != null) {
                        "HDG ${String.format(Locale.US, "%03d", headingDegrees.roundToInt())}°"
                    } else {
                        "FIXED N"
                    }
                    Text(
                        text = headingText,
                        style = MaterialTheme.typography.labelSmall,
                        color = RadarCyan,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .clickable { is3DMode = !is3DMode }
                        .testTag("radar_dimension_toggle")
                ) {
                    Text(
                        text = if (is3DMode) "3D DOME" else "2D RADAR",
                        style = MaterialTheme.typography.labelSmall,
                        color = SafeEmerald,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Top-right HUD: Zoom / Scope toggle (59m Focus vs Wide)
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .clickable { focusPerimeterOnly = !focusPerimeterOnly }
                    .testTag("radar_scope_toggle")
            ) {
                Text(
                    text = if (focusPerimeterOnly) "${perimeterMeters.roundToInt()}m FOCUS" else "WIDE ${maxRadarMeters.roundToInt()}m",
                    style = MaterialTheme.typography.labelSmall,
                    color = primaryAccent,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }

            // Bottom-right status pill overlay
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
            ) {
                Text(
                    text = if (isShieldActive) {
                        "IN ${perimeterMeters.roundToInt()}m: ${inRangeSignals.size} / ${signals.size}"
                    } else {
                        "STANDBY"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isShieldActive) primaryAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        // Spatial Radar Legend Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            LegendItem(color = AlertCrimson, label = "Camera")
            LegendItem(color = WarnAmber, label = "IoT / AP")
            LegendItem(color = RadarCyan, label = "Radio")
            LegendItem(color = SafeEmerald, label = "Your Phone")
        }
    }
}

@Composable
private fun LegendItem(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(color, CircleShape)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun computeBlipPosition(
    center: Offset,
    maxRadius: Float,
    distanceMeters: Float,
    maxRadarMeters: Float,
    bearingDegrees: Float,
    headingOffsetDegrees: Float
): Offset {
    val frac = (distanceMeters / maxRadarMeters).coerceIn(0.07f, 0.96f)
    val rad = (bearingDegrees + headingOffsetDegrees - 90f) * (PI / 180.0)
    return Offset(
        x = center.x + (maxRadius * frac * cos(rad)).toFloat(),
        y = center.y + (maxRadius * frac * sin(rad)).toFloat()
    )
}

private fun DrawScope.drawDiamondMarker(
    center: Offset,
    radiusPx: Float,
    color: Color
) {
    val path = Path().apply {
        moveTo(center.x, center.y - radiusPx)
        lineTo(center.x + radiusPx, center.y)
        lineTo(center.x, center.y + radiusPx)
        lineTo(center.x - radiusPx, center.y)
        close()
    }
    drawPath(path = path, color = color)
    drawCircle(color = Color.White, radius = radiusPx * 0.28f, center = center)
}

private fun DrawScope.drawTriangleMarker(
    center: Offset,
    radiusPx: Float,
    color: Color
) {
    val path = Path().apply {
        moveTo(center.x, center.y - radiusPx)
        lineTo(center.x + radiusPx * 0.88f, center.y + radiusPx * 0.72f)
        lineTo(center.x - radiusPx * 0.88f, center.y + radiusPx * 0.72f)
        close()
    }
    drawPath(path = path, color = color)
}
