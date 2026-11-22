package com.example.fixeditair.ui

import com.example.fixeditair.ble.BleDevice
import com.example.fixeditair.ble.BleGattManager
import com.example.fixeditair.data.dao.AlarmRuleDao
import com.example.fixeditair.data.dao.AlertPatternDao
import com.example.fixeditair.data.dao.AppSettingsDao
import com.example.fixeditair.data.dao.QuietHoursRuleDao
import com.example.fixeditair.data.entity.AlarmRule
import com.example.fixeditair.data.entity.AlertPattern
import com.example.fixeditair.data.entity.AppSettings
import com.example.fixeditair.data.entity.QuietHoursRule
import com.example.fixeditair.data.repository.AppRepositoryImpl
import com.example.fixeditair.service.AlarmScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private lateinit var fakeAppSettingsDao: FakeAppSettingsDao
    private lateinit var fakeAlertPatternDao: FakeAlertPatternDao
    private lateinit var fakeQuietHoursRuleDao: FakeQuietHoursRuleDao
    private lateinit var fakeAlarmRuleDao: FakeAlarmRuleDao
    private lateinit var repository: AppRepositoryImpl
    private lateinit var fakeBleGattManager: FakeBleGattManager
    private lateinit var fakeAlarmScheduler: FakeAlarmScheduler
    private lateinit var viewModel: MainViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)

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

        fakeBleGattManager = FakeBleGattManager()
        fakeAlarmScheduler = FakeAlarmScheduler()
        viewModel = MainViewModel(repository, fakeBleGattManager, fakeAlarmScheduler)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initialUiState_seedsDefaultPatternsAndRules() = runTest {
        advanceUntilIdle()

        val patterns = repository.alertPatterns.first()
        assertTrue(patterns.isNotEmpty())
        val gmail = patterns.find { it.packageName == "com.google.android.gm" }
        assertNotNull(gmail)
        assertEquals("Gmail", gmail?.appName)
        assertEquals(null, patterns.find { it.packageName == "com.whatsapp" })

        val rules = repository.quietHoursRules.first()
        assertTrue(rules.isNotEmpty())
    }

    @Test
    fun toggleMasterSwitch_updatesState() = runTest {
        advanceUntilIdle()
        viewModel.toggleMasterSwitch(false)
        advanceUntilIdle()

        val currentSettings = repository.getAppSettings()
        assertEquals(false, currentSettings.masterToggleEnabled)
    }

    @Test
    fun alertPatterns_addUpdateDelete() = runTest {
        advanceUntilIdle()

        val newPattern = AlertPattern(
            id = 10,
            packageName = "org.telegram.messenger",
            appName = "Telegram",
            patternName = "Triple Buzz",
            vibrationBytesHex = "010203",
            isEnabled = true
        )

        viewModel.addAlertPattern(newPattern)
        advanceUntilIdle()

        val patternInRepo = repository.getAlertPatternById(10)
        assertNotNull(patternInRepo)
        assertEquals("Telegram", patternInRepo?.appName)

        val updatedPattern = newPattern.copy(patternName = "Updated Buzz")
        viewModel.updateAlertPattern(updatedPattern)
        advanceUntilIdle()

        val updatedInRepo = repository.getAlertPatternById(10)
        assertEquals("Updated Buzz", updatedInRepo?.patternName)

        viewModel.deleteAlertPattern(updatedPattern)
        advanceUntilIdle()

        val deletedInRepo = repository.getAlertPatternById(10)
        assertEquals(null, deletedInRepo)
    }

    @Test
    fun quietHours_addUpdateDelete() = runTest {
        advanceUntilIdle()

        val newRule = QuietHoursRule(
            id = 5,
            startTimeMinutes = 12 * 60,
            endTimeMinutes = 13 * 60,
            isEnabled = true
        )

        viewModel.addQuietHoursRule(newRule)
        advanceUntilIdle()

        val ruleInRepo = repository.getQuietHoursRuleById(5)
        assertNotNull(ruleInRepo)
        assertEquals(720, ruleInRepo?.startTimeMinutes)

        viewModel.toggleQuietHoursRuleEnabled(newRule)
        advanceUntilIdle()

        val toggledInRepo = repository.getQuietHoursRuleById(5)
        assertEquals(false, toggledInRepo?.isEnabled)

        viewModel.deleteQuietHoursRule(newRule)
        advanceUntilIdle()

        val deletedInRepo = repository.getQuietHoursRuleById(5)
        assertEquals(null, deletedInRepo)
    }

    @Test
    fun pairAndConnectDevice_updatesAppSettings() = runTest {
        advanceUntilIdle()

        val device = BleDevice("Fitbit Air Test", "00:11:22:33:44:55", -60)
        viewModel.pairAndConnectDevice(device)
        advanceUntilIdle()

        val settings = repository.getAppSettings()
        assertEquals("00:11:22:33:44:55", settings.targetDeviceAddress)
        assertEquals("Fitbit Air Test", settings.targetDeviceName)
    }

    private class FakeBleGattManager : BleGattManager(context = null) {
        var isScanningCalled = false
        var lastConnectedAddress: String? = null

        override fun startScan(scanDurationMs: Long) {
            isScanningCalled = true
        }

        override fun stopScan() {
            isScanningCalled = false
        }

        override suspend fun connectDevice(deviceAddress: String): Boolean {
            lastConnectedAddress = deviceAddress
            return true
        }

        override fun disconnect() {
            lastConnectedAddress = null
        }

        override suspend fun sendVibrationPatternHex(deviceAddress: String?, hexPattern: String): Result<Unit> {
            return Result.success(Unit)
        }

        override fun close() {}
    }

    private class FakeAppSettingsDao : AppSettingsDao {
        private val settingsFlow = MutableStateFlow<AppSettings?>(AppSettings())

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
            val finalId = if (pattern.id == 0) (list.maxOfOrNull { it.id } ?: 0) + 1 else pattern.id
            val patternToSave = pattern.copy(id = finalId)
            list.removeAll { it.id == finalId }
            list.add(patternToSave)
            patternsFlow.value = list
            return finalId.toLong()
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
            val finalId = if (rule.id == 0) (list.maxOfOrNull { it.id } ?: 0) + 1 else rule.id
            val ruleToSave = rule.copy(id = finalId)
            list.removeAll { it.id == finalId }
            list.add(ruleToSave)
            rulesFlow.value = list
            return finalId.toLong()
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
    fun alarms_addToggleDelete_schedulesAndCancels() = runTest {
        advanceUntilIdle()

        val alarm = AlarmRule(
            label = "Wake Up",
            timeMinutes = 6 * 60 + 30,
            fallbackToPhone = true,
            isEnabled = true
        )
        viewModel.addAlarmRule(alarm)
        advanceUntilIdle()

        val saved = repository.alarmRules.first().single()
        assertEquals("Wake Up", saved.label)
        assertTrue(saved.id in fakeAlarmScheduler.scheduledIds)

        viewModel.toggleAlarmRuleEnabled(saved)
        advanceUntilIdle()
        assertTrue(saved.id in fakeAlarmScheduler.cancelledIds)
        assertEquals(false, repository.getAlarmRuleById(saved.id)?.isEnabled)

        viewModel.deleteAlarmRule(saved)
        advanceUntilIdle()
        assertEquals(null, repository.getAlarmRuleById(saved.id))
    }

    @Test
    fun startQuickNapTimer_savesAndSchedulesNapWithPhoneFallback() = runTest {
        advanceUntilIdle()

        viewModel.startQuickNapTimer(durationMinutes = 20, fallbackToPhone = true)
        advanceUntilIdle()

        val naps = repository.alarmRules.first().filter { it.isNapTimer }
        assertEquals(1, naps.size)
        val nap = naps.single()
        assertEquals("20 min Nap", nap.label)
        assertTrue(nap.fallbackToPhone)
        assertTrue(nap.id in fakeAlarmScheduler.scheduledIds)
    }

    private class FakeAlarmScheduler : AlarmScheduler(context = null) {
        val scheduledIds = mutableListOf<Int>()
        val cancelledIds = mutableListOf<Int>()

        override fun scheduleAlarm(rule: AlarmRule): Long {
            scheduledIds.add(rule.id)
            return System.currentTimeMillis() + 60_000L
        }

        override fun cancelAlarm(alarmId: Int) {
            cancelledIds.add(alarmId)
        }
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
