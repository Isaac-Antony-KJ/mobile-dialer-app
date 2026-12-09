import Foundation
import zlib

/// Minimal ZIP reader + XLSX sheet parser. XLSX is just a ZIP container; we
/// only need `xl/sharedStrings.xml` and `xl/worksheets/sheet1.xml`. No
/// external dependency — a small central-directory walk plus Foundation's
/// `XMLParser`.
struct ZipArchive {
    let files: [String: Data]

    init(data: Data) throws {
        var files: [String: Data] = [:]
        let bytes = [UInt8](data)
        guard bytes.count >= 22 else { throw ZipError.notAZip }

        // Locate End-Of-Central-Directory (scan the last ~64KB backwards).
        let scanStart = max(0, bytes.count - 65_536 - 22)
        var ecd = -1
        var i = bytes.count - 22
        while i >= scanStart {
            if Self.u32(bytes, i) == 0x06054b50 { ecd = i; break }
            i -= 1
        }
        guard ecd >= 0 else { throw ZipError.badCentralDirectory }

        let entryCount = Int(Self.u16(bytes, ecd + 10))
        var off = ecd + 12

        for _ in 0..<entryCount {
            guard off + 46 <= bytes.count else { break }
            guard Self.u32(bytes, off) == 0x02014b50 else { off += 1; continue }

            let compression = Int(Self.u16(bytes, off + 10))
            let compressedSize = Int(Self.u32(bytes, off + 20))
            let nameLen = Int(Self.u16(bytes, off + 28))
            let extraLen = Int(Self.u16(bytes, off + 30))
            let commentLen = Int(Self.u16(bytes, off + 32))
            let localOff = Int(Self.u32(bytes, off + 42))
            let name = String(decoding: bytes[(off + 46) ..< (off + 46 + nameLen)], as: UTF8.self)

            if !name.hasSuffix("/") {
                if let payload = Self.extract(bytes: bytes, localOff: localOff, compression: compression, compressedSize: compressedSize) {
                    files[name] = payload
                }
            }
            off = (off + 46) + nameLen + extraLen + commentLen
        }
        self.files = files
    }

    func data(named name: String) -> Data? { files[name] }

    private static func extract(bytes: [UInt8], localOff: Int, compression: Int, compressedSize: Int) -> Data? {
        // Local file header: name length (local+26) + extra length (local+28)
        // precede the data.
        let nameLen = Int(u16(bytes, localOff + 26))
        let extraLen = Int(u16(bytes, localOff + 28))
        let dataStart = localOff + 30 + nameLen + extraLen
        guard dataStart + compressedSize <= bytes.count else { return nil }
        let raw = bytes[dataStart ..< dataStart + compressedSize]

        switch compression {
        case 0:
            return Data(raw)
        case 8:
            // Deflate (raw, RFC 1951) — inflate via the system zlib.
            return inflateRawDeflate(Data(raw))
        default:
            return nil
        }
    }

    /// Inflate a raw-deflate (ZIP method 8) payload with the system zlib.
    /// Raw streams carry no zlib header, so `inflateInit2_` is called with
    /// `windowBits = -15` and the output buffer is grown until the stream ends.
    private static func inflateRawDeflate(_ compressed: Data) -> Data? {
        var input = [UInt8](compressed)
        guard !input.isEmpty else { return Data() }

        // zlib status codes — the C macros (`#define Z_OK 0`, …) don't
        // import into Swift, so they're declared locally.
        let zOk: Int32 = 0
        let zStreamEnd: Int32 = 1
        let zBufError: Int32 = -5
        let zFinish: Int32 = 3
        let rawWindowBits: Int32 = -15

        var stream = z_stream()
        var out: [UInt8] = []

        // The input buffer must stay alive for the whole inflate loop, so
        // the loop runs inside this `withUnsafeMutableBufferPointer` scope.
        // zlib declares `next_in` as a *mutable* pointer even for read-only
        // input, so hand it a mutable view of our own array (zlib only
        // reads it).
        return input.withUnsafeMutableBufferPointer { src -> Data? in
            stream.next_in = src.baseAddress
            stream.avail_in = UInt32(src.count)
            // `inflateInit2` is a C function-like macro — not callable from
            // Swift. Call the underlying `inflateInit2_` function directly,
            // passing a version string and the struct size the macro would.
            // (zlib only checks the first character of the version.)
            guard "1.2.12".withCString({ version in
                inflateInit2_(&stream, rawWindowBits, version,
                              Int32(MemoryLayout<z_stream>.size))
            }) == zOk else {
                return nil
            }

            out.reserveCapacity(max(compressed.count * 4, 64 * 1024))
            var block = [UInt8](repeating: 0, count: 32 * 1024)

            var finished = false
            var loops = 0
            while !finished, loops < 10_000 {
                loops += 1
                let rc = block.withUnsafeMutableBufferPointer { dst -> Int32 in
                    stream.next_out = dst.baseAddress
                    stream.avail_out = UInt32(dst.count)
                    return inflate(&stream, zFinish)
                }
                let produced = block.count - Int(stream.avail_out)
                out.append(contentsOf: block[0..<produced])

                switch rc {
                case zStreamEnd:
                    finished = true
                case zOk:
                    break
                case zBufError:
                    break
                default:
                    _ = inflateEnd(&stream)
                    return nil
                }
            }
            _ = inflateEnd(&stream)
            return Data(out)
        }
    }

