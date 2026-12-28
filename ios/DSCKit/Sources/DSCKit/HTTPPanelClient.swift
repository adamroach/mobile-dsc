import Foundation

/// dscd's HTTP API.
///
/// Signing in:
/// - Token: an `Authorization: Bearer` header on each request. URLSession has
///   no support for Bearer, so nothing else would set it.
/// - Basic: URLSession's own support, through the authentication challenge.
/// - Both: they'd need the same header, so Basic uses it, and dscd gets the
///   session cookie that api/v1/login returns for the token.
public actor HTTPPanelClient: PanelClient {
  public nonisolated let address: ServerAddress
  private let credentials: Credentials
  private let session: URLSession
  private let decoder = JSONDecoder.dscd()
  private var login: Task<Void, any Error>?

  /// How long the event stream may be silent. dscd sends something at least
  /// every 25 seconds.
  private let streamTimeout: TimeInterval

  /// - Parameter timeout: how long to wait for each answer. dscd gives the
  ///   panel 15 seconds to acknowledge a command, so commands need more.
  public init(
    address: ServerAddress, credentials: Credentials, timeout: Duration = .seconds(20)
  ) {
    self.init(
      address: address, credentials: credentials, timeout: timeout, protocolClasses: nil)
  }

  init(
    address: ServerAddress, credentials: Credentials, timeout: Duration = .seconds(20),
    streamTimeout: TimeInterval = 60, protocolClasses: [AnyClass]?
  ) {
    self.address = address
    self.credentials = credentials
    self.streamTimeout = streamTimeout
    session = Self.session(
      SessionDelegate(origin: address.url, basic: credentials.basic, followRedirects: false),
      timeout: timeout, protocolClasses: protocolClasses)
  }

  deinit { session.invalidateAndCancel() }

  /// Ephemeral: cookies and credentials stay in memory.
  private static func session(
    _ delegate: SessionDelegate, timeout: Duration = .seconds(20), protocolClasses: [AnyClass]?
  ) -> URLSession {
    let c = URLSessionConfiguration.ephemeral
    c.timeoutIntervalForRequest = TimeInterval(timeout.components.seconds)
    c.urlCache = nil
    if let protocolClasses { c.protocolClasses = protocolClasses }
    return URLSession(configuration: c, delegate: delegate, delegateQueue: nil)
  }

  // PanelClient.

  public func state() async throws -> PanelState { try await get("api/v1/state") }
  public func activity() async throws -> [Activity] { try await get("api/v1/activity") }

  public func send(_ command: PanelCommand) async throws {
    // Whatever else says yes, such as a proxy's sign-in page, isn't dscd
    // passing on that the IT-100 acknowledged the command.
    _ = try await perform(Self.post(address, command.path, command.body), accepting: 202...202)
  }

  public nonisolated func events() -> AsyncThrowingStream<PanelEvent, any Error> {
    AsyncThrowingStream { continuation in
      let task = Task {
        do {
          try await self.stream { continuation.yield($0) }
          // The server closed the stream, e.g. because dscd is restarting.
          continuation.finish(throwing: PanelError.unreachable(.networkConnectionLost))
        } catch {
          continuation.finish(throwing: error)
        }
      }
      continuation.onTermination = { _ in task.cancel() }
    }
  }

  // Requests.

  private func get<T: Decodable>(_ path: String) async throws -> T {
    let data = try await perform(URLRequest(url: address.endpoint(path)))
    do { return try decoder.decode(T.self, from: data) } catch { throw PanelError.notDscd }
  }

  private static func post(_ address: ServerAddress, _ path: String, _ body: JSONValue) throws
    -> URLRequest
  {
    var r = URLRequest(url: address.endpoint(path))
    r.httpMethod = "POST"
    r.setValue("application/json", forHTTPHeaderField: "Content-Type")
    r.httpBody = try JSONEncoder().encode(body)
    return r
  }

  private func perform(_ request: URLRequest, accepting accepted: ClosedRange<Int> = 200...299)
    async throws -> Data
  {
    try await signedIn(request) { [session] request in
      let (data, response) = try await session.data(for: request)
      try Self.check(response, accepting: accepted) { data }
      return data
    }
  }

  private func stream(_ yield: @Sendable (PanelEvent) -> Void) async throws {
    var request = URLRequest(url: address.endpoint("api/v1/events"))
    request.timeoutInterval = streamTimeout
    let bytes = try await signedIn(request) { [session] request in
      let (bytes, response) = try await session.bytes(for: request)
      try Self.check(response) { Data() }
      guard response.mimeType == "text/event-stream" else { throw PanelError.notDscd }
      return bytes
    }
    var parser = SSEParser()
    do {
      for try await byte in bytes {
        guard let event = parser.append(byte) else { continue }
        do {
          if let event = try PanelEvent(event, decoder: decoder) { yield(event) }
        } catch { throw PanelError.notDscd }
      }
    } catch let error as URLError { throw Self.translate(error) }
    try Task.checkCancellation()
  }

  /// Runs `send` with the token added to `request`. If dscd turns down the
  /// session cookie (it expired, or dscd's token changed), signs in again
  /// and repeats the request once: a request answered with 401 did nothing.
  private func signedIn<T: Sendable>(
    _ request: URLRequest, _ send: @Sendable (URLRequest) async throws -> T
  ) async throws -> T {
    do {
      guard let token = credentials.token else { return try await send(request) }
      guard credentials.basic != nil else {
        var request = request
        request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        return try await send(request)
      }
      let attempt = try await signIn(token, replacing: nil)
      do {
        return try await send(request)
      } catch PanelError.unauthorized(.token) {
        _ = try await signIn(token, replacing: attempt)
        return try await send(request)
      }
    } catch let error as URLError {
      throw Self.translate(error)
    }
  }

  /// Gets the session cookie, unless a sign-in other than `old` already has
  /// or is about to.
  private func signIn(_ token: String, replacing old: Task<Void, any Error>?) async throws
    -> Task<Void, any Error>
  {
    let attempt: Task<Void, any Error>
    if let login, login != old {
      attempt = login
    } else {
      attempt = Task { [session, address] in
        let r = try Self.post(address, "api/v1/login", .object(["token": .string(token)]))
        let (data, response) = try await session.data(for: r)
        try Self.check(response) { data }
      }
      login = attempt
    }
    do {
      try await attempt.value
    } catch {
      if login == attempt { login = nil }
      throw error
    }
    return attempt
  }

  private static func check(
    _ response: URLResponse, accepting accepted: ClosedRange<Int> = 200...299, body: () -> Data
  ) throws {
    guard let response = response as? HTTPURLResponse else { throw PanelError.notDscd }
    switch response.statusCode {
    case accepted: return
    case 200..<400: throw PanelError.notDscd
    case 401:
      let scheme = response.value(forHTTPHeaderField: "WWW-Authenticate") ?? ""
      throw PanelError.unauthorized(scheme.lowercased().hasPrefix("basic") ? .basic : .token)
    case 429: throw PanelError.tooManySignIns
    default:
      struct Failure: Decodable { var error: String }
      let message = try? JSONDecoder().decode(Failure.self, from: body()).error
      throw PanelError.server(status: response.statusCode, message: message)
    }
  }

  private static func translate(_ error: URLError) -> any Error {
    error.code == .cancelled ? CancellationError() : PanelError.unreachable(error.code)
  }
}

