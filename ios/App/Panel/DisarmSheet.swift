import DSCKit
import SwiftUI

/// Asks for the access code, and disarms.
struct DisarmSheet: View {
  @Environment(AppModel.self) private var model
  @Environment(\.dismiss) private var dismiss
  var partition: Partition
  @State private var code = ""
  @State private var isWorking = false
  @State private var isRemembered = false
  @FocusState private var isFocused: Bool

  var body: some View {
    NavigationStack {
      ScrollView {
        VStack(spacing: 24) {
          CodeDots(count: code.count)
          CodePad(code: $code, biometry: isRemembered ? { useRememberedCode() } : nil)
          Button {
            disarm()
          } label: {
            Text("Disarm").opacity(isWorking ? 0 : 1)
              .overlay { if isWorking { ProgressView() } }
              .frame(maxWidth: 280)
          }
          .buttonStyle(.borderedProminent)
          .controlSize(.large)
          .disabled(!PanelCommand.isValidCode(code) || isWorking)
          .accessibilityIdentifier("disarm.submit")
        }
        .padding()
        .frame(maxWidth: .infinity)
      }
      .scrollBounceBehavior(.basedOnSize)
      .navigationTitle("Disarm \(partition.name)")
      .navigationBarTitleDisplayMode(.inline)
      .toolbar {
        ToolbarItem(placement: .cancellationAction) {
          Button("Cancel", role: .cancel) { dismiss() }
        }
      }
    }
    // A hardware keyboard works too.
    .focusable()
    .focusEffectDisabled()
    .focused($isFocused)
    .onAppear {
      isFocused = true
      isRemembered = CodeVault().hasCode && CodeVault.biometry != .none
    }
    .onKeyPress(characters: .decimalDigits) { press in
      if code.count < CodePad.maxDigits { code += press.characters }
      return .handled
    }
    .onKeyPress(.delete) {
      if !code.isEmpty { code.removeLast() }
      return .handled
    }
    .onKeyPress(.return) {
      if PanelCommand.isValidCode(code) { disarm() }
      return .handled
    }
    .problemAlert()
    .presentationDetents([.large])
  }

  private func useRememberedCode() {
    Task {
      let reason = String(localized: "Disarm \(partition.name)")
      if let remembered = await CodeVault().code(reason: reason) {
        disarm(with: remembered)
      } else {
        isRemembered = CodeVault().hasCode
      }
    }
  }

  private func disarm() {
    let entered = code
    code = ""
    disarm(with: entered)
  }

  private func disarm(with entered: String) {
    guard !isWorking else { return }
    isWorking = true
    Task {
      if await model.perform(.disarm(partition: partition.number, code: entered)) { dismiss() }
      isWorking = false
    }
  }
}

/// How many digits have been entered, not which.
struct CodeDots: View {
  var count: Int

  var body: some View {
    HStack(spacing: 16) {
      ForEach(0..<max(count > 4 ? 6 : 4, count), id: \.self) { i in
        Image(systemName: i < count ? "circle.fill" : "circle").font(.body)
      }
    }
    .foregroundStyle(.tint)
    .accessibilityElement(children: .ignore)
    .accessibilityLabel("Access code")
    .accessibilityValue("\(count) digits entered")
  }
}

/// Number keys for an access code.
struct CodePad: View {
  static let maxDigits = 6
  @Binding var code: String
  /// Uses the remembered code, if there is one.
  var biometry: (() -> Void)?

  var body: some View {
    Grid(horizontalSpacing: 20, verticalSpacing: 14) {
      ForEach([["1", "2", "3"], ["4", "5", "6"], ["7", "8", "9"]], id: \.self) { row in
        GridRow { ForEach(row, id: \.self) { digit($0) } }
      }
      GridRow {
        if let biometry {
          Button {
            biometry()
          } label: {
            Label(CodeVault.biometry.title, systemImage: CodeVault.biometry.symbol)
              .labelStyle(.iconOnly)
              .font(.title).frame(width: 76, height: 76).contentShape(.circle)
          }
          .accessibilityIdentifier("code.biometry")
        } else {
          Color.clear.gridCellUnsizedAxes([.horizontal, .vertical])
        }
        digit("0")
        Button {
          code.removeLast()
        } label: {
          Label("Delete", systemImage: "delete.left").labelStyle(.iconOnly)
            .font(.title2).frame(width: 76, height: 76).contentShape(.circle)
        }
        .disabled(code.isEmpty)
      }
    }
    .sensoryFeedback(.selection, trigger: code)
  }

  private func digit(_ d: String) -> some View {
    Button {
      if code.count < Self.maxDigits { code += d }
    } label: {
      Text(d).font(.title).frame(width: 76, height: 76)
        .background(.fill.tertiary, in: .circle)
    }
    .buttonStyle(.plain)
    .accessibilityIdentifier("code.\(d)")
  }
}
