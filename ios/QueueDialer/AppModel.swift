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

    /// Load a fresh queue and enter `ready`. The cursor lands on the first
    /// item still pending, so a restored queue with already-logged outcomes
    /// never opens on a finished contact. If every item is already logged,
    /// the session opens completed instead of stranded on a done contact.
    func start(queue: [QueueItem]) {
        guard !queue.isEmpty else { return }
        self.queue = queue
        currentIndex = queue.firstIndex(where: { $0.status == .pending }) ?? 0
        phase = queue.contains { $0.status == .pending } ? .ready : .completed
        undoStack = []
        elapsed = 0
        isRunning = false
        persist()
    }

    func resume(_ s: Store.ResumeSession) {
        queue = s.queue
        let saved = s.currentIndex
        currentIndex = min(max(0, saved), max(0, s.queue.count - 1))
        undoStack = s.history
        elapsed = s.elapsedBeforePause
        phase = .ready
        isRunning = false
        // A resumed cursor can point at a finished contact; skip forward to
        // the next pending one (the original position if none remain).
        currentIndex = nextPendingIndex(from: currentIndex, allowStart: true) ?? saved
        persist()
    }

    /// The next pending item walking forward from `startIndex` (wrapping).
    /// `allowStart` includes the starting position itself, so a cursor that
    /// already sits on a pending item stays put.
    private func nextPendingIndex(from startIndex: Int, allowStart: Bool) -> Int? {
        guard !queue.isEmpty else { return nil }
        let offset = allowStart ? 0 : 1
        var i = (startIndex + offset) % queue.count
        var hops = 0
        while queue[i].status != .pending && hops < queue.count {
            i = (i + 1) % queue.count
            hops += 1
        }
        return queue[i].status == .pending ? i : nil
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

    /// Advance to the next **pending** item (wrap-around). One logged
    /// outcome only moves the cursor — it never ends the session. The phase
    /// becomes `.completed` only once no pending contact remains anywhere.
    func advance() {
        guard !queue.isEmpty else { return }
        Haptics.select()
        if let i = nextPendingIndex(from: currentIndex, allowStart: false) {
            currentIndex = i
        } else {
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
        guard currentItem != nil else { return }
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
        guard queue.indices.contains(last.i) else { return }
        if last.t == "STATUS" {
            queue[last.i].status = status
            queue[last.i].note = last.n
        } else {
            queue[last.i].note = last.n
        }
        // The undone log brings the contact back to life: if the session had
        // declared completion, reopen it on that contact.
        currentIndex = last.i
        if phase == .completed { phase = .ready }
        persist()
    }

    // MARK: - Queue editing

    /// Edit one queue item in place (fields + status). Editing an outcome is
    /// undoable exactly like logging one — the previous status/note is pushed
    /// to the undo stack first.
    func editQueueItem(id: UUID, name: String, phone: String,
                       status: QueueItem.Status, note: String) {
        guard let i = queue.firstIndex(where: { $0.id == id }) else { return }
        // Only outcome changes are undoable; text edits to name/phone are not.
        if queue[i].status != status || queue[i].note != note {
            undoStack.append(LiveSession.HistoryRow(i: i, s: queue[i].status.rawValue,
                                                    n: queue[i].note, t: "STATUS"))
        }
        queue[i].name = name
        queue[i].phone = phone
        queue[i].status = status
        queue[i].note = note
        if phase == .completed && status == .pending { phase = .ready }
        Haptics.outcome()
        persist()
    }

    /// Remove one item. Undo rows are absolute-index snapshots, so the stack
    /// is remapped after deletion; the cursor shifts with the surviving items
    /// (a delete before it steps back, deleting it keeps the slot — now the
    /// next contact — unless it was the last, in which case step back one).
    func deleteQueueItem(id: UUID) {
        guard let i = queue.firstIndex(where: { $0.id == id }) else { return }
        if i < currentIndex {
            currentIndex -= 1
        } else if i == currentIndex && i == queue.count - 1 {
            currentIndex = max(0, i - 1)
        }
        queue.remove(at: i)
        undoStack = undoStack.compactMap { row in
            if row.i < i { return row }
            if row.i == i { return nil }
            var r = row; r.i -= 1; return r
        }
        if queue.isEmpty {
            phase = .idle
            undoStack = []
            store.clearSession()
            return
        }
        if phase == .completed {
            phase = queue.contains { $0.status == .pending } ? .ready : .completed
        }
        Haptics.select()
        persist()
    }

    /// Index-set deletion used by row swipes (only offered unfiltered, where
    /// row indices are the real queue indices).
    func deleteQueueItems(at offsets: IndexSet) {
        let ids = offsets.compactMap { $0 < queue.count ? queue[$0].id : nil }
        for id in ids { deleteQueueItem(id: id) }
    }

    /// Move items within the queue (only used unfiltered, so offsets are real
    /// indices). The cursor and the undo stack follow by index remap.
    func moveQueueItems(fromOffsets: IndexSet, toDestination: Int) {
        guard !queue.isEmpty, toDestination <= queue.count, !fromOffsets.isEmpty else { return }
        let moved = fromOffsets.sorted()
        var newQueue = queue
        // `move(fromOffsets:)` takes the `IndexSet` itself; `moved` (a plain
        // array) is only for the remap math below.
        newQueue.move(fromOffsets: fromOffsets, toOffset: toDestination)

        /// Where a pre-move index lands after `move`. `toDestination` is in
        /// the original coordinate space (up to `count`); the block is
        /// inserted at `toDestination` minus the moved items that sat before
        /// it. Moved items keep their order starting there; unmoved items
        /// shift around the block.
        let insertAt = toDestination - moved.filter { $0 < toDestination }.count
        func remap(_ index: Int) -> Int {
            if let p = moved.firstIndex(of: index) {
                return insertAt + p
            }
            let q = index - moved.filter { $0 < index }.count
            return q < insertAt ? q : q + moved.count
        }

        queue = newQueue
        currentIndex = remap(currentIndex)
        if !queue.indices.contains(currentIndex) {
            currentIndex = min(max(0, currentIndex), max(0, queue.count - 1))
        }
        // Undo rows are absolute-index snapshots; remap them with the move.
        undoStack = undoStack.map { var r = $0; r.i = remap(r.i); return r }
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
        // A group is a reusable contact list: applying it always starts a
        // clean run, with every contact back to pending.
        start(queue: group.items.map { $0.resetForNewRun() })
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

    /// Bring a finished session back into the live queue. `fresh` resets
    /// every contact to pending (a clean re-run); otherwise the logged
    /// outcomes and notes are kept and the cursor opens on the first
    /// contact that still needs calling.
    func restoreHistory(_ session: HistorySession, fresh: Bool) {
        start(queue: session.items.map { fresh ? $0.resetForNewRun() : $0 })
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
