import DSCKit
import SwiftUI

/// The system at a glance, and arming and disarming it.
struct PanelView: View {
  @Environment(PanelStore.self) private var store

  var body: some View {
    NavigationStack {
      ScrollView {
        if let state = store.state {
          LazyVGrid(
            columns: [GridItem(.adaptive(minimum: 330), spacing: 16, alignment: .top)], spacing: 16
          ) {
            if state.partitions.isEmpty {
              Card { Text("Waiting for the panel to report…").foregroundStyle(.secondary) }
            }
            ForEach(state.partitions) { PartitionCard(partition: $0, state: state) }
            SystemCard(state: state)
            ForEach(state.thermostats) { ThermostatCard(thermostat: $0) }
          }
          .padding()
        }
      }
      .background(Color(.systemGroupedBackground))
      .showsConnection()
      .navigationTitle("Panel")
      .appToolbar()
    }
  }
}

private struct PartitionCard: View {
  @Environment(AppModel.self) private var model
  @Environment(PanelStore.self) private var store
  @Environment(\.dynamicTypeSize) private var typeSize
  var partition: Partition
  var state: PanelState
  /// The mode being armed, until the panel answers.
  @State private var arming: ArmMode?

  var body: some View {
    let look = partition.appearance
    Card {
      let layout =
        typeSize.isAccessibilitySize
        ? AnyLayout(VStackLayout(alignment: .leading))
        : AnyLayout(HStackLayout(alignment: .top, spacing: 14))
      layout {
        Image(systemName: look.symbol)
          .font(.system(size: 34))
          .foregroundStyle(look.color)
          .symbolEffect(.pulse, isActive: partition.alarm)
          .frame(width: 44)
          .accessibilityHidden(true)
        VStack(alignment: .leading, spacing: 2) {
          Text(partition.name).font(.subheadline).foregroundStyle(.secondary)
          Text(look.title).font(.title2.bold())
            .accessibilityIdentifier("partition.\(partition.number).status")
          detail.font(.subheadline).foregroundStyle(.secondary)
        }
        .accessibilityElement(children: .combine)
        if !typeSize.isAccessibilitySize { Spacer(minLength: 0) }
        outputs
      }
      if partition.lockout {
        Label(
          "The keypad is locked after too many wrong codes.",
          systemImage: "lock.trianglebadge.exclamationmark"
        )
        .font(.subheadline)
      }
      actions.disabled(!store.isCurrent)
    }
    .overlay {
      if partition.alarm {
        RoundedRectangle(cornerRadius: 24).strokeBorder(.red, lineWidth: 3)
      }
    }
  }

  @ViewBuilder private var detail: some View {
    if partition.alarm {
      if state.alarmZones.isEmpty {
        Text("Disarm to silence the alarm.")
      } else {
        Text(state.alarmZones.map(\.name).formatted(.list(type: .and)))
      }
    } else if partition.entryDelay {
      Text("Disarm now to prevent an alarm.")
    } else if partition.exitDelay {
      Text("Leave now, or disarm to cancel.")
    } else if partition.armed || partition.ready {
      if let changed = partition.changed {
        TimelineView(.periodic(from: .now, by: 20)) { Text(since(changed, now: $0.date)) }
      } else if partition.ready {
        Text("Everything is closed.")
      }
    } else if partition.readyToForceArm {
      Text("Open zones will be bypassed.")
    } else if !state.openZones.isEmpty {
      Text("Open: \(openZones)")
    }
  }

  private var openZones: String {
    let names = state.openZones.map(\.name)
    let shown =
      names.count > 3
      ? names.prefix(2) + [String(localized: "\(names.count - 2) more")] : names[...]
    return shown.formatted(.list(type: .and))
  }

  private func since(_ date: Date, now: Date) -> String {
    let time = RelativeTime.text(date, now: now)
    return switch (partition.armed, partition.lastUserName) {
    case (true, let user?): String(localized: "Armed by \(user) \(time)")
    case (true, nil): String(localized: "Armed \(time)")
    case (false, let user?): String(localized: "Disarmed by \(user) \(time)")
    case (false, nil): String(localized: "Disarmed \(time)")
    }
  }

  @ViewBuilder private var actions: some View {
    if partition.canDisarm {
      Button {
        model.disarming = partition
      } label: {
        Label("Disarm", systemImage: "lock.open.fill").frame(maxWidth: .infinity)
      }
      .buttonStyle(.borderedProminent)
      .controlSize(.large)
      .accessibilityIdentifier("partition.\(partition.number).disarm")
    } else {
      ViewThatFits(in: .horizontal) {
        HStack { armButtons }
        VStack { armButtons }
      }
      .disabled(!partition.canArm || arming != nil)
    }
  }

  private var armButtons: some View {
    ForEach(ArmMode.allCases, id: \.self) { mode in
      Button {
        arming = mode
        Task {
          await model.perform(.arm(partition: partition.number, mode: mode))
          arming = nil
        }
      } label: {
        Label(mode.title, systemImage: mode.symbol)
          .lineLimit(1)
          .fixedSize()
          .opacity(arming == mode ? 0 : 1)
          .overlay { if arming == mode { ProgressView() } }
          .frame(maxWidth: .infinity)
      }
      .buttonStyle(.bordered)
      .controlSize(.large)
      .accessibilityHint(mode.hint)
      .accessibilityIdentifier("partition.\(partition.number).arm.\(mode.rawValue)")
    }
  }

  private var outputs: some View {
    Menu {
      Section("Command Outputs") {
        ForEach(1...4, id: \.self) { n in
          Button("Activate Output \(n)", systemImage: "bolt") {
            Task { await model.perform(.output(partition: partition.number, number: n)) }
          }
        }
      }
    } label: {
      Label("More", systemImage: "ellipsis.circle").labelStyle(.iconOnly).font(.title3)
        .frame(minWidth: 44, minHeight: 44, alignment: .topTrailing)
    }
    .disabled(!store.isCurrent)
    .accessibilityLabel("More for \(partition.name)")
  }
}

/// Troubles, or that there are none.
private struct SystemCard: View {
  var state: PanelState

  var body: some View {
    let low = state.zones.filter(\.lowBattery)
    let unexplained = state.unexplainedTrouble
    Card {
      Text("System").font(.headline).accessibilityAddTraits(.isHeader)
      ForEach(state.troubles.active) { row($0.title, $0.symbol, .orange) }
      if !low.isEmpty {
        row(
          String(localized: "Low battery: \(low.map(\.name).formatted(.list(type: .and)))"),
          "battery.25percent", .orange)
      }
      if !unexplained.isEmpty {
        row(
          String(localized: "The trouble light is on. Press *2 on the keypad to see why."),
          "exclamationmark.triangle.fill", .orange)
      }
      if state.troubles.active.isEmpty, low.isEmpty, unexplained.isEmpty {
        row(String(localized: "No troubles"), "checkmark.circle.fill", .green)
      }
    }
  }

  private func row(_ text: String, _ symbol: String, _ color: Color) -> some View {
    Label {
      Text(text)
    } icon: {
      Image(systemName: symbol).foregroundStyle(color)
    }
  }
}

private struct ThermostatCard: View {
  var thermostat: Thermostat

  var body: some View {
    Card {
      Text("Thermostat \(thermostat.number)").font(.headline).accessibilityAddTraits(.isHeader)
      Text("\(thermostat.indoor)°").font(.largeTitle)
      Text(
        "Outside \(thermostat.outdoor)°, heat to \(thermostat.heatPoint)°, cool to \(thermostat.coolPoint)°"
      )
      .font(.subheadline).foregroundStyle(.secondary)
    }
  }
}
