package io.github.chornge.kmpeer

import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSError
import platform.WatchConnectivity.WCSession
import platform.WatchConnectivity.WCSessionActivationState
import platform.WatchConnectivity.WCSessionDelegateProtocol
import platform.objc.sel_registerName

internal interface SessionEvents {
    fun activationCompleted(session: WCSession, state: WCSessionActivationState, error: NSError?)
    fun contextReceived(context: Map<Any?, *>)
    fun counterpartChanged(session: WCSession)

    /** The app's own delegate, given to [Kmpeer.start], if any. */
    val forwardTarget: WCSessionDelegateProtocol?
}

/**
 * WatchConnectivity takes one delegate per app, so kmpeer's stands in for the app's too. Every
 * call kmpeer's does not implement (messages, user info, files, reachability) goes on to
 * [SessionEvents.forwardTarget] through the Objective-C runtime, when that implements it. Each
 * platform's delegate overrides `respondsToSelector` and `forwardingTargetForSelector` with these,
 * since Kotlin/Native allows no shared base class under `NSObject`.
 */
@OptIn(ExperimentalForeignApi::class)
internal fun SessionEvents.forwards(selector: COpaquePointer?): Boolean =
    forwardTarget?.respondsToSelector(selector) == true

@OptIn(ExperimentalForeignApi::class)
internal fun SessionEvents.forwardingTarget(selector: COpaquePointer?): Any? =
    forwardTarget?.takeIf { it.respondsToSelector(selector) }

/** The app's delegate, when it implements [selector]: optional methods may be missing. */
@OptIn(ExperimentalForeignApi::class)
internal fun SessionEvents.target(selector: String): WCSessionDelegateProtocol? =
    forwardTarget?.takeIf { it.respondsToSelector(sel_registerName(selector)) }

/** One delegate per platform, because iOS requires methods that watchOS does not have. */
internal expect fun makeSessionDelegate(events: SessionEvents): WCSessionDelegateProtocol

/** iOS and watchOS expose this through different, mutually unavailable properties. */
internal expect fun counterpartInstalled(session: WCSession): Boolean
