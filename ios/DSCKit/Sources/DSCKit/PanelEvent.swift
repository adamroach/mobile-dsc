import Foundation

/// One item of dscd's event stream.
public enum PanelEvent: Hashable, Sendable {
  /// Everything: sent first, and again if dscd had to skip events.
  case state(PanelState)
  case zone(Zone)
  case partition(Partition)
  case keypad(Keypad)
  case troubles(Troubles)
  case thermostat(Thermostat)
  case link(Link)
  case activity(Activity)
  /// Nothing changed, but dscd is still there.
  case ping

  /// Decodes an event, or returns nil for a kind this version doesn't know.
  init?(_ event: SSEParser.Event, decoder: JSONDecoder) throws {
    func decode<T: Decodable>(_: T.Type = T.self) throws -> T {
      try decoder.decode(T.self, from: Data(event.data.utf8))
    }
    switch event.name {
    case "state": self = .state(try decode())
    case "zone": self = .zone(try decode())
    case "partition": self = .partition(try decode())
    case "keypad": self = .keypad(try decode())
    case "troubles": self = .troubles(try decode())
    case "thermostat": self = .thermostat(try decode())
    case "link": self = .link(try decode())
    case "activity": self = .activity(try decode())
    case SSEParser.Event.comment.name: self = .ping
    default: return nil
    }
  }
}

extension PanelState {
  /// Updates the state with what `event` changed.
  public mutating func apply(_ event: PanelEvent) {
    switch event {
    case .state(let s): self = s
    case .zone(let z): zones.upsert(z)
    case .partition(let p): partitions.upsert(p)
    case .keypad(let k): keypad = k
    case .troubles(let t): troubles = t
    case .thermostat(let t): thermostats.upsert(t)
    case .link(let l): link = l
    case .activity, .ping: break
    }
  }
}

extension Array where Element: Identifiable, Element.ID == Int {
  /// Replaces the element with the same number, or inserts it in order.
  fileprivate mutating func upsert(_ e: Element) {
    if let i = firstIndex(where: { $0.id >= e.id }) {
      if self[i].id == e.id { self[i] = e } else { insert(e, at: i) }
    } else {
      append(e)
    }
  }
}
