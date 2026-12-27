import Foundation

// The JSON model of dscd's API (go-dsc internal/view/model.go).
//
// Values that name a kind of thing (statuses, events, ...) are open: a value
// this version doesn't know decodes normally and matches none of the
// constants, so a newer dscd doesn't break the app.

/// Everything dscd knows about the panel.
public struct PanelState: Codable, Hashable, Sendable {
  public var time: Date
  public var link: Link
  /// All 64 zones, in order.
  public var zones: [Zone]
  /// The partitions the panel has reported.
  public var partitions: [Partition]
  public var keypad: Keypad
  public var troubles: Troubles
  public var thermostats: [Thermostat]
  public var firmware: String?

  public init(
    time: Date, link: Link, zones: [Zone], partitions: [Partition], keypad: Keypad = Keypad(),
    troubles: Troubles = Troubles(), thermostats: [Thermostat] = [], firmware: String? = nil
  ) {
    self.time = time
    self.link = link
    self.zones = zones
    self.partitions = partitions
    self.keypad = keypad
    self.troubles = troubles
    self.thermostats = thermostats
    self.firmware = firmware
  }
}

/// The connection between dscd and the IT-100.
public struct Link: Codable, Hashable, Sendable {
  public var connected: Bool
  /// When the link last went up or down, if it has since dscd started.
  public var since: Date?
  public var error: String?

  public init(connected: Bool, since: Date? = nil, error: String? = nil) {
    self.connected = connected
    self.since = since
    self.error = error
  }
}

public struct Zone: Codable, Hashable, Sendable, Identifiable {
  public var number: Int
  public var name: String
  /// Whether the zone has a real name, not just "Zone 7".
  public var named: Bool
  /// Whether the panel has reported the zone.
  public var seen: Bool
  public var open: Bool
  public var alarm: Bool
  public var tamper: Bool
  public var fault: Bool
  public var lowBattery: Bool
  /// When the zone last opened or closed, if known.
  public var changed: Date?

  public var id: Int { number }

  enum CodingKeys: String, CodingKey {
    case number, name, named, seen, open, alarm, tamper, fault, changed
    case lowBattery = "low_battery"
  }

  public init(
    number: Int, name: String, named: Bool = true, seen: Bool = true, open: Bool = false,
    alarm: Bool = false, tamper: Bool = false, fault: Bool = false, lowBattery: Bool = false,
    changed: Date? = nil
  ) {
    self.number = number
    self.name = name
    self.named = named
    self.seen = seen
    self.open = open
    self.alarm = alarm
    self.tamper = tamper
    self.fault = fault
    self.lowBattery = lowBattery
    self.changed = changed
  }
}

public struct Partition: Codable, Hashable, Sendable, Identifiable {
  /// The most important thing about a partition, as dscd ranks them.
  public struct Status: RawRepresentable, Codable, Hashable, Sendable {
    public let rawValue: String
    public init(rawValue: String) { self.rawValue = rawValue }

    public static let alarm = Status(rawValue: "alarm")
    public static let entryDelay = Status(rawValue: "entry_delay")
    public static let exitDelay = Status(rawValue: "exit_delay")
    public static let armedAway = Status(rawValue: "armed_away")
    public static let armedStay = Status(rawValue: "armed_stay")
    public static let armedAwayInstant = Status(rawValue: "armed_zero_entry_away")
    public static let armedStayInstant = Status(rawValue: "armed_zero_entry_stay")
    public static let ready = Status(rawValue: "ready")
    public static let readyToForceArm = Status(rawValue: "ready_to_force_arm")
    public static let notReady = Status(rawValue: "not_ready")
  }

  public var number: Int
  public var name: String
  public var named: Bool
  public var status: Status
  public var ready: Bool
  public var readyToForceArm: Bool
  public var armed: Bool
  public var armMode: String?
  public var alarm: Bool
  public var exitDelay: Bool
  public var entryDelay: Bool
  public var trouble: Bool
  public var lockout: Bool
  public var lastUser: Int?
  public var lastUserName: String?
  /// When the partition was last armed or disarmed, if known.
  public var changed: Date?

  public var id: Int { number }

  enum CodingKeys: String, CodingKey {
    case number, name, named, status, ready, armed, alarm, trouble, lockout, changed
    case readyToForceArm = "ready_to_force_arm"
    case armMode = "arm_mode"
    case exitDelay = "exit_delay"
    case entryDelay = "entry_delay"
    case lastUser = "last_user"
    case lastUserName = "last_user_name"
  }

  public init(
    number: Int, name: String, named: Bool = true, status: Status, ready: Bool = false,
    readyToForceArm: Bool = false, armed: Bool = false, armMode: String? = nil,
    alarm: Bool = false, exitDelay: Bool = false, entryDelay: Bool = false, trouble: Bool = false,
    lockout: Bool = false, lastUser: Int? = nil, lastUserName: String? = nil, changed: Date? = nil
  ) {
    self.number = number
    self.name = name
    self.named = named
    self.status = status
    self.ready = ready
    self.readyToForceArm = readyToForceArm
    self.armed = armed
    self.armMode = armMode
    self.alarm = alarm
    self.exitDelay = exitDelay
    self.entryDelay = entryDelay
    self.trouble = trouble
    self.lockout = lockout
    self.lastUser = lastUser
    self.lastUserName = lastUserName
    self.changed = changed
  }
}

