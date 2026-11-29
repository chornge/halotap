package com.halotap.app.wear

import android.app.Application
import com.halotap.app.settings.SettingsSync
import com.halotap.app.wear.sync.SettingsArrival
import io.github.chornge.kmpeer.Kmpeer

class HalotapWearApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        Kmpeer.start { path, payload ->
            if (path == SettingsSync.PATH) SettingsArrival.apply(this, payload)
        }
    }
}
