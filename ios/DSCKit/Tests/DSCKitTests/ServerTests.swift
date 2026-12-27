import Foundation
import Testing

@testable import DSCKit

struct ServerAddressTests {
  @Test(arguments: [
    ("example.net/alarm", "https://example.net/alarm/"),
    (" https://Example.net/alarm// ", "https://example.net/alarm/"),
    ("https://example.net", "https://example.net/"),
    ("https://me:secret@example.net/?q=1#x", "https://example.net/"),
    ("192.168.1.5:8080", "http://192.168.1.5:8080/"),
    ("alarm.local", "http://alarm.local/"),
    ("pi:8080", "http://pi:8080/"),
    ("http://[::1]:8080", "http://[::1]:8080/"),
  ])
  func normalizes(_ text: String, _ url: String) throws {
    #expect(try ServerAddress(text).url.absoluteString == url)
  }

  @Test(arguments: ["", "  ", "ftp://example.net", "https://", "not a url"])
  func rejectsInvalid(_ text: String) {
    #expect(throws: ServerAddress.Problem.invalid) { try ServerAddress(text) }
  }

  @Test func rejectsCleartextToPublicHosts() {
    #expect(throws: ServerAddress.Problem.insecure) { try ServerAddress("http://example.net") }
  }

  @Test(arguments: [
    ("http://127.0.0.1:8080", false), ("http://localhost", false), ("http://[::1]", false),
    ("http://192.168.1.5", true), ("https://example.net", false),
  ])
  func knowsCleartext(_ text: String, _ cleartext: Bool) throws {
    #expect(try ServerAddress(text).isCleartext == cleartext)
  }

  @Test func endpointsKeepThePrefix() throws {
    let a = try ServerAddress("https://example.net/alarm")
    #expect(a.endpoint("api/v1/state").absoluteString == "https://example.net/alarm/api/v1/state")
  }
}

struct SecretTests {
  @Test func descriptionsHideSecrets() {
    let c = Credentials(token: "s3cret", basic: .init(username: "me", password: "s3cret"))
    let commands: [PanelCommand] = [.disarm(partition: 1, code: "987654"), .keys("987654")]
    var text =
      "\(c) \(String(reflecting: c)) \(c.basic!) \(commands) \(String(reflecting: commands))"
    dump(c, to: &text)
    dump(commands, to: &text)
    #expect(!text.contains("s3cret") && !text.contains("987654"))
  }

  @Test(arguments: [
    ("1234", true), ("123456", true), ("12345", false), ("", false), ("12a4", false),
    ("١٢٣٤", false),
  ])
  func validatesCodes(_ code: String, _ valid: Bool) {
    #expect(PanelCommand.isValidCode(code) == valid)
  }
}
