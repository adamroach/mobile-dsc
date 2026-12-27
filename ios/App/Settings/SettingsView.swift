import DSCKit
import SwiftUI

struct SettingsView: View {
  @Environment(AppModel.self) private var model
  @Environment(\.dismiss) private var dismiss
  @State private var editsServer = false
  @State private var confirmsSignOut = false

  var body: some View {
    NavigationStack {
      Form {
        if let c = model.configuration { server(c) }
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

  private func signIn(_ c: Credentials) -> String {
    switch (c.token != nil, c.basic != nil) {
    case (true, true): String(localized: "Password and token")
    case (true, false): String(localized: "Token")
    case (false, true): String(localized: "Password")
    case (false, false): String(localized: "None")
    }
  }
}
