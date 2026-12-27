import Foundation
import Security

/// Where the panel is and how to sign in.
public struct ServerConfiguration: Hashable, Sendable, Codable {
  public var address: ServerAddress
  public var credentials: Credentials

  public init(address: ServerAddress, credentials: Credentials) {
    self.address = address
    self.credentials = credentials
  }
}

/// Keeps the configuration in the Keychain, where the app and its widgets can
/// both read it. The address and credentials are one item, so that neither is
/// ever used with another server's.
public struct ConfigurationStore: Sendable {
  private static let account = "configuration"
  private let keychain: Keychain

  public init(appGroup: String) {
    // An App Group is also a Keychain access group. "After first unlock"
    // lets widgets update while the device is locked.
    keychain = Keychain(
      service: "server", accessGroup: appGroup,
      accessible: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly as String)
  }

  /// The saved configuration, or nil if there is none. Throws if the
  /// Keychain can't be read, e.g. before the first unlock after a restart.
  public func load() throws -> ServerConfiguration? {
    guard let data = try keychain.read(Self.account) else { return nil }
    return try? JSONDecoder().decode(ServerConfiguration.self, from: data)
  }

  public func save(_ configuration: ServerConfiguration) throws {
    try keychain.write(JSONEncoder().encode(configuration), Self.account)
  }

  public func clear() { keychain.delete(Self.account) }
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
    let new: [CFString: Any] = [kSecValueData: data, kSecAttrAccessible: accessible]
    var status = SecItemUpdate(query(account) as CFDictionary, new as CFDictionary)
    if status == errSecItemNotFound {
      status = SecItemAdd(query(account).merging(new) { $1 } as CFDictionary, nil)
    }
    guard status == errSecSuccess else { throw Failure(status: status) }
  }

  func delete(_ account: String) { SecItemDelete(query(account) as CFDictionary) }
}
