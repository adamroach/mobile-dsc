import DSCKit
import LocalAuthentication
import SwiftUI

struct SettingsView: View {
  @Environment(AppModel.self) private var model
  @Environment(\.dismiss) private var dismiss
  @State private var editsServer = false
  @State private var confirmsSignOut = false
  @State private var isCodeRemembered = CodeVault().hasCode
  @State private var asksForCode = false
  @AppStorage("playsSounds") private var playsSounds = true

  var body: some View {
    NavigationStack {
      Form {
        if let c = model.configuration { server(c) }
        if let demo = model.demo { DemoSection(demo: demo) }
        AccessCodeSection(isRemembered: $isCodeRemembered, asksForCode: $asksForCode)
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
            "The app and its widgets talk only to your server. The developer receives no data, and your sign-in stays in this device’s Keychain."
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
      .sheet(isPresented: $asksForCode) { RememberCodeSheet(isRemembered: $isCodeRemembered) }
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
          Text("The address, sign-in and any remembered access code are removed from this device.")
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

/// Remembering the access code, for disarming with Face ID or Touch ID.
private struct AccessCodeSection: View {
  @Binding var isRemembered: Bool
  @Binding var asksForCode: Bool
  private let biometry = CodeVault.biometry

  var body: some View {
    Section {
      if isRemembered {
        Button("Forget Access Code", role: .destructive) {
          CodeVault().forget()
          isRemembered = false
        }
        .accessibilityIdentifier("settings.forgetCode")
      } else {
        Button("Remember Access Code…") { asksForCode = true }
          .disabled(biometry == .none)
          .accessibilityIdentifier("settings.rememberCode")
      }
    } header: {
      Text("Access Code")
    } footer: {
      if biometry == .none {
        Text("To remember your access code, set up Face ID or Touch ID on this device.")
      } else {
        Text(
          "The code is kept only on this device, and used to disarm only after \(biometry.title). Anyone who can unlock it that way can disarm."
        )
      }
    }
  }
}

private struct RememberCodeSheet: View {
  @Environment(\.dismiss) private var dismiss
  @Binding var isRemembered: Bool
  @State private var code = ""
  @State private var error: String?

  var body: some View {
    NavigationStack {
      ScrollView {
        VStack(spacing: 24) {
          Text(error ?? String(localized: "Enter the code you disarm with. It isn’t checked now."))
            .foregroundStyle(error == nil ? AnyShapeStyle(.secondary) : AnyShapeStyle(.red))
            .multilineTextAlignment(.center)
          CodeDots(count: code.count)
          CodePad(code: $code)
        }
        .padding()
        .frame(maxWidth: .infinity)
      }
      .navigationTitle("Remember Access Code")
      .navigationBarTitleDisplayMode(.inline)
      .toolbar {
        ToolbarItem(placement: .cancellationAction) {
          Button("Cancel", role: .cancel) { dismiss() }
        }
        ToolbarItem(placement: .confirmationAction) {
          Button("Save", systemImage: "checkmark", role: .confirm) { save() }
            .disabled(!PanelCommand.isValidCode(code))
            .accessibilityIdentifier("remember.save")
        }
      }
    }
  }

  private func save() {
    do {
      try CodeVault().save(code)
      isRemembered = true
      dismiss()
    } catch {
      self.error = error.localizedDescription
      code = ""
    }
  }
}
