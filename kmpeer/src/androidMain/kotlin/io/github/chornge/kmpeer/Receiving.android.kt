package io.github.chornge.kmpeer

import android.util.Log
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService

internal object Receiving {
    @Volatile
    var receiver: PeerReceiver? = null
}

internal actual fun startReceiving(receiver: PeerReceiver) {
    Receiving.receiver = receiver
}

/** Declared in kmpeer's own manifest, which merges into the app's. */
internal class KmpeerListenerService : WearableListenerService() {

    override fun onDataChanged(events: DataEventBuffer) {
        events.use { buffer ->
            buffer.forEach { event ->
                if (event.type != DataEvent.TYPE_CHANGED) return@forEach
                val path = event.dataItem.uri.path ?: return@forEach
                val receiver = Receiving.receiver
                if (receiver == null) {
                    Log.w(TAG, "a payload arrived at $path, but Kmpeer.start was never called in Application.onCreate")
                    return@forEach
                }
                receiver(path, DataMapItem.fromDataItem(event.dataItem).dataMap.toPayload())
            }
        }
    }

    private companion object {
        const val TAG = "kmpeer"
    }
}
