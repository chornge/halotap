package com.halotap.app.wear.sync

import android.content.Context
import android.util.Log
import com.halotap.app.escalation.PhoneRelay
import io.github.chornge.kmpeer.DataLayerLink
import io.github.chornge.kmpeer.PeerLinkException

object PhoneCapability {

    suspend fun read(context: Context): Boolean? = try {
        DataLayerLink(context).received(PhoneRelay.CAPABILITY_PATH)
            .firstNotNullOfOrNull(PhoneRelay::decodeCapability)
    } catch (failure: PeerLinkException) {
        Log.w(TAG, "could not read the phone's texting permission", failure)
        null
    }

    private const val TAG = "HalotapSync"
}
