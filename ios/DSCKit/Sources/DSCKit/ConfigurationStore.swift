import Foundation
import Security

/// Where the panel is and how to sign in.
public struct ServerConfiguration: Hashable, Sendable {
  public var address: ServerAddress
  public var credentials: Credentials

  public init(address: ServerAddress, credentials: Credentials) {
    self.address = address
    self.credentials = credentials
  }
}

/// Keeps the configuration where the app and its widgets can both read it:
/// the address in the App Group's defaults, the credentials in the Keychain.
public struct ConfigurationStore: Sendable {
  private static let addressKey = "serverAddress"
  private let appGroup: String
  private let keychain: Keychain

  public init(appGroup: String) {
    self.appGroup = appGroup
    // An App Group is also a Keychain access group. "After first unlock"
    // lets widgets update while the device is locked.
    keychain = Keychain(
      service: "server", accessGroup: appGroup,
      accessible: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly as String)
  }

  private var defaults: UserDefaults? { UserDefaults(suiteName: appGroup) }

  public func load() -> ServerConfiguration? {
    guard let text = defaults?.string(forKey: Self.addressKey),
      let address = try? ServerAddress(text),
      let data = try? keychain.read("credentials"),
      let credentials = try? JSONDecoder().decode(Credentials.self, from: data)
    else { return nil }
    return ServerConfiguration(address: address, credentials: credentials)
  }

  public func save(_ configuration: ServerConfiguration) throws {
    try keychain.write(JSONEncoder().encode(configuration.credentials), "credentials")
    defaults?.set(configuration.address.url.absoluteString, forKey: Self.addressKey)
  }

  public func clear() {
    keychain.delete("credentials")
    defaults?.removeObject(forKey: Self.addressKey)
  }
}

/// Generic passwords in the Keychain, never synced or restored to another
/// device.
struct Keychain: Sendable {
  struct Failure: LocalizedError {
    var status: OSStatus
    var errorDescription: String? { SecCopyErrorMessageString(status, nil) as String? }
  }

  var service: String
  var accessGroup: String
  /// One of the kSecAttrAccessible constants.
  var accessible: String

  private func query(_ account: String) -> [CFString: Any] {
    [
      kSecClass: kSecClassGenericPassword, kSecAttrService: service, kSecAttrAccount: account,
      kSecAttrAccessGroup: accessGroup, kSecUseDataProtectionKeychain: true,
    ]
  }

  func read(_ account: String) throws -> Data? {
    var q = query(account)
    q[kSecReturnData] = true
    var result: CFTypeRef?
    switch SecItemCopyMatching(q as CFDictionary, &result) {
    case errSecSuccess: return result as? Data
    case errSecItemNotFound: return nil
    case let status: throw Failure(status: status)
    }
  }

  func write(_ data: Data, _ account: String) throws {
    delete(account)
    var q = query(account)
    q[kSecValueData] = data
    q[kSecAttrAccessible] = accessible
    let status = SecItemAdd(q as CFDictionary, nil)
    guard status == errSecSuccess else { throw Failure(status: status) }
  }

  func delete(_ account: String) { SecItemDelete(query(account) as CFDictionary) }
}
