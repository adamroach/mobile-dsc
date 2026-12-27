import Foundation

/// A pretend panel in memory, with every feature, for trying the app
/// without a server. Its access code is 1234.
public actor DemoClient: PanelClient {
  public static let accessCode = "1234"

  /// Something a person can make happen in the pretend house.
  public enum Happening: Sendable, CaseIterable {
    case backDoor, powerFailure
  }

  private var current: PanelState
  private var history: [Activity] = []
  private var watchers: [UUID: AsyncThrowingStream<PanelEvent, any Error>.Continuation] = [:]
  /// The exit or entry delay running on each partition.
  private var delays: [Int: Task<Void, Never>] = [:]
  private var typed = ""
  private let delay: Duration

  /// The zones each partition covers.
  private static let house = [1: Set(1...8), 2: Set(9...10)]

  public init(delay: Duration = .seconds(15)) {
    self.delay = delay
    let now = Date.now
    let names = [
      "Front Door", "Garage Door", "Back Door", "Kitchen Window", "Living Room Motion",
      "Basement Smoke", "Bedroom Window", "Patio Door", "Workshop Door", "Workshop Motion",
    ]
    var zones = names.enumerated().map { i, name in
      Zone(number: i + 1, name: name, changed: now.addingTimeInterval(-Double(i * i + 1) * 1500))
    }
    zones[6].lowBattery = true
    zones += (11...64).map { Zone(number: $0, name: "Zone \($0)", named: false) }
    current = PanelState(
      time: now, link: Link(connected: true, since: now.addingTimeInterval(-86_400 * 3)),
      zones: zones,
      partitions: [
        Partition(
          number: 1, name: "House", status: .ready, ready: true, lastUserName: "Alex",
          changed: now.addingTimeInterval(-3 * 3600)),
        Partition(
          number: 2, name: "Workshop", status: .armedAway, armed: true, armMode: "away",
          lastUserName: "Sam", changed: now.addingTimeInterval(-20 * 3600)),
      ],
      keypad: Self.keypad("System is Ready", "to Arm", ready: true),
      thermostats: [Thermostat(number: 1, indoor: 21, outdoor: 4, coolPoint: 25, heatPoint: 20)],
      firmware: "Demo")
    history = [
      Self.entry(
        "user_closing", now.addingTimeInterval(-20 * 3600), partition: (2, "Workshop"), user: "Sam"),
      Self.entry(
        "user_opening", now.addingTimeInterval(-3 * 3600), partition: (1, "House"), user: "Alex"),
      Self.entry("zone_open", now.addingTimeInterval(-1560), zone: (1, "Front Door")),
      Self.entry("zone_restored", now.addingTimeInterval(-1500), zone: (1, "Front Door")),
    ]
  }

  // PanelClient.

  public func state() -> PanelState { current }
  public func activity() -> [Activity] { history }

  public nonisolated func events() -> AsyncThrowingStream<PanelEvent, any Error> {
    let (stream, continuation) = AsyncThrowingStream<PanelEvent, any Error>.makeStream()
    let id = UUID()
    continuation.onTermination = { _ in Task { await self.forget(id) } }
    Task { await self.watch(id, continuation) }
    return stream
  }

  private func watch(
    _ id: UUID, _ c: AsyncThrowingStream<PanelEvent, any Error>.Continuation
  ) {
    if case .terminated = c.yield(.state(current)) { return }
    watchers[id] = c
  }

  private func forget(_ id: UUID) { watchers[id] = nil }

  public func send(_ command: PanelCommand) throws {
    switch command {
    case .arm(let p, let mode): try arm(p, mode)
    case .disarm(let p, let code):
      guard PanelCommand.isValidCode(code) else {
        throw PanelError.server(status: 400, message: "code must be 4 or 6 digits")
      }
      try disarm(p, code)
    case .output(let p, let n):
      record("command_output", title: "Command output \(n)", partition: try partition(p))
    case .keys(let keys, let hold): press(keys, hold: hold)
    case .panic(let type):
      record("panic_key_alarm", title: "\(type.rawValue.capitalized) alarm", severity: .alarm)
      raiseAlarm(1)
    }
  }

  // What happens in the house.

  public func isHappening(_ h: Happening) -> Bool {
    switch h {
    case .backDoor: current.zones[2].open
    case .powerFailure: !current.troubles.active.isEmpty
    }
  }

  public func toggle(_ h: Happening) {
    switch h {
    case .backDoor: setZone(3, open: !current.zones[2].open)
    case .powerFailure:
      let failing = current.troubles.active.isEmpty
      update(
        .troubles(Troubles(active: failing ? [Trouble(id: "ac", title: "AC power failure")] : [])))
      record(
        failing ? "panel_ac_trouble" : "panel_ac_restore",
        title: failing ? "AC power failure" : "AC power restored",
        severity: failing ? .trouble : .info)
    }
  }

  private func setZone(_ n: Int, open: Bool) {
    var z = current.zones[n - 1]
    z.open = open
    z.changed = .now
    update(.zone(z))
    record(open ? "zone_open" : "zone_restored", zone: z)
    guard let p = current.partitions.first(where: { Self.house[$0.number]!.contains(n) }) else {
      return
    }
    if p.armed, open, !p.alarm, !p.entryDelay {
      change(p.number) { $0.entryDelay = true }
      record("entry_delay_in_progress", partition: p)
      after(p.number) { await $0.entryDelayEnded(p.number, zone: n) }
    } else if !p.canDisarm {
      change(p.number) { _ in }
    }
  }

  private func entryDelayEnded(_ p: Int, zone n: Int) {
    var z = current.zones[n - 1]
    z.alarm = true
    update(.zone(z))
    record("zone_alarm", severity: .alarm, zone: z)
    raiseAlarm(p)
  }

  private func raiseAlarm(_ n: Int) {
    guard let p = current.partitions.first(where: { $0.number == n }) else { return }
    change(n) {
      $0.alarm = true
      $0.entryDelay = false
    }
    record("partition_in_alarm", severity: .alarm, partition: p)
  }

  private func arm(_ n: Int, _ mode: ArmMode) throws {
    let p = try partition(n)
    guard p.ready, !p.canDisarm else {
      record("fail_to_arm", title: "Fail to arm", severity: .trouble, partition: p)
      return
    }
    if mode == .night {
      armed(n, mode)
    } else {
      change(n) { $0.exitDelay = true }
      record("exit_delay_in_progress", partition: p)
      after(n) { await $0.armed(n, mode) }
    }
  }

  private func armed(_ n: Int, _ mode: ArmMode) {
    change(n) {
      $0.exitDelay = false
      $0.armed = true
      $0.armMode = [.away: "away", .stay: "stay", .night: "zero_entry_stay"][mode]
      $0.lastUserName = nil
      $0.changed = .now
    }
    guard let p = try? partition(n) else { return }
    record(
      "partition_armed", partition: p,
      fields: ["Mode": .string(p.armMode!.replacing("_", with: "-"))])
  }

  private func disarm(_ n: Int, _ code: String) throws {
    let p = try partition(n)
    guard code == Self.accessCode else {
      record("invalid_access_code", title: "Invalid access code", severity: .trouble, partition: p)
      return
    }
    delays[n]?.cancel()
    for var z in current.zones where z.alarm && Self.house[n]!.contains(z.number) {
      z.alarm = false
      update(.zone(z))
    }
    change(n) {
      $0.armed = false
      $0.armMode = nil
      $0.alarm = false
      $0.exitDelay = false
      $0.entryDelay = false
      $0.lastUserName = "Alex"
      $0.changed = .now
    }
    record("user_opening", partition: p, user: "Alex")
  }

  /// Shows typed digits as stars, and takes the access code as a toggle.
  private func press(_ keys: String, hold: Bool) {
    if hold {
      if keys == "a" { try? arm(1, .stay) }
      if keys == "b" { try? arm(1, .away) }
      return
    }
    for key in keys {
      if key == "#" { typed = "" } else { typed.append(key) }
      if typed == Self.accessCode {
        typed = ""
        let p = current.partitions[0]
        if p.canDisarm { try? disarm(1, Self.accessCode) } else { try? arm(1, .away) }
      }
      if typed.count >= 16 { typed = "" }
    }
    refreshKeypad()
  }

  // Plumbing.

  private func partition(_ n: Int) throws -> Partition {
    guard let p = current.partitions.first(where: { $0.number == n }) else {
      throw PanelError.server(status: 404, message: "the panel hasn't reported partition \(n)")
    }
    return p
  }

  /// Changes a partition, and works out what follows from its flags.
  private func change(_ n: Int, _ edit: (inout Partition) -> Void) {
    guard var p = try? partition(n) else { return }
    edit(&p)
    let open = current.zones.contains { $0.open && Self.house[n]!.contains($0.number) }
    p.ready = !p.armed && !p.alarm && !open
    p.status =
      p.alarm
      ? .alarm
      : p.entryDelay
        ? .entryDelay
        : p.exitDelay
          ? .exitDelay
          : p.armed ? .init(rawValue: "armed_\(p.armMode ?? "")") : p.ready ? .ready : .notReady
    update(.partition(p))
    if n == 1 { refreshKeypad() }
  }

  private func refreshKeypad() {
    let p = current.partitions[0]
    let k: Keypad =
      if !typed.isEmpty {
        Self.keypad(
          "Enter Your", "Access Code \(String(repeating: "*", count: min(typed.count, 4)))",
          ready: p.ready, armed: p.armed)
      } else if p.alarm {
        Self.keypad("Alarm Occurred", "< > for Details", armed: p.armed)
      } else if p.entryDelay {
        Self.keypad("Entry Delay", "Enter Your Code", armed: true)
      } else if p.exitDelay {
        Self.keypad("Exit Delay", "in Progress", ready: true)
      } else if p.armed {
        Self.keypad(
          "System Armed", p.armMode == "away" ? "in Away Mode" : "in Stay Mode", armed: true)
      } else if p.ready {
        Self.keypad("System is Ready", "to Arm", ready: true)
      } else {
        Self.keypad("Secure System", "Before Arming")
      }
    if k != current.keypad { update(.keypad(k)) }
  }

  private static func keypad(_ a: String, _ b: String, ready: Bool = false, armed: Bool = false)
    -> Keypad
  {
    Keypad(
      lcd: [a, b].map { $0.padding(toLength: 16, withPad: " ", startingAt: 0) },
      leds: ["ready": ready ? .on : .off, "armed": armed ? .on : .off, "ac": .on])
  }

  private func after(_ partition: Int, _ action: @escaping @Sendable (DemoClient) async -> Void) {
    delays[partition]?.cancel()
    delays[partition] = Task { [delay, weak self] in
      guard (try? await Task.sleep(for: delay)) != nil, let self else { return }
      await action(self)
    }
  }

  private func update(_ e: PanelEvent) {
    current.apply(e)
    current.time = .now
    for w in watchers.values { w.yield(e) }
  }

  private func record(
    _ event: String, title: String = "", severity: Activity.Severity = .info, zone: Zone? = nil,
    partition: Partition? = nil, user: String? = nil, fields: [String: JSONValue]? = nil
  ) {
    var a = Self.entry(
      event, .now, title: title, severity: severity, zone: zone.map { ($0.number, $0.name) },
      partition: partition.map { ($0.number, $0.name) }, user: user)
    a.fields = fields
    history.append(a)
    update(.activity(a))
  }

  private static func entry(
    _ event: String, _ time: Date, title: String = "", severity: Activity.Severity = .info,
    zone: (Int, String)? = nil, partition: (Int, String)? = nil, user: String? = nil
  ) -> Activity {
    Activity(
      time: time, event: event, title: title, severity: severity, zone: zone?.0, zoneName: zone?.1,
      partition: partition?.0, partitionName: partition?.1, userName: user)
  }
}
