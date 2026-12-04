package com.halotap.app.escalation

import com.halotap.app.BreachReason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val ada = EmergencyContact(name = "Ada", phoneNumber = "+15550001")
private val grace = EmergencyContact(name = "Grace", phoneNumber = "+15550002")

private fun breach(
    settingsUnreadable: Boolean = false,
    contacts: List<EmergencyContact> = listOf(ada, grace),
) =
    BreachContext(
        reason = BreachReason.DEADLINE_PASSED,
        occurredAtMillis = 1_700_000_000_000,
        contacts = contacts,
        message = "Halotap alert",
        settingsUnreadable = settingsUnreadable,
    )

/** Answers each run with the next outcome, and records who it was asked to reach. */
private class ScriptedChannel(
    override val id: String,
    vararg outcomes: EscalationOutcome,
) : EscalationChannel {
    private val script = outcomes.toMutableList()
    val askedToReach = mutableListOf<List<String>>()

    override suspend fun escalate(context: BreachContext): EscalationOutcome {
        askedToReach += context.contacts.map { it.phoneNumber }
        return script.removeAt(0)
    }
}

/** Fails for the numbers in [failing] and succeeds for everyone else. */
private class PerNumberPoster(private val failing: Set<String>) : HttpPoster {
    override suspend fun post(url: String, headers: Map<String, String>, body: String): HttpPostResult {
        val to = body.split("&").first { it.startsWith("To=") }
        val failed = failing.any { formEncode(it) == to.removePrefix("To=") }
        return if (failed) HttpPostResult.Response(400, "bad number") else HttpPostResult.Response(201, "")
    }
}

class EscalationProgressTest {

    private suspend fun Escalator.runTwice(context: BreachContext = breach()): List<EscalationAttempt> {
        val first = escalate(context)
        return escalate(context, EscalationProgress().after(first))
    }

    @Test
    fun aChannelThatFinishedIsNotRunAgainAndKeepsItsOutcome() = runTest {
        val sms = ScriptedChannel("sms", EscalationOutcome.Sent)
        val http = ScriptedChannel("http", EscalationOutcome.Failed("timeout"), EscalationOutcome.Sent)

        val retry = Escalator(listOf(sms, http)).runTwice()

        assertEquals(1, sms.askedToReach.size)
        assertEquals(2, http.askedToReach.size)
        assertEquals(
            listOf(EscalationOutcome.Sent, EscalationOutcome.Sent),
            retry.map { it.outcome },
        )
    }

    @Test
    fun aRetrySendsOnlyToTheContactsNotYetReached() = runTest {
        val sms = ScriptedChannel(
            "sms",
            EscalationOutcome.Partial(setOf(ada.phoneNumber), "Grace: no service"),
            EscalationOutcome.Sent,
        )

        val retry = Escalator(listOf(sms)).runTwice()

        assertEquals(listOf(grace.phoneNumber), sms.askedToReach[1])
        assertEquals(EscalationOutcome.Sent, retry.single().outcome)
    }

    @Test
    fun aRetryThatFailsAgainStillCountsWhoWasReachedBefore() = runTest {
        val sms = ScriptedChannel(
            "sms",
            EscalationOutcome.Partial(setOf(ada.phoneNumber), "Grace: no service"),
            EscalationOutcome.Failed("Grace: no service"),
        )

        val outcome = Escalator(listOf(sms)).runTwice().single().outcome

        assertIs<EscalationOutcome.Partial>(outcome)
        assertEquals(setOf(ada.phoneNumber), outcome.reached)
    }

    @Test
    fun aRetryWhoseRestAreUnconfirmedIsNotReportedAsSent() = runTest {
        val unconfirmed = EscalationOutcome.Unconfirmed("handed to the radio")
        val sms = ScriptedChannel(
            "sms",
            EscalationOutcome.Partial(setOf(ada.phoneNumber), "Grace: no service"),
            unconfirmed,
        )

        val retry = Escalator(listOf(sms)).runTwice()

        assertEquals(unconfirmed, retry.single().outcome)
        assertEquals(EscalationVerdict.DONE, EscalationVerdicts.verdictFor(retry, runAttemptCount = 1))
    }

    @Test
    fun nothingConfiguredIsAFailureWhenTheSettingsCouldNotBeRead() = runTest {
        val sms = ScriptedChannel("sms", EscalationOutcome.NotConfigured)

        val outcome = Escalator(listOf(sms)).escalate(breach(settingsUnreadable = true)).single().outcome

        assertEquals(EscalationOutcome.Failed(EscalationOutcome.UNREADABLE_SETTINGS), outcome)
    }

    @Test
    fun nothingConfiguredIsNotAFailureWhenTheSettingsWereRead() = runTest {
        val sms = ScriptedChannel("sms", EscalationOutcome.NotConfigured)

        val outcome = Escalator(listOf(sms)).escalate(breach(contacts = emptyList())).single().outcome

        assertEquals(EscalationOutcome.NotConfigured, outcome)
    }

    @Test
    fun twilioReportsWhoItReachedWhenOnlySomeNumbersFail() = runTest {
        val channel = HttpEscalationChannel(
            PerNumberPoster(failing = setOf(grace.phoneNumber)),
            HttpEscalationConfig.Twilio("AC123", "secret", "+15559999"),
        )

        val outcome = channel.escalate(breach())

        assertIs<EscalationOutcome.Partial>(outcome)
        assertEquals(setOf(ada.phoneNumber), outcome.reached)
        assertTrue("Grace" in outcome.reason)
    }

    @Test
    fun progressSurvivesBeingSavedAndLoaded() {
        val progress = EscalationProgress().after(
            listOf(
                EscalationAttempt("http", EscalationOutcome.Sent),
                EscalationAttempt("phone", EscalationOutcome.Unconfirmed("handed to the phone to text")),
                EscalationAttempt("call", EscalationOutcome.NotConfigured),
                EscalationAttempt(
                    "sms",
                    EscalationOutcome.Partial(setOf("+1 (555) 000-0001", "+15550002"), "x"),
                ),
            ),
        )

        assertEquals(progress, EscalationProgress.decode(progress.encode()))
    }

    @Test
    fun aDamagedEntryDecodesAsNothingDoneSoItIsSentAgain() {
        val decoded = EscalationProgress.decode("done\tsms\nreached\nnonsense")

        assertNull(decoded.finished("sms"))
        assertEquals(emptySet(), decoded.reached("sms"))
    }

    @Test
    fun progressSavedWhenSentWasCalledDeliveredStillReadsAsSent() {
        val decoded = EscalationProgress.decode("done\tsms\tdelivered")

        assertEquals(EscalationOutcome.Sent, decoded.finished("sms"))
    }

    @Test
    fun anotherBreachsProgressIsNotLoaded() {
        val store = InMemoryEscalationProgressStore()
        val sent = listOf(EscalationAttempt("sms", EscalationOutcome.Sent))
        store.saveProgress(token = 1, EscalationProgress().after(sent))

        assertEquals(EscalationProgress(), store.loadProgress(token = 2))
    }
}
