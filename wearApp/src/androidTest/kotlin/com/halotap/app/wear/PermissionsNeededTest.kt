package com.halotap.app.wear

import android.Manifest
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * What this app asks the user for.
 *
 * Worth pinning rather than reading off the manifest. A permission that is declared but never
 * requested looks present in every file anybody thinks to check and is absent at the only
 * moment it matters, which is exactly what happened to `POST_NOTIFICATIONS`: from API 33 an
 * ungranted `notify` is dropped in silence, so the notice telling a user their watch had died
 * mid-walk and sent nothing could never appear.
 *
 * The API level is a parameter rather than read from [Build.VERSION] inside, so both sides of
 * the branch can be checked on one watch.
 */
@RunWith(AndroidJUnit4::class)
class PermissionsNeededTest {

    @Test
    fun sendingTextsIsAskedForOnEveryWatch() {
        // The built-in Wear channel is SMS, so without this a breach reaches nobody.
        listOf(30, 32, 33, 34, 37).forEach { sdk ->
            assertContains(permissionsNeeded(sdk).toList(), Manifest.permission.SEND_SMS, "API $sdk")
        }
    }

    @Test
    fun notificationsAreAskedForFromApi33() {
        listOf(33, 34, 37).forEach { sdk ->
            assertContains(
                permissionsNeeded(sdk).toList(),
                Manifest.permission.POST_NOTIFICATIONS,
                "API $sdk",
            )
        }
    }

    @Test
    fun notificationsAreNotAskedForOnWatchesThatHaveNoSuchPermission() {
        // It did not exist before API 33. Asking would put up a dialog with nothing behind it.
        listOf(30, 31, 32).forEach { sdk ->
            assertFalse(
                permissionsNeeded(sdk).contains(Manifest.permission.POST_NOTIFICATIONS),
                "API $sdk should not be asked for notifications",
            )
        }
    }

    @Test
    fun nothingElseIsAskedFor() {
        // Deliberately a whole-set assertion. This app reads contacts, sends texts and watches
        // a wrist; every prompt it puts in front of someone costs trust, and adding one should
        // have to be a decision rather than a drift.
        assertEquals(
            listOf(Manifest.permission.SEND_SMS, Manifest.permission.POST_NOTIFICATIONS),
            permissionsNeeded(sdkInt = 37).toList(),
        )
    }
}
