import DSCKit
import SwiftUI

/// Asks for the server and how to sign in to it.
struct SetupView: View {
  @Environment(AppModel.self) private var model
  @Environment(\.dismiss) private var dismiss
  @State private var form: SetupForm
  @FocusState private var focus: SetupForm.Field?

  /// - Parameter editing: the configuration to change, if there is one.
  init(editing: ServerConfiguration? = nil) {
    _form = State(initialValue: SetupForm(editing))
  }

  var body: some View {
    NavigationStack {
      Form {
        if !form.isEditing { welcome }
        addressSection
        signInSection
        if let error = form.error {
          Section {
            Label {
              Text(error)
            } icon: {
              Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(.red)
            }
            .accessibilityElement(children: .combine)
            .accessibilityIdentifier("setup.error")
          }
        }
        connectSection
        if !form.isEditing { demoSection }
      }
      .disabled(form.isWorking)
      .navigationTitle(form.isEditing ? "Server" : "")
      .navigationBarTitleDisplayMode(.inline)
      .toolbar {
        if form.isEditing {
          ToolbarItem(placement: .cancellationAction) {
            Button("Cancel", role: .cancel) { dismiss() }
          }
        }
      }
      .onSubmit { submit() }
      .onChange(of: form.error) { _, error in
        if let error { AccessibilityNotification.Announcement(error).post() }
      }
      .task(id: form.attempt) {
        guard form.attempt > 0 else { return }
        if let configuration = await form.connect() {
          do {
            try model.connect(to: configuration)
            dismiss()
          } catch { form.error = error.localizedDescription }
        }
        focus = form.missingField
      }
    }
  }

  private var welcome: some View {
    Section {
      VStack(spacing: 12) {
        Image(systemName: "shield.lefthalf.filled")
          .font(.system(size: 56))
          .foregroundStyle(.tint)
          .accessibilityHidden(true)
        Text("Alarm Panel").font(.largeTitle.bold())
          .accessibilityAddTraits(.isHeader)
        Text("Connect to your own dscd server to see and control your alarm system.")
          .foregroundStyle(.secondary)
      }
      .multilineTextAlignment(.center)
      .frame(maxWidth: .infinity)
    }
    .listRowBackground(Color.clear)
  }

  private var addressSection: some View {
    Section {
      TextField("example.net/alarm", text: $form.address)
        .textContentType(.URL)
        .keyboardType(.URL)
        .textInputAutocapitalization(.never)
        .autocorrectionDisabled()
        .focused($focus, equals: .address)
        .accessibilityLabel("Server address")
        .accessibilityIdentifier("setup.address")
    } header: {
      Text("Server address")
    } footer: {
      if form.isEditing || form.sendsCleartext {
        VStack(alignment: .leading, spacing: 8) {
          if form.isEditing {
            Text("Changing the address also forgets a remembered access code.")
          }
          if form.sendsCleartext {
            Label(
              "This connection isn’t encrypted. Anyone on the network could read your sign-in and access code.",
              systemImage: "lock.open.trianglebadge.exclamationmark")
          }
        }
      }
    }
  }

  private var signInSection: some View {
    Section {
      Toggle("Access token", isOn: $form.usesToken.animation())
        .accessibilityIdentifier("setup.usesToken")
      if form.usesToken {
        // Not marked as a password, or AutoFill would offer the other one.
        SecureField("Token", text: $form.token)
          .focused($focus, equals: .token)
          .accessibilityIdentifier("setup.token")
      }
      Toggle("User name and password", isOn: $form.usesBasic.animation())
        .accessibilityIdentifier("setup.usesBasic")
      if form.usesBasic {
        TextField("User name", text: $form.username)
          .textContentType(.username)
          .textInputAutocapitalization(.never)
          .autocorrectionDisabled()
          .focused($focus, equals: .username)
          .accessibilityIdentifier("setup.username")
        SecureField("Password", text: $form.password)
          .textContentType(.password)
          .focused($focus, equals: .password)
          .accessibilityIdentifier("setup.password")
      }
    } header: {
      Text("Sign in")
    } footer: {
      VStack(alignment: .leading, spacing: 8) {
        Text(
          "The token is dscd’s http.token setting. A user name and password are for a web server in front of dscd. Not sure? Connect, and the app checks what’s needed."
        )
        Link("Privacy Policy", destination: AppModel.privacyPolicy).font(.footnote)
      }
    }
  }

