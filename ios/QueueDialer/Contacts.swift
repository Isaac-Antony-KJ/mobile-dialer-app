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
        // we read. The global key constants are the concrete `CNKeyDescriptor`
        // instances (the type is now a protocol, so it can't be instantiated
        // directly and `CNContactProperty` has no static members).
        let request = CNContactFetchRequest(keysToFetch: [
            CNContactGivenNameKey as CNKeyDescriptor,
            CNContactFamilyNameKey as CNKeyDescriptor,
            CNContactPhoneNumbersKey as CNKeyDescriptor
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

            // `displayName` is unavailable in the Xcode 26 SDK — assemble it
            // from the given/family name keys we requested above.
            let name = [contact.givenName, contact.familyName]
                .filter { !$0.isEmpty }
                .joined(separator: " ")
            let personName = name.isEmpty ? "Unknown" : name
            // Drop phones already seen elsewhere in the book.
            result.append(Person(name: personName, phones: phones.filter { seen.insert($0).inserted }))
        }
        return result
    }

    /// Request `.readOnly` access; returns whether it was granted.
    static func requestAccess() async -> Bool {
        let granted = try? await CNContactStore().requestAccess(for: .contacts)
        return granted ?? false
    }
}
