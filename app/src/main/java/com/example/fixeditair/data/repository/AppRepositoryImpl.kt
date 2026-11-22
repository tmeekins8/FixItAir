package com.example.fixeditair.data.repository

import com.example.fixeditair.data.dao.AlarmRuleDao
import com.example.fixeditair.data.dao.AlertPatternDao
import com.example.fixeditair.data.dao.AppSettingsDao
import com.example.fixeditair.data.dao.QuietHoursRuleDao
import com.example.fixeditair.data.entity.AlarmRule
import com.example.fixeditair.data.entity.AlertPattern
import com.example.fixeditair.data.entity.AppSettings
import com.example.fixeditair.data.entity.QuietHoursRule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

class AppRepositoryImpl(
    private val appSettingsDao: AppSettingsDao,
    private val alertPatternDao: AlertPatternDao,
    private val quietHoursRuleDao: QuietHoursRuleDao,
    private val alarmRuleDao: AlarmRuleDao? = null
) : AppRepository {

    override val appSettings: Flow<AppSettings> = appSettingsDao.getAppSettings()
        .map { it ?: AppSettings() }

    override suspend fun getAppSettings(): AppSettings {
        return appSettingsDao.getAppSettingsSync() ?: AppSettings()
    }

    override suspend fun updateAppSettings(settings: AppSettings) {
        appSettingsDao.insertOrUpdate(settings.copy(id = 1))
    }

    override suspend fun setMasterToggle(enabled: Boolean) {
        val current = getAppSettings()
        appSettingsDao.insertOrUpdate(current.copy(masterToggleEnabled = enabled))
    }

    override suspend fun setTargetDevice(address: String?, name: String?) {
        val current = getAppSettings()
        appSettingsDao.insertOrUpdate(
            current.copy(
                targetDeviceAddress = address,
                targetDeviceName = name
            )
        )
    }

    override val alertPatterns: Flow<List<AlertPattern>> = alertPatternDao.getAllAlertPatterns()

    override val enabledAlertPatterns: Flow<List<AlertPattern>> =
        alertPatternDao.getEnabledAlertPatterns()

    override suspend fun getAlertPatternById(id: Int): AlertPattern? {
        return alertPatternDao.getAlertPatternById(id)
    }

    override suspend fun getAlertPatternForPackage(packageName: String): AlertPattern? {
        return alertPatternDao.getAlertPatternForPackage(packageName)
    }

    override suspend fun getAlertPatternForPackageOrFallback(packageName: String): AlertPattern? {
        return alertPatternDao.getAlertPatternForPackageOrFallback(packageName)
    }

    override suspend fun getAlertPatternCount(): Int {
        return alertPatternDao.getCount()
    }

    override suspend fun insertAlertPattern(pattern: AlertPattern): Long {
        return alertPatternDao.insert(pattern)
    }

    override suspend fun insertAlertPatterns(patterns: List<AlertPattern>) {
        alertPatternDao.insertAll(patterns)
    }

    override suspend fun updateAlertPattern(pattern: AlertPattern) {
        alertPatternDao.update(pattern)
    }

    override suspend fun deleteAlertPattern(pattern: AlertPattern) {
        alertPatternDao.delete(pattern)
    }

    override suspend fun deleteAlertPatternById(id: Int) {
        alertPatternDao.deleteById(id)
    }

    override val quietHoursRules: Flow<List<QuietHoursRule>> = quietHoursRuleDao.getAllQuietHoursRules()

    override val enabledQuietHoursRules: Flow<List<QuietHoursRule>> =
        quietHoursRuleDao.getEnabledQuietHoursRules()

    override suspend fun getEnabledQuietHoursRules(): List<QuietHoursRule> {
        return quietHoursRuleDao.getEnabledQuietHoursRulesSync()
    }

    override suspend fun getQuietHoursRuleCount(): Int {
        return quietHoursRuleDao.getCount()
    }

    override suspend fun getQuietHoursRuleById(id: Int): QuietHoursRule? {
        return quietHoursRuleDao.getQuietHoursRuleById(id)
    }

    override suspend fun insertQuietHoursRule(rule: QuietHoursRule): Long {
        return quietHoursRuleDao.insert(rule)
    }

    override suspend fun updateQuietHoursRule(rule: QuietHoursRule) {
        quietHoursRuleDao.update(rule)
    }

    override suspend fun deleteQuietHoursRule(rule: QuietHoursRule) {
        quietHoursRuleDao.delete(rule)
    }

    override suspend fun deleteQuietHoursRuleById(id: Int) {
        quietHoursRuleDao.deleteById(id)
    }

    override val alarmRules: Flow<List<AlarmRule>> =
        alarmRuleDao?.getAllAlarmRules() ?: flowOf(emptyList())

    override suspend fun getEnabledAlarmRules(): List<AlarmRule> {
        return alarmRuleDao?.getEnabledAlarmRulesSync() ?: emptyList()
    }

    override suspend fun getAlarmRuleById(id: Int): AlarmRule? {
        return alarmRuleDao?.getAlarmRuleById(id)
    }

    override suspend fun insertAlarmRule(rule: AlarmRule): Long {
        return alarmRuleDao?.insert(rule) ?: 0L
    }

    override suspend fun updateAlarmRule(rule: AlarmRule) {
        alarmRuleDao?.update(rule)
    }

    override suspend fun deleteAlarmRule(rule: AlarmRule) {
        alarmRuleDao?.delete(rule)
    }

    override suspend fun deleteAlarmRuleById(id: Int) {
        alarmRuleDao?.deleteById(id)
    }
}
