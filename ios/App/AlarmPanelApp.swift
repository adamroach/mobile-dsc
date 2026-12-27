import DSCKit
import SwiftUI

@main
struct AlarmPanelApp: App {
  @State private var model = AppModel.shared
  @Environment(\.scenePhase) private var scenePhase

  var body: some Scene {
    WindowGroup {
      RootView()
        .environment(model)
        // Widgets open the app where their status is.
        .onOpenURL { _ in
          model.showsSettings = false
          model.screen = .panel
        }
        .onChange(of: scenePhase, initial: true) { _, phase in
          model.scenePhaseChanged(to: phase)
        }
    }
  }
}

private struct RootView: View {
  @Environment(AppModel.self) private var model

  var body: some View {
    if let store = model.store {
      MainView().environment(store)
    } else {
      SetupView()
    }
  }
}

private struct MainView: View {
  @Environment(AppModel.self) private var model

  var body: some View {
    @Bindable var model = model
    TabView(selection: $model.screen) {
      Tab("Panel", systemImage: "shield.lefthalf.filled", value: .panel) { PanelView() }
        .badge(model.store?.state?.summary == .alarm ? Text("!") : nil)
      Tab("Zones", systemImage: "door.left.hand.open", value: .zones) { ZonesView() }
      Tab("Keypad", systemImage: "circle.grid.3x3.fill", value: .keypad) { KeypadView() }
      Tab("Activity", systemImage: "clock", value: .activity) { ActivityView() }
    }
    .tabViewStyle(.sidebarAdaptable)
    .sensoryFeedback(.error, trigger: model.alarms)
    .sheet(item: $model.disarming) { DisarmSheet(partition: $0) }
    .sheet(isPresented: $model.showsSettings) { SettingsView() }
    .problemAlert(isEnabled: model.disarming == nil && !model.showsSettings)
  }
}

extension View {
  /// Shows the model's problem. A sheet needs its own, because an alert
  /// can't appear from beneath it.
  func problemAlert(isEnabled: Bool = true) -> some View {
    modifier(ProblemAlert(isEnabled: isEnabled))
  }
}

private struct ProblemAlert: ViewModifier {
  @Environment(AppModel.self) private var model
  var isEnabled: Bool

  func body(content: Content) -> some View {
    let shown = Binding(
      get: { isEnabled && model.problem != nil }, set: { if !$0 { model.problem = nil } })
    content.alert(model.problem?.title ?? "", isPresented: shown, presenting: model.problem) { _ in
      Button("OK", role: .cancel) {}
    } message: {
      Text($0.message)
    }
  }
}
