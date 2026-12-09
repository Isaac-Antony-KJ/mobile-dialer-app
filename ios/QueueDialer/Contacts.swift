import Contacts

/// Reads phone numbers from the device's address book via `CNContactStore`,
/// the iOS equivalent of Android's `ContactPicker` (`ContactsContract` phone
/// query, 100-per-page). Numbers are deduped and normalized exactly like the
/// file importer.
enum ContactReader {

    struct Person {
        let name: String
        let phones: [String]
    }

    /// All contacts that have at least one valid phone, grouped by display
    /// name. Returns empty when contacts authorization has not been granted.
    static func contacts() -> [Person] {
        guard CNContactStore.authorizationStatus(for: .contacts) == .authorized else { return [] }

        let store = CNContactStore()
        var result: [Person] = []
        var seen = Set<String>()

        // Explicit fetch keys — the keyless `CNContactFetchRequest()` is
        // `NS_UNAVAILABLE` in the Xcode 26 SDK, so request exactly the fields
        // we read.
        let request = CNContactFetchRequest(keysToFetch: [
            CNKeyDescriptor(for: CNContactProperty.names),
            CNKeyDescriptor(for: CNContactProperty.phoneNumbers)
        ])

        try? store.enumerateContacts(with: request) { contact, _ in
            // Collect, dedupe within the person, drop <5-digit phones.
            var phones: [String] = []
            for labeled in contact.phoneNumbers {
                // `phoneNumbers` is `[CNLabeledValue<CNPhoneNumber>]`, so
                // `.value` is a `CNPhoneNumber` whose `stringValue` is the
                // canonical number (no `Any` cast involved).
                let number = labeled.value.stringValue
                guard let san = PhoneImporter.sanitize(number) else { continue }
                if san.filter(\.isNumber).count >= 5, !phones.contains(san) {
                    phones.append(san)
                }
            }
            guard !phones.isEmpty else { return }

            let name = contact.displayName.isEmpty ? "Unknown" : contact.displayName
            // Drop phones already seen elsewhere in the book.
            result.append(Person(name: name, phones: phones.filter { seen.insert($0).inserted }))
        }
        return result
    }

    /// Request `.readOnly` access; returns whether it was granted.
    static func requestAccess() async -> Bool {
        let granted = try? await CNContactStore().requestAccess(for: .contacts)
        return granted ?? false
    }
}
