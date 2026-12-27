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
    client?.urlProtocolDidFinishLoading(self)
  }
}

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

  @Test func apiRequestsDontFollowRedirects() async throws {
    let c = try client("redirect.test") { _ in
      .init(status: 302, headers: ["Location": "https://elsewhere.test/api/v1/state"])
    }
    StubProtocol.on("elsewhere.test") { _ in
      Issue.record("followed the redirect")
      return .init()
    }
    await #expect(throws: PanelError.notDscd) { try await c.state() }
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
