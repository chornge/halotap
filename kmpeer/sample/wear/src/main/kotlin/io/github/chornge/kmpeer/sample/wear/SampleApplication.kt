package io.github.chornge.kmpeer.sample.wear

import android.app.Application
import io.github.chornge.kmpeer.Kmpeer

class SampleApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        Kmpeer.start(Watch::take)
    }
}

internal const val TAG = "KmpeerSample"
