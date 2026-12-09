import Foundation

/// Parses imported files into `[QueueItem]`, mirroring Android's
/// `SpreadsheetParser` exactly:
///
///  * `.csv` — each non-empty line split on `,` (limit 3); name = field 0,
///    phone = field 1 (quotes/whitespace stripped). The first row is a header
///    when its phone field contains fewer than 3 digits. Phones are sanitized
///    (keep a leading `+`, strip non-digits); entries with < 5 digits are
///    dropped; dedup happens on the sanitized phone.
///  * `.xlsx` — a ZIP archive; only `xl/worksheets/sheet1.xml` +
///    `xl/sharedStrings.xml` are read. Column A = name, column B = phone;
///    numeric phones are rounded to the nearest integer (no scientific
///    notation). Same sanitize / min-5-digits / dedup rules.
///  * `.xls` (legacy) is rejected with a message, matching Android.
enum PhoneImporter {

    struct Result {
        var items: [QueueItem]
        var error: String?
    }

    /// Reads a file from a document/file URL (chosen via `fileImporter`).
    static func importFile(at url: URL) -> Result {
        // Security-scoped access for files picked from the document picker.
        let didScope = url.startAccessingSecurityScopedResource()
        defer { if didScope { url.stopAccessingSecurityScopedResource() } }

        let lower = url.pathExtension.lowercased()
        do {
            if lower == "csv" {
                let text = try String(contentsOf: url, encoding: .utf8)
                return Result(items: parseCSV(text))
            }
            if lower == "xlsx" {
                let data = try Data(contentsOf: url)
                return parseXLSX(data)
            }
            if lower == "xls" {
                return Result(items: [], error: "Legacy .xls files are not supported. Export as .xlsx or .csv.")
            }
            return Result(items: [], error: "Unsupported file type (use .csv or .xlsx)")
        } catch {
            return Result(items: [], error: "Could not read file: \(error.localizedDescription)")
        }
    }

    // MARK: - CSV

    static func parseCSV(_ text: String) -> [QueueItem] {
        var seen = Set<String>()
        var out: [QueueItem] = []
        var first = true
        for raw in text.components(separatedBy: "\n") {
            let line = raw.replacingOccurrences(of: "\r", with: "").trimmingCharacters(in: .whitespaces)
            if line.isEmpty { continue }
            // limit 3, like Java's split(",", 3): at most 3 parts.
            let parts = line.split(separator: ",", maxSplits: 2, omittingEmptySubsequences: false).map(String.init)
            if parts.count < 2 { continue }
            var name = parts[0].trimmingCharacters(in: .whitespaces)
            var phone = parts.count > 1 ? parts[1].trimmingCharacters(in: .whitespaces) : ""
            name = name.replacingOccurrences(of: "\"", with: "")
            phone = phone.replacingOccurrences(of: "\"", with: "")

            if first && !looksLikePhone(phone) { first = false; continue }
            first = false

            guard let san = sanitize(phone), digitCount(san) >= 5 else { continue }
            if seen.insert(san).inserted {
                out.append(QueueItem(name: name.isEmpty ? "Unknown" : name, phone: san))
            }
        }
        return out
    }

    // MARK: - XLSX

    static func parseXLSX(_ data: Data) -> Result {
        do {
            let zip = try ZipArchive(data: data)
            let shared = XLSXParser.sharedStrings(zip.data(named: "xl/sharedStrings.xml"))
            guard let sheet1 = zip.data(named: "xl/worksheets/sheet1.xml") else {
                return Result(items: [], error: "No worksheet found in .xlsx")
            }
            var seen = Set<String>()
            var out: [QueueItem] = []
            let rows = XLSXParser.rows(inSheet: sheet1, sharedStrings: shared)
            for (_, cells) in rows {
                guard let phoneRaw = cells["B"] else { continue }
                let name = cells["A"]?.trimmingCharacters(in: .whitespaces) ?? ""
                guard let san = sanitize(phoneRaw), digitCount(san) >= 5 else { continue }
                if seen.insert(san).inserted {
                    out.append(QueueItem(name: name.isEmpty ? "Unknown" : name, phone: san))
                }
            }
            return Result(items: out)
        } catch {
            return Result(items: [], error: "Parse failed: \(error.localizedDescription)")
        }
    }

    // MARK: - Pasted text
    /// Parses pasted lines of `<name> <number>` (or just `<number>`) into a
    /// queue. Each non-empty line: the last whitespace-separated token is the
    /// phone candidate, everything before it is the name. A line is accepted
    /// when its phone has 7–15 digits after sanitization; duplicates are
    /// dropped (first one wins). Lines that don't parse are simply skipped —
    /// paste is forgiving, no header-skip rules like CSV.
    static func parsePasted(_ text: String) -> [QueueItem] {
        var seen = Set<String>()
        var out: [QueueItem] = []
        for raw in text.components(separatedBy: .newlines) {
            let line = raw.trimmingCharacters(in: .whitespacesAndNewlines)
            if line.isEmpty { continue }
            // Also accept horizontal tabs / multiple spaces between fields.
            let tokens = line.components(separatedBy: .whitespacesAndNewlines)
                .filter { !$0.isEmpty }
            guard tokens.count >= 1 else { continue }
            let phoneRaw = tokens.last!
            let nameTokens = tokens.dropLast()
            guard let san = sanitize(phoneRaw) else { continue }
            let digits = digitCount(san)
            guard digits >= 7 && digits <= 15 else { continue }
            guard seen.insert(san).inserted else { continue }
            let name = nameTokens.isEmpty ? "Unknown" : nameTokens.joined(separator: " ")
            out.append(QueueItem(name: name, phone: san))
        }
        return out
    }

    // MARK: - Shared rules

    static func sanitize(_ raw: String) -> String? {
        let s = raw.trimmingCharacters(in: .whitespaces)
        let plus = s.hasPrefix("+")
        let digits = s.unicodeScalars.filter { CharacterSet.decimalDigits.contains($0) }.map(String.init).joined()
        if digits.isEmpty { return nil }
        return (plus ? "+" : "") + digits
    }

    private static func looksLikePhone(_ s: String) -> Bool {
        // Java: .* \d{3,} .*  — at least one run of 3+ digits.
        s.range(of: #"(\d{3,})"#, options: .regularExpression) != nil
    }

    private static func digitCount(_ s: String) -> Int {
        s.unicodeScalars.filter { CharacterSet.decimalDigits.contains($0) }.count
    }
}
