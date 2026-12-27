import DSCKit
import SwiftUI

struct SettingsView: View {
  @Environment(AppModel.self) private var model
  @Environment(\.dismiss) private var dismiss
  @State private var editsServer = false
  @State private var confirmsSignOut = false
  @AppStorage("playsSounds") private var playsSounds = true

  var body: some View {
    NavigationStack {
      Form {
        if let c = model.configuration { server(c) }
        if let demo = model.demo { DemoSection(demo: demo) }
        Section {
          Toggle("Zone and Alarm Sounds", isOn: $playsSounds)
        } header: {
          Text("Sounds")
        } footer: {
          Text("Sounds play while the app is open, unless your device is silenced.")
        }
        Section("Alerts") {
          Label {
            Text(
              "This app doesn’t alert you when it’s closed. Don’t rely on it to tell you about an alarm."
            )
          } icon: {
            Image(systemName: "bell.slash.fill").foregroundStyle(.orange)
          }
        }
        Section {
          Text(
            "The app talks only to your server. It collects no data, and your sign-in stays in this device’s Keychain."
          )
          Link(
            "Privacy Policy",
            destination: URL(
              string: "https://github.com/adamroach/mobile-dsc/blob/main/ios/privacy-policy.md")!)
        } header: {
          Text("Privacy")
        }
        Section("About") {
          LabeledContent("Version", value: Self.version)
          if let firmware = model.store?.state?.firmware {
            LabeledContent("Panel interface firmware", value: firmware)
          }
          Link("go-dsc on GitHub", destination: URL(string: "https://github.com/adamroach/go-dsc")!)
        }
      }
      .navigationTitle("Settings")
      .navigationBarTitleDisplayMode(.inline)
      .toolbar {
        ToolbarItem(placement: .confirmationAction) {
          Button("Done", systemImage: "checkmark", role: .confirm) { dismiss() }
        }
      }
      .sheet(isPresented: $editsServer) { SetupView(editing: model.configuration) }
    }
  }

  private func server(_ c: ServerConfiguration) -> some View {
    Section("Server") {
      LabeledContent("Address", value: c.address.url.absoluteString)
      LabeledContent("Sign-in", value: signIn(c.credentials))
      Button("Change Server…") { editsServer = true }
      Button("Sign Out", role: .destructive) { confirmsSignOut = true }
        .accessibilityIdentifier("settings.signOut")
        .confirmationDialog("Sign out of this server?", isPresented: $confirmsSignOut) {
          Button("Sign Out", role: .destructive) { model.signOut() }
        } message: {
          Text("The address and sign-in are removed from this device.")
        }
    }
  }

  private static var version: String {
    let info = Bundle.main.infoDictionary
    let version = info?["CFBundleShortVersionString"] as? String ?? ""
    let build = info?["CFBundleVersion"] as? String ?? ""
    return "\(version) (\(build))"
  }

  private func signIn(_ c: Credentials) -> String {
    switch (c.token != nil, c.basic != nil) {
    case (true, true): String(localized: "Password and token")
    case (true, false): String(localized: "Token")
    case (false, true): String(localized: "Password")
    case (false, false): String(localized: "None")
    }
  }
}

/// Things to make happen in the demo.
private struct DemoSection: View {
  @Environment(AppModel.self) private var model
  var demo: DemoClient

  var body: some View {
    Section {
      toggle("Back Door Open", .backDoor)
      toggle("Power Failure", .powerFailure)
      Button("Leave the Demo") { model.signOut() }
        .accessibilityIdentifier("settings.leaveDemo")
    } header: {
      Text("Demo")
    } footer: {
      Text(
        "The access code is \(DemoClient.accessCode). Open the back door while the house is armed to set off the alarm."
      )
    }
  }

  private func toggle(_ title: LocalizedStringKey, _ happening: DemoClient.Happening) -> some View {
    let isOn =
      switch happening {
      case .backDoor: model.store?.state?.zones[2].open ?? false
      case .powerFailure: model.store?.state?.troubles.active.isEmpty == false
      }
    return Toggle(
      title, isOn: Binding(get: { isOn }, set: { _ in Task { await demo.toggle(happening) } }))
  }
}
