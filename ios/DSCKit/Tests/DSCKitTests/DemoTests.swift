import Foundation
import Testing

@testable import DSCKit

/// The demo has to behave like dscd, since it's what reviewers see.
@MainActor @Suite(.timeLimit(.minutes(1)))
struct DemoTests {
  let client = DemoClient(delay: .milliseconds(30))
  let store: PanelStore

  init() { store = PanelStore(client: client) }

  func until(_ condition: () -> Bool) async throws {
    while !condition() { try await Task.sleep(for: .milliseconds(1)) }
  }

  func house() -> Partition { store.state!.partitions[0] }

  @Test func armsAndDisarms() async throws {
    store.start()
    try await until { store.isCurrent && !store.activity.isEmpty }
    #expect(try await store.perform(.arm(partition: 1, mode: .away)) == .confirmed)
    #expect(house().status == .exitDelay)
    try await until { house().status == .armedAway }
    #expect(
      try await store.perform(.disarm(partition: 1, code: "9999")) == .refused(.invalidCode))
    #expect(try await store.perform(.disarm(partition: 1, code: "1234")) == .confirmed)
    #expect(house().status == .ready && store.state?.partitions[1].armed == true)
  }

  @Test func openingADoorWhileArmedRaisesTheAlarm() async throws {
    store.start()
    try await until { store.isCurrent }
    #expect(try await store.perform(.arm(partition: 1, mode: .night)) == .confirmed)
    #expect(house().status == .armedStayInstant)
    await client.toggle(.backDoor)
    try await until { house().status == .entryDelay }
    try await until { house().status == .alarm }
    #expect(store.state?.alarmZones.map(\.name) == ["Back Door"])
    #expect(try await store.perform(.disarm(partition: 1, code: "1234")) == .confirmed)
    #expect(house().status == .notReady && store.state?.alarmZones.isEmpty == true)
    #expect(try await store.perform(.arm(partition: 1, mode: .away)) == .refused(.failedToArm))
  }

  @Test func disarmingCancelsTheExitDelay() async throws {
    store.start()
    try await until { store.isCurrent }
    _ = try await store.perform(.arm(partition: 1, mode: .stay))
    _ = try await store.perform(.disarm(partition: 1, code: "1234"))
    try await Task.sleep(for: .milliseconds(80))
    #expect(house().status == .ready)
  }

  @Test func keypadTakesTheCode() async throws {
    store.start()
    try await until { store.isCurrent }
    for key in "12" { _ = try await store.perform(.keys(String(key))) }
    try await until { store.state?.keypad.lcd[1].hasSuffix("**  ") == true }
    for key in "34" { _ = try await store.perform(.keys(String(key))) }
    try await until { house().status == .armedAway }
    _ = try await store.perform(.panic(.fire))
    try await until { house().status == .alarm }
  }
}
