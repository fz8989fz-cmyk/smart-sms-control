package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pool
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.i18n.LocalStrings
import com.example.protocol.PoolAlertState
import com.example.protocol.PoolTelemetryUi
import com.example.ui.theme.PoolTeal
import com.example.ui.theme.PoolTealLight
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusWarning
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun AnimatedPoolTankCanvas(
    fillFraction: Float,
    alertState: PoolAlertState,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    val animatedFill by animateFloatAsState(
        targetValue = fillFraction.coerceIn(0.03f, 1f),
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 700),
        label = "poolFill"
    )
    val transition = rememberInfiniteTransition(label = "wavePhase")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave"
    )

    val waveColorTop = when (alertState) {
        PoolAlertState.HIGH_OVERFLOW_WARNING -> StatusError.copy(alpha = 0.78f)
        PoolAlertState.LOW_LEVEL -> StatusWarning.copy(alpha = 0.78f)
        else -> PoolTealLight.copy(alpha = 0.82f)
    }
    val waveColorBottom = when (alertState) {
        PoolAlertState.HIGH_OVERFLOW_WARNING -> StatusError
        PoolAlertState.LOW_LEVEL -> StatusWarning
        else -> PoolTeal
    }
    val bgTint = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawRect(color = bgTint)

        val surfaceY = h * (1f - animatedFill)
        val amp = if (reducedMotion) 0f else (h * 0.045f).coerceIn(3f, 12f)
        val effectivePhase = if (reducedMotion) 0f else phase

        val backPath = Path().apply {
            moveTo(0f, h)
            lineTo(0f, surfaceY)
            var x = 0f
            val step = (w / 24f).coerceAtLeast(4f)
            while (x <= w + step) {
                val y = surfaceY + amp * sin((x / w) * 2.5f * PI.toFloat() + effectivePhase + 1.2f)
                lineTo(x.coerceAtMost(w), y.coerceIn(0f, h))
                x += step
            }
            lineTo(w, h)
            close()
        }
        drawPath(path = backPath, color = waveColorTop.copy(alpha = 0.45f))

        val frontPath = Path().apply {
            moveTo(0f, h)
            lineTo(0f, surfaceY)
            var x = 0f
            val step = (w / 24f).coerceAtLeast(4f)
            while (x <= w + step) {
                val y = surfaceY + amp * sin((x / w) * 2.0f * PI.toFloat() - effectivePhase)
                lineTo(x.coerceAtMost(w), y.coerceIn(0f, h))
                x += step
            }
            lineTo(w, h)
            close()
        }
        drawPath(
            path = frontPath,
            brush = Brush.verticalGradient(
                colors = listOf(waveColorTop, waveColorBottom),
                startY = surfaceY,
                endY = h
            )
        )
    }
}

@Composable
fun PoolMonitorCard(
    telemetry: PoolTelemetryUi,
    onClick: () -> Unit,
    tankHeight: Dp = 88.dp
) {
    val s = LocalStrings.current
    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pool_monitor_card")
            .clickable(onClick = onClick),
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Pool, contentDescription = s.poolTitle, tint = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.width(8.dp))
                    Text(s.poolTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
                val badgeText = when (telemetry.alertState) {
                    PoolAlertState.HIGH_OVERFLOW_WARNING -> s.overflowAlert
                    PoolAlertState.LOW_LEVEL -> s.lowLevelAlert
                    PoolAlertState.NORMAL -> s.normalLevel
                    PoolAlertState.NO_DATA -> s.never
                }
                val badgeColor = when (telemetry.alertState) {
                    PoolAlertState.HIGH_OVERFLOW_WARNING -> MaterialTheme.colorScheme.errorContainer
                    PoolAlertState.LOW_LEVEL -> Color(0xFFFEF3C7)
                    PoolAlertState.NORMAL -> MaterialTheme.colorScheme.secondaryContainer
                    PoolAlertState.NO_DATA -> MaterialTheme.colorScheme.surfaceVariant
                }
                Surface(shape = MaterialTheme.shapes.small, color = badgeColor) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (telemetry.alertState == PoolAlertState.HIGH_OVERFLOW_WARNING ||
                            telemetry.alertState == PoolAlertState.LOW_LEVEL
                        ) {
                            Icon(Icons.Default.Warning, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(badgeText, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(tankHeight)
                    .clip(MaterialTheme.shapes.medium)
            ) {
                AnimatedPoolTankCanvas(
                    fillFraction = (telemetry.fillPercentage ?: 0f) / 100f,
                    alertState = telemetry.alertState,
                    modifier = Modifier.fillMaxSize()
                )
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = telemetry.fillPercentage?.let { "%.1f%%".format(it) } ?: "--%",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = telemetry.latestWaterLevelCm?.let { "${s.waterLevel}: ${"%.1f".format(it)} cm" }
                                ?: s.insufficientHistory,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = telemetry.volumeLiters?.let { "${it.toInt()} L" } ?: "-- L",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        val etaText = when {
                            telemetry.estimatedFillMinutes != null -> "${s.estimatedFillTime}: ${telemetry.estimatedFillMinutes} ${s.minUnit}"
                            telemetry.estimatedEmptyMinutes != null -> "${s.estimatedEmptyTime}: ${telemetry.estimatedEmptyMinutes} ${s.minUnit}"
                            else -> s.insufficientHistory
                        }
                        Text(etaText, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
