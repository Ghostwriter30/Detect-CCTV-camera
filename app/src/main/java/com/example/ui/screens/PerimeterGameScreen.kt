package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.audio.GameAudioSynth
import com.example.data.firebase.CloudGameScore
import com.example.ui.VaultStreamState
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RadarCyan
import com.example.ui.theme.SafeEmerald
import com.example.ui.theme.WarnAmber
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

private enum class GamePhase {
    TITLE,
    PLAYING,
    PAUSED,
    GAME_OVER
}

private enum class EnemyKind(val radiusFrac: Float, val speedScale: Float, val hp: Int, val points: Int) {
    SCOUT_DRONE(0.028f, 1.05f, 1, 100),
    STEALTH_CAM(0.032f, 0.78f, 1, 150),
    HEAVY_JAMMER(0.044f, 0.56f, 2, 250)
}

private data class RogueThreat(
    val id: Long,
    var nx: Float,
    var ny: Float,
    val vx: Float,
    val vy: Float,
    var hp: Int,
    val kind: EnemyKind,
    var hitFlash: Float = 0f
)

private data class EmpPulse(
    val nx: Float,
    val ny: Float,
    var radiusFrac: Float = 0.02f,
    val maxRadiusFrac: Float = 0.16f,
    var alpha: Float = 1f
)

private data class BurstParticle(
    var nx: Float,
    var ny: Float,
    val vx: Float,
    val vy: Float,
    var life: Float,
    val color: Color
)

