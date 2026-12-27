import DSCKit
import SwiftUI

struct ZonesView: View {
  enum Filter: CaseIterable { case all, open, attention }

  @Environment(PanelStore.self) private var store
  @AppStorage("showsUnnamedZones") private var showsUnnamed = false
  @State private var filter = Filter.all
  @State private var search = ""

  var body: some View {
    NavigationStack {
      List {
        Section {
          Picker("Show", selection: $filter) {
            Text("All").tag(Filter.all)
            Text("Open").tag(Filter.open)
            Text("Attention").tag(Filter.attention)
          }
          .pickerStyle(.segmented)
          .listRowInsets(EdgeInsets())
          .listRowBackground(Color.clear)
        }
        Section {
          ForEach(zones) { zone in
            NavigationLink(value: zone.number) { ZoneRow(zone: zone) }
              .accessibilityIdentifier("zone.\(zone.number)")
          }
        } footer: {
          if !zones.isEmpty, let state = store.state {
            Text(
              "\(state.openZones.count) open of \(state.listedZones(includingUnnamed: showsUnnamed).count)"
            )
          }
        }
      }
      .overlay { if zones.isEmpty { empty } }
      .animation(.default, value: zones)
      .showsConnection()
      .navigationTitle("Zones")
      .navigationDestination(for: Int.self) { ZoneDetail(number: $0) }
      .appToolbar()
      .searchable(text: $search, prompt: "Name or number")
      .toolbar {
        if store.state?.zones.contains(where: \.named) == true {
          ToolbarItem(placement: .topBarTrailing) {
            Menu("Options", systemImage: "line.3.horizontal.decrease") {
              Toggle("Show Unnamed Zones", isOn: $showsUnnamed)
            }
          }
        }
      }
    }
  }

  private var zones: [Zone] {
    (store.state?.listedZones(includingUnnamed: showsUnnamed) ?? []).filter { z in
      switch filter {
      case .all: true
      case .open: z.open || z.alarm
      case .attention: z.needsAttention
      }
    }
    .filter {
      search.isEmpty || $0.name.localizedStandardContains(search) || String($0.number) == search
    }
  }

  @ViewBuilder private var empty: some View {
    if !search.isEmpty {
      ContentUnavailableView.search(text: search)
    } else if store.state?.hasReportedZones != true {
      ContentUnavailableView("No Zones Reported Yet", systemImage: "sensor")
    } else {
      switch filter {
      case .all: ContentUnavailableView("No Zones to Show", systemImage: "sensor")
      case .open: ContentUnavailableView("All Zones Are Closed", systemImage: "checkmark.circle")
      case .attention:
        ContentUnavailableView("No Zones Need Attention", systemImage: "checkmark.circle")
      }
    }
  }
}

extension Zone {
  var appearance: Appearance {
    if alarm {
      return .init(
        title: String(localized: "Alarm"), symbol: "light.beacon.max.fill", color: .red)
    }
    if tamper {
      return .init(
        title: String(localized: "Tamper"), symbol: "exclamationmark.triangle.fill", color: .red)
    }
    if fault {
      return .init(
        title: String(localized: "Fault"), symbol: "exclamationmark.triangle.fill", color: .red)
    }
    if !seen {
      return .init(
        title: String(localized: "Not Reported"), symbol: "questionmark.circle", color: .gray)
    }
    return open
      ? .init(
        title: String(localized: "Open"), symbol: symbol(open: true), color: .orange)
      : .init(
        title: String(localized: "Closed"), symbol: symbol(open: false), color: .secondary)
  }

  /// A symbol for the kind of zone, which only its name tells.
  private func symbol(open: Bool) -> String {
    func named(_ words: String...) -> Bool {
      words.contains { name.localizedCaseInsensitiveContains($0) }
    }
    if named("smoke", "heat", "fire", "carbon", "co detector") { return "smoke.fill" }
    if named("motion", "pir") { return open ? "figure.walk.motion" : "figure.stand" }
    if named("window", "glass") {
      return open ? "window.vertical.open" : "window.vertical.closed"
    }
    if named("garage") { return open ? "door.garage.open" : "door.garage.closed" }
    if named("water", "leak", "flood") { return "drop.fill" }
    if named("door", "gate", "entry") {
      return open ? "door.left.hand.open" : "door.left.hand.closed"
    }
    return open ? "sensor.fill" : "sensor"
  }
}

private struct ZoneRow: View {
  @Environment(\.dynamicTypeSize) private var typeSize
  var zone: Zone

  var body: some View {
    let look = zone.appearance
    let layout =
      typeSize.isAccessibilitySize
      ? AnyLayout(VStackLayout(alignment: .leading)) : AnyLayout(HStackLayout(spacing: 14))
    layout {
      Image(systemName: look.symbol)
        .font(.title3)
        .foregroundStyle(look.color)
        .frame(width: 30)
        .accessibilityHidden(true)
      VStack(alignment: .leading, spacing: 2) {
        Text(zone.name)
        if let changed = zone.changed {
          RelativeTime(date: changed).font(.footnote).foregroundStyle(.secondary)
        }
      }
      if !typeSize.isAccessibilitySize { Spacer(minLength: 0) }
      if zone.lowBattery {
        Image(systemName: "battery.25percent").foregroundStyle(.orange)
          .accessibilityLabel("Low battery")
      }
      Text(look.title)
        .foregroundStyle(zone.open || zone.needsAttention ? .primary : .secondary)
        .fontWeight(zone.open || zone.alarm ? .semibold : .regular)
      // How recently it was open, fading over hours. The time says the same.
      TimelineView(.periodic(from: .now, by: 60)) { context in
        Circle().fill(.cyan.opacity(zone.recency(at: context.date)))
      }
      .frame(width: 8, height: 8)
      .accessibilityHidden(true)
    }
    .accessibilityElement(children: .combine)
  }
}

private struct ZoneDetail: View {
  @Environment(PanelStore.self) private var store
  var number: Int

  var body: some View {
    List {
      if let zone = store.state?.zones.first(where: { $0.number == number }) {
        let look = zone.appearance
        Section {
          LabeledContent("Status") {
            Label {
              Text(look.title).foregroundStyle(.primary)
            } icon: {
              Image(systemName: look.symbol).foregroundStyle(look.color)
            }
          }
          LabeledContent("Zone", value: number.formatted())
          LabeledContent(
            "Battery", value: zone.lowBattery ? String(localized: "Low") : String(localized: "OK"))
          if let changed = zone.changed {
            LabeledContent("Last changed") { RelativeTime(date: changed) }
          }
        }
        Section("Activity") {
          let entries = store.activity.filter { $0.zone == number }
          if entries.isEmpty {
            Text("Nothing since dscd started.").foregroundStyle(.secondary)
          }
          ForEach(entries, id: \.self) { ActivityRow(entry: $0, showsDate: true) }
        }
      }
    }
    .showsConnection()
    .navigationTitle(store.state?.zones.first { $0.number == number }?.name ?? "")
    .navigationBarTitleDisplayMode(.inline)
  }
}
