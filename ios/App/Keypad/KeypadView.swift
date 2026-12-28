import DSCKit
import SwiftUI

/// The panel's keypad: display, lights, keys and emergency buttons.
struct KeypadView: View {
  @Environment(AppModel.self) private var model
  @Environment(PanelStore.self) private var store
  @State private var queue: Task<Void, Never>?
  /// Goes up when waiting keys no longer make sense.
  @State private var generation = 0
  @State private var presses = 0

  private static let functions: [(key: String, title: LocalizedStringKey, symbol: String)] = [
    ("a", "Stay", "house"), ("b", "Away", "figure.walk"), ("c", "Chime", "bell"),
    ("d", "Reset", "arrow.counterclockwise"), ("e", "Exit", "door.left.hand.open"),
  ]

  var body: some View {
    NavigationStack {
      ScrollView {
        VStack(spacing: 20) {
          if let keypad = store.state?.keypad {
            Display(keypad: keypad)
            Lights(leds: keypad.leds)
          }
          keys
          functionKeys
          EmergencyButtons()
        }
        .frame(maxWidth: 440)
        .padding()
        .frame(maxWidth: .infinity)
        .disabled(!store.isCurrent)
      }
      .background(Color(.systemGroupedBackground))
      .showsConnection()
      .navigationTitle("Keypad")
      .navigationBarTitleDisplayMode(.inline)
      .appToolbar()
      .sensoryFeedback(.impact(weight: .light), trigger: presses)
    }
  }

  private var keys: some View {
    Grid(horizontalSpacing: 12, verticalSpacing: 12) {
      ForEach(
        [["1", "2", "3"], ["4", "5", "6"], ["7", "8", "9"], ["*", "0", "#"]], id: \.self
      ) { row in
        GridRow { ForEach(row, id: \.self) { key($0) { Text($0) } } }
      }
      GridRow {
        key("<") { _ in Image(systemName: "chevron.left") }.accessibilityLabel("Scroll left")
        key("=") { _ in Image(systemName: "chevron.left.chevron.right") }
          .accessibilityLabel("Both arrows")
        key(">") { _ in Image(systemName: "chevron.right") }.accessibilityLabel("Scroll right")
      }
    }
  }

  private func key(_ k: String, @ViewBuilder label: (String) -> some View) -> some View {
    KeyButton {
      press(k, hold: $0)
    } label: {
      label(k)
    }
    .accessibilityIdentifier("key.\(k)")
  }

  /// Function keys always need holding on a real keypad, so a tap does that.
  private var functionKeys: some View {
    ViewThatFits(in: .horizontal) {
      HStack(alignment: .top, spacing: 8) { functionButtons }
      VStack(spacing: 8) { functionButtons }
    }
  }

  private var functionButtons: some View {
    ForEach(Self.functions, id: \.key) { f in
      Button {
        press(f.key, hold: true)
      } label: {
        VStack(spacing: 4) {
          Image(systemName: f.symbol).frame(height: 22)
          Text(f.title).font(.caption).lineLimit(1).fixedSize()
        }
        .frame(maxWidth: .infinity, minHeight: 44)
      }
      .buttonStyle(.bordered)
    }
  }

  /// Sends keys one at a time, in the order they were pressed. If one fails,
  /// those waiting are dropped: late, or with a gap before them, they could
  /// mean something else.
  private func press(_ key: String, hold: Bool) {
    presses += 1
    queue = Task { [previous = queue, generation, store] in
      await previous?.value
      guard generation == self.generation, model.store === store, store.isCurrent else { return }
      if !(await model.perform(.keys(key, hold: hold))) { self.generation += 1 }
    }
  }
}

/// A key that can be tapped, or held for the panel's long-press functions.
private struct KeyButton<Label: View>: View {
  /// Called with whether the key was held.
  var action: (Bool) -> Void
  @ViewBuilder var label: Label
  @State private var wasHeld = false

