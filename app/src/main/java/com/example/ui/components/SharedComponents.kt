package com.example.ui.components

import android.provider.Settings
import androidx.annotation.RawRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.LottieConstants
import com.airbnb.lottie.compose.rememberLottieComposition
import com.example.R
import com.example.i18n.LocalStrings
import com.example.transport.ActiveSmsDispatchInfo
import com.example.transport.ActiveTransactionState
import com.example.transport.TransactionStatus
import com.example.ui.theme.JetBrainsMonoFamily

@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        val scale = runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f
            )
        }.getOrDefault(1.0f)
        scale == 0f
    }
}

@Composable
fun LottieOfflineBadge(
    @RawRes rawRes: Int,
    size: Dp = 44.dp,
    iterations: Int = LottieConstants.IterateForever
) {
    val reducedMotion = rememberReducedMotion()
    val composition by rememberLottieComposition(LottieCompositionSpec.RawRes(rawRes))
    LottieAnimation(
        composition = composition,
        iterations = if (reducedMotion) 1 else iterations,
        isPlaying = !reducedMotion,
        modifier = Modifier.size(size)
    )
}

@Composable
fun TransactionFeedbackBanner(
    transaction: ActiveTransactionState?,
    onRetry: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val s = LocalStrings.current
    AnimatedVisibility(visible = transaction != null) {
        if (transaction != null) {
            val (label, rawAnim, containerColor) = when (transaction.status) {
                TransactionStatus.CREATED, TransactionStatus.SENT ->
                    Triple(s.txSent, R.raw.anim_sms_send, MaterialTheme.colorScheme.secondaryContainer)
                TransactionStatus.DELIVERED ->
                    Triple(s.txDelivered, R.raw.anim_sms_send, MaterialTheme.colorScheme.secondaryContainer)
                TransactionStatus.RECEIVED_BY_ESP32 ->
                    Triple(s.txReceivedEsp, R.raw.anim_wifi_wave, MaterialTheme.colorScheme.primaryContainer)
                TransactionStatus.EXECUTING ->
                    Triple(s.txExecuting, R.raw.anim_bluetooth_pulse, MaterialTheme.colorScheme.primaryContainer)
                TransactionStatus.EXECUTED_SUCCESS ->
                    Triple(s.txSuccess, R.raw.anim_ack_success, MaterialTheme.colorScheme.secondaryContainer)
                TransactionStatus.EXECUTION_FAILED ->
                    Triple(s.txFailed, R.raw.anim_error_shake, MaterialTheme.colorScheme.errorContainer)
                TransactionStatus.RESPONSE_TIMEOUT ->
                    Triple(s.txTimeout, R.raw.anim_error_shake, MaterialTheme.colorScheme.errorContainer)
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = containerColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LottieOfflineBadge(rawRes = rawAnim, size = 38.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${transaction.commandSummary} • #${transaction.transactionId}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (!transaction.errorDetail.isNullOrBlank()) "$label: ${transaction.errorDetail}" else label,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (transaction.status == TransactionStatus.RESPONSE_TIMEOUT && onRetry != null) {
                        TextButton(onClick = onRetry, modifier = Modifier.testTag("tx_retry_button")) {
                            Text(s.retry)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = s.close, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun DirectSmsStatusCard(
    info: ActiveSmsDispatchInfo,
    onDismiss: () -> Unit
) {
    val s = LocalStrings.current
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .testTag("direct_sms_status_card")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Sms, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = s.smsReadyToSend,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = s.close, modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "${info.humanSummary} → ${info.destinationPhone} (Tx #${info.transactionId})",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(6.dp))
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.SimCard, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "${s.simSlotLabel} ${info.simSlot} (${info.carrierName})",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                        Text(
                            text = info.deliveryStatus.name,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFamily
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = "${s.smsSegmentEstimate}: ${info.segmentEstimate.segmentCount} (${info.segmentEstimate.encoding.name}, ${info.segmentEstimate.septetOrUnitCount}/${info.segmentEstimate.singleSegmentLimit})",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFamily
                        )
                        if (info.estimatedCost > 0f) {
                            Text(
                                text = "${s.smsEstimatedCost}: ${"%.2f".format(info.estimatedCost)}",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = s.smsOperatorNote,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
            )
        }
    }
}
