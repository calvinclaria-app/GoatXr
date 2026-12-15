package com.example

import android.app.Application
import com.example.data.local.GoatXrDatabase
import com.example.data.local.PreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class GoatXrApplication : Application() {
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val database: GoatXrDatabase by lazy { GoatXrDatabase.getInstance(this) }
    val preferencesRepository: PreferencesRepository by lazy { PreferencesRepository(this) }

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch {
            GoatXrDatabase.seedDefaults(database)
        }
    }
}
