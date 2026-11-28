package com.halotap.app.wear.sync

import android.content.Context
import android.util.Log
import com.halotap.app.escalation.PhoneRelay
import io.github.chornge.kmpeer.DataLayerLink
import io.github.chornge.kmpeer.PeerLinkException

/** What the phone last said about texting for this watch. */
object PhoneCapability {

    /** Null when the phone has never said, or cannot be read: the settings screen warns either way. */
    suspend fun read(context: Context): Boolean? = try {
        DataLayerLink(context).received(PhoneRelay.CAPABILITY_PATH)
            .firstNotNullOfOrNull(PhoneRelay::decodeCapability)
    } catch (failure: PeerLinkException) {
        Log.w(TAG, "could not read the phone's texting permission", failure)
        null
    }

    private const val TAG = "HalotapSync"
}
