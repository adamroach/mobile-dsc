import Foundation

extension JSONDecoder {
  /// A decoder for dscd's JSON.
  static func dscd() -> JSONDecoder {
    let d = JSONDecoder()
    d.dateDecodingStrategy = .custom { decoder in
      let c = try decoder.singleValueContainer()
      let s = try c.decode(String.self)
      guard let date = Date(rfc3339: s) else {
        throw DecodingError.dataCorruptedError(in: c, debugDescription: "bad time \(s)")
      }
      return date
    }
    return d
  }
}

extension Date {
  /// Parses an RFC 3339 time as Go writes it, with 0 to 9 fractional digits.
  /// Foundation's ISO 8601 parsers want to know beforehand whether there is
  /// a fraction.
  init?(rfc3339 s: String) {
    var whole = s
    var fraction = 0.0
    if let dot = s.firstIndex(of: ".") {
      let digits = s[s.index(after: dot)...].prefix { $0.isASCII && $0.isNumber }
      guard !digits.isEmpty, let f = Double("0." + digits) else { return nil }
      fraction = f
      whole.removeSubrange(dot..<digits.endIndex)
    }
    guard let date = try? Date(whole, strategy: .iso8601) else { return nil }
    self = date.addingTimeInterval(fraction)
  }
}
