package com.example.fixeditair.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.fixeditair.data.entity.AlarmRule
import kotlinx.coroutines.flow.Flow

@Dao
interface AlarmRuleDao {
    @Query("SELECT * FROM alarm_rules ORDER BY isNapTimer DESC, timeMinutes ASC, id ASC")
    fun getAllAlarmRules(): Flow<List<AlarmRule>>

    @Query("SELECT * FROM alarm_rules WHERE isEnabled = 1")
    suspend fun getEnabledAlarmRulesSync(): List<AlarmRule>

    @Query("SELECT * FROM alarm_rules WHERE id = :id LIMIT 1")
    suspend fun getAlarmRuleById(id: Int): AlarmRule?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(rule: AlarmRule): Long

    @Update
    suspend fun update(rule: AlarmRule)

    @Delete
    suspend fun delete(rule: AlarmRule)

    @Query("DELETE FROM alarm_rules WHERE id = :id")
    suspend fun deleteById(id: Int)
}
