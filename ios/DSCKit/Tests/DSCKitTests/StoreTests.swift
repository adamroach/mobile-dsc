import Foundation
import Synchronization
import Testing

@testable import DSCKit

/// A client whose event stream and answers the test controls.
final class FakeClient: PanelClient {
  struct Model {
    var streams: [AsyncThrowingStream<PanelEvent, any Error>.Continuation] = []
    var sent: [PanelCommand] = []
    var activity: [Activity] = []
    var onSend: (@Sendable (FakeClient) async throws -> Void)?
  }
  let model = Mutex(Model())

  func state() async throws -> PanelState { ready }
  func activity() async throws -> [Activity] { model.withLock { $0.activity } }
  func events() -> AsyncThrowingStream<PanelEvent, any Error> {
    let (stream, continuation) = AsyncThrowingStream<PanelEvent, any Error>.makeStream()
    model.withLock { $0.streams.append(continuation) }
    return stream
  }
  func send(_ command: PanelCommand) async throws {
    let onSend = model.withLock {
      $0.sent.append(command)
      return $0.onSend
    }
    try await onSend?(self)
  }

  func emit(_ e: PanelEvent...) {
    let last = model.withLock { $0.streams.last }
    for e in e { last?.yield(e) }
  }
  func fail(_ e: PanelError) { model.withLock { $0.streams.last }?.finish(throwing: e) }
  var connections: Int { model.withLock { $0.streams.count } }
}

let ready = PanelState(
  time: .now, link: Link(connected: true), zones: [Zone(number: 1, name: "Door")],
  partitions: [Partition(number: 1, name: "Home", status: .ready, ready: true)])
let armed = Partition(number: 1, name: "Home", status: .armedStay, armed: true)

func entry(_ event: String, _ seconds: Double, partition: Int? = 1) -> Activity {
  Activity(
    time: Date(timeIntervalSince1970: seconds), event: event, title: event, partition: partition)
}

@MainActor @Suite(.timeLimit(.minutes(1)))
struct StoreTests {
  let client = FakeClient()
  let store: PanelStore

  init() {
    var t = PanelStore.Timing()
    t.outcome = .milliseconds(150)
    t.firstRetry = .milliseconds(5)
    t.maxRetry = .milliseconds(20)
    store = PanelStore(client: client, timing: t)
  }

  func until(_ condition: () -> Bool) async throws {
    while !condition() { try await Task.sleep(for: .milliseconds(1)) }
  }

  func connect() async throws {
    let n = client.connections
    store.start()
    try await until { client.connections > n }
    client.emit(.state(ready))
    try await until { store.phase == .live }
  }

  @Test func followsEvents() async throws {
    try await connect()
    #expect(store.isCurrent)
    client.emit(.zone(Zone(number: 1, name: "Door", open: true)))
    try await until { store.state?.openZones.count == 1 }
    client.emit(.link(Link(connected: false)))
    try await until { !store.isCurrent }
    #expect(store.phase == .live)
  }

  @Test func reconnectsAndKeepsTheOldStateMarkedStale() async throws {
    try await connect()
    client.fail(.unreachable(.timedOut))
    try await until { client.connections == 2 }
    #expect(store.phase == .reconnecting(.unreachable(.timedOut)))
    #expect(store.state != nil && !store.isCurrent)
    client.fail(.server(status: 502, message: nil))
    try await until { client.connections == 3 }
    #expect(store.phase == .reconnecting(.server(status: 502, message: nil)))
    client.emit(.state(ready))
    try await until { store.isCurrent }
  }

  /// The age shown is that of the last data, not of the latest failure.
  @Test func remembersWhenItLastHeard() async throws {
    try await connect()
    let heard = try #require(store.lastHeard)
    store.stop()
    try await Task.sleep(for: .milliseconds(50))
    store.start()
    #expect(store.phase == .connecting && store.lastHeard == heard)
    try await until { client.connections == 2 }
    client.fail(.unreachable(.notConnectedToInternet))
    try await until { client.connections == 3 }
    #expect(store.lastHeard == heard)
    client.emit(.ping)
    try await until { store.lastHeard != heard }
    #expect(!store.isCurrent, "a ping alone doesn't make old state live")
  }

