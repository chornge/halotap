package io.github.chornge.kmpeer

import android.content.Context
import android.net.Uri
import com.google.android.gms.tasks.Task
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

/**
 * [PeerLink] over the Wearable Data Layer, for a Wear OS watch and its Android phone.
 *
 * Each path is one `DataItem`. The Data Layer keeps it and redelivers it whenever the devices
 * reconnect, so there is no queue to manage and no retry to write.
 *
 * To receive while the app is closed, subclass [PeerListenerService] and declare it in the
 * manifest. Both apps must share an applicationId and signing certificate, or the Data Layer
 * will not connect them at all.
 *
 * @param urgent sends with `setUrgent()`. Without it the system may batch a change for
 *   minutes, which is wrong for anything a user just edited and expects to see on the other
 *   device.
 */
class DataLayerLink(
    context: Context,
    private val urgent: Boolean = true,
) : PeerLink {

    private val client: DataClient = Wearable.getDataClient(context)

    @Throws(
        PeerLinkException::class,
        IllegalArgumentException::class,
        IllegalStateException::class,
        CancellationException::class,
    )
    override suspend fun publish(path: String, payload: Map<String, Any?>) {
        val request = PutDataMapRequest.create(path)
        request.dataMap.putAll(payload.toDataMap())
        val put = request.asPutDataRequest()
        if (urgent) put.setUrgent()
        client.putDataItem(put).await("publish to $path")
    }

    @Throws(
        PeerLinkException::class,
        IllegalArgumentException::class,
        IllegalStateException::class,
        CancellationException::class,
    )
    override suspend fun received(path: String): List<Map<String, Any?>> {
        val uri = Uri.Builder().scheme("wear").path(path).build()
        val buffer = client.getDataItems(uri).await("read $path")
        return buffer.use { items ->
            items.map { DataMapItem.fromDataItem(it).dataMap.toPayload() }
        }
    }
}

/** A Play Services [Task] as a suspending call, without kotlinx-coroutines-play-services. */
internal suspend fun <T> Task<T>.await(what: String): T = suspendCoroutine { continuation ->
    addOnSuccessListener { continuation.resume(it) }
    addOnFailureListener { continuation.resumeWithException(PeerLinkException("$what failed", it)) }
    addOnCanceledListener { continuation.resumeWithException(CancellationException("$what was cancelled")) }
}
