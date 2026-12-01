package io.github.chornge.kmpeer

/** Where arriving payloads go. Each platform allows one receiver per app, and so does kmpeer. */
object Kmpeer {

    /**
     * Routes every arriving payload to [receiver]. Call once, as the app starts.
     *
     * On Android, call it in `Application.onCreate`: a payload that wakes a closed app is handed
     * over just after it, on a background thread where [receiver] may block. On Apple, call it at
     * launch: it also starts the session [SessionLink] uses, and [receiver] runs on the main queue.
     * An Apple app with its own WatchConnectivity delegate passes it to the `forwardingTo` overload.
     */
    fun start(receiver: PeerReceiver) = startReceiving(receiver)
}

internal expect fun startReceiving(receiver: PeerReceiver)
