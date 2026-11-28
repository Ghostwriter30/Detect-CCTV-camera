package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.DetectedSignal
import com.example.domain.ThreatLevel
import com.example.domain.TransportType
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

private data class ProjectedPoint(
    val screen: Offset,
    val depth: Float,
    val scale: Float
)

@Composable
fun Radar3DCanvas(
    signals: List<DetectedSignal>,
    perimeterMeters: Float,
    isShieldActive: Boolean,
    selectedSignalId: String?,
    headingDegrees: Float?,
    onSelectSignal: (DetectedSignal) -> Unit,
    modifier: Modifier = Modifier
) {
    var yawOffsetDeg by remember { mutableFloatStateOf(24f) }
    var pitchDeg by remember { mutableFloatStateOf(36f) }

    val textMeasurer = rememberTextMeasurer()
    val maxRange = (perimeterMeters * 1.15f).coerceAtLeast(20f)
    val inRangeCount = signals.count { it.distanceMeters <= perimeterMeters }
    val hasThreatInRange = signals.any { it.isCameraThreat() && it.distanceMeters <= perimeterMeters }
    val primaryAccent = if (hasThreatInRange) AlertCrimson else RadarCyan

    val labelStyle = TextStyle(
        fontFamily = JetBrainsMonoFamily,
        fontSize = 9.sp,
        fontWeight = FontWeight.Medium,
        color = Color.White
    )
    val surfaceColor = MaterialTheme.colorScheme.surface
    val outlineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.48f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .semantics {
                contentDescription = "Interactive 3D spatial radar dome showing $inRangeCount devices within ${perimeterMeters.roundToInt()} meters"
            }
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(6.dp)
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        yawOffsetDeg = (yawOffsetDeg + dragAmount.x * 0.45f) % 360f
                        pitchDeg = (pitchDeg + dragAmount.y * 0.35f).coerceIn(14f, 76f)
                    }
                }
                .pointerInput(signals, maxRange, yawOffsetDeg, pitchDeg, headingDegrees) {
                    detectTapGestures { tap ->
                        val effectiveYaw = yawOffsetDeg - (headingDegrees ?: 0f)
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        val radiusPx = min(w, h) * 0.41f
                        val center = Offset(w / 2f, h * 0.56f)

                        val hit = signals.take(40).minByOrNull { sig ->
                            val frac = (sig.distanceMeters / maxRange).coerceIn(0.06f, 0.98f)
                            val rad = (sig.bearingDegrees - 90f) * (PI / 180.0)
                            val wx = (frac * cos(rad)).toFloat()
                            val wz = (frac * sin(rad)).toFloat()
                            val wy = when (sig.transport) {
                                TransportType.LAN_HOST -> 0.24f
                                TransportType.WIFI_AP -> 0.18f
                                TransportType.BLE -> 0.10f
                            }
                            val p = project3D(wx, wy, wz, effectiveYaw, pitchDeg, center, radiusPx)
                            hypot(tap.x - p.screen.x, tap.y - p.screen.y)
                        }
                        if (hit != null) {
                            val frac = (hit.distanceMeters / maxRange).coerceIn(0.06f, 0.98f)
                            val rad = (hit.bearingDegrees - 90f) * (PI / 180.0)
                            val wx = (frac * cos(rad)).toFloat()
                            val wz = (frac * sin(rad)).toFloat()
                            val wy = when (hit.transport) {
                                TransportType.LAN_HOST -> 0.24f
                                TransportType.WIFI_AP -> 0.18f
                                TransportType.BLE -> 0.10f
                            }
                            val p = project3D(wx, wy, wz, effectiveYaw, pitchDeg, center, radiusPx)
                            if (hypot(tap.x - p.screen.x, tap.y - p.screen.y) <= 58f) {
                                onSelectSignal(hit)
                            }
                        }
                    }
                }
        ) {
            val effectiveYaw = yawOffsetDeg - (headingDegrees ?: 0f)
            val center = Offset(size.width / 2f, size.height * 0.56f)
            val radiusPx = min(size.width, size.height) * 0.41f

            // Ambient radial backdrop
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryAccent.copy(alpha = if (isShieldActive) 0.14f else 0.05f),
                        surfaceColor.copy(alpha = 0.92f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = radiusPx * 1.25f
                ),
                radius = radiusPx * 1.2f,
                center = center
            )

            // Draw 3D ground concentric rings
            listOf(0.25f, 0.50f, 0.75f, 1.0f).forEach { ringFrac ->
                val ringPath = Path()
                val steps = 48
                for (i in 0..steps) {
                    val a = (i.toDouble() / steps) * 2.0 * PI
                    val p = project3D(
                        x = (ringFrac * cos(a)).toFloat(),
                        y = 0f,
                        z = (ringFrac * sin(a)).toFloat(),
                        yawDeg = effectiveYaw,
                        pitchDeg = pitchDeg,
                        center = center,
                        scalePx = radiusPx
                    )
                    if (i == 0) ringPath.moveTo(p.screen.x, p.screen.y) else ringPath.lineTo(p.screen.x, p.screen.y)
                }
                val isPerimeter = ringFrac == 0.75f || (perimeterMeters / maxRange).let { kotlin.math.abs(it - ringFrac) < 0.14f }
                drawPath(
                    path = ringPath,
                    color = if (ringFrac == 1.0f) primaryAccent.copy(alpha = 0.65f) else outlineColor,
                    style = Stroke(width = if (isPerimeter) 1.5.dp.toPx() else 0.9.dp.toPx())
                )
            }

            // Highlight exact 59m perimeter ring on ground & upper canopy ring
            val perimeterFrac = (perimeterMeters / maxRange).coerceIn(0.2f, 0.98f)
            val baseRing = Path()
            val topRing = Path()
            val steps = 48
            for (i in 0..steps) {
                val a = (i.toDouble() / steps) * 2.0 * PI
                val bx = (perimeterFrac * cos(a)).toFloat()
                val bz = (perimeterFrac * sin(a)).toFloat()
                val pGround = project3D(bx, 0f, bz, effectiveYaw, pitchDeg, center, radiusPx)
                val pTop = project3D(bx, 0.28f, bz, effectiveYaw, pitchDeg, center, radiusPx)
                if (i == 0) {
                    baseRing.moveTo(pGround.screen.x, pGround.screen.y)
                    topRing.moveTo(pTop.screen.x, pTop.screen.y)
                } else {
                    baseRing.lineTo(pGround.screen.x, pGround.screen.y)
                    topRing.lineTo(pTop.screen.x, pTop.screen.y)
                }
            }
            drawPath(
                path = baseRing,
                color = primaryAccent.copy(alpha = 0.9f),
                style = Stroke(
                    width = 2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 6f), 0f)
                )
            )
            drawPath(
                path = topRing,
                color = primaryAccent.copy(alpha = 0.3f),
                style = Stroke(width = 1.dp.toPx())
            )

            // 8 vertical perimeter struts & ground radials
            for (deg in 0 until 360 step 45) {
                val a = deg * (PI / 180.0)
                val gx = (cos(a)).toFloat()
                val gz = (sin(a)).toFloat()
                val origin = project3D(0f, 0f, 0f, effectiveYaw, pitchDeg, center, radiusPx)
                val outer = project3D(gx, 0f, gz, effectiveYaw, pitchDeg, center, radiusPx)
                drawLine(
                    color = outlineColor.copy(alpha = 0.45f),
                    start = origin.screen,
                    end = outer.screen,
                    strokeWidth = 0.8.dp.toPx()
                )
                val pBase = project3D(perimeterFrac * gx, 0f, perimeterFrac * gz, effectiveYaw, pitchDeg, center, radiusPx)
                val pCanopy = project3D(perimeterFrac * gx, 0.28f, perimeterFrac * gz, effectiveYaw, pitchDeg, center, radiusPx)
                drawLine(
                    color = primaryAccent.copy(alpha = 0.26f),
                    start = pBase.screen,
                    end = pCanopy.screen,
                    strokeWidth = 0.8.dp.toPx()
                )
            }

            // Sort signals back-to-front by projected depth (painter's algorithm)
            val projectedSignals = signals.take(40).map { sig ->
                val frac = (sig.distanceMeters / maxRange).coerceIn(0.06f, 0.98f)
                val rad = (sig.bearingDegrees - 90f) * (PI / 180.0)
                val wx = (frac * cos(rad)).toFloat()
                val wz = (frac * sin(rad)).toFloat()
                val wy = when (sig.transport) {
                    TransportType.LAN_HOST -> 0.24f
                    TransportType.WIFI_AP -> 0.18f
                    TransportType.BLE -> 0.10f
                }
                val basePt = project3D(wx, 0f, wz, effectiveYaw, pitchDeg, center, radiusPx)
                val topPt = project3D(wx, wy, wz, effectiveYaw, pitchDeg, center, radiusPx)
                Triple(sig, basePt, topPt)
            }.sortedBy { it.third.depth }

            projectedSignals.forEach { (sig, basePt, topPt) ->
                val isSelected = sig.id == selectedSignalId
                val color = when (sig.threatLevel) {
                    ThreatLevel.CAMERA_MATCH -> AlertCrimson
                    ThreatLevel.SUSPICIOUS_IOT -> WarnAmber
                    ThreatLevel.GENERAL_SIGNAL -> RadarCyan
                }

                // Vertical elevation stem from ground plane to node
                drawLine(
                    color = color.copy(alpha = if (isSelected) 0.9f else 0.48f),
                    start = basePt.screen,
                    end = topPt.screen,
                    strokeWidth = if (isSelected) 2.dp.toPx() else 1.2.dp.toPx()
                )
                drawCircle(
                    color = color.copy(alpha = 0.4f),
                    radius = 3.dp.toPx() * basePt.scale,
                    center = basePt.screen
                )

                // Node marker & halo
                val nodeR = (if (sig.isCameraThreat()) 7.dp.toPx() else 4.5.dp.toPx()) * topPt.scale
                if (sig.isCameraThreat() || isSelected) {
                    drawCircle(
                        color = color.copy(alpha = if (isSelected) 0.45f else 0.22f),
                        radius = nodeR * 1.9f,
                        center = topPt.screen
                    )
                }
                drawCircle(
                    color = color,
                    radius = nodeR,
                    center = topPt.screen
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.9f),
                    radius = nodeR * 0.35f,
                    center = topPt.screen
                )

                if (isSelected || (sig.isCameraThreat() && sig.distanceMeters <= perimeterMeters)) {
                    val label = "${sig.displayName.take(10)} ${sig.distanceMeters.roundToInt()}m"
                    val measured = textMeasurer.measure(label, style = labelStyle)
                    drawText(
                        textLayoutResult = measured,
                        topLeft = Offset(
                            (topPt.screen.x + nodeR + 4.dp.toPx()).coerceAtMost(size.width - measured.size.width - 4.dp.toPx()),
                            (topPt.screen.y - measured.size.height / 2f).coerceIn(4.dp.toPx(), size.height - measured.size.height - 4.dp.toPx())
                        )
                    )
                }
            }

            // Center phone beacon tower
            val phoneBase = project3D(0f, 0f, 0f, effectiveYaw, pitchDeg, center, radiusPx)
            val phoneTop = project3D(0f, 0.16f, 0f, effectiveYaw, pitchDeg, center, radiusPx)
            drawLine(
                color = SafeEmerald,
                start = phoneBase.screen,
                end = phoneTop.screen,
                strokeWidth = 2.4.dp.toPx()
            )
            drawCircle(color = SafeEmerald, radius = 6.dp.toPx(), center = phoneTop.screen)
            drawCircle(color = Color.White, radius = 2.5.dp.toPx(), center = phoneTop.screen)
        }

        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
            shape = MaterialTheme.shapes.small,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(6.dp)
        ) {
            Text(
                text = "3D DOME • DRAG TO ORBIT (${String.format(Locale.US, "%.0f", pitchDeg)}°)",
                style = MaterialTheme.typography.labelSmall,
                color = RadarCyan,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

private fun project3D(
    x: Float,
    y: Float,
    z: Float,
    yawDeg: Float,
    pitchDeg: Float,
    center: Offset,
    scalePx: Float
): ProjectedPoint {
    val yaw = yawDeg * (PI / 180.0)
    val pitch = pitchDeg * (PI / 180.0)

    // Rotate around Y (yaw)
    val x1 = (x * cos(yaw) - z * sin(yaw)).toFloat()
    val z1 = (x * sin(yaw) + z * cos(yaw)).toFloat()

    // Rotate around X (pitch)
    val y2 = (y * cos(pitch) - z1 * sin(pitch)).toFloat()
    val z2 = (y * sin(pitch) + z1 * cos(pitch)).toFloat()

    val cameraDist = 3.2f
    val perspective = cameraDist / (cameraDist - z2).coerceAtLeast(0.8f)

    return ProjectedPoint(
        screen = Offset(
            x = center.x + x1 * scalePx * perspective,
            y = center.y - y2 * scalePx * perspective
        ),
        depth = z2,
        scale = perspective.coerceIn(0.65f, 1.45f)
    )
}
