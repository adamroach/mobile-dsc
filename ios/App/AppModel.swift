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

  /// The pretend panel, if that's what is in use.
  private(set) var demo: DemoClient?
  /// Counts alarms, for haptics.
  private(set) var alarms = 0

  private let sounds = Sounds()
  private let configurations = ConfigurationStore(appGroup: AppGroup.id)
  private var isActive = false

  init() {
    #if DEBUG
      let env = ProcessInfo.processInfo.environment
      if env["ALARM_RESET"] != nil { forget() }
      if env["ALARM_DEMO"] != nil { UserDefaults.standard.set(true, forKey: Self.demoKey) }
      switch env["ALARM_SCREEN"] {
      case "zones": screen = .zones
      case "keypad": screen = .keypad
      case "activity": screen = .activity
      default: break
      }
      if let c = Self.launchConfiguration(env) { try? configurations.save(c) }
    #endif
    if UserDefaults.standard.bool(forKey: Self.demoKey) {
      startDemo()
    } else if let c = configurations.load() {
      use(c)
    }
  }

  /// Saves the configuration and connects.
  func connect(to configuration: ServerConfiguration) throws {
    try configurations.save(configuration)
    UserDefaults.standard.removeObject(forKey: Self.demoKey)
    use(configuration)
  }

  private func use(_ configuration: ServerConfiguration) {
    self.configuration = configuration
    demo = nil
    replaceStore(
      with: PanelStore(
        client: HTTPPanelClient(
          address: configuration.address, credentials: configuration.credentials)))
  }

  private static let demoKey = "usesDemo"

  /// Uses a pretend panel, until signing out.
  func startDemo() {
    UserDefaults.standard.set(true, forKey: Self.demoKey)
    configuration = nil
    let client = DemoClient()
    demo = client
    replaceStore(with: PanelStore(client: client))
  }

  private func forget() {
    configurations.clear()
    CodeVault().forget()
    UserDefaults.standard.removeObject(forKey: Self.demoKey)
  }

  func signOut() {
    forget()
    configuration = nil
    demo = nil
    showsSettings = false
    screen = .panel
    replaceStore(with: nil)
  }

  private func replaceStore(with new: PanelStore?) {
    store?.stop()
    disarming = nil
    store = new
    new?.onEvent = { [weak self] in self?.noticed($0) }
    if isActive { new?.start() }
  }

  /// Makes sounds for what happens while the app is open.
  private func noticed(_ event: PanelEvent) {
    guard case .activity(let a) = event else { return }
    let playsSounds = UserDefaults.standard.object(forKey: "playsSounds") as? Bool ?? true
    switch a.event {
    case "partition_in_alarm":
      alarms += 1
      if playsSounds { sounds.play(.alarm) }
    case "zone_open": if playsSounds { sounds.play(.open) }
    case "zone_restored": if playsSounds { sounds.play(.close) }
    default: break
    }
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
    private static func launchConfiguration(_ env: [String: String])
      -> ServerConfiguration?
    {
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
