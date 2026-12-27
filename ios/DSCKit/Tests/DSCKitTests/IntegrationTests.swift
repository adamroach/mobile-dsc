#if os(macOS)
  import Foundation
  import Testing

  @testable import DSCKit

  /// Runs against `make backend` (see ios/dev/backend.sh), in every sign-in
  /// mode: `make test-integration`.
  @Suite(
    .serialized, .timeLimit(.minutes(1)),
    .enabled(if: ProcessInfo.processInfo.environment["DSC_INTEGRATION"] == "1"))
  struct IntegrationTests {
    enum Mode: String, CaseIterable {
      case token = "http://127.0.0.1:18080"
      case basic = "http://127.0.0.1:18081/alarm"
      case both = "http://127.0.0.1:18082/alarm"

      var address: ServerAddress { get throws { try ServerAddress(rawValue) } }
      var credentials: Credentials {
        Credentials(
          token: self == .basic ? nil : "development-token",
          basic: self == .token ? nil : .init(username: "dev", password: "development"))
      }
      var client: HTTPPanelClient {
        get throws { HTTPPanelClient(address: try address, credentials: credentials) }
      }
    }

    /// Types a command into the simulated panel.
    func panel(_ command: String) throws {
      let p = Process()
      p.executableURL =
        URL(filePath: #filePath).deletingLastPathComponent()
        .appending(path: "../../../dev/backend.sh").standardized
      p.arguments = ["panel", command]
      p.standardOutput = FileHandle.nullDevice
      try p.run()
      p.waitUntilExit()
      #expect(p.terminationStatus == 0)
    }

    /// Reads events until one satisfies `match`.
    func wait(
      _ events: inout AsyncThrowingStream<PanelEvent, any Error>.Iterator,
      for match: (PanelEvent) -> Bool
    ) async throws {
      while let e = try await events.next() { if match(e) { return } }
      Issue.record("the stream ended")
    }

    @Test(arguments: Mode.allCases)
    func watchesAndCommands(_ mode: Mode) async throws {
      let c = try mode.client
      #expect(try await c.state().zones.count == 64)
      _ = try await c.activity()

      var events = c.events().makeAsyncIterator()
      guard case .state = try await events.next() else {
        Issue.record("the stream must start with the state")
        return
      }
      try panel("open 3")
      try await wait(&events) {
        if case .zone(let z) = $0 { z.number == 3 && z.open } else { false }
      }
      try panel("close 3")
      try await wait(&events) { if case .partition(let p) = $0 { p.ready } else { false } }

      try await c.send(.arm(partition: 1, mode: .stay))
      try await wait(&events) {
        if case .partition(let p) = $0 { p.status == .armedStay } else { false }
      }
      try await c.send(.disarm(partition: 1, code: "9999"))
      try await wait(&events) {
        if case .activity(let a) = $0 { a.event == "invalid_access_code" } else { false }
      }
      try await c.send(.disarm(partition: 1, code: "1234"))
      try await wait(&events) { if case .partition(let p) = $0 { p.ready } else { false } }
    }

    @Test(arguments: Mode.allCases)
    func reportsBadInputInDscdsWords(_ mode: Mode) async throws {
      await #expect(throws: PanelError.server(status: 400, message: "code must be 4 or 6 digits")) {
        try await mode.client.send(.disarm(partition: 1, code: "1"))
      }
    }

    @Test func namesTheRefusedSignIn() async throws {
      let bad = Credentials.Basic(username: "dev", password: "wrong")
      let good = Mode.both.credentials.basic
      let cases: [(Mode, Credentials, PanelError.Layer)] = [
        (.token, .init(token: "wrong"), .token),
        (.token, .init(), .token),
        (.basic, .init(basic: bad), .basic),
        (.basic, .init(), .basic),
        (.both, .init(token: "development-token", basic: bad), .basic),
        (.both, .init(token: "wrong", basic: good), .token),
        (.both, .init(basic: good), .token),
      ]
      for (mode, credentials, layer) in cases {
        let c = HTTPPanelClient(address: try mode.address, credentials: credentials)
        await #expect(throws: PanelError.unauthorized(layer), "\(mode) \(credentials)") {
          try await c.state()
        }
        await #expect(throws: PanelError.unauthorized(layer), "\(mode) \(credentials) events") {
          for try await _ in c.events() {}
        }
      }
    }

    @Test func concurrentRequestsShareOneSignIn() async throws {
      let c = try Mode.both.client
      try await withThrowingTaskGroup { group in
        for _ in 0..<8 { group.addTask { try await c.state().zones.count } }
        for try await n in group { #expect(n == 64) }
      }
    }

    @Test func probes() async throws {
      let basic = Mode.both.credentials.basic
      func probe(_ m: Mode, _ b: Credentials.Basic? = nil) async throws -> HTTPPanelClient.Probe {
        try await HTTPPanelClient.probe(m.address, basic: b)
      }
      #expect(
        try await probe(.token)
          == .init(address: Mode.token.address, needsBasic: false, needsToken: true))
      for m in [Mode.basic, .both] {
        #expect(
          try await probe(m) == .init(address: m.address, needsBasic: true, needsToken: nil))
      }
      #expect(try await probe(.basic, basic).needsToken == false)
      #expect(try await probe(.both, basic).needsToken == true)
      await #expect(throws: PanelError.unauthorized(.basic)) {
        try await probe(.basic, .init(username: "dev", password: "wrong"))
      }
      // A server without dscd, and none at all.
      await #expect(throws: PanelError.self) {
        try await HTTPPanelClient.probe(ServerAddress("http://127.0.0.1:18081/other"))
      }
      await #expect(throws: PanelError.unreachable(.cannotConnectToHost)) {
        try await HTTPPanelClient.probe(ServerAddress("http://127.0.0.1:18089"))
      }
    }

    /// The store's outcomes, and recovery when the panel's cable is pulled.
    @MainActor @Test func storeFollowsThePanel() async throws {
      let store = PanelStore(client: try Mode.both.client)
      defer { store.stop() }
      func until(_ condition: () -> Bool) async throws {
        while !condition() { try await Task.sleep(for: .milliseconds(5)) }
      }
      store.start()
      try await until { store.isCurrent && !store.activity.isEmpty }

      #expect(try await store.perform(.arm(partition: 1, mode: .away)) == .confirmed)
      #expect(
        try await store.perform(.disarm(partition: 1, code: "9999")) == .refused(.invalidCode))
      #expect(try await store.perform(.disarm(partition: 1, code: "1234")) == .confirmed)

      try panel("open 2")
      try await until { store.state?.openZones.map(\.number) == [2] }
      #expect(
        try await store.perform(.arm(partition: 1, mode: .away)) == .refused(.failedToArm))
      try panel("close 2")
      try await until { store.state?.summary == .ready }

      try panel("drop")
      try await until { !store.isCurrent }
      #expect(store.phase == .live && store.state?.summary == .offline)
      await #expect(throws: PanelError.self) {
        try await store.perform(.arm(partition: 1, mode: .away))
      }
      try await until { store.isCurrent }
    }
  }
#endif
