package com.example.transport

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.SmsManager
import com.example.SmartSmsApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SmsDeliveryStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val txId = intent.getLongExtra(SmsDirectTransport.EXTRA_TX_ID, -1L)
        if (txId <= 0L) return

        val app = context.applicationContext as? SmartSmsApp ?: return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    SmsDirectTransport.ACTION_SMS_SENT -> {
                        val errorDesc = when (resultCode) {
                            Activity.RESULT_OK -> null
                            SmsManager.RESULT_ERROR_GENERIC_FAILURE -> "Carrier generic failure"
                            SmsManager.RESULT_ERROR_NO_SERVICE -> "Cellular service unavailable"
                            SmsManager.RESULT_ERROR_NULL_PDU -> "Null SMS PDU"
                            SmsManager.RESULT_ERROR_RADIO_OFF -> "Cellular radio is off / Airplane mode"
                            else -> "SMS send error code $resultCode"
                        }
                        app.container.commandManager.onSmsRadioSentCallback(txId, success = errorDesc == null, errorDetail = errorDesc)
                    }

                    SmsDirectTransport.ACTION_SMS_DELIVERED -> {
                        val delivered = resultCode == Activity.RESULT_OK
                        app.container.commandManager.onSmsCarrierDeliveredCallback(txId, delivered = delivered)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
