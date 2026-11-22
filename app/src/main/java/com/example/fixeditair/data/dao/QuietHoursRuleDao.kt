package com.example.fixeditair.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.fixeditair.data.entity.QuietHoursRule
import kotlinx.coroutines.flow.Flow

@Dao
interface QuietHoursRuleDao {
    @Query("SELECT * FROM quiet_hours_rules ORDER BY startTimeMinutes ASC")
    fun getAllQuietHoursRules(): Flow<List<QuietHoursRule>>

    @Query("SELECT * FROM quiet_hours_rules WHERE isEnabled = 1")
    fun getEnabledQuietHoursRules(): Flow<List<QuietHoursRule>>

    @Query("SELECT * FROM quiet_hours_rules WHERE isEnabled = 1")
    suspend fun getEnabledQuietHoursRulesSync(): List<QuietHoursRule>

    @Query("SELECT COUNT(*) FROM quiet_hours_rules")
    suspend fun getCount(): Int

    @Query("SELECT * FROM quiet_hours_rules WHERE id = :id LIMIT 1")
    suspend fun getQuietHoursRuleById(id: Int): QuietHoursRule?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(rule: QuietHoursRule): Long

    @Update
    suspend fun update(rule: QuietHoursRule)

    @Delete
    suspend fun delete(rule: QuietHoursRule)

    @Query("DELETE FROM quiet_hours_rules WHERE id = :id")
    suspend fun deleteById(id: Int)
}
