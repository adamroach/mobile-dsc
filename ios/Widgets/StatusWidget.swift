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
    case notSetUp
    case unreachable
  }

  var date: Date
  var content: Content
}

struct StatusProvider: TimelineProvider {
  /// iOS decides when widgets refresh; this is how soon it's worth it.
  private static let interval: TimeInterval = 15 * 60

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
      completion(
        Timeline(entries: [entry], policy: .after(.now.addingTimeInterval(Self.interval))))
    }
  }

  private static func load() async -> StatusEntry {
    let group = Bundle.main.object(forInfoDictionaryKey: "AppGroup") as? String ?? ""
    guard let c = ConfigurationStore(appGroup: group).load() else {
      return StatusEntry(date: .now, content: .notSetUp)
    }
    let client = HTTPPanelClient(address: c.address, credentials: c.credentials)
    guard let state = try? await client.state() else {
      return StatusEntry(date: .now, content: .unreachable)
    }
    return StatusEntry(date: .now, content: .state(state))
  }
}

extension StatusEntry {
  static var sample: Self {
    let state = PanelState(
      time: .now, link: Link(connected: true),
      zones: [Zone(number: 1, name: "Front Door")],
      partitions: [Partition(number: 1, name: "Home", status: .ready, ready: true)])
    return StatusEntry(date: .now, content: .state(state))
  }

  /// The whole system in one look.
  var appearance: Appearance {
    switch content {
    case .notSetUp:
      .init(title: String(localized: "Not Set Up"), symbol: "shield.slash", color: .gray)
    case .unreachable:
      .init(title: String(localized: "Can’t Connect"), symbol: "wifi.exclamationmark", color: .gray)
    case .state(let s): s.appearance
    }
  }

  /// More about it, in a few words.
  var detail: String {
    switch content {
    case .notSetUp: String(localized: "Open the app to connect.")
    case .unreachable: String(localized: "The server didn’t answer.")
    case .state(let s):
      if !s.link.connected {
        String(localized: "The server can’t reach the panel.")
      } else if !s.alarmZones.isEmpty {
        s.alarmZones.map(\.name).formatted(.list(type: .and))
      } else if s.openZones.count > 2 {
        String(localized: "\(s.openZones.count) zones open")
      } else if !s.openZones.isEmpty {
        String(localized: "Open: \(s.openZones.map(\.name).formatted(.list(type: .and)))")
      } else {
        String(localized: "Everything is closed.")
      }
    }
  }
}

extension PanelState {
  /// One partition speaks for itself; several are summed up.
  fileprivate var appearance: Appearance {
    if link.connected, partitions.count == 1 { return partitions[0].appearance }
    return switch summary {
    case .offline:
      .init(title: String(localized: "Panel Offline"), symbol: "wifi.exclamationmark", color: .gray)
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
}

struct StatusView: View {
  @Environment(\.widgetFamily) private var family
  var entry: StatusEntry

  var body: some View {
    // Hidden on a locked screen if the person chose that in Settings.
    content.privacySensitive()
  }

  @ViewBuilder private var content: some View {
    let look = entry.appearance
    switch family {
    case .accessoryInline: Label(look.title, systemImage: look.symbol)
    case .accessoryCircular:
      ZStack {
        AccessoryWidgetBackground()
        Image(systemName: look.symbol).font(.title)
      }
      .accessibilityLabel(look.title)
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
        if case .state(let s) = entry.content, s.link.connected, s.partitions.count > 1 {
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
    Text("As of \(entry.date.formatted(date: .omitted, time: .shortened))")
      .font(.caption2).foregroundStyle(.secondary)
  }
}
