import DSCKit
import SwiftUI

/// What the whole app shares: the panel it's connected to, and the things
/// that can appear over any screen.
@Observable
final class AppModel {
  enum Screen: Hashable { case panel, zones, keypad, activity }

  /// A message that needs acknowledging, such as a refused command.
  struct Problem: Identifiable {
    let id = UUID()
    var title: String
    var message: String
  }

  /// The panel in use, or nil until one is set up.
  private(set) var store: PanelStore?
  private(set) var configuration: ServerConfiguration?

  var screen = Screen.panel
  var showsSettings = false
  /// The partition whose disarm sheet is up.
  var disarming: Partition?
  var problem: Problem?

  private let configurations = ConfigurationStore(appGroup: AppGroup.id)
  private var isActive = false

  init() {
    #if DEBUG
      if let c = Self.launchConfiguration() { try? configurations.save(c) }
    #endif
    if let c = configurations.load() { use(c) }
  }

  /// Saves the configuration and connects.
  func connect(to configuration: ServerConfiguration) throws {
    try configurations.save(configuration)
    use(configuration)
  }

  private func use(_ configuration: ServerConfiguration) {
    self.configuration = configuration
    replaceStore(
      with: PanelStore(
        client: HTTPPanelClient(
          address: configuration.address, credentials: configuration.credentials)))
  }

  func signOut() {
    configurations.clear()
    configuration = nil
    showsSettings = false
    screen = .panel
    replaceStore(with: nil)
  }

  private func replaceStore(with new: PanelStore?) {
    store?.stop()
    disarming = nil
    store = new
    if isActive { new?.start() }
  }

  /// Follows the panel only while the app is on screen.
  func scenePhaseChanged(to phase: ScenePhase) {
    switch phase {
    case .active:
      isActive = true
      store?.start()
    case .background:
      isActive = false
      store?.stop()
      disarming = nil
    default: break
    }
  }

  /// Runs a command, and shows a problem if it didn't work. Returns whether
  /// the panel did it.
  @discardableResult
  func perform(_ command: PanelCommand) async -> Bool {
    guard let store else { return false }
    do {
      switch try await store.perform(command) {
      case .confirmed: return true
      case .refused(let refusal): problem = Problem(command, refusal)
      case .unconfirmed: problem = .unconfirmed
      }
    } catch is CancellationError {
      // The screen that asked is gone.
    } catch {
      problem = Problem(title: command.failureTitle, message: error.localizedDescription)
    }
    return false
  }

  #if DEBUG
    /// Signs in from the environment, for `make dev`.
    private static func launchConfiguration() -> ServerConfiguration? {
      let env = ProcessInfo.processInfo.environment
      guard let url = env["ALARM_URL"], let address = try? ServerAddress(url) else { return nil }
      let basic = env["ALARM_USER"].map {
        Credentials.Basic(username: $0, password: env["ALARM_PASSWORD"] ?? "")
      }
      return ServerConfiguration(
        address: address, credentials: Credentials(token: env["ALARM_TOKEN"], basic: basic))
    }
  #endif
}

enum AppGroup {
  static let id = Bundle.main.object(forInfoDictionaryKey: "AppGroup") as? String ?? ""
}

extension AppModel.Problem {
  init(_ command: PanelCommand, _ refusal: PanelStore.Refusal) {
    title = command.failureTitle
    message =
      switch refusal {
      case .invalidCode: String(localized: "The panel didn’t accept the access code.")
      case .failedToArm: String(localized: "Check for open doors and windows, then try again.")
      case .notAvailable: String(localized: "The panel says that isn’t available right now.")
      case .lockedOut:
        String(localized: "The keypad is locked after too many wrong codes. Try again later.")
      }
  }

  static var unconfirmed: Self {
    .init(
      title: String(localized: "No Answer from the Panel"),
      message: String(
        localized: "The command was sent, but the panel hasn’t confirmed it. Check its status."))
  }
}

extension PanelCommand {
  var failureTitle: String {
    switch self {
    case .arm: String(localized: "Couldn’t Arm")
    case .disarm: String(localized: "Couldn’t Disarm")
    case .output: String(localized: "Couldn’t Activate the Output")
    case .keys: String(localized: "Couldn’t Press the Key")
    case .panic: String(localized: "Couldn’t Send the Alarm")
    }
  }
}
