import Foundation

/// Persistence for the live session, saved groups and history. Mirrors the
/// Android stores: `SessionStore` (queue + cursor + timer + undo),
/// `GroupStore` (named groups) and `HistoryStore` (newest-first sessions).
///
/// On iOS each is a JSON blob in `UserDefaults` under a `queueDialer*` key,
/// the direct equivalent of Android's `queueDialerSession` /
/// `queueDialerGroups` / `queueDialerHistory` preferences.
final class Store {
    static let shared = Store()

    private let defaults = UserDefaults.standard
    private enum Keys {
        static let session = "queueDialerSession"
        static let groups  = "queueDialerGroups"
        static let history = "queueDialerHistory"
    }

    // MARK: - Session

    /// A resumable in-progress session, or nil. `biometricLocked` is always
    /// forced to false on cold start, exactly as Android does — the user must
    /// re-authenticate (Face ID) before resuming, not on a background timer.
    struct ResumeSession {
        var queue: [QueueItem]
        var currentIndex: Int
        var elapsedBeforePause: TimeInterval
        var history: [LiveSession.HistoryRow]
    }

    func saveSession(queue: [QueueItem], currentIndex: Int,
                     elapsedBeforePause: TimeInterval, history: [LiveSession.HistoryRow]) {
        let payload = LiveSession(
            currentIndex: currentIndex,
            elapsedBeforePause: elapsedBeforePause,
            history: history,
            queue: queue
        )
        encode(payload, to: Keys.session)
    }

    func loadSession() -> ResumeSession? {
        guard let data = defaults.data(forKey: Keys.session),
              let payload = decode(LiveSession.self, from: data), !payload.queue.isEmpty else { return nil }
        return ResumeSession(queue: payload.queue,
                            currentIndex: payload.currentIndex,
                            elapsedBeforePause: payload.elapsedBeforePause,
                            history: payload.history)
    }

    func clearSession() { defaults.removeObject(forKey: Keys.session) }

    // MARK: - Groups

    func loadGroups() -> [SavedGroup] {
        guard let data = defaults.data(forKey: Keys.groups) else { return [] }
        return (try? JSONDecoder().decode([SavedGroup].self, from: data)) ?? []
    }

    func saveGroups(_ groups: [SavedGroup]) {
        encode(groups, to: Keys.groups)
    }

    /// Case-insensitive duplicate check, matching `GroupStore`.
    func hasGroup(named name: String, in groups: [SavedGroup]) -> Bool {
        let target = name.trimmingCharacters(in: .whitespaces).lowercased()
        return groups.contains { $0.name.trimmingCharacters(in: .whitespaces).lowercased() == target }
    }

    // MARK: - History

    func loadHistory() -> [HistorySession] {
        guard let data = defaults.data(forKey: Keys.history) else { return [] }
        let sessions = (try? JSONDecoder().decode([HistorySession].self, from: data)) ?? []
        return sessions.sorted { $0.id > $1.id }   // newest first
    }

    func addHistory(_ session: HistorySession) {
        var all = loadHistory()
        all.insert(session, at: 0)
        saveHistory(all)
    }

    func saveHistory(_ sessions: [HistorySession]) {
        encode(sessions.sorted { $0.id > $1.id }, to: Keys.history)
    }

    func deleteHistory(id: Int64) {
        saveHistory(loadHistory().filter { $0.id != id })
    }

    // MARK: - JSON helpers

    private func encode<T: Encodable>(_ value: T, to key: String) {
        if let data = try? JSONEncoder().encode(value) { defaults.set(data, forKey: key) }
    }
    private func decode<T: Decodable>(_ type: T.Type, from data: Data) -> T? {
        try? JSONDecoder().decode(type, from: data)
    }
}
