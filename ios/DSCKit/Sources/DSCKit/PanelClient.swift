import Foundation

/// A connection to a panel: dscd's API, or a stand-in for it.
public protocol PanelClient: Sendable {
  func state() async throws -> PanelState
  /// Recent activity, oldest first.
  func activity() async throws -> [Activity]
  /// The state, then every change, until the connection ends or the
  /// consumer stops. It always ends by throwing, unless cancelled.
  func events() -> AsyncThrowingStream<PanelEvent, any Error>
  /// Sends a command. Returning means the IT-100 acknowledged it, not that
  /// the panel did it; `PanelStore.perform` waits for that.
  func send(_ command: PanelCommand) async throws
}

public enum ArmMode: String, Sendable, CaseIterable, Codable {
  case stay, away
  /// Stay, with no entry delay.
  case night
}

public enum PanicType: String, Sendable, CaseIterable, Codable {
  case fire, ambulance, police
}

public enum PanelCommand: Hashable, Sendable {
  case arm(partition: Int, mode: ArmMode)
  case disarm(partition: Int, code: String)
  case output(partition: Int, number: Int)
  /// Presses keys in turn, or holds a single key.
  case keys(String, hold: Bool = false)
  case panic(PanicType)

  /// Whether `code` could be an access code: 4 or 6 digits.
  public static func isValidCode(_ code: String) -> Bool {
    [4, 6].contains(code.utf8.count) && code.utf8.allSatisfy { (48...57).contains($0) }
  }

  var path: String {
    switch self {
    case .arm(let p, _): "api/v1/partitions/\(p)/arm"
    case .disarm(let p, _): "api/v1/partitions/\(p)/disarm"
    case .output(let p, let n): "api/v1/partitions/\(p)/outputs/\(n)"
    case .keys: "api/v1/keypad/keys"
    case .panic: "api/v1/panic"
    }
  }

  var body: JSONValue {
    switch self {
    case .arm(_, let mode): .object(["mode": .string(mode.rawValue)])
    case .disarm(_, let code): .object(["code": .string(code)])
    case .output: .object([:])
    case .keys(let keys, let hold): .object(["keys": .string(keys), "hold": .bool(hold)])
    case .panic(let type): .object(["type": .string(type.rawValue)])
    }
  }
}

// Access codes and keys (which may be a code) stay out of logs.
extension PanelCommand: CustomStringConvertible, CustomDebugStringConvertible, CustomReflectable {
  public var description: String { path }
  public var debugDescription: String { path }
  public var customMirror: Mirror { Mirror(self, children: [:]) }
}

/// Why a request failed.
public enum PanelError: Error, Hashable, Sendable {
  /// Which of the two sign-ins was refused.
  public enum Layer: Sendable {
    /// dscd's token.
    case token
    /// The reverse proxy's user name and password.
    case basic
  }

  case unauthorized(Layer)
  /// dscd limits failed sign-ins to 10 a minute.
  case tooManySignIns
  /// An HTTP error, with dscd's message unless a proxy answered for it.
  case server(status: Int, message: String?)
  /// Something answered, but not like dscd.
  case notDscd
  case unreachable(URLError.Code)
}

extension PanelError: LocalizedError {
  public var errorDescription: String? {
    switch self {
    case .unauthorized(.token): String(localized: "The server didn’t accept the token.")
    case .unauthorized(.basic):
      String(localized: "The server didn’t accept the user name and password.")
    case .tooManySignIns:
      String(localized: "Too many failed sign-ins. Try again in a minute.")
    case .server(_, let message?): message.prefix(1).uppercased() + message.dropFirst() + "."
    case .server(let status, nil):
      String(localized: "The server answered with an error (\(status)).")
    case .notDscd: String(localized: "There’s no dscd server at this address.")
    case .unreachable(let code): URLError(code).localizedDescription
    }
  }
}
