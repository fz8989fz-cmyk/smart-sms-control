package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AppDatabase
import com.example.data.db.LogCategory
import com.example.data.db.LogEntryEntity
import com.example.data.db.LogSource
import com.example.data.db.PoolSampleEntity
import com.example.data.prefs.PoolConfig
import com.example.protocol.Esp32HardwareMap
import com.example.protocol.PoolAlertState
import com.example.protocol.PoolAnalytics
import com.example.transport.TransactionStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DatabaseAndPoolRobolectricTest {

    private lateinit var db: AppDatabase

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun databaseSeedsAuthoritativeOutputsInputsAndPersistsMultiSimLogs() = runBlocking {
        val dao = db.appDao()
        AppDatabase.ensureSeeded(dao)

        val outputs = dao.getOutputsOnce()
        assertEquals(8, outputs.size)
        outputs.forEachIndexed { idx, out ->
            assertEquals(Esp32HardwareMap.RELAY_GPIOS[idx], out.gpio)
        }

        val inputs = dao.getInputsOnce()
        assertEquals(4, inputs.size)
        inputs.forEachIndexed { idx, inp ->
            assertEquals("GPIO ${Esp32HardwareMap.INPUT_GPIOS[idx]}", inp.gpioLabel)
        }

        dao.insertLog(
            LogEntryEntity(
                category = LogCategory.COMMAND.name,
                source = LogSource.ANDROID.name,
                timestamp = 1_700_000_000_000L,
                transport = "SMS",
                transactionId = 101L,
                destination = "+989120000000",
                humanSummaryEn = "Turn ON Output 1",
                humanSummaryFa = "روشن کردن خروجی ۱",
                deliveryStatus = TransactionStatus.SENT.name,
                executionStatus = TransactionStatus.SENT.name,
                smsSegments = 1,
                smsEncoding = "GSM_7",
                simSubscriptionId = 202,
                simSlot = 2,
                carrierName = "MCI",
                estimatedCostDisplay = "100.00"
            )
        )

        dao.updateDeliveryByTxId(
            txId = 101L,
            deliveryStatus = TransactionStatus.DELIVERED.name,
            errorDetail = ""
        )
        dao.updateLogByTxId(
            txId = 101L,
            deliveryStatus = TransactionStatus.DELIVERED.name,
            executionStatus = TransactionStatus.EXECUTED_SUCCESS.name,
            response = "ACK OK",
            responseTimeMs = 1420L,
            responseTimestamp = 1_700_000_001_420L,
            errorDetail = ""
        )

        val updated = dao.getLogByTxId(101L)
        assertNotNull(updated)
        assertEquals(TransactionStatus.DELIVERED.name, updated!!.deliveryStatus)
        assertEquals(TransactionStatus.EXECUTED_SUCCESS.name, updated.executionStatus)
        assertEquals(2, updated.simSlot)
        assertEquals("MCI", updated.carrierName)
        assertEquals(1_700_000_001_420L, updated.responseTimestamp)
        assertEquals("100.00", updated.estimatedCostDisplay)
    }

    @Test
    fun poolAnalyticsDoesNotFabricateEtaWithoutSufficientHistory() {
        val cfg = PoolConfig(6.0f, 2.0f, 2.0f, 11)
        val singleSample = listOf(
            PoolSampleEntity(
                timestamp = 1_700_000_000_000L,
                distanceCm = 50,
                waterLevelCm = 150f,
                fillPercentage = (150f / 189f) * 100f,
                volumeLiters = 18_000f
            )
        )
        val telemetry = PoolAnalytics.analyze(cfg, singleSample)
        assertEquals(PoolAlertState.NORMAL, telemetry.alertState)
        assertNull(telemetry.estimatedFillMinutes)
        assertNull(telemetry.estimatedEmptyMinutes)
    }
}
