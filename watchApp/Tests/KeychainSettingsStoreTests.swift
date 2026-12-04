import XCTest
import SharedLogic
@testable import Halotap

final class KeychainSettingsStoreTests: XCTestCase {

    private var store: KeychainSettingsStore!

    override func setUp() {
        super.setUp()
        store = KeychainSettingsStore()
        store.removeAll()
    }

    override func tearDown() {
        store.removeAll()
        super.tearDown()
    }

    func testSettingsThatWereNeverSavedAreAbsentNotUnreadable() {
        XCTAssertFalse(store.load().unreadable)

        store.saveContacts(contacts: [EmergencyContact(name: "Ada", phoneNumber: "+15550001")])
        XCTAssertFalse(store.load().unreadable)
    }

    func testTheAlertMessageRoundTripsAndClears() {
        XCTAssertNil(store.load().alertMessage, "a fresh store has no custom wording")

        store.saveAlertMessage(message: "This is Dana. Call me before anyone else.")
        XCTAssertEqual(store.load().alertMessage, "This is Dana. Call me before anyone else.")

        store.saveAlertMessage(message: nil)
        XCTAssertNil(store.load().alertMessage)
    }

    func testChangingTheAlertMessageLeavesTheCodesAlone() {
        store.saveSecret(secret: DisarmSecret.companion.ofPin(digits: "4821"))
        store.saveDuressSecret(secret: DisarmSecret.companion.ofPin(digits: "9876"))

        store.saveAlertMessage(message: "Call Dana first")

        let loaded = store.load()
        XCTAssertTrue(loaded.secret?.matches(entry: "4821") == true)
        XCTAssertTrue(loaded.duressSecret?.matches(entry: "9876") == true)
        XCTAssertEqual(loaded.alertMessage, "Call Dana first")
    }

    func testAFreshStoreIsUnconfigured() {
        let settings = store.load()
        XCTAssertNil(settings.secret)
        XCTAssertFalse(settings.isConfigured)
        XCTAssertTrue(settings.contacts.isEmpty)
        XCTAssertNil(settings.http)
    }

    func testTheSecretRoundTrips() throws {
        store.saveSecret(secret: DisarmSecret.companion.ofPin(digits: "4821"))

        // XCTUnwrap, never `!`: a force-unwrap crash kills the whole test run.
        let secret = try XCTUnwrap(store.load().secret)
        XCTAssertTrue(secret.matches(entry: "4821"))
        XCTAssertFalse(secret.matches(entry: "1234"))
    }

    func testTheDuressCodeIsStoredSeparatelyFromTheSecret() throws {
        store.saveSecret(secret: DisarmSecret.companion.ofPin(digits: "4821"))
        store.saveDuressSecret(secret: DisarmSecret.companion.ofPin(digits: "9876"))

        let settings = store.load()
        let secret = try XCTUnwrap(settings.secret)
        let duress = try XCTUnwrap(settings.duressSecret)
        XCTAssertTrue(secret.matches(entry: "4821"))
        XCTAssertTrue(duress.matches(entry: "9876"))
        XCTAssertFalse(duress.matches(entry: "4821"))
    }

    func testChangingTheSecretReportsItWasStoredAndReplacesTheOldOne() throws {
        XCTAssertTrue(store.saveSecret(secret: DisarmSecret.companion.ofPin(digits: "4821")))
        XCTAssertTrue(store.saveSecret(secret: DisarmSecret.companion.ofPin(digits: "1357")))

        let secret = try XCTUnwrap(store.load().secret)
        XCTAssertTrue(secret.matches(entry: "1357"))
        XCTAssertFalse(secret.matches(entry: "4821"))
    }

    func testRemovingADuressCodeThatWasNeverSetReportsSuccess() {
        XCTAssertTrue(store.saveDuressSecret(secret: nil))
        XCTAssertNil(store.load().duressSecret)
    }

    func testClearingTheSecretReturnsTheAppToSetup() {
        store.saveSecret(secret: DisarmSecret.companion.ofPin(digits: "4821"))
        store.saveSecret(secret: nil)
        XCTAssertFalse(store.load().isConfigured)
    }

    func testContactsRoundTripInOrder() throws {
        store.saveContacts(contacts: [
            EmergencyContact(name: "Ada", phoneNumber: "+15550001"),
            EmergencyContact(name: "Grace", phoneNumber: "+15550002"),
        ])

        let contacts = store.load().contacts
        XCTAssertEqual(contacts.map(\.name), ["Ada", "Grace"])
        // Not contacts[1]: an out-of-range subscript also kills the whole test run.
        let second = try XCTUnwrap(contacts.dropFirst().first)
        XCTAssertEqual(second.phoneNumber, "+15550002")
    }

