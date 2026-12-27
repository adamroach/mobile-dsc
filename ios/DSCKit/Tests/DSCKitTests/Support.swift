import Foundation

@testable import DSCKit

func fixture(_ name: String) throws -> Data {
  let url = Bundle.module.url(forResource: name, withExtension: nil, subdirectory: "Fixtures")!
  return try Data(contentsOf: url)
}

func parse(_ bytes: some Sequence<UInt8>) -> [SSEParser.Event] {
  var p = SSEParser()
  return bytes.compactMap { p.append($0) }.filter { $0 != .comment }
}
