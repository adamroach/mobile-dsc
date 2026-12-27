import DSCKit
import SwiftUI

extension View {
  /// Marks a screen's contents as old whenever they are: dimmed, under a
  /// notice saying why and since when.
  func showsConnection() -> some View { modifier(ConnectionStatus()) }

  /// The toolbar every tab has.
  func appToolbar() -> some View { modifier(AppToolbar()) }
}

private struct AppToolbar: ViewModifier {
  @Environment(AppModel.self) private var model

  func body(content: Content) -> some View {
    content.toolbar {
      ToolbarItem(placement: .topBarTrailing) {
        Button("Settings", systemImage: "gearshape") { model.showsSettings = true }
          .accessibilityIdentifier("settings")
      }
    }
  }
}

private struct ConnectionStatus: ViewModifier {
  @Environment(PanelStore.self) private var store

  func body(content: Content) -> some View {
    Group {
      if store.state == nil {
        placeholder
      } else {
        content
          .opacity(store.isCurrent ? 1 : 0.5)
          .safeAreaInset(edge: .top) { if !store.isCurrent { notice } }
      }
    }
    .animation(.default, value: store.isCurrent)
  }

  @ViewBuilder private var placeholder: some View {
    switch store.phase {
    case .refused(let error), .reconnecting(let error):
      ContentUnavailableView {
        Label("Can’t Connect", systemImage: "wifi.exclamationmark")
      } description: {
        Text(error.localizedDescription)
      } actions: {
        ConnectionButton()
      }
    default: ProgressView("Connecting…").frame(maxWidth: .infinity, maxHeight: .infinity)
    }
  }

  private var notice: some View {
    HStack(spacing: 12) {
      Image(systemName: "wifi.exclamationmark").foregroundStyle(.orange)
        .accessibilityHidden(true)
      VStack(alignment: .leading, spacing: 2) {
        Text(title).font(.subheadline.bold())
        detail.font(.footnote).foregroundStyle(.secondary)
      }
      Spacer(minLength: 0)
      ConnectionButton()
    }
    .padding(12)
    .background(.regularMaterial, in: .rect(cornerRadius: 20))
    .padding(.horizontal)
    .accessibilityElement(children: .combine)
    .accessibilityIdentifier("connection.notice")
  }

  private var title: String {
    switch store.phase {
    case .live: String(localized: "Panel Offline")
    case .refused: String(localized: "Signed Out")
    case .reconnecting: String(localized: "Connection Lost")
    default: String(localized: "Connecting…")
    }
  }

  private var detail: some View {
    TimelineView(.periodic(from: .now, by: 20)) { context in
      Text(verbatim: "\(cause(now: context.date)) \(age(now: context.date))")
    }
  }

  private func cause(now: Date) -> String {
    switch store.phase {
    case .live:
      if store.state?.link.connected == true {
        String(localized: "The IT-100 can’t reach the panel.")
      } else if let since = store.state?.link.since {
        String(localized: "dscd lost the panel \(RelativeTime.text(since, now: now)).")
      } else {
        String(localized: "dscd can’t reach the panel.")
      }
    case .refused(let error), .reconnecting(let error): error.localizedDescription
    default: ""
    }
  }

  /// How old what is on screen is.
  private func age(now: Date) -> String {
    guard store.phase != .live, let heard = store.lastHeard else {
      return String(localized: "This may be out of date.")
    }
    return String(localized: "Last updated \(RelativeTime.text(heard, now: now)).")
  }
}

/// What a person can do about a lost connection.
private struct ConnectionButton: View {
  @Environment(AppModel.self) private var model
  @Environment(PanelStore.self) private var store

  var body: some View {
    switch store.phase {
    case .refused: Button("Settings") { model.showsSettings = true }.buttonStyle(.bordered)
    case .reconnecting: Button("Retry") { store.start() }.buttonStyle(.bordered)
    default: EmptyView()
    }
  }
}
