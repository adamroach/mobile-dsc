import AppIntents
import DSCKit

// Siri and Shortcuts. Disarming only opens the app, which asks for the code.
// Panic alarms and keypad keys are deliberately not offered.

/// Why an action failed, in words that Siri and Shortcuts can use. Throwing
/// also stops a shortcut from going on as if the action had worked.
struct IntentError: Error, CustomLocalizedStringResourceConvertible {
  let localizedStringResource: LocalizedStringResource

  init(_ text: LocalizedStringResource) { localizedStringResource = text }
  init(_ error: any Error) { self.init("\(error.localizedDescription)") }

  static let notSetUp = IntentError("Open Alarm Panel to connect it to your server first.")
  static let offline = IntentError("The alarm panel is offline.")
  static let notReported = IntentError("The alarm panel hasn’t reported its status yet.")
}

struct PartitionEntity: AppEntity {
  static let typeDisplayRepresentation: TypeDisplayRepresentation = "Partition"
  static let defaultQuery = PartitionQuery()

  var id: Int
  var name: String

  var displayRepresentation: DisplayRepresentation { DisplayRepresentation(title: "\(name)") }

  init(_ p: Partition) {
    id = p.number
    name = p.name
  }
}

struct PartitionQuery: EntityStringQuery {
  func entities(for identifiers: [Int]) async throws -> [PartitionEntity] {
    try await suggestedEntities().filter { identifiers.contains($0.id) }
  }

  func entities(matching string: String) async throws -> [PartitionEntity] {
    try await suggestedEntities().filter { $0.name.localizedStandardContains(string) }
  }

  func suggestedEntities() async throws -> [PartitionEntity] {
    try await AppModel.shared.currentState().partitions.map(PartitionEntity.init)
  }
}

/// `ArmMode` for Siri, which needs a type of the app's own.
enum ArmModeOption: String, AppEnum {
  case stay, away, night

  static let typeDisplayRepresentation: TypeDisplayRepresentation = "Arming Mode"
  static let caseDisplayRepresentations: [ArmModeOption: DisplayRepresentation] = [
    .stay: "Stay", .away: "Away", .night: "Night",
  ]

  var mode: ArmMode {
    switch self {
    case .stay: .stay
    case .away: .away
    case .night: .night
    }
  }
}

struct GetStatusIntent: AppIntent {
  static let title: LocalizedStringResource = "Get Alarm Status"
  static let description = IntentDescription("Says whether your alarm system is armed.")
  static let authenticationPolicy = IntentAuthenticationPolicy.requiresAuthentication

  @MainActor func perform() async throws -> some IntentResult & ReturnsValue<String>
    & ProvidesDialog
  {
    let state = try await AppModel.shared.currentState()
    let text = state.partitions.map { "\($0.name): \($0.appearance.title)" }
      .formatted(.list(type: .and))
    return .result(value: text, dialog: "\(text)")
  }
}

struct GetOpenZonesIntent: AppIntent {
  static let title: LocalizedStringResource = "Get Open Zones"
  static let description = IntentDescription(
    "Lists the doors, windows and other zones that are open.")
  static let authenticationPolicy = IntentAuthenticationPolicy.requiresAuthentication

  @MainActor func perform() async throws -> some IntentResult & ReturnsValue<[String]>
    & ProvidesDialog
  {
    let state = try await AppModel.shared.currentState()
    guard state.hasReportedZones else { throw IntentError.notReported }
    let open = state.openZones.map(\.name)
    return .result(
      value: open,
      dialog: open.isEmpty
        ? "Everything is closed." : "Open: \(open.formatted(.list(type: .and)))")
  }
}

struct ArmIntent: AppIntent {
  static let title: LocalizedStringResource = "Arm Alarm"
  static let description = IntentDescription("Arms your alarm system.")
  static let authenticationPolicy = IntentAuthenticationPolicy.requiresLocalDeviceAuthentication

  @Parameter(title: "Mode") var mode: ArmModeOption
  @Parameter(title: "Partition") var partition: PartitionEntity?

  static var parameterSummary: some ParameterSummary {
    Summary("Arm \(\.$partition) in \(\.$mode) mode")
  }

  @MainActor func perform() async throws -> some IntentResult & ProvidesDialog {
    let panel = try await AppModel.shared.connectForIntent()
    defer { panel.stop() }
    let partitions = panel.state?.partitions ?? []
    let choices = partitions.map(PartitionEntity.init)
    let target: PartitionEntity
    if let partition {
      target = partition
    } else if choices.count == 1 {
      target = choices[0]
    } else if choices.isEmpty {
      throw IntentError.notReported
    } else {
      target = try await $partition.requestDisambiguation(
        among: choices, dialog: "Which partition?")
    }
    // The panel would ignore this, and its old state would look like success.
    if let now = partitions.first(where: { $0.number == target.id }), now.canDisarm {
      throw IntentError("\(target.name) can’t be armed now: \(now.appearance.title).")
    }
    let command = PanelCommand.arm(partition: target.id, mode: mode.mode)
    switch try await AppModel.shared.perform(command, forIntentOn: panel) {
    case .confirmed: return .result(dialog: "Arming \(target.name).")
    case .refused(let refusal):
      throw IntentError(
        "\(target.name) didn’t arm. \(AppModel.Problem(command, refusal).message)")
    case .unconfirmed:
      throw IntentError("The panel hasn’t confirmed it. Check its status.")
    }
  }
}

struct DisarmIntent: AppIntent {
  static let title: LocalizedStringResource = "Disarm Alarm"
  static let description = IntentDescription("Opens the app to enter your access code.")
  static let supportedModes: IntentModes = .foreground

  @Parameter(title: "Partition") var partition: PartitionEntity?

  @MainActor func perform() async throws -> some IntentResult {
    try await AppModel.shared.askToDisarm(partition?.id)
    return .result()
  }
}

struct AlarmShortcuts: AppShortcutsProvider {
  static var appShortcuts: [AppShortcut] {
    AppShortcut(
      intent: GetStatusIntent(),
      phrases: ["Get \(.applicationName) status", "Is \(.applicationName) armed"],
      shortTitle: "Alarm Status", systemImageName: "shield.lefthalf.filled")
    AppShortcut(
      intent: GetOpenZonesIntent(),
      phrases: ["What’s open in \(.applicationName)", "Get open zones in \(.applicationName)"],
      shortTitle: "Open Zones", systemImageName: "door.left.hand.open")
    AppShortcut(
      intent: ArmIntent(),
      phrases: ["Arm \(.applicationName)", "Arm \(.applicationName) in \(\.$mode) mode"],
      shortTitle: "Arm", systemImageName: "lock.shield")
    AppShortcut(
      intent: DisarmIntent(), phrases: ["Disarm \(.applicationName)"], shortTitle: "Disarm",
      systemImageName: "lock.open")
  }
}