    func testAShorterContactListDoesNotLeaveTheTailBehind() {
        store.saveContacts(contacts: [
            EmergencyContact(name: "Ada", phoneNumber: "+1"),
            EmergencyContact(name: "Grace", phoneNumber: "+2"),
        ])
        store.saveContacts(contacts: [EmergencyContact(name: "Ada", phoneNumber: "+1")])

        XCTAssertEqual(store.load().contacts.map(\.name), ["Ada"])
    }

    func testClearingContactsEmptiesThem() {
        store.saveContacts(contacts: [EmergencyContact(name: "Ada", phoneNumber: "+1")])
        store.saveContacts(contacts: [])
        XCTAssertTrue(store.load().contacts.isEmpty)
    }

    func testTwilioCredentialsRoundTrip() {
        store.saveHttpConfig(config: HttpEscalationConfigTwilio(
            accountSid: "AC123", authToken: "secret-token", fromNumber: "+15559999"
        ))

        let twilio = store.load().http as? HttpEscalationConfigTwilio
        XCTAssertEqual(twilio?.accountSid, "AC123")
        XCTAssertEqual(twilio?.authToken, "secret-token")
    }

    func testSwitchingEndpointKindDoesNotLeaveTheOldOneBehind() {
        store.saveHttpConfig(config: HttpEscalationConfigTwilio(
            accountSid: "AC123", authToken: "t", fromNumber: "+1"
        ))
        store.saveHttpConfig(config: HttpEscalationConfigWebhook(
            url: "https://example.test/hook", headers: [:]
        ))

        XCTAssertTrue(store.load().http is HttpEscalationConfigWebhook)
    }

    /// Planted raw because saveHttpConfig cannot write one: the Kotlin webhook refuses http://.
    func testAnInsecureWebhookIsRefusedOnRead() {
        plantHttpConfig(#"{"kind":"webhook","url":"https://example.test/hook"}"#)
        XCTAssertNotNil(store.load().http, "the planted entry must reach the store, or the next check proves nothing")

        plantHttpConfig(#"{"kind":"webhook","url":"http://example.test/hook"}"#)
        XCTAssertNil(store.load().http)
    }

    private func plantHttpConfig(_ json: String) {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: "com.halotap.app.settings",
            kSecAttrAccount as String: "http",
        ]
        SecItemDelete(query as CFDictionary)
        var item = query
        item[kSecValueData as String] = Data(json.utf8)
        XCTAssertEqual(SecItemAdd(item as CFDictionary, nil), errSecSuccess)
    }

    func testAFreshStoreHasNoAlertOnRecord() {
        XCTAssertNil(store.loadLastAlert())
    }

    func testTheAlertRecordSurvivesANewStoreInstance() throws {
        store.saveLastAlert(record: AlertRecord(
            occurredAtMillis: 1_761_800_000_000,
            reason: .duress,
            detail: "Alert sent via webhook"
        ))

        let recorded = try XCTUnwrap(KeychainSettingsStore().loadLastAlert())
        XCTAssertEqual(recorded.occurredAtMillis, 1_761_800_000_000)
        XCTAssertEqual(recorded.reason, .duress)
        XCTAssertEqual(recorded.detail, "Alert sent via webhook")
    }

    func testChangingOtherSettingsLeavesTheAlertRecordAlone() {
        store.saveLastAlert(record: AlertRecord(
            occurredAtMillis: 1, reason: .deadlinePassed, detail: "x"
        ))
        store.saveSecret(secret: DisarmSecret.companion.ofPin(digits: "4821"))
        store.saveContacts(contacts: [])

        XCTAssertEqual(store.loadLastAlert()?.detail, "x")
    }

    func testSettingsSurviveANewStoreInstance() throws {
        store.saveSecret(secret: DisarmSecret.companion.ofPin(digits: "4821"))
        store.saveContacts(contacts: [EmergencyContact(name: "Ada", phoneNumber: "+1")])

        let fresh = KeychainSettingsStore()
        let secret = try XCTUnwrap(fresh.load().secret)
        XCTAssertTrue(secret.matches(entry: "4821"))
        XCTAssertEqual(fresh.load().contacts.count, 1)
    }
}
