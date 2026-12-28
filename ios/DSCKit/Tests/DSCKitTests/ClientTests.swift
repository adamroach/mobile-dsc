import Foundation
import Synchronization
import Testing

@testable import DSCKit

/// Answers requests in-process. Each test uses its own host name.
final class StubProtocol: URLProtocol {
  struct Reply: Sendable {
    var status = 200
    var headers: [String: String] = [:]
    var body = ""
    /// Never finishes, like an event stream.
    var hangs = false
  }
  typealias Handler = @Sendable (URLRequest) -> Reply

  static let handlers = Mutex<[String: Handler]>([:])

  static func on(_ host: String, _ handler: @escaping Handler) {
    handlers.withLock { $0[host] = handler }
  }

  override class func canInit(with request: URLRequest) -> Bool { true }
  override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }
  override func stopLoading() {}
  override func startLoading() {
    let url = request.url!
    let reply = Self.handlers.withLock { $0[url.host()!] }!(request)
    let response = HTTPURLResponse(
      url: url, statusCode: reply.status, httpVersion: nil, headerFields: reply.headers)!
    if let location = reply.headers["Location"].flatMap(URL.init(string:)) {
      client?.urlProtocol(
        self, wasRedirectedTo: URLRequest(url: location), redirectResponse: response)
    }
    client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
    client?.urlProtocol(self, didLoad: Data(reply.body.utf8))
    if !reply.hangs { client?.urlProtocolDidFinishLoading(self) }
  }
}

/// A challenge needs one; nothing here calls it.
private final class Sender: NSObject, URLAuthenticationChallengeSender {
  func use(_ credential: URLCredential, for challenge: URLAuthenticationChallenge) {}
  func continueWithoutCredential(for challenge: URLAuthenticationChallenge) {}
  func cancel(_ challenge: URLAuthenticationChallenge) {}
}

@Suite(.timeLimit(.minutes(1)))
struct ClientTests {
  func client(_ host: String, token: String? = "tok", _ handler: @escaping StubProtocol.Handler)
    throws -> HTTPPanelClient
  {
    StubProtocol.on(host, handler)
    return HTTPPanelClient(
      address: try ServerAddress("https://\(host)/alarm"), credentials: Credentials(token: token),
      protocolClasses: [StubProtocol.self])
  }

  @Test func sendsTheTokenAndKeepsThePrefix() async throws {
    let c = try client("token.test") { r in
      #expect(r.url?.path() == "/alarm/api/v1/activity")
      #expect(r.value(forHTTPHeaderField: "Authorization") == "Bearer tok")
      return .init(body: "[]")
    }
    #expect(try await c.activity().isEmpty)
  }

  @Test func postsCommandsAsJSON() async throws {
    let c = try client("post.test", token: nil) { r in
      #expect(r.httpMethod == "POST" && r.url?.path() == "/alarm/api/v1/partitions/2/arm")
      #expect(r.value(forHTTPHeaderField: "Content-Type") == "application/json")
      #expect(r.value(forHTTPHeaderField: "Authorization") == nil)
      return .init(status: 202)
    }
    try await c.send(.arm(partition: 2, mode: .night))
  }

  @Test(arguments: [
    StubProtocol.Reply(status: 200, body: "<html>Sign in</html>"), .init(status: 204),
  ])
  func only202MeansThatACommandWasAcknowledged(_ reply: StubProtocol.Reply) async throws {
    let c = try client("not-\(reply.status).test") { _ in reply }
    await #expect(throws: PanelError.notDscd) { try await c.send(.panic(.fire)) }
  }

