import Foundation
import Testing

@testable import DSCKit

/// The fixtures were captured from dscd with it100sim.
struct ModelTests {
  @Test func decodesState() throws {
    let s = try JSONDecoder.dscd().decode(PanelState.self, from: fixture("state.json"))
    #expect(s.zones.map(\.number) == Array(1...64))
    #expect(s.zones[2].name == "Back Door" && s.zones[2].alarm)
    #expect(s.zones[3].tamper && s.zones[3].changed == nil)
    #expect(s.partitions[0].status == .alarm && s.partitions[0].armMode == "stay")
    #expect(s.troubles.active.map(\.id) == ["ac"])
    #expect(s.keypad.lcd == ["System Ready Ent", "er Your Code    "])
    #expect(s.firmware == "010102")
  }

  @Test func decodesActivity() throws {
    let a = try JSONDecoder.dscd().decode([Activity].self, from: fixture("activity.json"))
    let alarm = try #require(a.last)
    #expect(alarm.event == "partition_in_alarm" && alarm.severity == .alarm)
    #expect(a.first { $0.event == "partition_armed" }?.fields?["Mode"]?.string == "stay")
  }

  @Test(arguments: [
    ("2026-12-27T14:59:19Z", 0.0),
    ("2026-12-27T08:59:19-06:00", 0.0),
    ("2026-12-27T14:59:19.5Z", 0.5),
    ("2026-12-27T08:59:19.75871-06:00", 0.75871),
    ("2026-12-27T14:59:19.123456789Z", 0.123456789),
  ])
  func parsesGoTimes(_ text: String, _ fraction: Double) throws {
    let date = try #require(Date(rfc3339: text))
    let whole = Date(timeIntervalSince1970: 1_798_383_559)
    #expect(abs(date.timeIntervalSince(whole) - fraction) < 1e-6)
  }

  @Test(arguments: ["", "yesterday", "2026-12-27T14:59:19.Z", "2026-12-27"])
  func rejectsBadTimes(_ text: String) {
    #expect(Date(rfc3339: text) == nil)
  }

  @Test func unknownValuesDecode() throws {
    let json = """
      {"number":1,"name":"Home","named":true,"status":"armed_by_robot","ready":false,
       "ready_to_force_arm":false,"armed":true,"alarm":false,"exit_delay":false,
       "entry_delay":false,"trouble":false,"lockout":false,"new_field":[1]}
      """
    let p = try JSONDecoder.dscd().decode(Partition.self, from: Data(json.utf8))
    #expect(p.status.rawValue == "armed_by_robot")
  }
}
