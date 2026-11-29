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
 * Each path is one `DataItem`, which the Data Layer redelivers whenever the devices reconnect.
 * Arriving payloads go to [Kmpeer.start]'s receiver, even while the app is closed. Both apps must
 * share an applicationId and signing certificate, or the Data Layer will not connect them.
 *
 * @param urgent sends with `setUrgent()`; without it the system may delay a change by minutes.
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

internal suspend fun <T> Task<T>.await(what: String): T = suspendCoroutine { continuation ->
    addOnSuccessListener { continuation.resume(it) }
    addOnFailureListener { continuation.resumeWithException(PeerLinkException("$what failed", it)) }
    addOnCanceledListener { continuation.resumeWithException(CancellationException("$what was canceled")) }
}
