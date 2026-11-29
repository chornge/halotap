package com.halotap.app.wear

import android.app.Application
import com.halotap.app.escalation.PhoneRelay
import com.halotap.app.settings.SettingsSync
import com.halotap.app.wear.sync.RelayResultArrival
import com.halotap.app.wear.sync.SettingsArrival
import io.github.chornge.kmpeer.Kmpeer

class HalotapWearApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        Kmpeer.start { path, payload ->
            when (path) {
                SettingsSync.PATH -> SettingsArrival.apply(this, payload)
                PhoneRelay.RESULT_PATH -> RelayResultArrival.apply(this, payload)
            }
        }
    }
}
