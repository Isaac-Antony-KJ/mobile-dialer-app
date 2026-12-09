import SwiftUI
import Foundation

/// The full queue as a `.insetGrouped` `List`. Tapping a row jumps the cursor
/// to that contact (the Android "click a row to dial" behaviour). Logged and
/// skipped items get a strikethrough, exactly like the Android `QueueAdapter`.
struct QueueView: View {
    @EnvironmentObject var model: AppModel
    @State private var textReport: ReportFile?
    @State private var csvReport: ReportFile?
    @State private var search = ""
    @State private var editing: QueueItem?

    var body: some View {
        TabRoot {
            Group {
                if model.queue.isEmpty {
                    ContentUnavailableView("Queue is empty",
                                           systemImage: "list.bullet",
                                           description: Text("Nothing here yet. Import a list or add contacts to build the queue."))
                } else {
                    List {
                        Section {
                            ForEach(filtered, id: \.item.id) { index, item in
                                row(index: index, item: item)
                                    .contextMenu {
                                        Button("Edit", systemImage: "pencil") { editing = item }
                                        Button("Delete", systemImage: "trash", role: .destructive) {
                                            model.deleteQueueItem(id: item.id)
                                        }
                                    }
                                    .swipeActions(edge: .trailing, allowsFullSwipe: false) {
                                        Button { editing = item } label: {
                                            Label("Edit", systemImage: "pencil")
                                        }
                                        .tint(Theme.accent)
                                        Button { model.deleteQueueItem(id: item.id) } label: {
                                            Label("Delete", systemImage: "trash")
                                        }
                                        .tint(Theme.error)
                                    }
                            }
                            // Index-based actions are only offered when the
                            // rows are the whole queue; a filter means the
                            // row positions are no longer real indices.
                            .onMove { from, to in
                                if !isFiltered { model.moveQueueItems(fromOffsets: from, toDestination: to) }
                            }
                            .onDelete { offsets in
                                if !isFiltered { model.deleteQueueItems(at: offsets) }
                            }
                        }
                    }
                    .themedList()
                    .searchable(text: $search, prompt: "Filter by name or number")
                    .animation(Animation.standardEase, value: search)
                }
            }
            .navigationTitle("Queue (\(model.queue.count))")
            .toolbar {
                if !model.queue.isEmpty {
                    if !isFiltered {
                        ToolbarItem(placement: .topBarLeading) {
                            EditButton()
                        }
                    }
                    ToolbarItem(placement: .navigationBarTrailing) {
                        Menu {
                            Button("Export report (.txt)", systemImage: "doc.text") {
                                if let url = writeReport(.text) { textReport = ReportFile(url: url) }
                            }
                            Button("Export report (.csv)", systemImage: "tablecells") {
                                if let url = writeReport(.csv) { csvReport = ReportFile(url: url) }
                            }
                            if !model.undoStack.isEmpty {
                                Button("Undo last log", systemImage: "arrow.uturn.backward") { model.undo() }
                            }
                        } label: {
                            Image(systemName: "ellipsis.circle")
                        }
                    }
                }
            }
            .sheet(item: $textReport) { file in ShareView(url: file.url, title: "Session report (txt)") }
            .sheet(item: $csvReport) { file in ShareView(url: file.url, title: "Session report (csv)") }
            .sheet(item: $editing) { item in EditContactSheet(item: item) }
        }
    }

    /// The queue filtered by the search text (name or phone), keeping the
    /// original indices so row taps still move the real cursor. Empty search
    /// returns the whole queue — the filter is safe and purely cosmetic.
    private var filtered: [(index: Int, item: QueueItem)] {
        let q = search.lowercased().trimmingCharacters(in: .whitespaces)
        guard !q.isEmpty else {
            return model.queue.enumerated().map { index, item in (index: index, item: item) }
        }
        return model.queue.enumerated().compactMap { index, item in
            let hay = (item.name.lowercased() + " " + item.phone.lowercased())
            return hay.contains(q) ? (index: index, item: item) : nil
        }
    }

