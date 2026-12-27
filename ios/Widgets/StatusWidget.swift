import DSCKit
import SwiftUI
import WidgetKit

@main
struct StatusWidget: Widget {
  var body: some WidgetConfiguration {
    StaticConfiguration(kind: "status", provider: StatusProvider()) { entry in
      StatusView(entry: entry).containerBackground(.background, for: .widget)
    }
    .configurationDisplayName("Panel Status")
    .description("Whether your alarm system is armed, and what’s open.")
    .supportedFamilies([
      .systemSmall, .systemMedium, .accessoryCircular, .accessoryRectangular, .accessoryInline,
    ])
  }
}

struct StatusEntry: TimelineEntry {
  enum Content {
    case state(PanelState)
    /// A state too old to go by, because iOS hasn't refreshed the widget.
    case old(PanelState)
    case notSetUp
    /// Before the first unlock after a restart, the sign-in can't be read.
    case locked
    case unreachable
  }

  /// When to start showing this.
  var date: Date
  /// When the content was true.
  var asOf: Date
  var content: Content

  init(_ content: Content, asOf: Date = .now, from date: Date? = nil) {
    self.content = content
    self.asOf = asOf
    self.date = date ?? asOf
  }
}

struct StatusProvider: TimelineProvider {
  /// iOS decides when widgets refresh; this is how soon it's worth it.
  private static let interval: TimeInterval = 15 * 60
  /// During an exit or entry delay the state is about to change.
  private static let delayInterval: TimeInterval = 60
  /// When to stop presenting a state as the status.
  private static let lifetime: TimeInterval = 60 * 60

  func placeholder(in context: Context) -> StatusEntry { .sample }

  func getSnapshot(in context: Context, completion: @escaping @Sendable (StatusEntry) -> Void) {
    if context.isPreview { return completion(.sample) }
    Task { completion(await Self.load()) }
  }

  func getTimeline(
    in context: Context, completion: @escaping @Sendable (Timeline<StatusEntry>) -> Void
  ) {
    Task {
      let entry = await Self.load()
      var entries = [entry]
      var next = Self.interval
      if case .state(let state) = entry.content {
        entries.append(
          StatusEntry(
            .old(state), asOf: entry.asOf, from: entry.asOf.addingTimeInterval(Self.lifetime)))
        if state.partitions.contains(where: { $0.exitDelay || $0.entryDelay }) {
          next = Self.delayInterval
        }
      }
      completion(Timeline(entries: entries, policy: .after(.now.addingTimeInterval(next))))
    }
  }

  private static func load() async -> StatusEntry {
    let group = Bundle.main.object(forInfoDictionaryKey: "AppGroup") as? String ?? ""
    do {
      guard let c = try ConfigurationStore(appGroup: group).load() else {
        return StatusEntry(.notSetUp)
      }
      // Widgets get little time, and should use it to say something.
      let client = HTTPPanelClient(
        address: c.address, credentials: c.credentials, timeout: .seconds(10))
      guard let state = try? await client.state() else { return StatusEntry(.unreachable) }
      return StatusEntry(.state(state))
    } catch {
      return StatusEntry(.locked)
    }
  }
}

extension StatusEntry {
  static var sample: Self {
    let state = PanelState(
      time: .now, link: Link(connected: true),
      zones: [Zone(number: 1, name: "Front Door")],
      partitions: [Partition(number: 1, name: "Home", status: .ready, ready: true)])
    return StatusEntry(.state(state))
  }

  /// The whole system in one look.
  var appearance: Appearance {
    switch content {
    case .notSetUp:
      .init(title: String(localized: "Not Set Up"), symbol: "shield.slash", color: .gray)
    case .unreachable:
      .init(title: String(localized: "Can’t Connect"), symbol: "wifi.exclamationmark", color: .gray)
    case .locked:
      .init(title: String(localized: "Locked"), symbol: "lock.iphone", color: .gray)
    case .state(let s): s.appearance
    case .old:
      .init(
        title: String(localized: "Out of Date"), symbol: "clock.badge.questionmark", color: .gray)
    }
  }

  /// More about it, in a few words.
  var detail: String {
    switch content {
    case .notSetUp: String(localized: "Open the app to connect.")
    case .unreachable: String(localized: "The server didn’t answer.")
    case .locked: String(localized: "Unlock your device to update.")
    case .old(let s): String(localized: "Last known: \(s.appearance.title)")
    case .state(let s): s.detail
    }
  }

  /// When this was true. An old entry might not be from today.
  var time: String {
    if case .old = content {
      return asOf.formatted(.dateTime.weekday(.abbreviated).hour().minute())
    }
    return asOf.formatted(date: .omitted, time: .shortened)
  }
}

