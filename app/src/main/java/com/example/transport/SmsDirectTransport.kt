package com.example.transport

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.example.security.SmsSegmentCalculator

data class SimCardInfo(
    val subscriptionId: Int,
    val slotIndex: Int, // 0-based
    val slotNumber: Int, // 1-based (SIM 1 / SIM 2)
    val carrierName: String,
    val displayName: String,
    val phoneNumber: String
)

sealed class SimResolutionResult {
    data class Selected(val sim: SimCardInfo, val autoSelected: Boolean) : SimResolutionResult()
    data class Error(val reason: String) : SimResolutionResult()
}

data class SmsDispatchOutcome(
    val sim: SimCardInfo,
    val segmentEstimate: SmsSegmentCalculator.SegmentEstimate,
    val estimatedCost: Float
)

/**
 * Direct Android SmsManager + SubscriptionManager transport.
 * Never opens an external SMS app or ACTION_SENDTO composer.
 */
class SmsDirectTransport(private val context: Context) {

    companion object {
        const val ACTION_SMS_SENT = "com.example.transport.ACTION_SMS_SENT"
        const val ACTION_SMS_DELIVERED = "com.example.transport.ACTION_SMS_DELIVERED"
        const val EXTRA_TX_ID = "extra_tx_id"
        const val EXTRA_SUB_ID = "extra_sub_id"

        fun selectSim(
            activeSims: List<SimCardInfo>,
            preferredSubId: Int?
        ): SimResolutionResult {
            if (activeSims.isEmpty()) {
                return SimResolutionResult.Error("No active SIM subscription detected")
            }
            if (activeSims.size == 1) {
                return SimResolutionResult.Selected(activeSims.first(), autoSelected = true)
            }
            val preferred = preferredSubId?.let { id -> activeSims.firstOrNull { it.subscriptionId == id } }
            return if (preferred != null) {
                SimResolutionResult.Selected(preferred, autoSelected = false)
            } else {
                SimResolutionResult.Selected(activeSims.first(), autoSelected = false)
            }
        }
    }

    fun hasDirectSmsPermissions(): Boolean {
        val sendOk = ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
        val recvOk = ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
        val phoneOk = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        return sendOk && recvOk && phoneOk
    }

    @SuppressLint("MissingPermission")
    fun getActiveSimCards(): List<SimCardInfo> {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            return emptyList()
        }
        val subManager = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
            ?: return emptyList()

