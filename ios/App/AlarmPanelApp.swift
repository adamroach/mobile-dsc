import SwiftUI

@main
struct AlarmPanelApp: App {
  var body: some Scene {
    WindowGroup {
      ContentUnavailableView("Alarm Panel", systemImage: "shield")
    }
  }
}
