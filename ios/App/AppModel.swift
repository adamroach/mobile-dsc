import DSCKit
import SwiftUI
import WidgetKit

/// What the whole app shares: the panel it's connected to, and the things
/// that can appear over any screen.
@Observable
final class AppModel {
  /// One model for the app's screens and its Siri intents.
  static let shared = AppModel()

  static let privacyPolicy = URL(
    string: "https://github.com/adamroach/mobile-dsc/blob/main/ios/privacy-policy.md")!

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
  @ObservationIgnored private var lastAlarm: ContinuousClock.Instant?

  private let sounds = Sounds()
  private let configurations = ConfigurationStore(appGroup: AppGroup.id)
  private var client: (any PanelClient)?
  private var isActive = false

  private init() {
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
    } else {
      loadSaved()
    }
  }

  private func loadSaved() {
    if let c = try? configurations.load() { use(c) }
  }

  /// Saves the configuration and connects.
  func connect(to configuration: ServerConfiguration) throws {
    try configurations.save(configuration)
    // Another server's panel must not be sent this one's code.
    if self.configuration?.address != configuration.address { CodeVault().forget() }
    UserDefaults.standard.removeObject(forKey: Self.demoKey)
    use(configuration)
    WidgetCenter.shared.reloadAllTimelines()
  }

  private func use(_ configuration: ServerConfiguration) {
    self.configuration = configuration
    demo = nil
    replaceClient(
      with: HTTPPanelClient(
        address: configuration.address, credentials: configuration.credentials))
  }

  private static let demoKey = "usesDemo"

  /// Uses a pretend panel, until signing out.
  func startDemo() {
    UserDefaults.standard.set(true, forKey: Self.demoKey)
    configuration = nil
    let client = DemoClient()
    demo = client
    replaceClient(with: client)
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
    replaceClient(with: nil)
    WidgetCenter.shared.reloadAllTimelines()
  }

  private func replaceClient(with new: (any PanelClient)?) {
    store?.stop()
    disarming = nil
    client = new
    store = new.map { PanelStore(client: $0) }
    store?.onEvent = { [weak self] in self?.noticed($0) }
    if isActive { store?.start() }
  }

  /// Makes sounds for what happens while the app is open.
  private func noticed(_ event: PanelEvent) {
    if case .partition = event { WidgetCenter.shared.reloadAllTimelines() }
    guard case .activity(let a) = event else { return }
    let playsSounds = UserDefaults.standard.object(forKey: "playsSounds") as? Bool ?? true
    switch a.event {
    // A duress code is meant to go unnoticed.
    case "duress_alarm": break
    case _ where a.severity == .alarm:
      // One alarm causes several events.
      guard lastAlarm.map({ $0.duration(to: .now) > .seconds(3) }) ?? true else { break }
      lastAlarm = .now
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
      // The Keychain can't be read before the first unlock after a restart.
      if store == nil { loadSaved() }
      store?.start()
    case .background:
      isActive = false
      store?.stop()
      disarming = nil
      WidgetCenter.shared.reloadAllTimelines()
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
      case .unconfirmed: problem = .unconfirmed(command)
      }
    } catch is CancellationError {
      // The screen that asked is gone.
    } catch {
      problem = Problem(title: command.failureTitle, message: error.localizedDescription)
    }
    return false
  }

  // For Siri and Shortcuts, which can run while the app isn't on screen.

  func currentState() async throws(IntentError) -> PanelState {
    guard let client else { throw .notSetUp }
    let state: PanelState
    do { state = try await client.state() } catch { throw IntentError(error) }
    guard state.isReachable else { throw .offline }
    guard !state.partitions.isEmpty else { throw .notReported }
    return state
  }

  /// A connection for one command; the app's own is up only while it's on
  /// screen. Stop it when done.
  func connectForIntent() async throws(IntentError) -> PanelStore {
    guard let client else { throw .notSetUp }
    let store = PanelStore(client: client)
    store.start()
    do throws(IntentError) { try await wait(for: store) } catch {
      store.stop()
      throw error
    }
    return store
  }

  /// Runs a command, and gives up waiting before iOS ends the intent, which
  /// it does after about 30 seconds.
  func perform(_ command: PanelCommand, forIntentOn store: PanelStore) async throws(IntentError)
    -> PanelStore.Outcome
  {
    defer { WidgetCenter.shared.reloadAllTimelines() }
    let work = Task { try await store.perform(command) }
    let deadline = Task {
      try await Task.sleep(for: .seconds(15))
      work.cancel()
    }
    defer { deadline.cancel() }
    do { return try await work.value } catch is CancellationError {
      return .unconfirmed
    } catch {
      throw IntentError(error)
    }
  }

  /// Puts up the disarm sheet once the state is known. Without a partition,
  /// that's for the one in alarm or about to be, or the only one armed.
  /// Otherwise the Panel tab offers each.
  func askToDisarm(_ partition: Int?) async throws(IntentError) {
    guard let store else { throw .notSetUp }
    screen = .panel
    showsSettings = false
    if isActive { store.start() }
    try await wait(for: store)
    let choices = (store.state?.partitions ?? []).filter(\.canDisarm)
    disarming =
      if let partition {
        choices.first { $0.number == partition }
      } else {
        choices.first(where: \.alarm) ?? choices.first(where: \.entryDelay)
          ?? (choices.count == 1 ? choices[0] : nil)
      }
  }

  private func wait(for store: PanelStore) async throws(IntentError) {
    for _ in 0..<100 {
      if store.isCurrent { return }
      if case .refused(let error) = store.phase { throw IntentError(error) }
      if store.phase == .live { throw .offline }
      do { try await Task.sleep(for: .milliseconds(100)) } catch { throw .offline }
    }
    if case .reconnecting(let error) = store.phase { throw IntentError(error) }
    throw .offline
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

  static func unconfirmed(_ command: PanelCommand) -> Self {
    let message =
      switch command {
      case .arm, .disarm:
        String(localized: "It may still have worked. Check the status before trying again.")
      case .panic:
        String(localized: "The alarm may have been sent. In an emergency, call for help yourself.")
      case .output, .keys:
        String(localized: "It may still have worked. Check before trying again.")
      }
    return .init(title: String(localized: "No Answer from the Panel"), message: message)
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
