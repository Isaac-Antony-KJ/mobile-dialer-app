import SwiftUI
import ContactsUI
import UniformTypeIdentifiers

/// Load a queue from a `.csv` / `.xlsx` file, a manual entry, or the
/// address book. Mirrors the Android import screen: file picker + a manual
/// "add contact" box (name + phone, 7–15 digits) + a contacts list.
struct ImportView: View {
    @EnvironmentObject var model: AppModel
    @State private var showFileImporter = false
    @State private var showContacts = false
    @State private var importError: String?
    @State private var importedCount = 0
    @State private var pastedText = ""

    // Manual entry fields.
    @State private var newName = ""
    @State private var newPhone = ""
    @FocusState private var phoneFocused: Bool

    var body: some View {
        TabRoot {
            List {
                Section {
                    Button {
                        showFileImporter = true
                    } label: {
                        Label("Import from file (.csv / .xlsx)", systemImage: "square.and.arrow.down")
                    }
                    Button {
                        showContacts = true
                    } label: {
                        Label("Import from contacts", systemImage: "contactbook")
                    }
                } header: {
                    Text("Import")
                }

                if let error = importError {
                    Section {
                        Text(error).foregroundStyle(.red)
                    }
                } else if importedCount > 0 {
                    Section {
                        Label("\(importedCount) contact\(importedCount == 1 ? "" : "s") added to the queue",
                              systemImage: "checkmark.circle.fill")
                            .foregroundStyle(.green)
                    }
                }

                Section {
                    TextField("Name", text: $newName)
                        .textInputAutocapitalization(.words)
                    TextField("Phone", text: $newPhone)
                        .keyboardType(.phonePad)
                        .autocorrectionDisabled()
                        .focused($phoneFocused)
                        .onSubmit { addManual() }
                    Button("Add to queue") { addManual() }
                        .disabled(!newPhone.isValidManualPhone)
                } header: {
                    Text("Add a contact manually")
                }

                Section {
                    TextEditor(text: $pastedText)
                        // A fixed height keeps the List's keyboard-avoidance
                        // pass stable: a variable row height inside a List
                        // makes the keyboard jump while typing/pasting.
                        .frame(height: 140)
                        .font(.body.monospaced())
                        .autocorrectionDisabled()
                        .scrollContentBackground(.hidden)
                        .themedCard()
                    Button {
                        addPasted()
                    } label: {
                        Label("Add pasted contacts", systemImage: "paperclip")
                            .frame(maxWidth: .infinity)
                    }
                    .themedPrimaryButton()
                    .disabled(pastedText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                } header: {
                    Text("Paste a list")
                } footer: {
                    Text("One contact per line:  name  number. Lines without a valid phone are skipped.")
                        .font(.footnote)
                        .foregroundStyle(Theme.tertiaryLabel)
                }
            }
            .themedList()
            // Drag down anywhere to dismiss the keyboard without hunting
            // for the return key (the phone pad has none).
            .scrollDismissesKeyboard(.interactively)
            .navigationTitle("Import")
            .fileImporter(isPresented: $showFileImporter, allowedContentTypes: [.commaSeparatedText, .spreadsheet, .zip]) { result in
                handleFile(result)
            }
            .fullScreenCover(isPresented: $showContacts) {
                ContactsImporter(showContacts: $showContacts, importedCount: $importedCount)
            }
        }
    }

    private func handleFile(_ result: Result<URL, Error>) {
        switch result {
        case .success(let url):
            let parsed = PhoneImporter.importFile(at: url)
            if let error = parsed.error {
                importError = error
                Haptics.error()
            } else if parsed.items.isEmpty {
                importError = "No valid contacts found in that file."
            } else {
                model.start(queue: parsed.items)
                importedCount = parsed.items.count
                importError = nil
                Haptics.outcome()
            }
        case .failure(let error):
            importError = "Could not open file: \(error.localizedDescription)"
            Haptics.error()
        }
    }

    private func addPasted() {
        let items = PhoneImporter.parsePasted(pastedText)
        if items.isEmpty {
            importError = "No valid contacts found in the pasted text — each line needs a phone number (7–15 digits)."
            Haptics.error()
            return
        }
        model.queue.append(contentsOf: items)
        if model.phase == .idle { model.start(queue: model.queue) }
        pastedText = ""
        importedCount = items.count
        importError = nil
        Haptics.outcome()
    }

    private func addManual() {
        let name = newName.trimmingCharacters(in: .whitespaces)
        let phone = newPhone
        guard phone.isValidManualPhone else { return }
        model.queue.append(QueueItem(name: name.isEmpty ? "Unknown" : name, phone: phone))
        if model.phase == .idle { model.start(queue: model.queue) }
        newName = ""; newPhone = ""; phoneFocused = false
        Haptics.outcome()
    }
}

/// Validate a manually-entered phone (7–15 digits, optional leading +).
extension String {
    var isValidManualPhone: Bool {
        let digits = filter(\.isNumber)
        guard digits.count >= 7 && digits.count <= 15 else { return false }
        // Only allow digits and a single leading +.
        let cleaned = hasPrefix("+") ? String(dropFirst()) : self
        return cleaned.allSatisfy { $0.isNumber }
    }
}

/// Wrap a `CNContactPickerViewController` so a contact (and one of its
/// phones) can be picked and added to the queue.
struct ContactsImporter: UIViewControllerRepresentable {
    @EnvironmentObject var model: AppModel
    @Binding var showContacts: Bool
    @Binding var importedCount: Int

    func makeUIViewController(context: Context) -> CNContactPickerViewController {
        let picker = CNContactPickerViewController()
        picker.delegate = context.coordinator
        return picker
    }
    func updateUIViewController(_ vc: CNContactPickerViewController, context: Context) {}
    func makeCoordinator() -> Coordinator { Coordinator(self) }

    final class Coordinator: NSObject, CNContactPickerDelegate {
        let parent: ContactsImporter
        init(_ parent: ContactsImporter) { self.parent = parent }

        func contactPicker(_ picker: CNContactPickerViewController, didSelect contacts: [CNContact]) {
            Task { @MainActor in
                guard let contact = contacts.first else {
                    parent.showContacts = false; return
                }
                var phones: [String] = []
                for labeled in contact.phoneNumbers {
                    // `phoneNumbers` is `[CNLabeledValue<CNPhoneNumber>]`,
                    // so `.value.stringValue` is the number directly.
                    let number = labeled.value.stringValue
                    if let san = PhoneImporter.sanitize(number), san.filter(\.isNumber).count >= 5 {
                        phones.append(san)
                    }
                }
                // A contact with no usable number is skipped (matches Android's
                // Contact model, which always carries a phone).
                if !phones.isEmpty {
                    // `displayName` is unavailable in the Xcode 26 SDK — the
                    // picker returns fully-populated contacts, so build the
                    // name from the given/family name fields.
                    let name = [contact.givenName, contact.familyName]
                        .filter { !$0.isEmpty }
                        .joined(separator: " ")
                    let personName = name.isEmpty ? "Unknown" : name
                    for p in phones { parent.model.queue.append(QueueItem(name: personName, phone: p)) }
                    if parent.model.phase == .idle { parent.model.start(queue: parent.model.queue) }
                    parent.importedCount = phones.count
                }
                parent.showContacts = false
            }
        }
        func contactPickerDidCancel(_ picker: CNContactPickerViewController) {
            parent.showContacts = false
        }
    }
}