extension PanelState {
  /// One partition speaks for itself; several are summed up.
  fileprivate var appearance: Appearance {
    if isReachable, partitions.count == 1 { return partitions[0].appearance }
    return switch summary {
    case .offline:
      .init(title: String(localized: "Panel Offline"), symbol: "wifi.exclamationmark", color: .gray)
    case .unknown:
      .init(
        title: String(localized: "Not Reported"), symbol: "questionmark.circle.fill", color: .gray)
    case .alarm: Partition(number: 0, name: "", status: .alarm).appearance
    case .entryDelay: Partition(number: 0, name: "", status: .entryDelay).appearance
    case .exitDelay: Partition(number: 0, name: "", status: .exitDelay).appearance
    case .armed:
      .init(title: String(localized: "Armed"), symbol: "lock.shield.fill", color: .indigo)
    case .partlyArmed:
      .init(title: String(localized: "Partly Armed"), symbol: "lock.shield", color: .indigo)
    case .ready: Partition(number: 0, name: "", status: .ready).appearance
    case .notReady: Partition(number: 0, name: "", status: .notReady).appearance
    }
  }

  fileprivate var detail: String {
    if !link.connected { return String(localized: "The server can’t reach the panel.") }
    if hasKeybusFault { return String(localized: "The IT-100 can’t reach the panel.") }
    if !alarmZones.isEmpty { return alarmZones.map(\.name).formatted(.list(type: .and)) }
    if summary == .alarm { return String(localized: "Open the app to see more.") }
    if !hasReportedZones { return String(localized: "The panel hasn’t reported its zones yet.") }
    if openZones.isEmpty { return String(localized: "Everything is closed.") }
    if openZones.count > 2 { return String(localized: "\(openZones.count) zones open") }
    return String(localized: "Open: \(openZones.map(\.name).formatted(.list(type: .and)))")
  }
}

struct StatusView: View {
  @Environment(\.widgetFamily) private var family
  var entry: StatusEntry

  var body: some View {
    // Hidden on a locked screen if the person chose that in Settings.
    content.privacySensitive().widgetURL(URL(string: "alarmpanel://panel"))
  }

  @ViewBuilder private var content: some View {
    let look = entry.appearance
    switch family {
    case .accessoryInline: Label("\(look.title), \(entry.time)", systemImage: look.symbol)
    case .accessoryCircular:
      ZStack {
        AccessoryWidgetBackground()
        VStack(spacing: 0) {
          Image(systemName: look.symbol).font(.title2)
          Text(entry.time).font(.system(size: 10)).minimumScaleFactor(0.6).lineLimit(1)
        }
        .padding(.horizontal, 6)
      }
      .accessibilityElement(children: .ignore)
      .accessibilityLabel("\(look.title), \(entry.time)")
    case .accessoryRectangular:
      VStack(alignment: .leading) {
        Label(look.title, systemImage: look.symbol).font(.headline)
        Text(entry.detail).lineLimit(1)
        asOf
      }
      .frame(maxWidth: .infinity, alignment: .leading)
    case .systemMedium:
      HStack(alignment: .top, spacing: 16) {
        summary
        if case .state(let s) = entry.content, s.isReachable, s.partitions.count > 1 {
          VStack(alignment: .leading, spacing: 8) {
            ForEach(s.partitions.prefix(4)) { p in
              Label {
                VStack(alignment: .leading) {
                  Text(p.name).font(.caption.bold())
                  Text(p.appearance.title).font(.caption2).foregroundStyle(.secondary)
                }
              } icon: {
                Image(systemName: p.appearance.symbol).foregroundStyle(p.appearance.color)
              }
            }
          }
          .frame(maxWidth: .infinity, alignment: .leading)
        }
      }
    default: summary
    }
  }

  private var summary: some View {
    let look = entry.appearance
    return VStack(alignment: .leading, spacing: 4) {
      Image(systemName: look.symbol).font(.largeTitle).foregroundStyle(look.color)
        .widgetAccentable()
        .accessibilityHidden(true)
      Spacer(minLength: 0)
      Text(look.title).font(.headline).minimumScaleFactor(0.8)
      Text(entry.detail).font(.caption).foregroundStyle(.secondary).lineLimit(2)
      asOf
    }
    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
  }

  /// Widgets are never live, so say when this was true.
  private var asOf: some View {
    Text("As of \(entry.time)")
      .font(.caption2).foregroundStyle(.secondary)
  }
}

#Preview(as: .systemSmall) {
  StatusWidget()
} timeline: {
  StatusEntry.sample
  StatusEntry(.unreachable)
}

#Preview(as: .accessoryCircular) {
  StatusWidget()
} timeline: {
  StatusEntry.sample
}