  private var connectSection: some View {
    Section {
      Button {
        submit()
      } label: {
        ZStack {
          Text("Connect").opacity(form.isWorking ? 0 : 1)
          if form.isWorking { ProgressView() }
        }
        .frame(maxWidth: .infinity)
      }
      .buttonStyle(.borderedProminent)
      .controlSize(.large)
      .disabled(form.address.isEmpty)
      .accessibilityIdentifier("setup.connect")
    }
    .listRowInsets(EdgeInsets())
    .listRowBackground(Color.clear)
  }

  private var demoSection: some View {
    Section {
      Button("Try the Demo") { model.startDemo() }
        .frame(maxWidth: .infinity)
        .accessibilityIdentifier("setup.demo")
    } footer: {
      Text("A pretend panel with every feature. No server needed.")
        .frame(maxWidth: .infinity)
    }
  }

  private func submit() {
    guard !form.address.isEmpty else { return }
    focus = nil
    form.attempt += 1
  }
}

/// The setup screen's contents, and connecting with them.
@Observable
final class SetupForm {
  enum Field { case address, token, username, password }

  var address = ""
  var usesToken = false
  var token = ""
  var usesBasic = false
  var username = ""
  var password = ""
  var error: String?
  /// Counts requests to connect.
  var attempt = 0
  private(set) var isWorking = false
  let isEditing: Bool

  init(_ c: ServerConfiguration?) {
    isEditing = c != nil
    guard let c else { return }
    address = c.address.url.absoluteString
    // Secrets are asked for again, never shown or filled in.
    usesToken = c.credentials.token != nil
    usesBasic = c.credentials.basic != nil
    username = c.credentials.basic?.username ?? ""
  }

  var sendsCleartext: Bool { (try? ServerAddress(address))?.isCleartext ?? false }

  var missingField: Field? {
    if usesBasic, username.isEmpty { return .username }
    if usesBasic, password.isEmpty { return .password }
    if usesToken, token.isEmpty { return .token }
    return nil
  }

  /// Checks the server and the sign-in, and returns a configuration that
  /// works. If something is missing, turns on its fields and says so.
  func connect() async -> ServerConfiguration? {
    isWorking = true
    defer { isWorking = false }
    error = nil
    do {
      let typed = try ServerAddress(address)
      let basic =
        usesBasic && !username.isEmpty
        ? Credentials.Basic(username: username, password: password) : nil
      let probe = try await probe(typed, basic)
      // Where it really is, e.g. after a redirect to https.
      address = probe.address.url.absoluteString
      if probe.needsBasic, basic == nil {
        usesBasic = true
        error = String(localized: "This server needs a user name and password.")
        return nil
      }
      let token = usesToken && !token.isEmpty ? token : nil
      if probe.needsToken == true, token == nil {
        usesToken = true
        error = String(localized: "This server needs its access token.")
        return nil
      }
      let configuration = ServerConfiguration(
        address: probe.address, credentials: Credentials(token: token, basic: basic))
      _ = try await HTTPPanelClient(
        address: configuration.address, credentials: configuration.credentials
      ).state()
      return configuration
    } catch ServerAddress.Problem.invalid {
      error = String(localized: "That isn’t a valid server address.")
    } catch ServerAddress.Problem.insecure {
      error = String(
        localized:
          "Use an https address. Plain http works only with IP addresses and local network names.")
    } catch is CancellationError {
      return nil
    } catch PanelError.unreachable(.notConnectedToInternet)
      where (try? ServerAddress(address))?.isLocal == true
    {
      error = String(
        localized:
          "The server can’t be reached. Check that this device is on its network, and that Local Network is on for Alarm Panel in the Settings app."
      )
    } catch {
      self.error = error.localizedDescription
    }
    return nil
  }

  /// iOS can refuse local connections while it's still asking the person for
  /// permission, so give them time to answer.
  private func probe(_ address: ServerAddress, _ basic: Credentials.Basic?) async throws
    -> HTTPPanelClient.Probe
  {
    for _ in 0..<10 where address.isLocal {
      do {
        return try await HTTPPanelClient.probe(address, basic: basic)
      } catch PanelError.unreachable(.notConnectedToInternet) {
        try await Task.sleep(for: .seconds(2))
      }
    }
    return try await HTTPPanelClient.probe(address, basic: basic)
  }
}
