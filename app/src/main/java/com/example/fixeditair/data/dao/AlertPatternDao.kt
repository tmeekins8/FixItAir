package com.example.fixeditair.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.fixeditair.data.entity.AlertPattern
import kotlinx.coroutines.flow.Flow

@Dao
interface AlertPatternDao {
    @Query("SELECT * FROM alert_patterns ORDER BY appName ASC")
    fun getAllAlertPatterns(): Flow<List<AlertPattern>>

    @Query("SELECT * FROM alert_patterns WHERE isEnabled = 1")
    fun getEnabledAlertPatterns(): Flow<List<AlertPattern>>

    @Query("SELECT * FROM alert_patterns WHERE id = :id LIMIT 1")
    suspend fun getAlertPatternById(id: Int): AlertPattern?

    @Query("SELECT * FROM alert_patterns WHERE packageName = :packageName LIMIT 1")
    suspend fun getAlertPatternForPackage(packageName: String): AlertPattern?

    @Query(
        """
        SELECT * FROM alert_patterns
        WHERE packageName IN (:packageName, '*', 'DEFAULT', 'default')
        ORDER BY CASE
            WHEN packageName = :packageName THEN 0
            WHEN packageName = '*' THEN 1
            WHEN packageName = 'DEFAULT' THEN 2
            ELSE 3
        END
        LIMIT 1
        """
    )
    suspend fun getAlertPatternForPackageOrFallback(packageName: String): AlertPattern?

    @Query("SELECT COUNT(*) FROM alert_patterns")
    suspend fun getCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(pattern: AlertPattern): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(patterns: List<AlertPattern>)

    @Update
    suspend fun update(pattern: AlertPattern)

    @Delete
    suspend fun delete(pattern: AlertPattern)

    @Query("DELETE FROM alert_patterns WHERE id = :id")
    suspend fun deleteById(id: Int)
}
