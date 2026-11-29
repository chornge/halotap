package io.github.chornge.kmpeer.sample.android

import android.app.Application
import android.util.Log
import io.github.chornge.kmpeer.Kmpeer
import io.github.chornge.kmpeer.sample.Paths
import io.github.chornge.kmpeer.sample.Workout

class SampleApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        Kmpeer.start { path, payload ->
            if (path != Paths.WORKOUT) return@start
            val workout = Workout.from(payload) ?: return@start
            Log.i(TAG, "received $path: ${workout.minutes} min")
            Phone.workout = workout
        }
    }
}

internal const val TAG = "KmpeerSample"