    // Little-endian helpers.
    private static func u16(_ b: [UInt8], _ p: Int) -> UInt16 {
        UInt16(b[p]) | UInt16(b[p + 1]) << 8
    }
    private static func u32(_ b: [UInt8], _ p: Int) -> UInt32 {
        UInt32(b[p]) | UInt32(b[p + 1]) << 8 | UInt32(b[p + 2]) << 16 | UInt32(b[p + 3]) << 24
    }

    enum ZipError: LocalizedError {
        case notAZip, badCentralDirectory
        var errorDescription: String? { "File is not a valid .xlsx archive" }
    }
}

/// XLSX XML readers (shared-strings + sheet1), built on `XMLParser`.
enum XLSXParser {

    /// `xl/sharedStrings.xml` → the ordered list of `<si>` cell strings.
    static func sharedStrings(_ xml: Data?) -> [String] {
        guard let xml, let text = String(data: xml, encoding: .utf8) else { return [] }
        let handler = SharedStringsHandler()
        let parser = XMLParser(data: Data(text.utf8))
        parser.delegate = handler
        parser.parse()
        return handler.result
    }

    private final class SharedStringsHandler: NSObject, XMLParserDelegate {
        var result: [String] = []
        private var current = ""
        private var inSi = false
        private var inT = false

        func parser(_ p: XMLParser, didStartElement e: String, qn: String?, a: [String: String]) {
            if e == "si" { inSi = true; current = "" }
            else if inSi && e == "t" { inT = true }
        }
        func parser(_ p: XMLParser, foundCharacters s: String) { if inT { current += s } }
        func parser(_ p: XMLParser, didEndElement e: String, qn: String?) {
            if e == "t" { inT = false }
            else if e == "si" { result.append(current.trimmingCharacters(in: .whitespacesAndNewlines)); inSi = false }
        }
        func parser(_ p: XMLParser, parseError e: NSError) {}
    }

    /// Rows of `xl/worksheets/sheet1.xml` → `[rowNumber: [columnLetter: value]]`.
    /// Column A is the name, column B the phone (matching the Android parser).
    static func rows(inSheet xml: Data, sharedStrings: [String]) -> [Int: [String: String]] {
        guard let text = String(data: xml, encoding: .utf8) else { return [:] }
        let handler = SheetHandler(sharedStrings: sharedStrings)
        let parser = XMLParser(data: Data(text.utf8))
        parser.delegate = handler
        parser.parse()
        return handler.rows
    }

    private final class SheetHandler: NSObject, XMLParserDelegate {
        var rows: [Int: [String: String]] = [:]
        private let shared: [String]
        private var row = -1
        private var cellColumn: String?
        private var isShared = false
        private var cellValue: String?
        private var capturing = false
        private var rowName = ""
        private var rowPhone: String?

        init(sharedStrings: [String]) {
            self.shared = sharedStrings
        }
        func parser(_ p: XMLParser, didStartElement e: String, qn: String?, a: [String: String]) {
            switch e {
            case "row":
                if let r = a["r"] { row = Int(r) ?? -1 }
            case "c":
                guard row > 0, let ref = a["r"] else { return }
                cellColumn = String(ref.filter { $0.isLetter })
                isShared = (a["t"] == "s")
                cellValue = nil
                capturing = isShared
            case "v":
                guard let col = cellColumn, col == "A" || col == "B" else { return }
                if !isShared { capturing = true; cellValue = nil }
            default: break
            }
        }
        func parser(_ p: XMLParser, foundCharacters s: String) { if capturing { cellValue = (cellValue ?? "") + s } }
        func parser(_ p: XMLParser, didEndElement e: String, qn: String?) {
            switch e {
            case "c":
                let col = cellColumn
                let rowNum = row
                cellColumn = nil; isShared = false; cellValue = nil; capturing = false
                guard let col, rowNum > 0 else { return }
                var resolved: String
                if isShared, let v = cellValue, let idx = Int(v) {
                    resolved = idx < shared.count ? shared[idx] : ""
                } else {
                    // Numeric cell: round to the nearest integer so phones
                    // stored as numbers don't come back in scientific notation.
                    resolved = (cellValue ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                    if let d = Double(resolved) { resolved = String(Int64(d.rounded())) }
                }
                if col == "A" { rowName = resolved }
                else if col == "B" { rowPhone = resolved }
            case "row":
                if row > 0 {
                    var cells: [String: String] = [:]
                    if !rowName.isEmpty { cells["A"] = rowName }
                    if let ph = rowPhone { cells["B"] = ph }
                    if !cells.isEmpty { rows[row] = cells }
                }
                row = -1; rowName = ""; rowPhone = nil
            default: break
            }
        }
        func parser(_ p: XMLParser, parseError e: NSError) {}
    }
}
