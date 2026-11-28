package com.halotap.app.wear

import android.Manifest
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** The API level is passed in, not read from [Build.VERSION], so both branches run on one watch. */
@RunWith(AndroidJUnit4::class)
class PermissionsNeededTest {

    @Test
    fun sendingTextsIsAskedForOnEveryWatch() {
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
        listOf(30, 31, 32).forEach { sdk ->
            assertFalse(
                permissionsNeeded(sdk).contains(Manifest.permission.POST_NOTIFICATIONS),
                "API $sdk should not be asked for notifications",
            )
        }
    }

    @Test
    fun nothingElseIsAskedFor() {
        // Deliberately a whole-set assertion: adding a permission prompt must be a decision.
        assertEquals(
            listOf(Manifest.permission.SEND_SMS, Manifest.permission.POST_NOTIFICATIONS),
            permissionsNeeded(sdkInt = 37).toList(),
        )
    }
}
