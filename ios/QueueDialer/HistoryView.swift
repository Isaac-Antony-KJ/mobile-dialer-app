import SwiftUI
import Foundation

/// Completed sessions, newest first. Mirrors Android's `HistoryStore` screen:
/// restore a past session's queue, re-read its report, or delete it.
struct HistoryView: View {
    @EnvironmentObject var model: AppModel
    @State private var selected: HistorySession?
    @State private var restoreTarget: HistorySession?

    var body: some View {
        TabRoot {
            Group {
                if model.history.isEmpty {
                    ContentUnavailableView("No history yet",
                                           systemImage: "clock",
                                           description: Text("Finish a call session and it will appear here for later reference."))
                } else {
                    List {
                        Section {
                            ForEach(model.history) { session in
                                sessionRow(session)
                            }
                            .onDelete { model.deleteHistory(at: $0) }
                        }
                    }
                    .listStyle(.insetGrouped)
                }
            }
            .navigationTitle("History")
            .sheet(item: $selected) { session in
                HistoryDetailSheet(session: session, restoreTarget: $restoreTarget)
            }
            .sheet(item: $restoreTarget) { session in
                ConfirmRestoreSheet(session: session)
            }
        }
    }

    private func sessionRow(_ session: HistorySession) -> some View {
        let logged = session.items.filter { $0.isLogged }.count
        return HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text(session.label)
                    .font(.body.weight(.medium))
                Text("\(logged)/\(session.items.count) logged · \(session.timestamp, style: .relative)")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            Spacer()
            Image(systemName: "chevron.right")
                .font(.caption)
                .foregroundStyle(.tertiary)
        }
        .contentShape(Rectangle())
        .onTapGesture { selected = session }
    }
}

/// Detail view for one past session: outcome breakdown, a restore action and
/// a report export.
private struct HistoryDetailSheet: View {
    let session: HistorySession
    @Binding var restoreTarget: HistorySession?
    @State private var reportFile: ReportFile?
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                Section("Outcomes") {
                    ForEach(QueueItem.Status.reportOrder) { status in
                        let count = session.items.filter { $0.status == status }.count
                        if count > 0 {
                            HStack {
                                Text(status.displayName).font(.body)
                                Spacer()
                                Text("\(count)").font(.body).foregroundStyle(.secondary)
                            }
                        }
                    }
                }
                Section {
                    Button("Restore this queue") {
                        restoreTarget = session
                        dismiss()
                    }
                    .disabled(session.items.isEmpty)

                    Button("Share report (.txt)") {
                        if let url = writeReport() { reportFile = ReportFile(url: url) }
                    }
                }
            }
            .navigationTitle("Session report")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Done") { dismiss() }
                }
            }
            .sheet(item: $reportFile) { file in
                ShareView(url: file.url, title: "Session report")
            }
        }
        .presentationDetents([.medium, .large])
    }

    private func writeReport() -> URL? {
        let text = Report.textReport(for: session.items, elapsed: 0)
        let url = FileManager.default.temporaryDirectory
            .appendingPathComponent("session-\(session.id)-report.txt")
        guard (try? text.write(to: url, atomically: true, encoding: .utf8)) != nil else { return nil }
        return url
    }
}

/// A confirmation sheet shown before overwriting the live queue with a
/// restored history session.
private struct ConfirmRestoreSheet: View {
    let session: HistorySession
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            VStack(spacing: 16) {
                Text("Restore “\(session.label)”?")
                    .font(.headline)
                    .multilineTextAlignment(.center)
                Text("\(session.items.count) contacts will load into the live queue, replacing the current one.")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
            }
            .padding()
            .navigationTitle("Restore")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Restore") {
                        model.restoreHistory(session)
                        dismiss()
                    }
                    .buttonStyle(.borderedProminent)
                }
            }
        }
        .presentationDetents([.medium])
    }
}
