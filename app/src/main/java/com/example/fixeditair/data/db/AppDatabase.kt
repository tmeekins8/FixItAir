package com.example.fixeditair.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.fixeditair.data.dao.AlarmRuleDao
import com.example.fixeditair.data.dao.AlertPatternDao
import com.example.fixeditair.data.dao.AppSettingsDao
import com.example.fixeditair.data.dao.QuietHoursRuleDao
import com.example.fixeditair.data.entity.AlarmRule
import com.example.fixeditair.data.entity.AlertPattern
import com.example.fixeditair.data.entity.AppSettings
import com.example.fixeditair.data.entity.QuietHoursRule

@Database(
    entities = [AppSettings::class, AlertPattern::class, QuietHoursRule::class, AlarmRule::class],
    version = 3,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun appSettingsDao(): AppSettingsDao
    abstract fun alertPatternDao(): AlertPatternDao
    abstract fun quietHoursRuleDao(): QuietHoursRuleDao
    abstract fun alarmRuleDao(): AlarmRuleDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_alert_patterns_packageName` ON `alert_patterns` (`packageName`)"
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `alarm_rules` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `label` TEXT NOT NULL,
                        `timeMinutes` INTEGER NOT NULL,
                        `daysOfWeekMask` INTEGER NOT NULL,
                        `isNapTimer` INTEGER NOT NULL,
                        `napTriggerAtMillis` INTEGER NOT NULL,
                        `snoozeMinutes` INTEGER NOT NULL,
                        `fallbackToPhone` INTEGER NOT NULL,
                        `isEnabled` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "fixedit_air_database"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
