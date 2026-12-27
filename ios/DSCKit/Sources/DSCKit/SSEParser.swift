/// Splits a byte stream into Server-Sent Events.
///
/// It works on bytes because `AsyncSequence.lines` drops blank lines, and a
/// blank line is what ends an event.
struct SSEParser {
  struct Event: Equatable, Sendable {
    var name: String
    var data: String

    /// A comment line, which servers send to show they're still there.
    static let comment = Event(name: ":", data: "")
  }

  private var line: [UInt8] = []
  private var name = ""
  private var data: [String] = []
  private var afterCR = false
  private var firstLine = true

  /// Takes the next byte, and returns the event or comment it completes, if
  /// any.
  mutating func append(_ byte: UInt8) -> Event? {
    // Lines end with LF, CR or CRLF.
    defer { afterCR = byte == UInt8(ascii: "\r") }
    switch byte {
    case UInt8(ascii: "\n") where afterCR: return nil
    case UInt8(ascii: "\n"), UInt8(ascii: "\r"): return endLine()
    default:
      line.append(byte)
      return nil
    }
  }

  private mutating func endLine() -> Event? {
    var text = String(decoding: line, as: UTF8.self)
    line.removeAll(keepingCapacity: true)
    if firstLine {
      firstLine = false
      if text.unicodeScalars.first == "\u{FEFF}" { text.unicodeScalars.removeFirst() }
    }

    if text.isEmpty {
      defer {
        name = ""
        data = []
      }
      return data.isEmpty
        ? nil : Event(name: name.isEmpty ? "message" : name, data: data.joined(separator: "\n"))
    }

    if text.first == ":" { return .comment }

    let field: Substring
    var value: Substring = ""
    if let colon = text.firstIndex(of: ":") {
      field = text[..<colon]
      value = text[text.index(after: colon)...]
      if value.first == " " { value.removeFirst() }
    } else {
      field = text[...]
    }
    switch field {
    case "event": name = String(value)
    case "data": data.append(String(value))
    default: break  // retry and id
    }
    return nil
  }
}
