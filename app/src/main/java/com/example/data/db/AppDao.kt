package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface AppDao {
    // Outputs
    @Query("SELECT * FROM outputs ORDER BY `index` ASC")
    fun observeOutputs(): Flow<List<OutputEntity>>

    @Query("SELECT * FROM outputs ORDER BY `index` ASC")
    suspend fun getOutputsOnce(): List<OutputEntity>

    @Query("SELECT * FROM outputs WHERE `index` = :index LIMIT 1")
    fun observeOutput(index: Int): Flow<OutputEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOutputs(outputs: List<OutputEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOutput(output: OutputEntity)

    @Query("UPDATE outputs SET customName = :name WHERE `index` = :index")
    suspend fun updateOutputName(index: Int, name: String)

    @Query("UPDATE outputs SET scheduleJson = :scheduleJson WHERE `index` = :index")
    suspend fun updateOutputSchedule(index: Int, scheduleJson: String)

    // Inputs
    @Query("SELECT * FROM inputs ORDER BY `index` ASC")
    fun observeInputs(): Flow<List<InputEntity>>

    @Query("SELECT * FROM inputs ORDER BY `index` ASC")
    suspend fun getInputsOnce(): List<InputEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInputs(inputs: List<InputEntity>)

    @Update
    suspend fun updateInput(input: InputEntity)

    @Query("UPDATE inputs SET customName = :name WHERE `index` = :index")
    suspend fun updateInputName(index: Int, name: String)

    // Logs
    @Query("SELECT * FROM logs ORDER BY timestamp DESC, id DESC")
    fun observeLogs(): Flow<List<LogEntryEntity>>

    @Query("SELECT * FROM logs ORDER BY timestamp DESC, id DESC")
    suspend fun getLogsOnce(): List<LogEntryEntity>

    @Query("SELECT * FROM logs WHERE transactionId = :txId LIMIT 1")
    suspend fun getLogByTxId(txId: Long): LogEntryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: LogEntryEntity): Long

    @Query("UPDATE logs SET deliveryStatus = :deliveryStatus, executionStatus = :executionStatus, deviceResponse = :response, responseTimeMs = :responseTimeMs, responseTimestamp = :responseTimestamp, errorDetail = :errorDetail WHERE transactionId = :txId")
    suspend fun updateLogByTxId(
        txId: Long,
        deliveryStatus: String,
        executionStatus: String,
        response: String,
        responseTimeMs: Long?,
        responseTimestamp: Long?,
        errorDetail: String
    )

    @Query("UPDATE logs SET deliveryStatus = :deliveryStatus, errorDetail = :errorDetail WHERE transactionId = :txId")
    suspend fun updateDeliveryByTxId(
        txId: Long,
        deliveryStatus: String,
        errorDetail: String
    )

    @Query("DELETE FROM logs")
    suspend fun clearAllLogs()

    // Pool Samples
    @Query("SELECT * FROM pool_samples ORDER BY timestamp DESC LIMIT 100")
    fun observePoolSamples(): Flow<List<PoolSampleEntity>>

    @Query("SELECT * FROM pool_samples ORDER BY timestamp DESC LIMIT 100")
    suspend fun getPoolSamplesOnce(): List<PoolSampleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPoolSample(sample: PoolSampleEntity)

    // Device State
    @Query("SELECT * FROM device_state WHERE id = 1 LIMIT 1")
    fun observeDeviceState(): Flow<DeviceStateEntity?>

    @Query("SELECT * FROM device_state WHERE id = 1 LIMIT 1")
    suspend fun getDeviceStateOnce(): DeviceStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDeviceState(state: DeviceStateEntity)
}
