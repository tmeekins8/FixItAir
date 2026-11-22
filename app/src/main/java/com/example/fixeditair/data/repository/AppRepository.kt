package com.example.fixeditair.data.repository

import com.example.fixeditair.data.entity.AlarmRule
import com.example.fixeditair.data.entity.AlertPattern
import com.example.fixeditair.data.entity.AppSettings
import com.example.fixeditair.data.entity.QuietHoursRule
import kotlinx.coroutines.flow.Flow

interface AppRepository {
    val appSettings: Flow<AppSettings>
    suspend fun getAppSettings(): AppSettings
    suspend fun updateAppSettings(settings: AppSettings)
    suspend fun setMasterToggle(enabled: Boolean)
    suspend fun setTargetDevice(address: String?, name: String?)

    val alertPatterns: Flow<List<AlertPattern>>
    val enabledAlertPatterns: Flow<List<AlertPattern>>
    suspend fun getAlertPatternById(id: Int): AlertPattern?
    suspend fun getAlertPatternForPackage(packageName: String): AlertPattern?
    suspend fun getAlertPatternForPackageOrFallback(packageName: String): AlertPattern?
    suspend fun getAlertPatternCount(): Int
    suspend fun insertAlertPattern(pattern: AlertPattern): Long
    suspend fun insertAlertPatterns(patterns: List<AlertPattern>)
    suspend fun updateAlertPattern(pattern: AlertPattern)
    suspend fun deleteAlertPattern(pattern: AlertPattern)
    suspend fun deleteAlertPatternById(id: Int)

    val quietHoursRules: Flow<List<QuietHoursRule>>
    val enabledQuietHoursRules: Flow<List<QuietHoursRule>>
    suspend fun getEnabledQuietHoursRules(): List<QuietHoursRule>
    suspend fun getQuietHoursRuleCount(): Int
    suspend fun getQuietHoursRuleById(id: Int): QuietHoursRule?
    suspend fun insertQuietHoursRule(rule: QuietHoursRule): Long
    suspend fun updateQuietHoursRule(rule: QuietHoursRule)
    suspend fun deleteQuietHoursRule(rule: QuietHoursRule)
    suspend fun deleteQuietHoursRuleById(id: Int)

    val alarmRules: Flow<List<AlarmRule>>
    suspend fun getEnabledAlarmRules(): List<AlarmRule>
    suspend fun getAlarmRuleById(id: Int): AlarmRule?
    suspend fun insertAlarmRule(rule: AlarmRule): Long
    suspend fun updateAlarmRule(rule: AlarmRule)
    suspend fun deleteAlarmRule(rule: AlarmRule)
    suspend fun deleteAlarmRuleById(id: Int)
}
