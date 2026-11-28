import Contacts
import SharedLogic

/// Reads the watch's own address book: watchOS has no `ContactsUI`, but `CNContactStore` works.
enum ContactsAccess {

    enum Result {
        case allowed([EmergencyContact])
        /// Access granted, but nothing to show: contacts sync from a paired iPhone.
        case empty
        case denied
        case failed(String)
    }

    /// Current authorisation, without prompting.
    static func status() -> CNAuthorizationStatus {
        CNContactStore.authorizationStatus(for: .contacts)
    }

    static func load() async -> Result {
        let store = CNContactStore()

        if status() == .notDetermined {
            let granted: Bool = await withCheckedContinuation { continuation in
                store.requestAccess(for: .contacts) { granted, _ in
                    continuation.resume(returning: granted)
                }
            }
            guard granted else { return .denied }
        } else if status() != .authorized {
            return .denied
        }

        let keys: [CNKeyDescriptor] = [
            CNContactGivenNameKey as CNKeyDescriptor,
            CNContactFamilyNameKey as CNKeyDescriptor,
            CNContactPhoneNumbersKey as CNKeyDescriptor,
        ]

        var found: [EmergencyContact] = []
        do {
            try store.enumerateContacts(with: CNContactFetchRequest(keysToFetch: keys)) { contact, _ in
                if let usable = emergencyContact(from: contact) { found.append(usable) }
            }
        } catch {
            return .failed(error.localizedDescription)
        }

        return found.isEmpty ? .empty : .allowed(found.sorted { $0.name < $1.name })
    }

    /// Nil for an unusable entry rather than throwing, so one odd entry cannot cost the whole list.
    static func emergencyContact(from contact: CNContact) -> EmergencyContact? {
        guard let number = contact.phoneNumbers.first?.value.stringValue else { return nil }

        // Address books hold spaces, dashes and parentheses; SMS and tel: want neither.
        let digits = number.filter { $0.isNumber || $0 == "+" }
        guard !digits.isEmpty else { return nil }

        let name = [contact.givenName, contact.familyName]
            .filter { !$0.isEmpty }
            .joined(separator: " ")
        return EmergencyContact(name: name.isEmpty ? digits : name, phoneNumber: digits)
    }
}
