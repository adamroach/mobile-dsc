import Foundation
import Testing

@testable import DSCKit

struct SSEParserTests {
  @Test func splitsEvents() {
    let events = parse(
      "retry: 3000\n\n: ping\n\nevent: zone\ndata: {\"a\":1}\n\ndata:x\ndata: y\nid: 7\n\n".utf8)
    #expect(
      events == [.init(name: "zone", data: "{\"a\":1}"), .init(name: "message", data: "x\ny")])
  }

  @Test(arguments: ["\n", "\r", "\r\n"])
  func lineEndings(_ end: String) {
    let text = ["event: a", "data: 1", "", "event: b", "data: 2", "", ""].joined(separator: end)
    #expect(parse(text.utf8) == [.init(name: "a", data: "1"), .init(name: "b", data: "2")])
  }

  @Test func byteOrderMarkAndMultibyteText() {
    #expect(parse("\u{FEFF}data: Küche 🚪\n\n".utf8) == [.init(name: "message", data: "Küche 🚪")])
  }

  @Test func incompleteEventIsHeldBack() {
    #expect(parse("event: a\ndata: 1\n".utf8).isEmpty)
  }

  @Test func commentsArePings() throws {
    var p = SSEParser()
    let comment = try #require(": ping\n".utf8.compactMap { p.append($0) }.first)
    #expect(try PanelEvent(comment, decoder: .dscd()) == .ping)
  }

  @Test func eventNameWithoutDataIsDropped() {
    #expect(parse("event: a\n\ndata: 1\n\n".utf8) == [.init(name: "message", data: "1")])
  }
}

struct PanelEventTests {
  /// Replays a captured session: arm, wrong code, alarm, disarm.
  @Test func replaysCapture() throws {
    let decoder = JSONDecoder.dscd()
    let events = try parse(fixture("events.txt")).map {
      try #require(try PanelEvent($0, decoder: decoder))
    }
    guard case .state(var state) = events.first else {
      Issue.record("the stream must start with the state")
      return
    }
    var statuses: [Partition.Status] = []
    for e in events.dropFirst() {
      state.apply(e)
      if case .partition(let p) = e, statuses.last != p.status { statuses.append(p.status) }
    }
    #expect(statuses == [.notReady, .ready, .exitDelay, .armedStay, .alarm, .notReady, .ready])
    #expect(state.zones.count == 64)
    #expect(state.partitions[0].lastUserName == "User 1")
    #expect(state.troubles.active.count == 1)
  }

  @Test func insertsNewItemsInOrder() {
    var s = PanelState(
      time: .now, link: Link(connected: true), zones: [],
      partitions: [Partition(number: 2, name: "B", status: .ready)])
    s.apply(.partition(Partition(number: 1, name: "A", status: .ready)))
    s.apply(.partition(Partition(number: 3, name: "C", status: .ready)))
    s.apply(.partition(Partition(number: 2, name: "B2", status: .notReady)))
    #expect(s.partitions.map(\.name) == ["A", "B2", "C"])
  }

  @Test func unknownEventsAreIgnored() throws {
    #expect(try PanelEvent(.init(name: "weather", data: "{}"), decoder: .dscd()) == nil)
  }
}
