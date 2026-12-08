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

        // No keysToFetch: the key constants import as `String`, and a literal
        // array of them can't satisfy the `[CNKeyDescriptor]` parameter. A
        // keyless fetch also keeps `displayName` populated for grouping.
        let request = CNContactFetchRequest()

        try? store.enumerateContacts(with: request) { contact, _ in
            // Collect, dedupe within the person, drop <5-digit phones.
            var phones: [String] = []
            for phone in contact.structuredPhones {
                guard let san = PhoneImporter.sanitize(phone.value) else { continue }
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
