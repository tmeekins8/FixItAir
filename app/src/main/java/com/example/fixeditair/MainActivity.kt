package com.example.fixeditair

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.fixeditair.ble.BleGattManager
import com.example.fixeditair.data.db.AppDatabase
import com.example.fixeditair.data.repository.AppRepositoryImpl
import com.example.fixeditair.service.AlarmScheduler
import com.example.fixeditair.ui.MainAppScreen
import com.example.fixeditair.ui.MainViewModel
import com.example.fixeditair.ui.MainViewModelFactory
import com.example.fixeditair.ui.theme.FixedItAirTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels {
        val db = AppDatabase.getInstance(applicationContext)
        val repository = AppRepositoryImpl(
            appSettingsDao = db.appSettingsDao(),
            alertPatternDao = db.alertPatternDao(),
            quietHoursRuleDao = db.quietHoursRuleDao(),
            alarmRuleDao = db.alarmRuleDao()
        )
        val bleGattManager = BleGattManager.getInstance(applicationContext)
        val alarmScheduler = AlarmScheduler(applicationContext)
        MainViewModelFactory(repository, bleGattManager, alarmScheduler)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            FixedItAirTheme {
                MainAppScreen(viewModel = viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissionStatus(applicationContext)
    }
}
