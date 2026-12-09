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
                                sessionCard(session)
                                    .listRowSeparator(.hidden)
                                    .contentShape(Rectangle())
                                    .onTapGesture { selected = session }
                                    .swipeActions(edge: .trailing, allowsFullSwipe: true) {
                                        Button(role: .destructive) {
                                            model.deleteHistory(session)
                                        } label: {
                                            Label("Delete", systemImage: "trash")
                                        }
                                    }
                            }
                        }
                    }
                    .themedList()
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

    /// One session card: header (label + absolute time), logged-progress bar,
    /// and a row of outcome chips in `reportOrder`.
    private func sessionCard(_ session: HistorySession) -> some View {
        let logged = session.items.filter { $0.isLogged }.count
        let total = session.items.count
        let fraction = total > 0 ? Double(logged) / Double(total) : 0
        let chips = outcomeChips(for: session)

        return VStack(alignment: .leading, spacing: 10) {
            HStack {
                VStack(alignment: .leading, spacing: 1) {
                    Text(session.label)
                        .font(.headline)
                    Text(session.timestamp.formatted(date: .abbreviated, time: .shortened))
                        .font(.caption)
                        .foregroundStyle(Theme.secondaryLabel)
                }
                Spacer()
                Text("\(logged)/\(total) logged")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(logged == total ? Theme.success : Theme.accent)
            }

            if total > 0 {
                VStack(alignment: .leading, spacing: 3) {
                    ProgressView(value: fraction)
                        .tint(Theme.accent)
                        .progressViewStyle(.linear)
                        .scaleEffect(x: 1, y: 1.7, anchor: .center)
                    Text("\(Int((fraction * 100).rounded()))% complete")
                        .font(.caption2)
                        .foregroundStyle(Theme.tertiaryLabel)
                }
            }

            if !chips.isEmpty {
                HStack(spacing: 6) {
                    ForEach(Array(chips.enumerated()), id: \.offset) { _, chip in
                        chipView(chip)
                    }
                }
            }

            HStack(spacing: 4) {
                Image(systemName: "chevron.right")
                    .font(.caption)
                    .foregroundStyle(Theme.tertiaryLabel)
                Text("View report")
                    .font(.caption)
                    .foregroundStyle(Theme.tertiaryLabel)
            }
        }
        .padding(.vertical, 4)
        .themedCard()
        .padding(.vertical, 2)
        .animation(Animation.gentleSpring, value: model.history.count)
    }

    /// Outcome counts shown as chips, in fixed report order, only non-zero.
    private func outcomeChips(for session: HistorySession) -> [(status: QueueItem.Status, count: Int)] {
        QueueItem.Status.reportOrder.compactMap { status in
            let count = session.items.filter { $0.status == status }.count
            return count > 0 ? (status, count) : nil
        }
    }

    private func chipView(_ chip: (status: QueueItem.Status, count: Int)) -> some View {
        let color = Theme.color(for: chip.status)
        return HStack(spacing: 4) {
            Image(systemName: chip.status.symbol)
                .font(.caption2)
            Text(chip.status.displayName)
                .font(.caption.weight(.medium))
            Text("\(chip.count)")
                .font(.caption.weight(.bold))
        }
        .foregroundStyle(color)
        .padding(.horizontal, 8)
        .padding(.vertical, 4)
        .background(color.opacity(0.14), in: Capsule())
        .overlay(Capsule().stroke(color.opacity(0.35), lineWidth: 0.5))
    }
}

// MARK: - Status visuals

extension QueueItem.Status {
    /// SF Symbol for chips / breakdown rows.
    var symbol: String {
        switch self {
        case .pending:   return "clock"
        case .answered:  return "checkmark.circle.fill"
        case .noAnswer:  return "xmark.circle"
        case .voicemail: return "record.circle"
        case .callback:  return "arrow.uturn.left.circle"
        case .skipped:   return "forward.end.alt"
        }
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
        let logged = session.items.filter { $0.isLogged }.count
        return NavigationStack {
            List {
                Section {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(session.timestamp.formatted(date: .abbreviated, time: .shortened))
                            .font(.caption)
                            .foregroundStyle(Theme.secondaryLabel)
                        Text("\(session.items.count) contacts · \(logged) logged")
                            .font(.subheadline.weight(.medium))
                    }
                }
                Section("Outcomes") {
                    ForEach(QueueItem.Status.reportOrder) { status in
                        let count = session.items.filter { $0.status == status }.count
                        if count > 0 {
                            HStack(spacing: 10) {
                                Image(systemName: status.symbol)
                                    .font(.body)
                                    .foregroundStyle(Theme.color(for: status))
                                    .frame(width: 22)
                                Text(status.displayName).font(.body)
                                Spacer()
                                Text("\(count)").font(.body.weight(.semibold)).foregroundStyle(.secondary)
                            }
                        }
                    }
                    if session.items.isEmpty {
                        Text("No contacts in this session.")
                            .font(.footnote)
                            .foregroundStyle(Theme.tertiaryLabel)
                    }
                }
                Section {
                    Button("Restore this queue") {
                        restoreTarget = session
                        dismiss()
                    }
                    .themedPrimaryButton()

                    Button("Share report (.txt)") {
                        if let url = writeReport() { reportFile = ReportFile(url: url) }
                    }
                    .themedSecondaryButton()
                }
            }
            .themedList()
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
/// restored history session. The caller picks how to load it:
/// - **Continue** keeps the logged outcomes and notes; the live session opens
///   on the first contact that is still pending.
/// - **Start fresh** resets every contact to pending, for a clean re-run.
private struct ConfirmRestoreSheet: View {
    let session: HistorySession
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss
    @State private var mode: RestoreMode = .continue_

    private enum RestoreMode: String, CaseIterable, Identifiable {
        case continue_ = "continue"
        case fresh = "fresh"
        var id: String { rawValue }
    }

    private var loggedCount: Int { session.items.filter { $0.isLogged }.count }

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

                VStack(alignment: .leading, spacing: 8) {
                    ForEach(RestoreMode.allCases) { m in
                        Button {
                            mode = m
                            Haptics.select()
                        } label: {
                            HStack(spacing: 10) {
                                Image(systemName: mode == m ? "largecircle.fill.circle" : "circle")
                                    .font(.body)
                                    .foregroundStyle(Theme.accent)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(m == .fresh ? "Start fresh" : "Continue")
                                        .font(.subheadline.weight(.semibold))
                                    Text(m == .fresh
                                         ? "Every contact goes back to pending for a clean re-run."
                                         : "Keep the \(loggedCount) logged outcome\(loggedCount == 1 ? "" : "s") and notes; pick up where the session left off.")
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                }
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .tint(Theme.accent)
                    }
                }
                .themedCard()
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
                        model.restoreHistory(session, fresh: mode == .fresh)
                        dismiss()
                    }
                    .buttonStyle(.borderedProminent)
                }
            }
        }
        .presentationDetents([.medium, .large])
    }
}
