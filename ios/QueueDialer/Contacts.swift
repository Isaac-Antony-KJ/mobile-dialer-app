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

        let keys: [CNKeyDescriptor] = [CNContactPhoneNumbersKey]
        let request = CNContactFetchRequest(keysToFetch: keys)

        try? store.enumerateContacts(with: request) { contact, _ in
            // Collect, dedupe within the person, drop <5-digit phones.
            var phones: [String] = []
            for key in contact.enumeratedValues(forKey: CNContactPhoneNumbersKey) {
                guard let value = key as? CNLabeledValue, let raw = value.value else { continue }
                guard let san = PhoneImporter.sanitize(raw) else { continue }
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
        try? await CNContactStore().requestAccess(for: .contacts) ?? false
    }
}
