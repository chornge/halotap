package com.halotap.app

import android.app.Application
import com.halotap.app.escalation.PhoneRelay
import com.halotap.app.sync.BreachRelay
import io.github.chornge.kmpeer.Kmpeer

class HalotapPhoneApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        Kmpeer.start { path, payload ->
            if (path == PhoneRelay.BREACH_PATH) BreachRelay(this).text(payload)
        }
    }
}