@Composable
fun PerimeterGameScreen(
    scoresState: VaultStreamState<List<CloudGameScore>>,
    onSaveScoreToCloud: (score: Int, wave: Int, threatsNeutralized: Int, mode: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val synth = remember { GameAudioSynth() }
    DisposableEffect(Unit) {
        onDispose { synth.release() }
    }

    var phase by remember { mutableStateOf(GamePhase.TITLE) }
    var isMuted by remember { mutableStateOf(false) }
    var isBlitzMode by remember { mutableStateOf(false) }
    var score by remember { mutableIntStateOf(0) }
    var wave by remember { mutableIntStateOf(1) }
    var neutralizedCount by remember { mutableIntStateOf(0) }
    var shieldIntegrity by remember { mutableIntStateOf(5) }
    var scoreSubmitted by remember { mutableStateOf(false) }

    val threats = remember { mutableStateListOf<RogueThreat>() }
    val pulses = remember { mutableStateListOf<EmpPulse>() }
    val particles = remember { mutableStateListOf<BurstParticle>() }

    var spawnTimer by remember { mutableFloatStateOf(0.8f) }
    var waveProgress by remember { mutableIntStateOf(0) }
    var shakeAmount by remember { mutableFloatStateOf(0f) }
    var hitstopTimer by remember { mutableFloatStateOf(0f) }
    var nextEntityId by remember { mutableStateOf(1L) }
    var renderTick by remember { mutableIntStateOf(0) }

    fun resetGame(blitz: Boolean) {
        threats.clear()
        pulses.clear()
        particles.clear()
        isBlitzMode = blitz
        score = 0
        wave = 1
        neutralizedCount = 0
        shieldIntegrity = 5
        waveProgress = 0
        spawnTimer = 0.4f
        shakeAmount = 0f
        hitstopTimer = 0f
        scoreSubmitted = false
        phase = GamePhase.PLAYING
    }

    LaunchedEffect(phase, isBlitzMode) {
        if (phase != GamePhase.PLAYING) return@LaunchedEffect
        var lastNanos = 0L
        while (phase == GamePhase.PLAYING) {
            withFrameNanos { now ->
                if (lastNanos == 0L) {
                    lastNanos = now
                    return@withFrameNanos
                }
                val rawDt = (now - lastNanos) / 1_000_000_000f
                lastNanos = now
                val dt = min(rawDt, 0.05f)

                if (shakeAmount > 0f) {
                    shakeAmount = (shakeAmount - dt * 28f).coerceAtLeast(0f)
                }

                if (hitstopTimer > 0f) {
                    hitstopTimer = (hitstopTimer - dt).coerceAtLeast(0f)
                    renderTick++
                    return@withFrameNanos
                }

                // Spawn rogue signals outside perimeter
                spawnTimer -= dt
                if (spawnTimer <= 0f) {
                    val angle = Random.nextDouble(0.0, 2.0 * PI)
                    val sx = 0.5f + (0.54 * cos(angle)).toFloat()
                    val sy = 0.5f + (0.54 * sin(angle)).toFloat()
                    val speedBase = (0.11f + wave * 0.014f) * if (isBlitzMode) 1.35f else 1f
                    val kindRoll = Random.nextFloat()
                    val kind = when {
                        wave >= 3 && kindRoll > 0.78f -> EnemyKind.HEAVY_JAMMER
                        wave >= 2 && kindRoll > 0.45f -> EnemyKind.STEALTH_CAM
                        else -> EnemyKind.SCOUT_DRONE
                    }
                    val dx = 0.5f - sx
                    val dy = 0.5f - sy
                    val dist = hypot(dx, dy).coerceAtLeast(0.001f)
                    val speed = speedBase * kind.speedScale
                    threats.add(
                        RogueThreat(
                            id = nextEntityId++,
                            nx = sx,
                            ny = sy,
                            vx = (dx / dist) * speed,
                            vy = (dy / dist) * speed,
                            hp = kind.hp,
                            kind = kind
                        )
                    )
                    val baseInterval = (1.55f - wave * 0.11f).coerceAtLeast(0.42f)
                    spawnTimer = if (isBlitzMode) baseInterval * 0.75f else baseInterval
                }

                // Update EMP pulses & check collisions
                val pulseIter = pulses.listIterator()
                while (pulseIter.hasNext()) {
                    val p = pulseIter.next()
                    p.radiusFrac += dt * 0.58f
                    p.alpha = (1f - (p.radiusFrac / p.maxRadiusFrac)).coerceIn(0f, 1f)
                    if (p.radiusFrac >= p.maxRadiusFrac) {
                        pulseIter.remove()
                    }
                }

                // Update threats & resolve pulse hits / core breach
                val threatIter = threats.listIterator()
                while (threatIter.hasNext()) {
                    val t = threatIter.next()
                    t.nx += t.vx * dt
                    t.ny += t.vy * dt
                    if (t.hitFlash > 0f) t.hitFlash = (t.hitFlash - dt * 5f).coerceAtLeast(0f)

                    var destroyed = false
                    for (p in pulses) {
                        val d = hypot(t.nx - p.nx, t.ny - p.ny)
                        if (d <= p.radiusFrac + t.kind.radiusFrac && t.hitFlash <= 0.1f) {
                            t.hp -= 1
                            t.hitFlash = 1f
                            if (t.hp <= 0) {
                                destroyed = true
                                score += t.kind.points * wave
                                neutralizedCount += 1
                                waveProgress += 1
                                hitstopTimer = 0.032f
                                shakeAmount = 7f
                                synth.playThreatIntercept()
                                val burstColor = when (t.kind) {
                                    EnemyKind.SCOUT_DRONE -> AlertCrimson
                                    EnemyKind.STEALTH_CAM -> WarnAmber
                                    EnemyKind.HEAVY_JAMMER -> RadarCyan
                                }
                                repeat(10) {
                                    val pa = Random.nextDouble(0.0, 2.0 * PI)
                                    val ps = Random.nextFloat() * 0.35f + 0.08f
                                    particles.add(
                                        BurstParticle(
                                            nx = t.nx,
                                            ny = t.ny,
                                            vx = (cos(pa) * ps).toFloat(),
                                            vy = (sin(pa) * ps).toFloat(),
                                            life = 0.55f,
                                            color = burstColor
                                        )
                                    )
                                }
                                break
                            }
                        }
                    }

                    if (destroyed) {
                        threatIter.remove()
                        if (waveProgress >= 6 + wave * 2) {
                            wave += 1
                            waveProgress = 0
                            synth.playWaveClear()
                        }
                        continue
                    }

                    // Check core perimeter breach
                    if (hypot(t.nx - 0.5f, t.ny - 0.5f) <= 0.065f) {
                        threatIter.remove()
                        shieldIntegrity -= 1
                        shakeAmount = 14f
                        synth.playBreachHit()
                        if (shieldIntegrity <= 0) {
                            phase = GamePhase.GAME_OVER
                            break
                        }
                    }
                }

                // Update particles
                val partIter = particles.listIterator()
                while (partIter.hasNext()) {
                    val pt = partIter.next()
                    pt.nx += pt.vx * dt
                    pt.ny += pt.vy * dt
                    pt.life -= dt * 1.4f
                    if (pt.life <= 0f) partIter.remove()
                }

                renderTick++
            }
        }
    }

    val topCloudScore = when (scoresState) {
        is VaultStreamState.Success -> scoresState.data.firstOrNull()?.score?.toInt() ?: 0
        else -> 0
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
    ) {
        // 1. Full-bleed Game Playfield Canvas (>= 85% unobstructed)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(phase) {
                    detectTapGestures { offset ->
                        if (phase != GamePhase.PLAYING) return@detectTapGestures
                        val sizePx = min(size.width, size.height).toFloat().coerceAtLeast(1f)
                        val ox = (size.width - sizePx) / 2f
                        val oy = (size.height - sizePx) / 2f
                        val nx = ((offset.x - ox) / sizePx).coerceIn(0.02f, 0.98f)
                        val ny = ((offset.y - oy) / sizePx).coerceIn(0.02f, 0.98f)
                        pulses.add(EmpPulse(nx = nx, ny = ny))
                        synth.playPulseFire()
                    }
                }
        ) {
            // Read renderTick so Canvas invalidates at 60fps cleanly without recomposing outer UI tree
            val frameTick = renderTick
            if (frameTick < 0) return@Canvas

            val boardSize = min(size.width, size.height)
            val jitterX = if (shakeAmount > 0f) (Random.nextFloat() - 0.5f) * shakeAmount else 0f
            val jitterY = if (shakeAmount > 0f) (Random.nextFloat() - 0.5f) * shakeAmount else 0f
            val originX = (size.width - boardSize) / 2f + jitterX
            val originY = (size.height - boardSize) / 2f + jitterY
            val center = Offset(originX + boardSize * 0.5f, originY + boardSize * 0.5f)

            // Tactical grid backdrop
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(RadarCyan.copy(alpha = 0.14f), Color.Transparent),
                    center = center,
                    radius = boardSize * 0.52f
                ),
                radius = boardSize * 0.50f,
                center = center
            )

            // Concentric perimeter rings (outer 59m defense boundary & core)
            listOf(0.18f, 0.34f, 0.46f).forEachIndexed { idx, frac ->
                drawCircle(
                    color = if (idx == 2) RadarCyan.copy(alpha = 0.55f) else RadarCyan.copy(alpha = 0.18f),
                    radius = boardSize * frac,
                    center = center,
                    style = Stroke(
                        width = if (idx == 2) 2.dp.toPx() else 1.dp.toPx(),
                        pathEffect = if (idx == 2) PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f) else null
                    )
                )
            }

            // Core Shield Hub
            val coreColor = if (shieldIntegrity <= 2) AlertCrimson else SafeEmerald
            drawCircle(color = coreColor.copy(alpha = 0.25f), radius = boardSize * 0.068f, center = center)
            drawCircle(color = coreColor, radius = boardSize * 0.036f, center = center)

            // EMP Pulses
            pulses.forEach { p ->
                val pCenter = Offset(originX + p.nx * boardSize, originY + p.ny * boardSize)
                drawCircle(
                    color = RadarCyan.copy(alpha = p.alpha * 0.85f),
                    radius = p.radiusFrac * boardSize,
                    center = pCenter,
                    style = Stroke(width = 2.6.dp.toPx())
                )
                drawCircle(
                    color = RadarCyan.copy(alpha = p.alpha * 0.18f),
                    radius = p.radiusFrac * boardSize,
                    center = pCenter
                )
            }

            // Rogue Threats
            threats.forEach { t ->
                val pos = Offset(originX + t.nx * boardSize, originY + t.ny * boardSize)
                val rad = t.kind.radiusFrac * boardSize
                val baseColor = when (t.kind) {
                    EnemyKind.SCOUT_DRONE -> AlertCrimson
                    EnemyKind.STEALTH_CAM -> WarnAmber
                    EnemyKind.HEAVY_JAMMER -> Color(0xFFFF6E40)
                }
                val color = if (t.hitFlash > 0.2f) Color.White else baseColor

                if (t.kind == EnemyKind.HEAVY_JAMMER) {
                    val path = Path().apply {
                        moveTo(pos.x, pos.y - rad)
                        lineTo(pos.x + rad, pos.y)
                        lineTo(pos.x, pos.y + rad)
                        lineTo(pos.x - rad, pos.y)
                        close()
                    }
                    drawPath(path, color = color)
                } else {
                    drawCircle(color = color.copy(alpha = 0.28f), radius = rad * 1.55f, center = pos)
                    drawCircle(color = color, radius = rad, center = pos)
                }
            }

            // Particle Bursts
            particles.forEach { pt ->
                val pos = Offset(originX + pt.nx * boardSize, originY + pt.ny * boardSize)
                drawCircle(
                    color = pt.color.copy(alpha = pt.life.coerceIn(0f, 1f)),
                    radius = 3.5.dp.toPx(),
                    center = pos
                )
            }
        }

        // 2. Minimal Perimeter HUD (Top bar, <= 12% viewport footprint)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.9f),
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, RadarCyan.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "SCORE $score",
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        color = RadarCyan
                    )
                    Text(
                        text = "W$wave",
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        color = WarnAmber
                    )
                    Text(
                        text = "SHIELD $shieldIntegrity/5",
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        color = if (shieldIntegrity <= 2) AlertCrimson else SafeEmerald
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(
                    onClick = {
                        isMuted = !isMuted
                        synth.isMuted = isMuted
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("game_mute_button")
                ) {
                    Icon(
                        imageVector = if (isMuted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                        contentDescription = if (isMuted) "Unmute audio" else "Mute audio",
                        tint = RadarCyan
                    )
                }
                if (phase == GamePhase.PLAYING || phase == GamePhase.PAUSED) {
                    IconButton(
                        onClick = {
                            phase = if (phase == GamePhase.PLAYING) GamePhase.PAUSED else GamePhase.PLAYING
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("game_pause_button")
                    ) {
                        Icon(
                            imageVector = if (phase == GamePhase.PLAYING) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = "Pause or resume game",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // 3. Title / Pause / Game Over Modal Overlay
        if (phase != GamePhase.PLAYING) {
            Card(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .widthIn(max = 380.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.96f)
                ),
                border = BorderStroke(1.dp, RadarCyan.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = when (phase) {
                            GamePhase.TITLE -> "59m PERIMETER DEFENSE"
                            GamePhase.PAUSED -> "SIMULATION PAUSED"
                            GamePhase.GAME_OVER -> "PERIMETER BREACHED"
                            GamePhase.PLAYING -> ""
                        },
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = if (phase == GamePhase.GAME_OVER) AlertCrimson else RadarCyan,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = when (phase) {
                            GamePhase.TITLE -> "Tap anywhere on the radar grid to launch EMP pulses and neutralize rogue spy drones before they reach your core."
                            GamePhase.PAUSED -> "Current Score: $score • Wave $wave"
                            GamePhase.GAME_OVER -> "Final Score: $score • Wave $wave • Neutralized: $neutralizedCount"
                            GamePhase.PLAYING -> ""
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    if (topCloudScore > 0) {
                        Text(
                            text = "Cloud Personal Best: $topCloudScore",
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            color = SafeEmerald
                        )
                    }

                    when (phase) {
                        GamePhase.TITLE -> {
                            Button(
                                onClick = { resetGame(blitz = false) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("game_start_standard"),
                                colors = ButtonDefaults.buttonColors(containerColor = SafeEmerald)
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Start Standard Defense")
                            }
                            OutlinedButton(
                                onClick = { resetGame(blitz = true) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("game_start_blitz")
                            ) {
                                Text("Start Blitz Mode (1.35x Speed)")
                            }
                        }
                        GamePhase.PAUSED -> {
                            Button(
                                onClick = { phase = GamePhase.PLAYING },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Resume")
                            }
                            OutlinedButton(
                                onClick = { resetGame(blitz = isBlitzMode) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Restart")
                            }
                        }
                        GamePhase.GAME_OVER -> {
                            Button(
                                onClick = {
                                    if (!scoreSubmitted) {
                                        scoreSubmitted = true
                                        onSaveScoreToCloud(
                                            score,
                                            wave,
                                            neutralizedCount,
                                            if (isBlitzMode) "BLITZ" else "STANDARD"
                                        )
                                    }
                                },
                                enabled = !scoreSubmitted,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("game_save_score_button"),
                                colors = ButtonDefaults.buttonColors(containerColor = RadarCyan)
                            ) {
                                Icon(Icons.Filled.CloudUpload, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (scoreSubmitted) "Saved to Cloud Vault" else "Save Score to Cloud")
                            }
                            OutlinedButton(
                                onClick = { resetGame(blitz = isBlitzMode) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("game_play_again_button")
                            ) {
                                Icon(Icons.Filled.Replay, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Play Again")
                            }
                        }
                        GamePhase.PLAYING -> Unit
                    }
                }
            }
        }
    }
}
