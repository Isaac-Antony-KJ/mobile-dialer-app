import Foundation

/// Builds the plain-text and CSV session reports, mirroring the Android
/// `call-session-report.txt` / `.csv` format:
///
///  * Sections emitted in the fixed order:
///    answered, no-answer, voicemail, callback, skipped, pending.
///  * A stats block: total / logged / attempted / rate.
///  * CSV header is exactly `Name,Phone,Outcome,Notes`.
enum Report {

    /// A single report line.
    private struct Line {
        let name: String, phone: String, outcome: String, note: String
    }

    static func textReport(for queue: [QueueItem], elapsed: Int) -> String {
        var s = "Queue Dialer — Session Report\n"
        s += "==============================\n\n"

        for status in QueueItem.Status.reportOrder {
            let group = queue.filter { $0.status == status }
            if group.isEmpty { continue }
            s += "\(status.displayName.uppercased()) (\(group.count))\n"
            s += "--------------------------\n"
            for item in group {
                s += "  \(item.name.isEmpty ? "Unknown" : item.name)"
                s += "  \(item.phone)\n"
                if !item.note.isEmpty { s += "      \(item.note)\n" }
            }
            s += "\n"
        }

        s += stats(queue, elapsed)
        return s
    }

    static func csvReport(for queue: [QueueItem], elapsed: Int) -> String {
        var s = "Name,Phone,Outcome,Notes\n"
        for item in queue {
            s += "\(csv(item.name.isEmpty ? "Unknown" : item.name)),"
            s += "\(csv(item.phone)),"
            s += "\(csv(item.status.displayName)),"
            s += "\(csv(item.note))\n"
        }
        return s
    }

    private static func stats(_ queue: [QueueItem], _ elapsed: Int) -> String {
        let total = queue.count
        let logged = queue.filter { $0.isLogged }.count
        let pending = queue.filter { $0.status == .pending }.count
        let attempted = total - pending
        let rate: String
        if attempted == 0 {
            rate = "—"
        } else {
            let pct = Double(logged) / Double(attempted) * 100
            rate = String(format: "%.0f%%", pct)
        }
        var s = "STATS\n"
        s += "------\n"
        s += "  Total:     \(total)\n"
        s += "  Logged:    \(logged)\n"
        s += "  Pending:   \(pending)\n"
        s += "  Attempted: \(attempted)\n"
        s += "  Log rate:  \(rate)\n"
        s += "  Elapsed:   \(mmss(elapsed))\n"
        return s
    }

    /// RFC-4180-ish quoting: wrap in quotes when the field has a comma,
    /// quote or newline; double the internal quotes.
    private static func csv(_ field: String) -> String {
        let needsQuote = field.contains(",") || field.contains("\"")
            || field.contains("\n") || field.contains("\r")
        guard needsQuote else { return field }
        let escaped = field.replacingOccurrences(of: "\"", with: "\"\"")
        return "\"\(escaped)\""
    }

    private static func mmss(_ total: Int) -> String {
        if total >= 3600 {
            return String(format: "%d:%02d:%02d", total / 3600, (total % 3600) / 60, total % 60)
        }
        return String(format: "%02d:%02d", total / 60, total % 60)
    }
}
