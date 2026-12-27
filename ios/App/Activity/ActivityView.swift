import DSCKit
import SwiftUI

struct ActivityView: View {
  @Environment(PanelStore.self) private var store
  @AppStorage("showsImportantOnly") private var importantOnly = false

  var body: some View {
    NavigationStack {
      List {
        Section {
          Picker("Show", selection: $importantOnly) {
            Text("All").tag(false)
            Text("Important").tag(true)
          }
          .pickerStyle(.segmented)
          .listRowInsets(EdgeInsets())
          .listRowBackground(Color.clear)
        }
        ForEach(days, id: \.day) { day, entries in
          Section(Self.title(day)) {
            ForEach(entries, id: \.self) { ActivityRow(entry: $0) }
          }
        }
      }
      .overlay {
        if days.isEmpty {
          ContentUnavailableView(
            "No Activity", systemImage: "clock",
            description: Text("What happens at the panel shows up here."))
        }
      }
      .showsConnection()
      .navigationTitle("Activity")
      .appToolbar()
    }
  }

  private var days: [(day: Date, entries: [Activity])] {
    let shown = store.activity.filter { !importantOnly || $0.severity != .info }
    return Dictionary(grouping: shown) { Calendar.current.startOfDay(for: $0.time) }
      .sorted { $0.key > $1.key }
      .map { ($0.key, $0.value) }
  }

  private static func title(_ day: Date) -> String {
    let f = DateFormatter()
    f.dateStyle = .full
    f.doesRelativeDateFormatting = true
    return f.string(from: day)
  }
}

struct ActivityRow: View {
  var entry: Activity
  var showsDate = false

  var body: some View {
    Label {
      VStack(alignment: .leading, spacing: 2) {
        Text(entry.text)
        Text(
          entry.time,
          format: showsDate
            ? .dateTime.month().day().hour().minute() : .dateTime.hour().minute().second()
        )
        .font(.footnote).foregroundStyle(.secondary)
      }
    } icon: {
      Image(systemName: symbol).foregroundStyle(color).accessibilityHidden(true)
    }
    .accessibilityElement(children: .combine)
  }

  private var symbol: String {
    switch (entry.severity, entry.event) {
    case (.alarm, _): "light.beacon.max.fill"
    case (.trouble, _): "exclamationmark.triangle.fill"
    case (_, "zone_open"), (_, "zone_left_open"): "door.left.hand.open"
    case (_, "zone_restored"): "door.left.hand.closed"
    case (_, "partition_armed"), (_, "user_closing"), (_, "special_closing"),
      (_, "partial_closing"):
      "lock.shield.fill"
    case (_, "partition_disarmed"), (_, "user_opening"), (_, "special_opening"): "lock.open.fill"
    case (_, "partition_ready"): "checkmark.shield"
    case (_, "exit_delay_in_progress"), (_, "entry_delay_in_progress"): "timer"
    default: "circle.fill"
    }
  }

  private var color: Color {
    switch entry.severity {
    case .alarm: .red
    case .trouble: .orange
    default: .secondary
    }
  }
}
