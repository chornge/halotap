package com.halotap.app.wear.alarm

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class BreachTokensTest {

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val preferencesName = "halotap.breaches.tokenstest"

    private fun tokens() = BreachTokens(context, preferencesName)

    @BeforeTest
    @AfterTest
    fun clearPreferences() {
        context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun nothingIsOpenOnAFreshInstall() {
        assertEquals(0L, tokens().openToken())
        assertEquals(0L, tokens().handledToken())
    }

    @Test
    fun anOpenedBreachIsReadableByEveryoneElse() {
        tokens().open(token = 12_345)
        // A separate instance on purpose: every reader builds its own.
        assertEquals(12_345L, tokens().openToken())
    }

    @Test
    fun handlingABreachDoesNotCloseIt() {
        tokens().open(token = 500)
        tokens().markHandled(token = 500)

        assertEquals(500L, tokens().openToken())
        assertEquals(500L, tokens().handledToken())
    }

    @Test
    fun disarmingClosesTheBreachWithoutMarkingItHandled() {
        tokens().open(token = 700)
        tokens().clearOpen()

        assertEquals(0L, tokens().openToken())
        assertEquals(0L, tokens().handledToken())
    }

    @Test
    fun aNewBreachReplacesTheOpenOneAndLeavesTheHandledOneAlone() {
        tokens().open(token = 100)
        tokens().markHandled(token = 100)
        tokens().open(token = 200)

        assertEquals(200L, tokens().openToken())
        assertEquals(
            100L,
            tokens().handledToken(),
            "the previous breach stays handled, or its finished work would be re-sent",
        )
    }

    @Test
    fun theStoreIsIsolatedFromTheAppsRealOne() {
        tokens().open(token = 999)
        assertEquals(0L, BreachTokens(context, "halotap.breaches.someoneelse").openToken())
    }
}