  var body: some View {
    Button {
      if wasHeld { wasHeld = false } else { action(false) }
    } label: {
      label
        .font(.title2.weight(.medium))
        .frame(maxWidth: .infinity, minHeight: 56)
        .background(
          Color(.secondarySystemGroupedBackground), in: .rect(cornerRadius: 16))
    }
    .buttonStyle(
      KeyStyle {
        // Sliding off a held key never runs the button's action, which would
        // have cleared this. Give the action time to run first.
        Task {
          try? await Task.sleep(for: .milliseconds(50))
          wasHeld = false
        }
      }
    )
    .simultaneousGesture(
      LongPressGesture(minimumDuration: 0.7).onEnded { _ in
        wasHeld = true
        action(true)
      }
    )
    .accessibilityAction(named: "Hold") { action(true) }
  }
}

private struct KeyStyle: ButtonStyle {
  var onRelease: () -> Void

  func makeBody(configuration: Configuration) -> some View {
    configuration.label
      .opacity(configuration.isPressed ? 0.4 : 1)
      .onChange(of: configuration.isPressed) { _, isPressed in if !isPressed { onRelease() } }
  }
}

private struct Display: View {
  var keypad: Keypad

  var body: some View {
    let isBlank = keypad.lcd.allSatisfy { $0.allSatisfy(\.isWhitespace) }
    VStack(alignment: .leading, spacing: 4) {
      if isBlank {
        Text("Keypad Idle").foregroundStyle(.secondary)
      } else {
        ForEach(Array(keypad.lcd.enumerated()), id: \.offset) { i, text in
          Text(line(i, text))
        }
      }
    }
    .font(.system(.title2, design: .monospaced))
    .lineLimit(1)
    .minimumScaleFactor(0.5)
    .frame(maxWidth: .infinity, minHeight: 64)
    .padding()
    .background(Color(.secondarySystemGroupedBackground), in: .rect(cornerRadius: 20))
    .accessibilityElement(children: .ignore)
    .accessibilityLabel("Display")
    .accessibilityValue(
      isBlank
        ? String(localized: "Idle")
        : keypad.lcd.map { $0.trimmingCharacters(in: .whitespaces) }.joined(separator: " ")
    )
    .accessibilityIdentifier("keypad.display")
  }

  /// A line of 16 characters, with the cursor if it's on this line.
  private func line(_ i: Int, _ text: String) -> AttributedString {
    var line = AttributedString(text.padding(toLength: 16, withPad: "\u{00A0}", startingAt: 0))
    guard keypad.cursor.type != .off, keypad.cursor.line == i,
      (0..<16).contains(keypad.cursor.column)
    else { return line }
    let start = line.index(line.startIndex, offsetByCharacters: keypad.cursor.column)
    let range = start..<line.index(afterCharacter: start)
    if keypad.cursor.type == .block {
      line[range].backgroundColor = .accentColor.opacity(0.4)
    } else {
      line[range].underlineStyle = .single
    }
    return line
  }
}

private struct Lights: View {
  var leds: [String: Keypad.LED]
  @ScaledMetric(relativeTo: .footnote) private var width = 96

  private static let all: [(id: String, title: LocalizedStringKey, color: Color)] = [
    ("ready", "Ready", .green), ("armed", "Armed", .red), ("memory", "Memory", .orange),
    ("bypass", "Bypass", .orange), ("trouble", "Trouble", .orange), ("program", "Program", .orange),
    ("fire", "Fire", .red), ("ac", "AC", .green),
  ]

  var body: some View {
    LazyVGrid(columns: [GridItem(.adaptive(minimum: width), alignment: .leading)], spacing: 8) {
      ForEach(Self.all, id: \.id) { light in
        let led = leds[light.id] ?? .off
        HStack(spacing: 6) {
          Image(systemName: led == .off ? "circle" : led == .on ? "circle.fill" : "rays")
            .foregroundStyle(led == .off ? .secondary : light.color)
            .symbolEffect(.pulse, isActive: led == .flashing)
          Text(light.title).lineLimit(1).fixedSize().foregroundStyle(
            led == .off ? .secondary : .primary)
        }
        .font(.footnote)
      }
    }
    .accessibilityElement(children: .ignore)
    .accessibilityLabel("Lights")
    .accessibilityValue(summary)
  }