    /// Row positions only equal real queue indices when no filter is active.
    private var isFiltered: Bool {
        !search.trimmingCharacters(in: .whitespaces).isEmpty
    }

    private func row(index: Int, item: QueueItem) -> some View {
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 6) {
                    Text(item.name.isEmpty ? "Unknown" : item.name)
                        .font(.body)
                        .strikethrough(item.isDone, color: .secondary)
                    if index == model.currentIndex && !item.isDone {
                        Image(systemName: "smallcircle.filled.circle")
                            .foregroundStyle(.tint)
                            .font(.caption2)
                    }
                }
                Text(item.phone)
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .strikethrough(item.isDone, color: .secondary)
                if !item.note.isEmpty {
                    Text(item.note)
                        .font(.caption2)
                        .foregroundStyle(.tertiary)
                }
            }
            Spacer()
            statusBadge(item.status)
        }
        .contentShape(Rectangle())
        .onTapGesture { model.moveCursor(to: index) }
    }

    private func statusBadge(_ status: QueueItem.Status) -> some View {
        let color = Theme.color(for: status)
        return Text(status.displayName)
            .font(.caption2.weight(.medium))
            .padding(.horizontal, 8)
            .padding(.vertical, 3)
            .foregroundStyle(color)
            .background(color.opacity(0.15), in: Capsule())
    }

    // MARK: - Report export

    private enum ReportFormat { case text, csv }

    /// Write the report to a fresh temp file and return its URL so the native
    /// share sheet can attach it.
    private func writeReport(_ fmt: ReportFormat) -> URL? {
        let text = fmt == .text
            ? Report.textReport(for: model.queue, elapsed: Int(model.elapsed))
            : Report.csvReport(for: model.queue, elapsed: Int(model.elapsed))
        let ext = fmt == .text ? "txt" : "csv"
        let url = FileManager.default.temporaryDirectory
            .appendingPathComponent("call-session-report.\(ext)")
        guard (try? text.write(to: url, atomically: true, encoding: .utf8)) != nil else { return nil }
        return url
    }
}

/// Edit one queue contact in place: name, phone, outcome, note. Outcome or
/// note changes are undoable (the model pushes the previous value first);
/// name/phone are plain text edits.
private struct EditContactSheet: View {
    let item: QueueItem
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss
    @State private var name: String
    @State private var phone: String
    @State private var status: QueueItem.Status
    @State private var note: String

    init(item: QueueItem) {
        self.item = item
        _name = State(initialValue: item.name)
        _phone = State(initialValue: item.phone)
        _status = State(initialValue: item.status)
        _note = State(initialValue: item.note)
    }

    var body: some View {
        NavigationStack {
            Form {
                Section("Contact") {
                    TextField("Name", text: $name)
                        .textInputAutocapitalization(.words)
                    TextField("Phone", text: $phone)
                        .keyboardType(.phonePad)
                        .autocorrectionDisabled()
                }
                Section("Outcome") {
                    Picker("Status", selection: $status) {
                        ForEach(QueueItem.Status.allCases) { s in
                            Label(s.displayName, systemImage: s.symbol).tag(s)
                        }
                    }
                    TextField("Note (optional)", text: $note)
                }
            }
            .navigationTitle("Edit contact")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        model.editQueueItem(
                            id: item.id,
                            name: name.trimmingCharacters(in: .whitespaces),
                            phone: phone.trimmingCharacters(in: .whitespaces),
                            status: status,
                            note: note.trimmingCharacters(in: .whitespaces)
                        )
                        dismiss()
                    }
                }
            }
        }
        .presentationDetents([.medium, .large])
    }
}

/// `.sheet(item:)` requires an `Identifiable` item; `URL` isn't, so we wrap it.
struct ReportFile: Identifiable {
    let url: URL
    var id: URL { url }
}

/// A small wrapper that surfaces a file via the native share sheet. The host
/// `.sheet` is dismissible by swipe-down, so no explicit dismissal is wired.
struct ShareView: UIViewControllerRepresentable {
    let url: URL
    let title: String

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: [url], applicationActivities: nil)
    }
    func updateUIViewController(_ vc: UIActivityViewController, context: Context) {}
}
