package com.halotap.app.wear.alarm

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import androidx.test.platform.app.InstrumentationRegistry
import com.halotap.app.settings.AndroidArmedMarkerStore
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The notice that admits the watch stopped watching.
 *
 * `PowerLossTest` proves the rule that decides an interrupted session, and `BreachCoordinatorTest`
 * proves the tokens reach the states that rule reads. Neither proves anything reaches the user,
 * and that was worth testing: a watch dying mid-walk is the most ordinary failure this app has,
 * and this notice is the only thing that tells anyone it happened.
 *
 * It grants `POST_NOTIFICATIONS` to itself first, and that is deliberate on both counts.
 * Whether an instrumented install arrives with runtime permissions already granted is up to the
 * installer rather than up to this app, and it genuinely varies: the first run of this test
 * posted a notification and the second posted nothing, on identical code, because the app had
 * been reinstalled in between. A notice test that fails for that reason is testing the harness.
 *
 * It matters just as much for the two cases below that assert *nothing* is posted. Ungranted,
 * those would pass no matter what the receiver did, which is the most comfortable kind of
 * useless test.
 *
 * So this proves the notice is built and posted. Whether the app ever asks for the permission
 * that lets it through is [com.halotap.app.wear.permissionsNeeded]'s job, and that gap was real:
 * the permission was declared and never requested, so on a real watch the appop sat at `ignore`
 * and every `notify` was dropped in silence.
 *
 * Uses the real default preferences, as `BreachCoordinatorTest` does, because `BootReceiver`
 * reads those and nothing else. The armed marker is volatile, rewritten on every hold and
 * cleared by the receiver itself, so there is no setup here to lose.
 */
class BootNoticeTest {

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val notifications: NotificationManager
        get() = context.getSystemService(NotificationManager::class.java)

    @BeforeTest
    fun allowNotifications() {
        val command =
            "pm grant ${context.packageName} ${Manifest.permission.POST_NOTIFICATIONS}"
        val pipe = InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand(command)
        // Read to the end rather than just closing: the command runs asynchronously, and a
        // notify issued before the grant lands is dropped exactly as it would be in the bug
        // this is standing next to.
        ParcelFileDescriptor.AutoCloseInputStream(pipe).use { it.readBytes() }
    }

    @BeforeTest
    @AfterTest
    fun clearEverythingThisTouches() {
        notifications.cancelAll()
        AndroidArmedMarkerStore(context).save(sinceMillis = null)
        context.getSharedPreferences(BreachTokens.PREFERENCES, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun aWatchThatDiedWhileOnWatchSaysSoOnTheNextBoot() {
        // A marker ahead of the current uptime can only have been written before the reboot,
        // which is exactly how the shared rule recognises one.
        AndroidArmedMarkerStore(context).save(SystemClock.elapsedRealtime() + ONE_HOUR_MILLIS)

        BootReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))

        val posted = awaitPosted(count = 1)
        assertEquals(1, posted.size, "the user was told nothing")

        // Read by key rather than off `extras.toString()`, which prints an unparcelled
        // `Bundle[mParcelledData...]` blob and would pass or fail for reasons of its own.
        val extras = posted.single().notification.extras
        val title = extras.getString(Notification.EXTRA_TITLE)
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val detail = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()

        assertEquals("Halotap stopped watching", title)
        // The consequence, not just the event. "Halotap stopped watching" on its own would not
        // tell anyone that nobody was alerted on their behalf.
        assertTrue(text?.contains("No alert was sent") == true, "text was: $text")
        // And what to do about it, since the app is back at Idle and covering nothing.
        assertTrue(detail?.contains("hold again") == true, "detail was: $detail")
    }

    @Test
    fun anOrdinaryBootSaysNothing() {
        // Every boot runs this receiver. A notice on each one would train the user to swipe it
        // away without reading, which is worse than not having it.
        BootReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))

        assertNothingPosted()
    }

    @Test
    fun theNoticeIsShownOnceRatherThanAtEveryBoot() {
        AndroidArmedMarkerStore(context).save(SystemClock.elapsedRealtime() + ONE_HOUR_MILLIS)
        BootReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
        notifications.cancelAll()

        // The receiver clears the marker, so a second boot has nothing left to report.
        BootReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))

        assertNothingPosted()
    }

    /** Posting is not synchronous with `notify`, so a bare read races it. */
    private fun awaitPosted(count: Int): Array<StatusBarNotification> {
        repeat(times = 50) {
            val posted = notifications.activeNotifications
            if (posted.size >= count) return posted
            Thread.sleep(100)
        }
        return notifications.activeNotifications
    }

    /** Long enough that "nothing was posted" is a finding rather than a head start. */
    private fun assertNothingPosted() {
        Thread.sleep(1_000)
        assertEquals(0, notifications.activeNotifications.size)
    }

    private companion object {
        const val ONE_HOUR_MILLIS = 60 * 60 * 1000L
    }
}
