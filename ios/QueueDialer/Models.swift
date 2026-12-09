import Foundation

/// One entry in the working call queue. Mirrors Android's `QueueItem`.
struct QueueItem: Identifiable, Equatable, Codable {
    let id: UUID
    var name: String
    var phone: String
    /// pending | answered | no-answer | voicemail | callback | skipped
    var status: Status
    var note: String

    enum CodingKeys: String, CodingKey {
        case name, phone, status, note
    }

    init(id: UUID = UUID(), name: String, phone: String) {
        self.id = id
        self.name = name
        self.phone = phone
        self.status = .pending
        self.note = ""
    }

    /// Matches the wire format persisted in `session_json` / reports.
    init(name: String, phone: String, statusRaw: String, note: String) {
        self.init(id: UUID(), name: name, phone: phone)
        self.status = Status(rawValue: statusRaw) ?? .pending
        self.note = note
    }

    init(name: String, phone: String, status: Status, note: String) {
        self.id = UUID()
        self.name = name
        self.phone = phone
        self.status = status
        self.note = note
    }

    /// `id` is a `let` not in `CodingKeys`, so the synthesized decoder can't
    /// build the value. Decode everything else from JSON (matching the Android
    /// wire format, which carries no `id`) and mint a fresh UUID.
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        name = try c.decodeIfPresent(String.self, forKey: .name) ?? ""
        phone = try c.decodeIfPresent(String.self, forKey: .phone) ?? ""
        status = try c.decodeIfPresent(Status.self, forKey: .status) ?? .pending
        note = try c.decodeIfPresent(String.self, forKey: .note) ?? ""
        id = UUID()
    }
}

extension QueueItem {
    enum Status: String, Codable, CaseIterable, Identifiable {
        case pending
        case answered
        case noAnswer = "no-answer"
        case voicemail
        case callback
        case skipped

        var id: String { rawValue }
        var displayName: String {
            switch self {
            case .pending:   return "Pending"
            case .answered:  return "Answered"
            case .noAnswer:  return "No answer"
            case .voicemail: return "Voicemail"
            case .callback:  return "Callback"
            case .skipped:   return "Skipped"
            }
        }

        /// Report sections are emitted in this fixed order (spec).
        static let reportOrder: [Status] = [.answered, .noAnswer, .voicemail, .callback, .skipped, .pending]
    }

    var isLogged: Bool { status != .pending }
    var isDone: Bool { isLogged || status == .skipped }

    /// A copy reset for a new run: pending status, empty note, same identity.
    func resetForNewRun() -> QueueItem {
        var c = self
        c.status = .pending
        c.note = ""
        return c
    }
}

/// A saved group of queue items. Mirrors `SavedGroup`.
struct SavedGroup: Identifiable, Equatable, Codable {
    let id: UUID
    var name: String
    var createdAt: Date
    var items: [QueueItem]

    init(id: UUID = UUID(), name: String, createdAt: Date = .now, items: [QueueItem]) {
        self.id = id
        self.name = name
        self.createdAt = createdAt
        self.items = items
    }
}

/// One completed or in-flight session, kept newest-first. Mirrors `HistorySession`.
struct HistorySession: Identifiable, Equatable, Codable {
    let id: Int64            // ms timestamp — used as the "Session <id>" label
    var label: String
    var timestamp: Date
    var items: [QueueItem]

    init(id: Int64, label: String, timestamp: Date, items: [QueueItem]) {
        self.id = id
        self.label = label
        self.timestamp = timestamp
        self.items = items
    }

    static func make(for items: [QueueItem], at date: Date = .now) -> HistorySession {
        let id = Int64(date.timeIntervalSince1970 * 1000)
        return HistorySession(id: id, label: "Session \(id)", timestamp: date, items: items)
    }
}

/// Transient state for the live session. Mirrors `SessionStore`'s payload.
struct LiveSession: Equatable, Codable {
    var currentIndex: Int
    var elapsedBeforePause: TimeInterval
    var history: [HistoryRow]
    var queue: [QueueItem]

    struct HistoryRow: Equatable, Codable {
        var i: Int
        var s: String
        var n: String
        var t: String
    }
}

/// App state machine. Mirrors the Android state set; iOS drops the
/// auto-`DIALING`/`CALL_ACTIVE`/`CALL_ENDED` auto-advance — it advances
/// manually after the user taps "Dial next".
enum Phase: Equatable {
    case idle           // no queue
    case ready          // queue loaded, not started
    case awaitingOutcome// just dialed; waiting to log a result
    case paused
    case stopped
    case completed
}
