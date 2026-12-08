import SwiftUI
import Combine

/// Single source of truth for the running dialing session and the side
/// collections (groups, history). Owned by the app and passed into views via
/// the environment. All the dialing / queue-advance / outcome logic that
/// lived in `MainActivity` (2317 lines) is consolidated here.
@MainActor
final class AppModel: ObservableObject {
    private let store = Store.shared

    // MARK: Live session

    @Published var queue: [QueueItem] = []
    @Published var currentIndex: Int = 0
    @Published var phase: Phase = .idle
    @Published var elapsed: TimeInterval = 0
    @Published var undoStack: [LiveSession.HistoryRow] = []
    @Published var isRunning: Bool = false

    // MARK: Side collections

    @Published var groups: [SavedGroup] = []
    @Published var history: [HistorySession] = []

    private var timer: Timer?
    private let launch = Date()

    init() {
        groups = store.loadGroups()
        history = store.loadHistory()
    }

    // MARK: - Resume / start

    /// A session can be resumed across cold starts. Returns the pending
    /// resume (so the UI can ask Face ID) or nil.
    var pendingResume: Store.ResumeSession? { store.loadSession() }

    /// Load a fresh queue and enter `ready`.
    func start(queue: [QueueItem]) {
        guard !queue.isEmpty else { return }
        self.queue = queue
        currentIndex = 0
        phase = .ready
        undoStack = []
        elapsed = 0
        isRunning = false
        persist()
    }

    func resume(_ s: Store.ResumeSession) {
        queue = s.queue
        currentIndex = min(max(0, s.currentIndex), max(0, s.queue.count - 1))
        undoStack = s.history
        elapsed = s.elapsedBeforePause
        phase = .ready
        isRunning = false
    }

    func discardSession() {
        store.clearSession()
        queue = []
        undoStack = []
        elapsed = 0
        phase = .idle
        isRunning = false
    }

    // MARK: - Timer

    func startTimer() {
        guard !isRunning else { return }
        isRunning = true
        phase = phase == .idle ? .ready : phase
        timer?.invalidate()
        timer = Timer.scheduledTimer(withTimeInterval: 1, repeats: true) { [weak self] _ in
            Task { @MainActor in self?.elapsed += 1 }
        }
    }

    func pauseTimer() {
        timer?.invalidate(); timer = nil
        isRunning = false
        if phase == .ready || phase == .awaitingOutcome { phase = .paused }
        persist()
    }

    // MARK: - Dialing (iOS: manual)

    /// The item currently under the cursor.
    var currentItem: QueueItem? {
        queue.indices.contains(currentIndex) ? queue[currentIndex] : nil
    }

    /// Opens the phone's dialer with the current number. iOS cannot auto-dial,
    /// so the user confirms on the call sheet; returning to the app advances
    /// manually via `advance()`. Fires a medium impact, as required.
    func dial() {
        guard let item = currentItem else { return }
        Haptics.dial()
        phase = .awaitingOutcome
        if let url = URL(string: "tel://\(item.phone)"), UIApplication.shared.canOpenURL(url) {
            UIApplication.shared.open(url)
        }
    }

    /// Advance to the next pending item (wrap-around), like the Android cursor
    /// after a call ends.
    func advance() {
        guard !queue.isEmpty else { return }
        Haptics.select()
        let start = currentIndex
        var i = (start + 1) % queue.count
        var hops = 0
        while queue[i].status == .pending && hops < queue.count {
            i = (i + 1) % queue.count
            hops += 1
        }
        // If every item is already done, land on the last item's successor.
        currentIndex = i
        if i == start { // nothing pending anywhere
            phase = .completed
        }
        persist()
    }

    func moveCursor(to index: Int) {
        guard queue.indices.contains(index) else { return }
        Haptics.select()
        currentIndex = index
        persist()
    }

    /// Jump straight to the next pending item without logging the current one
    /// (skips it). Used when the user wants to bail on a call.
    func skipCurrent() {
        guard let item = currentItem else { return }
        logOutcome(.skipped, note: "")
    }

    // MARK: - Outcomes

    /// Log a result. `previous` is captured for the undo stack (spec: undo
    /// history row is `{i, s, n, t}`).
    func logOutcome(_ status: QueueItem.Status, note: String) {
        guard queue.indices.contains(currentIndex) else { return }
        let i = currentIndex
        let previousStatus = queue[i].status
        let previousNote = queue[i].note
        undoStack.append(LiveSession.HistoryRow(i: i, s: previousStatus.rawValue, n: previousNote, t: "STATUS"))
        queue[i].status = status
        queue[i].note = note
        Haptics.outcome()
        // Auto-advance after logging an outcome, as the Android flow does.
        advance()
        persist()
    }

    func undo() {
        guard let last = undoStack.popLast() else { return }
        let status = QueueItem.Status(rawValue: last.s) ?? .pending
        if last.t == "STATUS" {
            queue[last.i].status = status
            queue[last.i].note = last.n
        } else {
            queue[last.i].note = last.n
        }
        currentIndex = last.i
        persist()
    }

    // MARK: - Save groups / history

    func saveCurrentQueueAsGroup(named name: String) {
        let trimmed = name.trimmingCharacters(in: .whitespaces)
        guard !trimmed.isEmpty else { return }
        if store.hasGroup(named: trimmed, in: groups) {
            Haptics.error(); return
        }
        let group = SavedGroup(name: trimmed, items: queue)
        groups.insert(group, at: 0)
        store.saveGroups(groups)
        Haptics.outcome()
    }

    func applyGroup(_ group: SavedGroup) {
        start(queue: group.items.map { $0 })
    }

    func deleteGroup(_ group: SavedGroup) {
        groups.removeAll { $0.id == group.id }
        store.saveGroups(groups)
    }

    /// Row-swipe deletion used by the groups list.
    func deleteGroup(at offsets: IndexSet) {
        for i in offsets {
            guard i < groups.count else { continue }
            let doomed = groups[i]
            groups.removeAll { $0.id == doomed.id }
        }
        store.saveGroups(groups)
    }

    func finishSession() {
        // Persist the session into history, then clear the live one.
        let session = HistorySession.make(for: queue)
        history.insert(session, at: 0)
        store.addHistory(session)
        store.clearSession()
        isRunning = false
        timer?.invalidate(); timer = nil
        phase = .completed
    }

    func restoreHistory(_ session: HistorySession) {
        start(queue: session.items.map { $0 })
    }

    func deleteHistory(_ session: HistorySession) {
        store.deleteHistory(id: session.id)
        history = store.loadHistory()
    }

    /// Row-swipe deletion used by the history list.
    func deleteHistory(at offsets: IndexSet) {
        let doomed = offsets.compactMap { $0 < history.count ? history[$0].id : nil }
        for id in doomed { store.deleteHistory(id: id) }
        history = store.loadHistory()
    }

    // MARK: - Persistence

    private func persist() {
        guard !queue.isEmpty else { return }
        store.saveSession(queue: queue, currentIndex: currentIndex,
                          elapsedBeforePause: elapsed, history: undoStack)
    }
}
