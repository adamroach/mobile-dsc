import Foundation
import LocalAuthentication

/// Keeps the access code on this device, released only by Face ID or Touch
/// ID. It isn't shared with widgets, and changing the enrolled faces or
/// fingers erases it.
nonisolated struct CodeVault {
  enum Failure: LocalizedError {
    case unavailable
    case keychain(OSStatus)

    var errorDescription: String? {
      switch self {
      case .unavailable: String(localized: "Face ID or Touch ID isn’t set up on this device.")
      case .keychain(let status): SecCopyErrorMessageString(status, nil) as String?
      }
    }
  }

  private var query: [CFString: Any] {
    [
      kSecClass: kSecClassGenericPassword, kSecAttrService: "access-code",
      kSecAttrAccount: "access-code",
    ]
  }

  /// The kind of biometrics that can be used now.
  static var biometry: LABiometryType {
    let context = LAContext()
    guard context.canEvaluatePolicy(.deviceOwnerAuthenticationWithBiometrics, error: nil) else {
      return .none
    }
    return context.biometryType
  }

  var hasCode: Bool {
    let context = LAContext()
    context.interactionNotAllowed = true
    var q = query
    q[kSecUseAuthenticationContext] = context
    let status = SecItemCopyMatching(q as CFDictionary, nil)
    return status == errSecSuccess || status == errSecInteractionNotAllowed
  }

  func save(_ code: String) throws {
    guard Self.biometry != .none,
      let control = SecAccessControlCreateWithFlags(
        nil, kSecAttrAccessibleWhenUnlockedThisDeviceOnly, .biometryCurrentSet, nil)
    else { throw Failure.unavailable }
    forget()
    var q = query
    q[kSecAttrAccessControl] = control
    q[kSecValueData] = Data(code.utf8)
    let status = SecItemAdd(q as CFDictionary, nil)
    guard status == errSecSuccess else { throw Failure.keychain(status) }
  }

  /// Asks for Face ID or Touch ID, and returns the code. Nil means the
  /// person canceled or wasn't recognized, or that the code is gone.
  @concurrent func code(reason: String) async -> String? {
    let context = LAContext()
    context.localizedFallbackTitle = ""  // the number pad is the fallback
    let policy = LAPolicy.deviceOwnerAuthenticationWithBiometrics
    guard (try? await context.evaluatePolicy(policy, localizedReason: reason)) == true else {
      return nil
    }
    var q = query
    q[kSecUseAuthenticationContext] = context
    q[kSecReturnData] = true
    var result: CFTypeRef?
    guard SecItemCopyMatching(q as CFDictionary, &result) == errSecSuccess,
      let data = result as? Data
    else { return nil }
    return String(decoding: data, as: UTF8.self)
  }

  func forget() { SecItemDelete(query as CFDictionary) }
}

extension LABiometryType {
  var title: String {
    switch self {
    case .touchID: String(localized: "Touch ID")
    case .opticID: String(localized: "Optic ID")
    default: String(localized: "Face ID")
    }
  }

  var symbol: String {
    switch self {
    case .touchID: "touchid"
    case .opticID: "opticid"
    default: "faceid"
    }
  }
}