        val infos: List<SubscriptionInfo> = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                subManager.activeSubscriptionInfoList.orEmpty()
            } else {
                @Suppress("DEPRECATION")
                subManager.activeSubscriptionInfoList.orEmpty()
            }
        }.getOrDefault(emptyList())

        return infos.map { info ->
            val rawNumber = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                runCatching { subManager.getPhoneNumber(info.subscriptionId) }.getOrDefault("")
            } else {
                @Suppress("DEPRECATION")
                info.number.orEmpty()
            }
            SimCardInfo(
                subscriptionId = info.subscriptionId,
                slotIndex = info.simSlotIndex,
                slotNumber = info.simSlotIndex + 1,
                carrierName = info.carrierName?.toString()?.takeIf { it.isNotBlank() } ?: "Carrier",
                displayName = info.displayName?.toString()?.takeIf { it.isNotBlank() } ?: "SIM ${info.simSlotIndex + 1}",
                phoneNumber = rawNumber
            )
        }.sortedBy { it.slotNumber }
    }

    fun isServiceAvailableForSubscription(subscriptionId: Int): Boolean {
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager ?: return false
        val subTm = tm.createForSubscriptionId(subscriptionId)
        return subTm.simState == TelephonyManager.SIM_STATE_READY
    }

    fun estimateSegments(encodedFrame: String): SmsSegmentCalculator.SegmentEstimate {
        return SmsSegmentCalculator.analyze(encodedFrame)
    }

    fun sendDirectSms(
        destinationPhone: String,
        encodedFrame: String,
        preferredSubId: Int?,
        txId: Long,
        costPerSegment: Float
    ): Result<SmsDispatchOutcome> {
        if (!hasDirectSmsPermissions()) {
            return Result.failure(SecurityException("SEND_SMS, RECEIVE_SMS, and READ_PHONE_STATE permissions are required"))
        }
        val cleanPhone = destinationPhone.trim()
        if (cleanPhone.isEmpty()) {
            return Result.failure(IllegalArgumentException("ESP32 SIM phone number is empty"))
        }

        val activeSims = getActiveSimCards()
        val resolved = selectSim(activeSims, preferredSubId)
        val sim = when (resolved) {
            is SimResolutionResult.Selected -> resolved.sim
            is SimResolutionResult.Error -> return Result.failure(IllegalStateException(resolved.reason))
        }

        if (!isServiceAvailableForSubscription(sim.subscriptionId)) {
            return Result.failure(IllegalStateException("SIM ${sim.slotNumber} (${sim.carrierName}) is not ready or disabled"))
        }

        val smsManager = getSmsManagerForSubscription(sim.subscriptionId)
        val estimate = estimateSegments(encodedFrame)
        val estimatedCost = estimate.segmentCount * costPerSegment.coerceAtLeast(0f)

        return runCatching {
            val parts = smsManager.divideMessage(encodedFrame)
            val sentFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            val requestCodeBase = (txId and 0x7FFF).toInt() * 10

            if (parts.size <= 1) {
                val sentPi = PendingIntent.getBroadcast(
                    context,
                    requestCodeBase + 1,
                    Intent(context, SmsDeliveryStatusReceiver::class.java).apply {
                        action = ACTION_SMS_SENT
                        putExtra(EXTRA_TX_ID, txId)
                        putExtra(EXTRA_SUB_ID, sim.subscriptionId)
                    },
                    sentFlags
                )
                val delivPi = PendingIntent.getBroadcast(
                    context,
                    requestCodeBase + 2,
                    Intent(context, SmsDeliveryStatusReceiver::class.java).apply {
                        action = ACTION_SMS_DELIVERED
                        putExtra(EXTRA_TX_ID, txId)
                        putExtra(EXTRA_SUB_ID, sim.subscriptionId)
                    },
                    sentFlags
                )
                smsManager.sendTextMessage(cleanPhone, null, encodedFrame, sentPi, delivPi)
            } else {
                val sentIntents = ArrayList<PendingIntent>(parts.size)
                val delivIntents = ArrayList<PendingIntent>(parts.size)
                parts.indices.forEach { idx ->
                    sentIntents.add(
                        PendingIntent.getBroadcast(
                            context,
                            requestCodeBase + idx * 2 + 1,
                            Intent(context, SmsDeliveryStatusReceiver::class.java).apply {
                                action = ACTION_SMS_SENT
                                putExtra(EXTRA_TX_ID, txId)
                                putExtra(EXTRA_SUB_ID, sim.subscriptionId)
                            },
                            sentFlags
                        )
                    )
                    delivIntents.add(
                        PendingIntent.getBroadcast(
                            context,
                            requestCodeBase + idx * 2 + 2,
                            Intent(context, SmsDeliveryStatusReceiver::class.java).apply {
                                action = ACTION_SMS_DELIVERED
                                putExtra(EXTRA_TX_ID, txId)
                                putExtra(EXTRA_SUB_ID, sim.subscriptionId)
                            },
                            sentFlags
                        )
                    )
                }
                smsManager.sendMultipartTextMessage(cleanPhone, null, parts, sentIntents, delivIntents)
            }
            SmsDispatchOutcome(sim = sim, segmentEstimate = estimate, estimatedCost = estimatedCost)
        }
    }

    private fun getSmsManagerForSubscription(subscriptionId: Int): SmsManager {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(SmsManager::class.java).createForSubscriptionId(subscriptionId)
        } else {
            @Suppress("DEPRECATION")
            SmsManager.getSmsManagerForSubscriptionId(subscriptionId)
        }
    }
}
