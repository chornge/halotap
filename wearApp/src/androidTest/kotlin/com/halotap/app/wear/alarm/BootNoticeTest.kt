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
 * Grants `POST_NOTIFICATIONS` first: whether an instrumented install arrives with it granted
 * varies, and ungranted, the "nothing posted" cases would pass whatever the receiver did.
 *
 * Uses the real default preferences because `BootReceiver` reads only those.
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
        // Read to the end, not just closed: the grant is asynchronous, and a notify issued
        // before it lands is dropped.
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
        // A marker ahead of the current uptime can only have been written before a reboot.
        AndroidArmedMarkerStore(context).save(SystemClock.elapsedRealtime() + ONE_HOUR_MILLIS)

        BootReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))

        val posted = awaitPosted(count = 1)
        assertEquals(1, posted.size, "the user was told nothing")

        // Read by key: `extras.toString()` prints an unparcelled `Bundle[mParcelledData...]` blob.
        val extras = posted.single().notification.extras
        val title = extras.getString(Notification.EXTRA_TITLE)
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val detail = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()

        assertEquals("Halotap stopped watching", title)
        assertTrue(text?.contains("No alert was sent") == true, "text was: $text")
        assertTrue(detail?.contains("hold again") == true, "detail was: $detail")
    }

    @Test
    fun anOrdinaryBootSaysNothing() {
        BootReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))

        assertNothingPosted()
    }

    @Test
    fun theNoticeIsShownOnceRatherThanAtEveryBoot() {
        AndroidArmedMarkerStore(context).save(SystemClock.elapsedRealtime() + ONE_HOUR_MILLIS)
        BootReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
        notifications.cancelAll()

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

    /** Waits so that "nothing posted" is not merely "not posted yet". */
    private fun assertNothingPosted() {
        Thread.sleep(1_000)
        assertEquals(0, notifications.activeNotifications.size)
    }

    private companion object {
        const val ONE_HOUR_MILLIS = 60 * 60 * 1000L
    }
}
