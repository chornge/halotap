import Foundation
import os
import Security
import SharedLogic

/// Settings in the Keychain. Also compiled into the iPhone app, which stores only the alert
/// channel here.
///
/// `AfterFirstUnlock`, not `WhenUnlocked`: the watch is locked on the wrist and the disarm check
/// must still work. `ThisDeviceOnly` keeps secrets out of backups and restores to new hardware.
final class KeychainSettingsStore: NSObject, SettingsStore {

    private let service = "com.halotap.app.settings"

    /// Every account this store writes; `removeAll` walks `allCases`.
    private enum Key: String, CaseIterable {
        case secret
        case duress
        case contacts
        case http
        case lastAlert = "alert.last"
        case alertMessage = "alert.message"
    }

    func load() -> HalotapSettings {
        var unreadable = false
        func value(_ key: Key) -> String? {
            switch read(key) {
            case .found(let value): return value
            case .absent: return nil
            case .unreadable:
                unreadable = true
                return nil
            }
        }

        let secret = value(Key.secret).map { DisarmSecret.companion.ofEncoded(encoded: $0) }
        let duressSecret = value(Key.duress).map { DisarmSecret.companion.ofEncoded(encoded: $0) }
        let contacts = self.contacts(from: value(Key.contacts))
        let http = self.http(from: value(Key.http))
        let alertMessage = value(Key.alertMessage)
        return HalotapSettings(
            secret: secret,
            duressSecret: duressSecret,
            contacts: contacts,
            http: http,
            alertMessage: alertMessage,
            maxAttempts: StandbySession.companion.DEFAULT_MAX_ATTEMPTS,
            graceMillis: StandbySession.companion.DEFAULT_GRACE_MILLIS,
            unreadable: unreadable
        )
    }

    @discardableResult
    func saveSecret(secret: DisarmSecret?) -> Bool {
        write(Key.secret, secret?.encoded)
    }

    @discardableResult
    func saveDuressSecret(secret: DisarmSecret?) -> Bool {
        write(Key.duress, secret?.encoded)
    }

    /// One JSON array, not indexed keys, so a shorter list cannot leave a removed contact behind.
    func saveContacts(contacts: [EmergencyContact]) {
        guard !contacts.isEmpty else {
            write(Key.contacts, nil)
            return
        }
        let rows = contacts.map { ["name": $0.name, "phone": $0.phoneNumber] }
        write(Key.contacts, json(from: rows))
    }

    func saveAlertMessage(message: String?) {
        write(Key.alertMessage, message)
    }

    func saveHttpConfig(config: HttpEscalationConfig?) {
        switch config {
        case let webhook as HttpEscalationConfigWebhook:
            write(Key.http, json(from: ["kind": "webhook", "url": webhook.url]))
        case let twilio as HttpEscalationConfigTwilio:
            write(Key.http, json(from: [
                "kind": "twilio",
                "sid": twilio.accountSid,
                "token": twilio.authToken,
                "from": twilio.fromNumber,
            ]))
        default:
            write(Key.http, nil)
        }
    }

    /// Deliberately has no clear, so whoever takes the watch cannot erase the sign that an
    /// alert went out.
    func loadLastAlert() -> AlertRecord? {
        guard case .found(let raw) = read(Key.lastAlert) else { return nil }
        return AlertRecords.shared.decode(raw: raw)
    }

    func saveLastAlert(record: AlertRecord) {
        write(Key.lastAlert, AlertRecords.shared.encode(record: record))
    }

    private func contacts(from raw: String?) -> [EmergencyContact] {
        guard let raw, let rows = decode(raw) as? [[String: String]] else { return [] }

        return rows.compactMap { row in
            guard let name = row["name"], let phone = row["phone"],
                  !name.isEmpty, !phone.isEmpty else { return nil }
            return EmergencyContact(name: name, phoneNumber: phone)
        }
    }

    private func http(from raw: String?) -> HttpEscalationConfig? {
        guard let raw, let fields = decode(raw) as? [String: String] else { return nil }

        switch fields["kind"] {
        case "webhook":
            guard let url = fields["url"], url.hasPrefix("https://") else { return nil }
            return HttpEscalationConfigWebhook(url: url, headers: [:])
        case "twilio":
            guard let sid = fields["sid"], let token = fields["token"],
                  let from = fields["from"] else { return nil }
            return HttpEscalationConfigTwilio(accountSid: sid, authToken: token, fromNumber: from)
        default:
            return nil
        }
    }

    private func json(from value: Any) -> String? {
        guard let data = try? JSONSerialization.data(withJSONObject: value) else { return nil }
        return String(data: data, encoding: .utf8)
    }

    private func decode(_ raw: String) -> Any? {
        guard let data = raw.data(using: .utf8) else { return nil }
        return try? JSONSerialization.jsonObject(with: data)
    }

    private func baseQuery(_ key: Key) -> [String: Any] {
        [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: key.rawValue,
        ]
    }

    /// Updated in place rather than deleted and added again, so a failed save keeps the old value.
    @discardableResult
    private func write(_ key: Key, _ value: String?) -> Bool {
        let status: OSStatus
        if let value {
            let data = Data(value.utf8)
            let updated = SecItemUpdate(
                baseQuery(key) as CFDictionary,
                [kSecValueData as String: data] as CFDictionary
            )
            if updated == errSecItemNotFound {
                var item = baseQuery(key)
                item[kSecValueData as String] = data
                item[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
                status = SecItemAdd(item as CFDictionary, nil)
            } else {
                status = updated
            }
        } else {
            let deleted = SecItemDelete(baseQuery(key) as CFDictionary)
            status = deleted == errSecItemNotFound ? errSecSuccess : deleted
        }

        if status != errSecSuccess {
            Logger(subsystem: "com.halotap.app", category: "keychain")
                .error("could not store \(key.rawValue, privacy: .public): OSStatus \(status)")
        }
        return status == errSecSuccess
    }

    private enum Read {
        case found(String)
        case absent
        /// Stored, perhaps, but the Keychain would not hand it over.
        case unreadable
    }

    private func read(_ key: Key) -> Read {
        var query = baseQuery(key)
        query[kSecReturnData as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitOne

        var result: CFTypeRef?
        let status = SecItemCopyMatching(query as CFDictionary, &result)
        guard status != errSecItemNotFound else { return .absent }
        guard status == errSecSuccess,
              let data = result as? Data,
              let value = String(data: data, encoding: .utf8) else { return .unreadable }
        return value.isEmpty ? .absent : .found(value)
    }

    /// Test-only: it also erases the alert record, which the app itself must never clear.
    func removeAll() {
        Key.allCases.forEach { write($0, nil) }
    }
}
