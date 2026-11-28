package io.github.chornge.kmpeer

import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService

/**
 * Receives payloads published by [DataLayerLink] on the other device, even while the app is
 * closed: the Data Layer starts this service's process to deliver.
 *
 * Subclass it and declare the subclass in the manifest with the Data Layer's intent filter,
 * narrowed to the paths it handles:
 *
 * ```xml
 * <service android:name=".SettingsReceiver" android:exported="true">
 *     <intent-filter>
 *         <action android:name="com.google.android.gms.wearable.DATA_CHANGED" />
 *         <data android:scheme="wear" android:host="*" android:pathPrefix="/myapp/settings" />
 *     </intent-filter>
 * </service>
 * ```
 *
 * Deletions are not delivered: a path that should become empty is published as an empty or
 * different payload, never removed.
 */
abstract class PeerListenerService : WearableListenerService() {

    /**
     * Called for each payload that arrived, on the service's background thread rather than
     * the main thread, so blocking work such as a disk write is fine here. Must be idempotent.
     */
    abstract fun onReceive(path: String, payload: Map<String, Any?>)

    override fun onDataChanged(events: DataEventBuffer) {
        events.use { buffer ->
            buffer.forEach { event ->
                if (event.type != DataEvent.TYPE_CHANGED) return@forEach
                val path = event.dataItem.uri.path ?: return@forEach
                onReceive(path, DataMapItem.fromDataItem(event.dataItem).dataMap.toPayload())
            }
        }
    }
}
