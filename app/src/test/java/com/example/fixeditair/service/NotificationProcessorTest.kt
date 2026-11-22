package com.example.fixeditair.service

import com.example.fixeditair.data.dao.AlertPatternDao
import com.example.fixeditair.data.dao.AppSettingsDao
import com.example.fixeditair.data.dao.QuietHoursRuleDao
import com.example.fixeditair.data.entity.AlertPattern
import com.example.fixeditair.data.entity.AppSettings
import com.example.fixeditair.data.entity.QuietHoursRule
import com.example.fixeditair.data.repository.AppRepository
import com.example.fixeditair.data.repository.AppRepositoryImpl
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class NotificationProcessorTest {

    private lateinit var repository: AppRepository
    private lateinit var fakeAppSettingsDao: FakeAppSettingsDao
    private lateinit var fakeAlertPatternDao: FakeAlertPatternDao
    private lateinit var fakeQuietHoursRuleDao: FakeQuietHoursRuleDao

    @Before
    fun setUp() {
        fakeAppSettingsDao = FakeAppSettingsDao()
        fakeAlertPatternDao = FakeAlertPatternDao()
        fakeQuietHoursRuleDao = FakeQuietHoursRuleDao()
        repository = AppRepositoryImpl(
            fakeAppSettingsDao,
            fakeAlertPatternDao,
            fakeQuietHoursRuleDao
        )
    }

    @Test
    fun processNotification_masterToggleDisabled_returnsIgnored() = runTest {
        repository.updateAppSettings(AppSettings(masterToggleEnabled = false))
        val processor = NotificationProcessor(
            repository = repository,
            bleGattManager = null,
            currentTimeMinutesProvider = { 720 }
        )

        val result = processor.processNotificationPackage("com.google.android.gm")
        assertEquals(NotificationProcessResult.IgnoredMasterToggleDisabled, result)
    }

    @Test
    fun processNotification_quietHoursActive_returnsSuppressed() = runTest {
        repository.updateAppSettings(AppSettings(masterToggleEnabled = true))
        repository.insertQuietHoursRule(
            QuietHoursRule(id = 1, startTimeMinutes = 540, endTimeMinutes = 1020, isEnabled = true)
        )
        val processor = NotificationProcessor(
            repository = repository,
            bleGattManager = null,
            currentTimeMinutesProvider = { 600 } // 10:00 AM (within quiet hours)
        )

        val result = processor.processNotificationPackage("com.google.android.gm")
        assertEquals(NotificationProcessResult.SuppressedQuietHoursActive, result)
    }

    @Test
    fun processNotification_matchingPatternEnabled_triggersVibration() = runTest {
        repository.updateAppSettings(AppSettings(masterToggleEnabled = true, targetDeviceAddress = "AA:BB:CC:DD:EE:FF"))
        repository.insertAlertPattern(
            AlertPattern(
                id = 1,
                packageName = "com.google.android.gm",
                appName = "Gmail",
                patternName = "Double Pulse",
                vibrationBytesHex = "01020102",
                isEnabled = true
            )
        )
        val processor = NotificationProcessor(
            repository = repository,
            bleGattManager = null,
            currentTimeMinutesProvider = { 720 } // 12:00 PM (outside quiet hours)
        )

        val result = processor.processNotificationPackage("com.google.android.gm")
        assertTrue(result is NotificationProcessResult.VibrationTriggered)
        val triggered = result as NotificationProcessResult.VibrationTriggered
        assertEquals("com.google.android.gm", triggered.packageName)
        assertEquals("01020102", triggered.hexPattern)
        assertEquals("AA:BB:CC:DD:EE:FF", triggered.targetAddress)
    }

    @Test
    fun processNotification_matchingPatternDisabled_returnsSuppressed() = runTest {
        repository.updateAppSettings(AppSettings(masterToggleEnabled = true))
        repository.insertAlertPattern(
            AlertPattern(
                id = 1,
                packageName = "com.google.android.gm",
                appName = "Gmail",
                patternName = "Double Pulse",
                vibrationBytesHex = "01020102",
                isEnabled = false
            )
        )
        val processor = NotificationProcessor(
            repository = repository,
            bleGattManager = null,
            currentTimeMinutesProvider = { 720 }
        )

        val result = processor.processNotificationPackage("com.google.android.gm")
        assertEquals(NotificationProcessResult.SuppressedPatternDisabled, result)
    }

    @Test
    fun processNotification_noSpecificPattern_usesFallbackPattern() = runTest {
        repository.updateAppSettings(AppSettings(masterToggleEnabled = true))
        repository.insertAlertPattern(
            AlertPattern(
                id = 99,
                packageName = "*",
                appName = "Default",
                patternName = "Default Pattern",
                vibrationBytesHex = "0505",
                isEnabled = true
            )
        )
        val processor = NotificationProcessor(
            repository = repository,
            bleGattManager = null,
            currentTimeMinutesProvider = { 720 }
        )

        val result = processor.processNotificationPackage("com.unknown.app")
        assertTrue(result is NotificationProcessResult.VibrationTriggered)
        val triggered = result as NotificationProcessResult.VibrationTriggered
        assertEquals("com.unknown.app", triggered.packageName)
        assertEquals("0505", triggered.hexPattern)
    }

    @Test
    fun processNotification_burstFromSameApp_suppressedWithinCooldownAndAllowedAfter() = runTest {
        repository.updateAppSettings(AppSettings(masterToggleEnabled = true))
        repository.insertAlertPattern(
            AlertPattern(
                id = 1,
                packageName = "com.google.android.apps.messaging",
                appName = "Messages",
                patternName = "Single Tap",
                vibrationBytesHex = "010500",
                isEnabled = true
            )
        )
        var fakeClock = 100_000L
        val processor = NotificationProcessor(
            repository = repository,
            bleGattManager = null,
            currentTimeMinutesProvider = { 720 },
            nowMillisProvider = { fakeClock },
            cooldownMs = 8_000L
        )

        // First message triggers
        val first = processor.processNotificationPackage("com.google.android.apps.messaging")
        assertTrue(first is NotificationProcessResult.VibrationTriggered)

        // Rapid burst 2s later from same app is suppressed
        fakeClock += 2_000L
        val second = processor.processNotificationPackage("com.google.android.apps.messaging")
        assertEquals(
            NotificationProcessResult.SuppressedCooldown("com.google.android.apps.messaging"),
            second
        )

        // Different app during same window still triggers immediately
        val otherApp = processor.processNotificationPackage("com.google.android.gm")
        assertTrue(otherApp is NotificationProcessResult.VibrationTriggered)

        // After 8s cooldown elapses, same app triggers again
        fakeClock += 6_000L
        val afterCooldown = processor.processNotificationPackage("com.google.android.apps.messaging")
        assertTrue(afterCooldown is NotificationProcessResult.VibrationTriggered)
    }

    // Fake DAOs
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
        override suspend fun getAlertPatternById(id: Int): AlertPattern? =
            patternsFlow.value.find { it.id == id }
        override suspend fun getAlertPatternForPackage(packageName: String): AlertPattern? =
            patternsFlow.value.find { it.packageName == packageName }
        override suspend fun getAlertPatternForPackageOrFallback(packageName: String): AlertPattern? =
            patternsFlow.value.find { it.packageName == packageName }
                ?: patternsFlow.value.find { it.packageName == "*" }
                ?: patternsFlow.value.find { it.packageName == "DEFAULT" }
                ?: patternsFlow.value.find { it.packageName == "default" }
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
        override suspend fun update(pattern: AlertPattern) { insert(pattern) }
        override suspend fun delete(pattern: AlertPattern) { deleteById(pattern.id) }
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
        override suspend fun getQuietHoursRuleById(id: Int): QuietHoursRule? =
            rulesFlow.value.find { it.id == id }
        override suspend fun insert(rule: QuietHoursRule): Long {
            val list = rulesFlow.value.toMutableList()
            list.removeAll { it.id == rule.id }
            list.add(rule)
            rulesFlow.value = list
            return rule.id.toLong()
        }
        override suspend fun update(rule: QuietHoursRule) { insert(rule) }
        override suspend fun delete(rule: QuietHoursRule) { deleteById(rule.id) }
        override suspend fun deleteById(id: Int) {
            val list = rulesFlow.value.toMutableList()
            list.removeAll { it.id == id }
            rulesFlow.value = list
        }
    }
}