// Setting up.

extension HTTPPanelClient {
  /// What a server needs to sign in.
  public struct Probe: Hashable, Sendable {
    /// Where the server really is, after any redirects.
    public var address: ServerAddress
    public var needsBasic: Bool
    /// Whether dscd needs its token, or nil if that's unknown because Basic
    /// auth comes first.
    public var needsToken: Bool?
  }

  /// Finds out how to sign in to the server at `address`. Pass `basic` once
  /// it is known, to see whether dscd also needs its token.
  public static func probe(_ address: ServerAddress, basic: Credentials.Basic? = nil) async throws
    -> Probe
  {
    try await probe(address, basic: basic, protocolClasses: nil)
  }

  static func probe(
    _ address: ServerAddress, basic: Credentials.Basic?, protocolClasses: [AnyClass]?
  ) async throws -> Probe {
    struct Session: Decodable {
      var authRequired: Bool
      var authenticated: Bool

      enum CodingKeys: String, CodingKey {
        case authRequired = "auth_required"
        case authenticated
      }
    }
    let path = "api/v1/session"
    let delegate = SessionDelegate(origin: address.url, basic: basic, followRedirects: true)
    let session = session(delegate, protocolClasses: protocolClasses)
    defer { session.finishTasksAndInvalidate() }
    do {
      let (data, response) = try await session.data(from: address.endpoint(path))
      guard let final = response.url?.absoluteString, final.hasSuffix(path),
        let found = try? ServerAddress(String(final.dropLast(path.count)))
      else { throw PanelError.notDscd }
      do {
        try check(response) { data }
      } catch PanelError.unauthorized(.basic) where basic == nil {
        return Probe(address: found, needsBasic: true, needsToken: nil)
      } catch PanelError.unauthorized(.basic) where found.url.scheme != address.url.scheme {
        // Redirected to https. The password goes only to the origin asked
        // for, so ask again there.
        return try await probe(found, basic: basic, protocolClasses: protocolClasses)
      }
      guard let s = try? JSONDecoder().decode(Session.self, from: data) else {
        throw PanelError.notDscd
      }
      return Probe(
        address: found, needsBasic: basic != nil, needsToken: s.authRequired && !s.authenticated)
    } catch let error as URLError {
      throw translate(error)
    }
  }
}

final class SessionDelegate: NSObject, URLSessionTaskDelegate, Sendable {
  private let origin: URL
  private let basic: Credentials.Basic?
  private let followRedirects: Bool

  init(origin: URL, basic: Credentials.Basic?, followRedirects: Bool) {
    self.origin = origin
    self.basic = basic
    self.followRedirects = followRedirects
  }

  func urlSession(
    _ session: URLSession, task: URLSessionTask, didReceive challenge: URLAuthenticationChallenge
  ) async -> (URLSession.AuthChallengeDisposition, URLCredential?) {
    let space = challenge.protectionSpace
    guard space.authenticationMethod == NSURLAuthenticationMethodHTTPBasic, !space.isProxy() else {
      return (.performDefaultHandling, nil)
    }
    guard let basic, challenge.previousFailureCount == 0, space.host == origin.host(),
      space.port == origin.effectivePort, space.protocol == origin.scheme
    else { return (.rejectProtectionSpace, nil) }  // the caller sees the 401
    return (
      .useCredential,
      URLCredential(user: basic.username, password: basic.password, persistence: .forSession)
    )
  }

  /// Redirects lose the Authorization header and can turn a POST into a GET,
  /// so only the probe follows them, and only to the same host.
  func urlSession(
    _ session: URLSession, task: URLSessionTask,
    willPerformHTTPRedirection response: HTTPURLResponse, newRequest request: URLRequest
  ) async -> URLRequest? {
    guard followRedirects, let url = request.url, url.host() == origin.host() else { return nil }
    let sameOrigin = url.scheme == origin.scheme && url.effectivePort == origin.effectivePort
    let upgrade = origin.scheme == "http" && url.scheme == "https"
    return sameOrigin || upgrade ? request : nil
  }
}

extension URL {
  fileprivate var effectivePort: Int { port ?? (scheme == "https" ? 443 : 80) }
}
