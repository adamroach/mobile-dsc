import Foundation

/// The address of a dscd server, perhaps under a path prefix.
public struct ServerAddress: Hashable, Sendable, Codable {
  public enum Problem: Error, Hashable, Sendable {
    case invalid
    /// Plain HTTP to a public host name, which iOS doesn't allow.
    case insecure
  }

  /// Always ends with a slash, so API paths can be resolved against it.
  public let url: URL

  /// Reads what a person typed. Without a scheme, local addresses get
  /// http and others https.
  public init(_ text: String) throws(Problem) {
    var text = text.trimmingCharacters(in: .whitespacesAndNewlines)
    if !text.contains("://") {
      guard let host = URLComponents(string: "http://" + text)?.host else { throw .invalid }
      text = (Self.isLocal(host) ? "http://" : "https://") + text
    }
    guard var parts = URLComponents(string: text), let host = parts.host, !host.isEmpty,
      let scheme = parts.scheme?.lowercased(), ["http", "https"].contains(scheme)
    else { throw .invalid }
    if scheme == "http", !Self.isLocal(host) { throw .insecure }
    parts.scheme = scheme
    parts.host = host.lowercased()
    parts.user = nil
    parts.password = nil
    parts.query = nil
    parts.fragment = nil
    while parts.path.hasSuffix("/") { parts.path.removeLast() }
    parts.path += "/"
    guard let url = parts.url else { throw .invalid }
    self.url = url
  }

  public init(from decoder: any Decoder) throws {
    try self.init(decoder.singleValueContainer().decode(String.self))
  }

  public func encode(to encoder: any Encoder) throws {
    var c = encoder.singleValueContainer()
    try c.encode(url.absoluteString)
  }

  /// Whether credentials would cross the network unencrypted.
  public var isCleartext: Bool { url.scheme == "http" && !Self.isLoopback(url.host() ?? "") }

  /// Whether the host is likely on the local network, where iOS asks for
  /// permission first.
  public var isLocal: Bool { Self.isLocal(url.host() ?? "") && !Self.isLoopback(url.host() ?? "") }

  func endpoint(_ path: String) -> URL { url.appending(path: path) }

  /// The hosts App Transport Security's NSAllowsLocalNetworking covers: IP
  /// addresses, .local names and names without a dot.
  private static func isLocal(_ host: String) -> Bool {
    let host = host.lowercased()
    return host.contains(":") || !host.contains(".") || host.hasSuffix(".local")
      || isIPv4(host)
  }

  private static func isLoopback(_ host: String) -> Bool {
    let host = host.trimmingCharacters(in: CharacterSet(charactersIn: "[]"))
    return host == "localhost" || host == "::1" || (isIPv4(host) && host.hasPrefix("127."))
  }

  private static func isIPv4(_ host: String) -> Bool {
    let parts = host.split(separator: ".", omittingEmptySubsequences: false)
    return parts.count == 4 && parts.allSatisfy { UInt8($0) != nil }
  }
}

/// How to sign in: dscd's own token, a reverse proxy's Basic auth, both, or
/// neither.
public struct Credentials: Hashable, Sendable, Codable {
  public struct Basic: Hashable, Sendable, Codable {
    public var username: String
    public var password: String

    public init(username: String, password: String) {
      self.username = username
      self.password = password
    }
  }

  public var token: String?
  public var basic: Basic?

  public init(token: String? = nil, basic: Basic? = nil) {
    self.token = token
    self.basic = basic
  }
}

// Printing credentials, even by accident, must not reveal them.
extension Credentials: CustomStringConvertible, CustomDebugStringConvertible, CustomReflectable {
  public var description: String {
    "Credentials(token: \(token == nil ? "none" : "set"), basic: \(basic == nil ? "none" : "set"))"
  }
  public var debugDescription: String { description }
  public var customMirror: Mirror { Mirror(self, children: [:]) }
}

extension Credentials.Basic: CustomStringConvertible, CustomDebugStringConvertible,
  CustomReflectable
{
  public var description: String { "Basic(redacted)" }
  public var debugDescription: String { description }
  public var customMirror: Mirror { Mirror(self, children: [:]) }
}