  /// The lights that are on, as one thing to read.
  private var summary: Text {
    let lit = Self.all.compactMap { light -> Text? in
      switch leds[light.id] ?? .off {
      case .off: nil
      case .flashing: Text("\(Text(light.title)) flashing")
      default: Text("\(Text(light.title)) on")
      }
    }
    guard let first = lit.first else { return Text("All off") }
    return lit.dropFirst().reduce(first) { Text("\($0), \($1)") }
  }
}

private struct EmergencyButtons: View {
  var body: some View {
    VStack(alignment: .leading, spacing: 12) {
      Text("Emergency").font(.headline).accessibilityAddTraits(.isHeader)
      ViewThatFits(in: .horizontal) {
        HStack { buttons }
        VStack { buttons }
      }
      Text(
        "Hold for 3 seconds to set off an alarm on your panel. This app doesn’t contact emergency services. In an emergency, call them yourself."
      )
      .font(.footnote).foregroundStyle(.secondary)
    }
    .padding(.top, 8)
  }

  @ViewBuilder private var buttons: some View {
    PanicButton(type: .fire, title: "Fire", symbol: "flame.fill")
    PanicButton(type: .ambulance, title: "Medical", symbol: "cross.case.fill")
    PanicButton(type: .police, title: "Police", symbol: "light.beacon.max.fill")
  }
}

/// Sets off a panic alarm after being held for 3 seconds. Assistive
/// technologies, which can't hold, get a confirmation instead.
private struct PanicButton: View {
  @Environment(AppModel.self) private var model
  @Environment(\.isEnabled) private var isEnabled
  var type: PanicType
  var title: LocalizedStringKey
  var symbol: String

  private enum Progress { case idle, sending, sent }

  @State private var isHolding = false
  @State private var confirms = false
  @State private var progress = Progress.idle

  private static let holdTime = 3.0

  var body: some View {
    Label(caption, systemImage: progress == .sent ? "checkmark" : symbol)
      .font(.body.weight(.semibold))
      .lineLimit(1)
      .fixedSize()
      .frame(maxWidth: .infinity, minHeight: 56)
      .foregroundStyle(isEnabled ? Color.primary : .secondary)
      .background(alignment: .leading) {
        Rectangle().fill(.red.opacity(0.6))
          .scaleEffect(x: isHolding ? 1 : 0, anchor: .leading)
          .animation(isHolding ? .linear(duration: Self.holdTime) : .default, value: isHolding)
      }
      .background(.red.opacity(0.18))
      .clipShape(.rect(cornerRadius: 16))
      .contentShape(.rect(cornerRadius: 16))
      .onLongPressGesture(minimumDuration: Self.holdTime, maximumDistance: 60) {
        send()
      } onPressingChanged: {
        isHolding = $0
      }
      .sensoryFeedback(.impact(weight: .heavy), trigger: isHolding) { _, new in new }
      .sensoryFeedback(.success, trigger: progress) { _, new in new == .sent }
      .accessibilityElement(children: .combine)
      .accessibilityAddTraits(.isButton)
      .accessibilityHint("Sets off an alarm on your panel, after asking")
      .accessibilityAction { confirms = isEnabled }
      .accessibilityIdentifier("panic.\(type.rawValue)")
      .confirmationDialog("Set off this alarm?", isPresented: $confirms, titleVisibility: .visible)
    {
      Button("Set Off Alarm", role: .destructive) { send() }
    }
  }

  private var caption: LocalizedStringKey {
    switch progress {
    case .idle: title
    case .sending: "Sending…"
    case .sent: "Sent"
    }
  }

  private func send() {
    isHolding = false
    // Tries even if the connection was lost while the person was confirming.
    // Either it still gets through, or they are told that it didn't.
    guard progress != .sending else { return }
    progress = .sending
    Task {
      // If it fails, the model shows why.
      guard await model.perform(.panic(type)) else {
        progress = .idle
        return
      }
      progress = .sent
      AccessibilityNotification.Announcement(String(localized: "Alarm sent to the panel")).post()
      try? await Task.sleep(for: .seconds(8))
      if progress == .sent { progress = .idle }
    }
  }
}
