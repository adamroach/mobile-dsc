import Foundation

// What the state means to a person, as in dscd's dashboard (go-dsc
// internal/httpapi/web/app.js).

extension Zone {
  public var needsAttention: Bool { alarm || tamper || fault || lowBattery }

  /// How recently a closed zone was open, from 1 (the last minute) to 0 (12
  /// hours ago or unknown), falling evenly on a logarithmic scale.
  public func recency(at now: Date = .now) -> Double {
    guard seen, !open, let changed else { return 0 }
    let (full, gone) = (60.0, 12 * 3600.0)
    let age = max(now.timeIntervalSince(changed), full)
    guard age < gone else { return 0 }
    return 1 - log(age / full) / log(gone / full)
  }
}

extension Partition {
  /// Whether there is something to disarm: it's armed, arming or in alarm.
  public var canDisarm: Bool { armed || alarm || exitDelay || entryDelay }
  public var canArm: Bool { !canDisarm && (ready || readyToForceArm) }
}

extension PanelState {
  /// The system as a whole, most urgent first.
  public enum Summary: Hashable, Sendable {
    /// dscd or the IT-100 can't reach the panel, so nothing here is live.
    case offline
    /// The panel hasn't reported its partitions yet.
    case unknown
    case alarm
    case entryDelay
    case exitDelay
    case armed
    case partlyArmed
    case ready
    case notReady(openZones: Int)
  }

  public var summary: Summary {
    guard isReachable else { return .offline }
    if partitions.isEmpty { return .unknown }
    if partitions.contains(where: \.alarm) { return .alarm }
    if partitions.contains(where: \.entryDelay) { return .entryDelay }
    if partitions.contains(where: \.exitDelay) { return .exitDelay }
    if partitions.contains(where: \.armed) {
      return partitions.allSatisfy(\.armed) ? .armed : .partlyArmed
    }
    if partitions.allSatisfy(\.ready) { return .ready }
    return .notReady(openZones: openZones.count)
  }

  /// Whether changes at the panel get through to dscd. With a Keybus fault
  /// the IT-100 answers, but knows nothing new.
  public var isReachable: Bool { link.connected && !hasKeybusFault }
  public var hasKeybusFault: Bool { troubles.active.contains { $0.id == "keybus" } }

  /// Whether the panel has reported any zone. Until then, no open zones
  /// doesn't mean that everything is closed.
  public var hasReportedZones: Bool { zones.contains(where: \.seen) }

  public var openZones: [Zone] { zones.filter(\.open) }
  public var alarmZones: [Zone] { zones.filter(\.alarm) }

  /// Zones worth listing. Once any zone has a real name, the unnamed ones
  /// are probably unused, and show only when something is up with them.
  public func listedZones(includingUnnamed: Bool = false) -> [Zone] {
    guard !includingUnnamed, zones.contains(where: \.named) else {
      return zones.filter { $0.seen || $0.named }
    }
    return zones.filter { $0.named || $0.open || $0.needsAttention }
  }

  /// Partitions whose trouble light is on although the IT-100 reported no
  /// trouble. Pressing *2 on the keypad shows what it is.
  public var unexplainedTrouble: [Partition] {
    let explained =
      !troubles.active.isEmpty || zones.contains { $0.lowBattery || $0.tamper || $0.fault }
    return explained ? [] : partitions.filter(\.trouble)
  }
}