/// The virtual keypad's display and lights.
public struct Keypad: Codable, Hashable, Sendable {
  public struct LED: RawRepresentable, Codable, Hashable, Sendable {
    public let rawValue: String
    public init(rawValue: String) { self.rawValue = rawValue }

    public static let off = LED(rawValue: "off")
    public static let on = LED(rawValue: "on")
    public static let flashing = LED(rawValue: "flashing")
  }

  public struct Cursor: Codable, Hashable, Sendable {
    public struct Kind: RawRepresentable, Codable, Hashable, Sendable {
      public let rawValue: String
      public init(rawValue: String) { self.rawValue = rawValue }

      public static let off = Kind(rawValue: "off")
      public static let underline = Kind(rawValue: "underline")
      public static let block = Kind(rawValue: "block")
    }

    public var type: Kind
    public var line: Int
    public var column: Int

    public init(type: Kind = .off, line: Int = 0, column: Int = 0) {
      self.type = type
      self.line = line
      self.column = column
    }
  }

  /// Two lines of 16 characters.
  public var lcd: [String]
  /// ready, armed, memory, bypass, trouble, program, fire, backlight and ac.
  public var leds: [String: LED]
  public var cursor: Cursor

  public init(lcd: [String] = ["", ""], leds: [String: LED] = [:], cursor: Cursor = Cursor()) {
    self.lcd = lcd
    self.leds = leds
    self.cursor = cursor
  }
}

public struct Troubles: Codable, Hashable, Sendable {
  public var active: [Trouble]
  public init(active: [Trouble] = []) { self.active = active }
}

public struct Trouble: Codable, Hashable, Sendable, Identifiable {
  public var id: String
  public var title: String

  public init(id: String, title: String) {
    self.id = id
    self.title = title
  }
}

/// One thermostat's readings, in the panel's units.
public struct Thermostat: Codable, Hashable, Sendable, Identifiable {
  public var number: Int
  public var indoor: Int
  public var outdoor: Int
  public var coolPoint: Int
  public var heatPoint: Int

  public var id: Int { number }

  enum CodingKeys: String, CodingKey {
    case number, indoor, outdoor
    case coolPoint = "cool_point"
    case heatPoint = "heat_point"
  }

  public init(number: Int, indoor: Int, outdoor: Int, coolPoint: Int, heatPoint: Int) {
    self.number = number
    self.indoor = indoor
    self.outdoor = outdoor
    self.coolPoint = coolPoint
    self.heatPoint = heatPoint
  }
}

/// Something that happened, for the activity feed.
public struct Activity: Codable, Hashable, Sendable {
  public struct Severity: RawRepresentable, Codable, Hashable, Sendable {
    public let rawValue: String
    public init(rawValue: String) { self.rawValue = rawValue }

    public static let info = Severity(rawValue: "info")
    public static let trouble = Severity(rawValue: "trouble")
    public static let alarm = Severity(rawValue: "alarm")
  }

  public var time: Date
  /// What happened, e.g. zone_open or link_down.
  public var event: String
  public var code: Int?
  public var title: String
  public var severity: Severity
  public var zone: Int?
  public var zoneName: String?
  public var partition: Int?
  public var partitionName: String?
  public var user: Int?
  public var userName: String?
  public var fields: [String: JSONValue]?

  enum CodingKeys: String, CodingKey {
    case time, event, code, title, severity, zone, partition, user, fields
    case zoneName = "zone_name"
    case partitionName = "partition_name"
    case userName = "user_name"
  }

  public init(
    time: Date, event: String, code: Int? = nil, title: String, severity: Severity = .info,
    zone: Int? = nil, zoneName: String? = nil, partition: Int? = nil, partitionName: String? = nil,
    user: Int? = nil, userName: String? = nil, fields: [String: JSONValue]? = nil
  ) {
    self.time = time
    self.event = event
    self.code = code
    self.title = title
    self.severity = severity
    self.zone = zone
    self.zoneName = zoneName
    self.partition = partition
    self.partitionName = partitionName
    self.user = user
    self.userName = userName
    self.fields = fields
  }
}

/// Any JSON value: an activity's fields depend on its event.
public enum JSONValue: Codable, Hashable, Sendable {
  case null
  case bool(Bool)
  case number(Double)
  case string(String)
  case array([JSONValue])
  case object([String: JSONValue])

  public init(from decoder: any Decoder) throws {
    let c = try decoder.singleValueContainer()
    if c.decodeNil() {
      self = .null
    } else if let v = try? c.decode(Bool.self) {
      self = .bool(v)
    } else if let v = try? c.decode(Double.self) {
      self = .number(v)
    } else if let v = try? c.decode(String.self) {
      self = .string(v)
    } else if let v = try? c.decode([JSONValue].self) {
      self = .array(v)
    } else {
      self = .object(try c.decode([String: JSONValue].self))
    }
  }

  public func encode(to encoder: any Encoder) throws {
    var c = encoder.singleValueContainer()
    switch self {
    case .null: try c.encodeNil()
    case .bool(let v): try c.encode(v)
    case .number(let v): try c.encode(v)
    case .string(let v): try c.encode(v)
    case .array(let v): try c.encode(v)
    case .object(let v): try c.encode(v)
    }
  }

  public var string: String? { if case .string(let v) = self { v } else { nil } }
  public var number: Double? { if case .number(let v) = self { v } else { nil } }
  public var bool: Bool? { if case .bool(let v) = self { v } else { nil } }
}
