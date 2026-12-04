package com.halotap.app.wear.alarm

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.halotap.app.escalation.PhoneRelay
import io.github.chornge.kmpeer.DataLayerLink
import io.github.chornge.kmpeer.PeerLinkException

/** Recalls a breach the phone may not have texted yet, after a disarm that raced its alarm. */
class RecallWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        val token = inputData.getLong(KEY_TOKEN, 0L)
        val link = DataLayerLink(applicationContext)
        return try {
            val recalled = PhoneHandoffs(applicationContext).recall(token) { recall ->
                link.publish(PhoneRelay.BREACH_PATH, recall)
            }
            Log.i(TAG, if (recalled) "breach recalled from the phone" else "breach recall not needed")
            Result.success()
        } catch (failure: PeerLinkException) {
            Log.w(TAG, "breach recall not handed to the phone", failure)
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "HalotapEscalation"
        private const val KEY_TOKEN = "token"

        fun enqueue(context: Context, token: Long) {
            val request = OneTimeWorkRequestBuilder<RecallWorker>()
                .setInputData(workDataOf(KEY_TOKEN to token))
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork("halotap-recall-$token", ExistingWorkPolicy.KEEP, request)
        }
    }
}