  @Test func keybusFaultMeansNotCurrent() async throws {
    try await connect()
    let fault = Troubles(active: [Trouble(id: "keybus", title: "Keybus fault")])
    client.emit(.troubles(fault))
    try await until { !store.isCurrent }
    #expect(store.state?.summary == .offline)
    client.emit(.troubles(Troubles()))
    try await until { store.isCurrent }
  }

  @Test func stopsWhenSignInIsRefused() async throws {
    try await connect()
    client.fail(.unauthorized(.token))
    try await until { store.phase == .refused(.unauthorized(.token)) }
    try await Task.sleep(for: .milliseconds(50))
    #expect(client.connections == 1)
  }

  @Test func stopAndStartAgain() async throws {
    try await connect()
    store.stop()
    #expect(store.phase == .stopped && !store.isCurrent && store.state != nil)
    try await connect()
    #expect(store.isCurrent && client.connections == 2)
  }

  @Test func mergesActivityWithoutDuplicates() async throws {
    client.model.withLock { $0.activity = [entry("a", 1), entry("b", 2), entry("c", 2)] }
    try await connect()
    client.emit(.activity(entry("b", 2)), .activity(entry("d", 3)))
    try await until { store.activity.count == 4 }
    #expect(store.activity.first?.event == "d" && store.activity.last?.event == "a")
  }

  @Test func reportsOnlyNewEvents() async throws {
    var seen = 0
    store.onEvent = { _ in seen += 1 }
    try await connect()
    #expect(seen == 0)
    client.emit(.partition(armed))
    try await until { seen == 1 }
  }

  // Outcomes.

  @Test func confirmsArming() async throws {
    try await connect()
    client.model.withLock { $0.onSend = { $0.emit(.partition(armed)) } }
    #expect(try await store.perform(.arm(partition: 1, mode: .stay)) == .confirmed)
  }

  @Test func confirmsWhenTheAnswerOvertakesTheAcknowledgement() async throws {
    try await connect()
    let store = store
    client.model.withLock {
      $0.onSend = {
        $0.emit(.partition(armed))
        // Acknowledge only once the store has seen the answer.
        while await store.state?.partitions[0].armed != true { await Task.yield() }
      }
    }
    #expect(try await store.perform(.arm(partition: 1, mode: .stay)) == .confirmed)
  }

  @Test(
    arguments: [
      ("invalid_access_code", 1, PanelStore.Outcome.refused(.invalidCode)),
      ("keypad_lockout", nil, .refused(.lockedOut)),
      ("invalid_access_code", 2, .unconfirmed),  // about another partition
      ("zone_open", nil, .unconfirmed),
    ] as [(String, Int?, PanelStore.Outcome)])
  func reportsRefusals(_ event: String, _ partition: Int?, _ expected: PanelStore.Outcome)
    async throws
  {
    try await connect()
    client.emit(.partition(armed))
    client.model.withLock {
      $0.onSend = { $0.emit(.activity(entry(event, 1, partition: partition))) }
    }
    #expect(try await store.perform(.disarm(partition: 1, code: "9999")) == expected)
  }

  @Test func confirmsAcrossAReconnect() async throws {
    try await connect()
    client.model.withLock {
      $0.onSend = {
        $0.fail(.unreachable(.networkConnectionLost))
      }
    }
    async let outcome = store.perform(.arm(partition: 1, mode: .away))
    try await until { client.connections == 2 }
    var s = ready
    s.partitions = [armed]
    client.emit(.state(s))
    #expect(try await outcome == .confirmed)
  }

  @Test func failedCommandsThrowAndArentRepeated() async throws {
    try await connect()
    let error = PanelError.server(status: 502, message: "rejected")
    client.model.withLock { $0.onSend = { _ in throw error } }
    await #expect(throws: error) { try await store.perform(.arm(partition: 1, mode: .away)) }
    #expect(client.model.withLock { $0.sent.count } == 1)
  }

