package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.protocol.Esp32HardwareMap

@Database(
    entities = [
        OutputEntity::class,
        InputEntity::class,
        LogEntryEntity::class,
        PoolSampleEntity::class,
        DeviceStateEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun appDao(): AppDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE logs ADD COLUMN responseTimestamp INTEGER")
                db.execSQL("ALTER TABLE logs ADD COLUMN simSubscriptionId INTEGER")
                db.execSQL("ALTER TABLE logs ADD COLUMN simSlot INTEGER")
                db.execSQL("ALTER TABLE logs ADD COLUMN carrierName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE logs ADD COLUMN estimatedCostDisplay TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "smart_sms_controller.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
        }

        suspend fun ensureSeeded(dao: AppDao) {
            if (dao.getOutputsOnce().isEmpty()) {
                val initialOutputs = Esp32HardwareMap.RELAY_GPIOS.mapIndexed { idx, gpio ->
                    OutputEntity(
                        index = idx,
                        gpio = gpio,
                        customName = "Output ${idx + 1}"
                    )
                }
                dao.upsertOutputs(initialOutputs)
            }
            if (dao.getInputsOnce().isEmpty()) {
                val labels = Esp32HardwareMap.INPUT_GPIOS.map { "GPIO $it" }
                val initialInputs = (0 until 4).map { idx ->
                    InputEntity(
                        index = idx,
                        gpioLabel = labels[idx],
                        customName = "Input ${idx + 1}",
                        securityZoneEnabled = idx < 2
                    )
                }
                dao.upsertInputs(initialInputs)
            }
            if (dao.getDeviceStateOnce() == null) {
                dao.upsertDeviceState(DeviceStateEntity())
            }
        }
    }
}
