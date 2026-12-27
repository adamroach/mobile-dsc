import Foundation

extension Activity {
  /// What happened, in words. An event without its own wording uses dscd's
  /// title.
  public var text: String {
    let z = zoneName ?? zone.map { String(localized: "Zone \($0)") } ?? ""
    let p = partitionName ?? partition.map { String(localized: "Partition \($0)") } ?? ""
    switch event {
    case "zone_open": return String(localized: "\(z) opened")
    case "zone_restored": return String(localized: "\(z) closed")
    case "zone_alarm": return String(localized: "Alarm: \(z)")
    case "zone_alarm_restore": return String(localized: "\(z) alarm cleared")
    case "zone_tamper": return String(localized: "\(z) tampered with")
    case "zone_tamper_restore": return String(localized: "\(z) tamper cleared")
    case "zone_fault": return String(localized: "\(z) fault")
    case "zone_fault_restore": return String(localized: "\(z) fault cleared")
    case "zone_left_open": return leftOpenText(z)
    case "partition_armed":
      switch fields?["Mode"]?.string {
      case "away": return String(localized: "\(p) armed away")
      case "stay": return String(localized: "\(p) armed stay")
      case "zero-entry-away": return String(localized: "\(p) armed away, no entry delay")
      case "zero-entry-stay": return String(localized: "\(p) armed stay, no entry delay")
      default: return String(localized: "\(p) armed")
      }
    case "partition_disarmed": return String(localized: "\(p) disarmed")
    case "partition_ready": return String(localized: "\(p) ready")
    case "partition_not_ready": return String(localized: "\(p) not ready")
    case "partition_in_alarm": return String(localized: "Alarm in \(p)")
    case "exit_delay_in_progress": return String(localized: "\(p) exit delay started")
    case "entry_delay_in_progress": return String(localized: "\(p) entry delay started")
    case "user_closing":
      guard let userName else { return String(localized: "\(p) armed by a user") }
      return String(localized: "\(p) armed by \(userName)")
    case "user_opening":
      guard let userName else { return String(localized: "\(p) disarmed by a user") }
      return String(localized: "\(p) disarmed by \(userName)")
    case "special_closing": return String(localized: "\(p) armed without a code")
    case "special_opening": return String(localized: "\(p) disarmed without a user code")
    case "partial_closing": return String(localized: "\(p) armed with zones bypassed")
    case "invalid_access_code": return String(localized: "Invalid access code")
    case "link_up": return String(localized: "Panel connected")
    case "link_down": return String(localized: "Panel disconnected")
    default:
      let place = z.isEmpty ? p : z
      return place.isEmpty ? title : "\(title): \(place)"
    }
  }

  private func leftOpenText(_ zone: String) -> String {
    guard let seconds = fields?["OpenFor"]?.number, seconds >= 60 else {
      return String(localized: "\(zone) left open")
    }
    let time = Duration.seconds(seconds).formatted(
      .units(allowed: [.days, .hours, .minutes], width: .wide, maximumUnitCount: 1))
    return fields?["SinceKnown"]?.bool == false
      ? String(localized: "\(zone) left open for at least \(time)")
      : String(localized: "\(zone) left open for \(time)")
  }
}
