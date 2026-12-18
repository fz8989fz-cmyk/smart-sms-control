package com.example.transport

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.example.SmartSmsApp
import com.example.protocol.LegacyStatusParser
import com.example.security.CryptoProtocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Automatically processes inbound SMS messages that belong to the Smart SMS Controller.
 * Unrelated personal SMS messages are ignored immediately and never recorded.
 */
class SmsInboundReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (messages.isEmpty()) return

        // Reassemble multi-part SMS grouped by originating sender
        val grouped = linkedMapOf<String, StringBuilder>()
        var timestampMs = System.currentTimeMillis()
        for (msg in messages) {
            val sender = msg.displayOriginatingAddress ?: msg.originatingAddress.orEmpty()
            val body = msg.messageBody ?: msg.displayMessageBody.orEmpty()
            timestampMs = msg.timestampMillis.takeIf { it > 0L } ?: timestampMs
            grouped.getOrPut(sender) { StringBuilder() }.append(body)
        }

        val app = context.applicationContext as? SmartSmsApp ?: return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val configuredDevicePhone = app.container.preferences.getSettingsOnce().devicePhoneNumber
                for ((sender, bodyBuilder) in grouped) {
                    val body = bodyBuilder.toString().trim()
                    val isProtocolV2 = body.startsWith(CryptoProtocol.SMS_PREFIX)
                    val isConfiguredSender = configuredDevicePhone.isNotBlank() &&
                        phonesMatch(sender, configuredDevicePhone)
                    val isLegacyDeviceReply = isConfiguredSender && LegacyStatusParser.canParse(body)

                    if (!isProtocolV2 && !isLegacyDeviceReply) {
                        // Personal / unrelated SMS: ignore completely
                        continue
                    }
                    app.container.commandManager.onInboundSmsReceived(
                        senderPhone = sender,
                        rawBody = body,
                        receivedAtMs = timestampMs
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        fun phonesMatch(a: String, b: String): Boolean {
            val digitsA = a.filter(Char::isDigit)
            val digitsB = b.filter(Char::isDigit)
            if (digitsA.length < 7 || digitsB.length < 7) return a.trim() == b.trim()
            return digitsA.takeLast(9) == digitsB.takeLast(9)
        }
    }
}