  @Test(arguments: [
    (
      StubProtocol.Reply(status: 401, headers: ["WWW-Authenticate": "Bearer realm=\"dscd\""]),
      PanelError.unauthorized(.token)
    ),
    (.init(status: 429, body: #"{"error":"slow down"}"#), .tooManySignIns),
    (
      .init(status: 503, body: #"{"error":"the IT-100 is not connected"}"#),
      .server(status: 503, message: "the IT-100 is not connected")
    ),
    (.init(status: 502, body: "<html>Bad Gateway</html>"), .server(status: 502, message: nil)),
    (.init(body: "<html>Welcome</html>"), .notDscd),
  ])
  func mapsErrors(_ reply: StubProtocol.Reply, _ error: PanelError) async throws {
    let c = try client("error-\(reply.status).test") { _ in reply }
    await #expect(throws: error) { try await c.state() }
  }

  @Test func eventStreamEndsWithAnError() async throws {
    let body = String(decoding: try fixture("events.txt"), as: UTF8.self)
    let c = try client("events.test") { _ in
      .init(headers: ["Content-Type": "text/event-stream"], body: body)
    }
    var count = 0
    await #expect(throws: PanelError.unreachable(.networkConnectionLost)) {
      for try await _ in c.events() { count += 1 }
    }
    #expect(count > 20)
  }

  @Test func signsInAgainOnceWhenTheSessionEnds() async throws {
    let log = Mutex<[String]>([])
    StubProtocol.on("session.test") { r in
      let path = r.url!.lastPathComponent
      let logins = log.withLock {
        $0.append(path)
        return $0.count { $0 == "login" }
      }
      if path == "login" { return .init(status: 204) }
      // The first session has ended, e.g. because dscd's token changed.
      return logins < 2
        ? .init(status: 401, headers: ["WWW-Authenticate": "Bearer"]) : .init(body: "[]")
    }
    let c = HTTPPanelClient(
      address: try ServerAddress("https://session.test"),
      credentials: Credentials(token: "tok", basic: .init(username: "u", password: "p")),
      protocolClasses: [StubProtocol.self])
    _ = try await c.activity()
    _ = try await c.activity()
    #expect(log.withLock { $0 } == ["login", "activity", "login", "activity", "activity"])
  }

  /// Not even on the same host: a redirected POST can become a GET, whose 200
  /// would look like success.
  @Test(arguments: [("stay.test", "stay.test"), ("leave.test", "elsewhere.test")])
  func apiRequestsDontFollowRedirects(_ from: String, _ to: String) async throws {
    let requests = Mutex(0)
    let handler: StubProtocol.Handler = { r in
      requests.withLock { $0 += 1 }
      return r.url!.path().hasPrefix("/moved/")
        ? .init(body: "[]")
        : .init(status: 302, headers: ["Location": "https://\(to)/moved/"])
    }
    let c = try client(from, handler)
    StubProtocol.on(to, handler)
    await #expect(throws: PanelError.notDscd) { try await c.activity() }
    await #expect(throws: PanelError.notDscd) { try await c.send(.panic(.fire)) }
    #expect(requests.withLock { $0 } == 2)
  }

  @Test func errorsAreReadable() {
    let codes: [URLError.Code] = [
      .timedOut, .cannotFindHost, .cannotConnectToHost, .notConnectedToInternet,
      .networkConnectionLost, .secureConnectionFailed, .serverCertificateUntrusted, .unknown,
    ]
    for code in codes {
      let text = PanelError.unreachable(code).localizedDescription
      #expect(!text.contains("NSURLError") && !text.contains("PanelError"), "\(text)")
    }
  }

  @Test func basicGoesOnlyToTheConfiguredOrigin() async throws {
    let basic = Credentials.Basic(username: "u", password: "p")
    let origin = try ServerAddress("https://home.test/alarm").url
    let delegate = SessionDelegate(origin: origin, basic: basic, followRedirects: true)
    func answer(_ host: String, _ port: Int, _ scheme: String, failures: Int = 0) async -> Bool {
      let space = URLProtectionSpace(
        host: host, port: port, protocol: scheme, realm: "x",
        authenticationMethod: NSURLAuthenticationMethodHTTPBasic)
      let challenge = URLAuthenticationChallenge(
        protectionSpace: space, proposedCredential: nil, previousFailureCount: failures,
        failureResponse: nil, error: nil, sender: Sender())
      let task = URLSession.shared.dataTask(with: origin)
      let (_, credential) = await delegate.urlSession(
        .shared, task: task, didReceive: challenge)
      return credential != nil
    }
    #expect(await answer("home.test", 443, "https"))
    #expect(await !answer("other.test", 443, "https"))
    #expect(await !answer("home.test", 8443, "https"))
    #expect(await !answer("home.test", 443, "http"))
    #expect(await !answer("home.test", 443, "https", failures: 1))
  }

  @Test func aSilentStreamEnds() async throws {
    StubProtocol.on("silent.test") { _ in
      .init(headers: ["Content-Type": "text/event-stream"], body: ": ping\n\n", hangs: true)
    }
    let c = HTTPPanelClient(
      address: try ServerAddress("https://silent.test"), credentials: Credentials(),
      streamTimeout: 0.3, protocolClasses: [StubProtocol.self])
    var events: [PanelEvent] = []
    let start = ContinuousClock.now
    await #expect(throws: PanelError.unreachable(.timedOut)) {
      for try await e in c.events() { events.append(e) }
    }
    #expect(events == [.ping])
    #expect(.now - start < .seconds(10), "ended by the stream's own limit")
  }

  /// Typed as http, redirected to https, and behind Basic auth.
  @Test func probeAsksAgainAfterAnUpgradeToHTTPS() async throws {
    let secure = Mutex(0)
    StubProtocol.on("upgrade") { r in
      if r.url!.scheme == "http" {
        return .init(status: 301, headers: ["Location": "https://upgrade/api/v1/session"])
      }
      // The redirected request can't carry the password.
      return secure.withLock {
        $0 += 1
        return $0 == 1
          ? .init(status: 401, headers: ["WWW-Authenticate": "Basic realm=x"])
          : .init(body: #"{"auth_required":true,"authenticated":true}"#)
      }
    }
    let p = try await HTTPPanelClient.probe(
      ServerAddress("http://upgrade"), basic: .init(username: "u", password: "p"),
      protocolClasses: [StubProtocol.self])
    #expect(p.address.url.absoluteString == "https://upgrade/" && p.needsToken == false)
  }

  @Test func probeFollowsRedirectsOnlyOnTheSameHost() async throws {
    StubProtocol.on("moved.test") { r in
      r.url!.path().hasPrefix("/new/")
        ? .init(body: #"{"auth_required":true,"authenticated":false}"#)
        : .init(status: 301, headers: ["Location": "https://moved.test/new/api/v1/session"])
    }
    let p = try await HTTPPanelClient.probe(
      ServerAddress("https://moved.test/old"), basic: nil, protocolClasses: [StubProtocol.self])
    #expect(p.address.url.absoluteString == "https://moved.test/new/" && p.needsToken == true)

    StubProtocol.on("away.test") { _ in
      .init(status: 301, headers: ["Location": "https://elsewhere2.test/api/v1/session"])
    }
    StubProtocol.on("elsewhere2.test") { _ in
      Issue.record("followed the redirect")
      return .init()
    }
    await #expect(throws: PanelError.notDscd) {
      try await HTTPPanelClient.probe(
        ServerAddress("https://away.test"), basic: nil, protocolClasses: [StubProtocol.self])
    }
  }
}
