import DSCKit
import SwiftUI

/// How a state looks. Color is never the only cue: each has its own symbol
/// and title.
struct Appearance {
  var title: String
  var symbol: String
  var color: Color
}

extension Partition {
  var appearance: Appearance {
    switch status {
    case .alarm:
      .init(
        title: String(localized: "Alarm"), symbol: "light.beacon.max.fill", color: .red)
    case .entryDelay:
      .init(title: String(localized: "Entry Delay"), symbol: "timer", color: .orange)
    case .exitDelay:
      .init(title: String(localized: "Exit Delay"), symbol: "figure.walk.departure", color: .orange)
    case .armedAway:
      .init(title: String(localized: "Armed Away"), symbol: "lock.shield.fill", color: .indigo)
    case .armedStay:
      .init(title: String(localized: "Armed Stay"), symbol: "lock.shield.fill", color: .indigo)
    case .armedAwayInstant:
      .init(
        title: String(localized: "Armed Away, No Entry Delay"), symbol: "lock.shield.fill",
        color: .indigo)
    case .armedStayInstant:
      .init(
        title: String(localized: "Armed Stay, No Entry Delay"), symbol: "lock.shield.fill",
        color: .indigo)
    case .ready:
      .init(title: String(localized: "Ready"), symbol: "checkmark.shield.fill", color: .green)
    case .readyToForceArm:
      .init(
        title: String(localized: "Ready to Force Arm"), symbol: "exclamationmark.shield.fill",
        color: .yellow)
    case .notReady:
      .init(
        title: String(localized: "Not Ready"), symbol: "exclamationmark.shield.fill", color: .orange
      )
    default:
      .init(
        title: armed ? String(localized: "Armed") : String(localized: "Unknown"),
        symbol: armed ? "lock.shield.fill" : "questionmark.circle.fill",
        color: armed ? .indigo : .gray)
    }
  }
}

extension ArmMode {
  var title: String {
    switch self {
    case .stay: String(localized: "Stay")
    case .away: String(localized: "Away")
    case .night: String(localized: "Night")
    }
  }

  var symbol: String {
    switch self {
    case .stay: "house.fill"
    case .away: "figure.walk"
    case .night: "moon.fill"
    }
  }

  var hint: String {
    switch self {
    case .stay: String(localized: "Arms with interior sensors off, for when you’re home")
    case .away: String(localized: "Arms everything, with time to leave")
    case .night: String(localized: "Arms like Stay, with no entry delay")
    }
  }
}

extension Trouble {
  var symbol: String {
    if id == "ac" { return "powerplug.fill" }
    if id.contains("battery") { return "battery.25percent" }
    if id.hasPrefix("tlm") { return "phone.down.fill" }
    return "exclamationmark.triangle.fill"
  }
}

/// A time like "5 minutes ago" that stays correct while it's on screen.
struct RelativeTime: View {
  var date: Date

  var body: some View {
    TimelineView(.periodic(from: .now, by: 20)) { context in
      Text(Self.text(date, now: context.date))
    }
  }

  static func text(_ date: Date, now: Date = .now) -> String {
    now.timeIntervalSince(date) < 45
      ? String(localized: "just now")
      : date.formatted(.relative(presentation: .named))
  }
}

/// A titled group of content on a scrolling screen.
struct Card<Content: View>: View {
  @ViewBuilder var content: Content

  var body: some View {
    VStack(alignment: .leading, spacing: 14) { content }
      .padding()
      .frame(maxWidth: .infinity, alignment: .leading)
      .background(Color(.secondarySystemGroupedBackground), in: .rect(cornerRadius: 24))
  }
}