  /// The panel acted, but dscd's answer got lost.
  @Test(arguments: [
    PanelError.unreachable(.timedOut), .unreachable(.networkConnectionLost),
    .server(status: 504, message: "no answer"), .server(status: 502, message: nil),
  ])
  func aLostAcknowledgementIsNotAFailure(_ error: PanelError) async throws {
    try await connect()
    client.model.withLock {
      $0.onSend = {
        $0.emit(.partition(armed))
        throw error
      }
    }
    #expect(try await store.perform(.arm(partition: 1, mode: .stay)) == .confirmed)
    client.model.withLock { $0.onSend = { _ in throw error } }
    #expect(try await store.perform(.disarm(partition: 1, code: "1234")) == .unconfirmed)
    #expect(try await store.perform(.panic(.fire)) == .unconfirmed)
    #expect(client.model.withLock { $0.sent.count } == 3)
  }

  @Test func aKnownDeadLinkIsAFailure() async throws {
    try await connect()
    let error = PanelError.server(status: 503, message: "the IT-100 is not connected")
    client.model.withLock { $0.onSend = { _ in throw error } }
    #expect(try await store.perform(.panic(.fire)) == .unconfirmed)
    client.emit(.link(Link(connected: false)))
    try await until { !store.isCurrent }
    await #expect(throws: error) { try await store.perform(.panic(.fire)) }
  }

  @Test func cancellingStopsWaiting() async throws {
    try await connect()
    let task = Task { [store] in try await store.perform(.arm(partition: 1, mode: .away)) }
    try await until { client.model.withLock { $0.sent.count } == 1 }
    task.cancel()
    #expect(try await task.value == .unconfirmed)
  }
}

struct SummaryTests {
  let now = Date(timeIntervalSince1970: 1_000_000)

  func zone(_ secondsAgo: Double, open: Bool = false) -> Zone {
    Zone(number: 1, name: "Z", open: open, changed: now.addingTimeInterval(-secondsAgo))
  }

  @Test func recencyFades() {
    #expect(zone(10).recency(at: now) == 1)
    #expect(zone(12 * 3600).recency(at: now) == 0)
    #expect(zone(10, open: true).recency(at: now) == 0)
    let steps = [120, 600, 3600, 6 * 3600].map { zone($0).recency(at: now) }
    #expect(steps == steps.sorted(by: >) && steps.allSatisfy { 0 < $0 && $0 < 1 })
  }

  @Test func summarizesTheMostUrgent() {
    var s = ready
    #expect(s.summary == .ready)
    s.partitions.append(Partition(number: 2, name: "Shop", status: .armedAway, armed: true))
    #expect(s.summary == .partlyArmed)
    s.partitions[0].alarm = true
    #expect(s.summary == .alarm)
    s.link.connected = false
    #expect(s.summary == .offline)
    s.link.connected = true
    s.partitions = []
    #expect(s.summary == .unknown)
  }

  @Test func hidesUnnamedZonesUnlessTheyMatter() {
    var s = ready
    s.zones = [
      Zone(number: 1, name: "Door"), Zone(number: 2, name: "Zone 2", named: false),
      Zone(number: 3, name: "Zone 3", named: false, open: true),
    ]
    #expect(s.listedZones().map(\.number) == [1, 3])
    #expect(s.listedZones(includingUnnamed: true).count == 3)
    s.zones[0].named = false
    #expect(s.listedZones().count == 3)
  }

  @Test func explainsTroubleOnlyWhenKnown() {
    var s = ready
    s.partitions[0].trouble = true
    #expect(s.unexplainedTrouble.count == 1)
    s.troubles.active = [Trouble(id: "ac", title: "AC power failure")]
    #expect(s.unexplainedTrouble.isEmpty)
  }

  @Test func describesCapturedActivity() throws {
    let a = try JSONDecoder.dscd().decode([Activity].self, from: fixture("activity.json"))
    let text = a.map(\.text)
    for expected in [
      "Back Door opened", "Kitchen Window tampered with", "Home armed stay", "Alarm: Back Door",
      "Panel AC Trouble", "Invalid access code",
    ] { #expect(text.contains(expected)) }
  }
}
