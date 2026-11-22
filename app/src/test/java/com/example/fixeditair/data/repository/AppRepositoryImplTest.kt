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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AppRepositoryImplTest {

    private lateinit var repository: AppRepository
    private lateinit var fakeAppSettingsDao: FakeAppSettingsDao
    private lateinit var fakeAlertPatternDao: FakeAlertPatternDao
    private lateinit var fakeQuietHoursRuleDao: FakeQuietHoursRuleDao
    private lateinit var fakeAlarmRuleDao: FakeAlarmRuleDao

    @Before
    fun setUp() {
        fakeAppSettingsDao = FakeAppSettingsDao()
        fakeAlertPatternDao = FakeAlertPatternDao()
        fakeQuietHoursRuleDao = FakeQuietHoursRuleDao()
        fakeAlarmRuleDao = FakeAlarmRuleDao()
        repository = AppRepositoryImpl(
            fakeAppSettingsDao,
            fakeAlertPatternDao,
            fakeQuietHoursRuleDao,
            fakeAlarmRuleDao
        )
    }

    @Test
    fun appSettings_defaultValues_whenEmpty() = runTest {
        val settings = repository.appSettings.first()
        assertTrue(settings.masterToggleEnabled)
        assertNull(settings.targetDeviceAddress)
        assertNull(settings.targetDeviceName)
    }

    @Test
    fun updateAppSettings_updatesSuccessfully() = runTest {
        val updated = AppSettings(id = 1, masterToggleEnabled = false, targetDeviceAddress = "AA:BB:CC:DD:EE:FF", targetDeviceName = "Fitbit Air")
        repository.updateAppSettings(updated)

        val current = repository.getAppSettings()
        assertEquals(false, current.masterToggleEnabled)
        assertEquals("AA:BB:CC:DD:EE:FF", current.targetDeviceAddress)
        assertEquals("Fitbit Air", current.targetDeviceName)
    }

    @Test
    fun setMasterToggle_updatesToggleStateOnly() = runTest {
        repository.setTargetDevice("11:22:33:44:55:66", "Fitbit Air 2")
        repository.setMasterToggle(false)

        val current = repository.getAppSettings()
        assertEquals(false, current.masterToggleEnabled)
        assertEquals("11:22:33:44:55:66", current.targetDeviceAddress)
        assertEquals("Fitbit Air 2", current.targetDeviceName)
    }

    @Test
    fun alertPatterns_crudOperations() = runTest {
        val pattern = AlertPattern(id = 1, packageName = "com.google.android.gm", appName = "Gmail", patternName = "Double Pulse", vibrationBytesHex = "0102")
        repository.insertAlertPattern(pattern)

        val list = repository.alertPatterns.first()
        assertEquals(1, list.size)
        assertEquals("Gmail", list[0].appName)

        val fetched = repository.getAlertPatternForPackage("com.google.android.gm")
        assertNotNull(fetched)
        assertEquals("Double Pulse", fetched?.patternName)

        val updated = pattern.copy(patternName = "Triple Pulse")
        repository.updateAlertPattern(updated)

        val fetchedUpdated = repository.getAlertPatternById(1)
        assertEquals("Triple Pulse", fetchedUpdated?.patternName)

        repository.deleteAlertPatternById(1)
        val emptyList = repository.alertPatterns.first()
        assertTrue(emptyList.isEmpty())
    }

    @Test
    fun quietHoursRules_crudOperations() = runTest {
        val rule = QuietHoursRule(id = 1, startTimeMinutes = 1320, endTimeMinutes = 420, isEnabled = true)
        repository.insertQuietHoursRule(rule)

        val list = repository.quietHoursRules.first()
        assertEquals(1, list.size)
        assertEquals(1320, list[0].startTimeMinutes)

        repository.deleteQuietHoursRuleById(1)
        val emptyList = repository.quietHoursRules.first()
        assertTrue(emptyList.isEmpty())
    }

    // Fake DAOs for unit testing
    private class FakeAppSettingsDao : AppSettingsDao {
        private val settingsFlow = MutableStateFlow<AppSettings?>(null)

        override fun getAppSettings(): Flow<AppSettings?> = settingsFlow

        override suspend fun getAppSettingsSync(): AppSettings? = settingsFlow.value

        override suspend fun insertOrUpdate(settings: AppSettings) {
            settingsFlow.value = settings
        }
    }

    private class FakeAlertPatternDao : AlertPatternDao {
        private val patternsFlow = MutableStateFlow<List<AlertPattern>>(emptyList())

        override fun getAllAlertPatterns(): Flow<List<AlertPattern>> = patternsFlow

        override fun getEnabledAlertPatterns(): Flow<List<AlertPattern>> =
            patternsFlow.map { list -> list.filter { it.isEnabled } }

        override suspend fun getAlertPatternById(id: Int): AlertPattern? {
            return patternsFlow.value.find { it.id == id }
        }

        override suspend fun getAlertPatternForPackage(packageName: String): AlertPattern? {
            return patternsFlow.value.find { it.packageName == packageName }
        }

        override suspend fun getAlertPatternForPackageOrFallback(packageName: String): AlertPattern? {
            return patternsFlow.value.find { it.packageName == packageName }
                ?: patternsFlow.value.find { it.packageName == "*" }
                ?: patternsFlow.value.find { it.packageName == "DEFAULT" }
                ?: patternsFlow.value.find { it.packageName == "default" }
        }

        override suspend fun getCount(): Int = patternsFlow.value.size

        override suspend fun insert(pattern: AlertPattern): Long {
            val list = patternsFlow.value.toMutableList()
            list.removeAll { it.id == pattern.id }
            list.add(pattern)
            patternsFlow.value = list
            return pattern.id.toLong()
        }

        override suspend fun insertAll(patterns: List<AlertPattern>) {
            patterns.forEach { insert(it) }
        }

        override suspend fun update(pattern: AlertPattern) {
            insert(pattern)
        }

        override suspend fun delete(pattern: AlertPattern) {
            deleteById(pattern.id)
        }

        override suspend fun deleteById(id: Int) {
            val list = patternsFlow.value.toMutableList()
            list.removeAll { it.id == id }
            patternsFlow.value = list
        }
    }

    private class FakeQuietHoursRuleDao : QuietHoursRuleDao {
        private val rulesFlow = MutableStateFlow<List<QuietHoursRule>>(emptyList())

        override fun getAllQuietHoursRules(): Flow<List<QuietHoursRule>> = rulesFlow

        override fun getEnabledQuietHoursRules(): Flow<List<QuietHoursRule>> =
            rulesFlow.map { list -> list.filter { it.isEnabled } }

        override suspend fun getEnabledQuietHoursRulesSync(): List<QuietHoursRule> =
            rulesFlow.value.filter { it.isEnabled }

        override suspend fun getCount(): Int = rulesFlow.value.size

        override suspend fun getQuietHoursRuleById(id: Int): QuietHoursRule? {
            return rulesFlow.value.find { it.id == id }
        }

        override suspend fun insert(rule: QuietHoursRule): Long {
            val list = rulesFlow.value.toMutableList()
            list.removeAll { it.id == rule.id }
            list.add(rule)
            rulesFlow.value = list
            return rule.id.toLong()
        }

        override suspend fun update(rule: QuietHoursRule) {
            insert(rule)
        }

        override suspend fun delete(rule: QuietHoursRule) {
            deleteById(rule.id)
        }

        override suspend fun deleteById(id: Int) {
            val list = rulesFlow.value.toMutableList()
            list.removeAll { it.id == id }
            rulesFlow.value = list
        }
    }

    @Test
    fun alarmRules_crudOperations() = runTest {
        val alarm = AlarmRule(id = 1, label = "Morning", timeMinutes = 7 * 60, fallbackToPhone = true, isEnabled = true)
        repository.insertAlarmRule(alarm)

        val list = repository.alarmRules.first()
        assertEquals(1, list.size)
        assertEquals("Morning", list[0].label)

        repository.updateAlarmRule(alarm.copy(isEnabled = false))
        assertTrue(repository.getEnabledAlarmRules().isEmpty())

        repository.deleteAlarmRuleById(1)
        assertTrue(repository.alarmRules.first().isEmpty())
    }

    private class FakeAlarmRuleDao : AlarmRuleDao {
        private val alarmsFlow = MutableStateFlow<List<AlarmRule>>(emptyList())

        override fun getAllAlarmRules(): Flow<List<AlarmRule>> = alarmsFlow

        override suspend fun getEnabledAlarmRulesSync(): List<AlarmRule> =
            alarmsFlow.value.filter { it.isEnabled }

        override suspend fun getAlarmRuleById(id: Int): AlarmRule? =
            alarmsFlow.value.find { it.id == id }

        override suspend fun insert(rule: AlarmRule): Long {
            val list = alarmsFlow.value.toMutableList()
            val finalId = if (rule.id == 0) (list.maxOfOrNull { it.id } ?: 0) + 1 else rule.id
            val toSave = rule.copy(id = finalId)
            list.removeAll { it.id == finalId }
            list.add(toSave)
            alarmsFlow.value = list
            return finalId.toLong()
        }

        override suspend fun update(rule: AlarmRule) {
            insert(rule)
        }

        override suspend fun delete(rule: AlarmRule) {
            deleteById(rule.id)
        }

        override suspend fun deleteById(id: Int) {
            val list = alarmsFlow.value.toMutableList()
            list.removeAll { it.id == id }
            alarmsFlow.value = list
        }
    }
}
