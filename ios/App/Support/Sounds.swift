import AVFoundation
import DSCKit

/// Short sounds for what happens at the panel, made on the fly: a pop when
/// a zone opens (higher) or closes (lower), and two tones for an alarm.
/// They respect the silent switch and mix with other audio.
final class Sounds {
  enum Sound: CaseIterable { case open, close, alarm }

  private var players: [Sound: AVAudioPlayer] = [:]

  func play(_ sound: Sound) {
    if players.isEmpty {
      try? AVAudioSession.sharedInstance().setCategory(.ambient)
      for s in Sound.allCases { players[s] = try? AVAudioPlayer(data: Self.wave(s)) }
    }
    players[sound]?.currentTime = 0
    players[sound]?.play()
  }

  private static func wave(_ sound: Sound) -> Data {
    switch sound {
    case .open: tone(seconds: 0.1) { 880 * pow(0.5, $0 / 0.08) }
    case .close: tone(seconds: 0.1) { 520 * pow(0.5, $0 / 0.08) }
    case .alarm:
      tone(seconds: 1.2, volume: 0.6) { Int($0 / 0.2).isMultiple(of: 2) ? 960 : 720 }
    }
  }

  /// A 16-bit mono WAV file of a sine whose pitch follows `frequency`.
  private static func tone(
    seconds: Double, volume: Double = 0.25, frequency: (Double) -> Double
  ) -> Data {
    let rate = 22_050
    let count = Int(seconds * Double(rate))
    var phase = 0.0
    var samples = Data()
    for i in 0..<count {
      let t = Double(i) / Double(rate)
      phase += 2 * .pi * frequency(t) / Double(rate)
      let fade = min(t / 0.005, (seconds - t) / 0.03, 1)
      append(Int16(sin(phase) * fade * volume * 32_000), to: &samples)
    }
    var file = Data("RIFF".utf8)
    append(UInt32(36 + samples.count), to: &file)
    file += Data("WAVEfmt ".utf8)
    append(UInt32(16), to: &file)
    append(UInt16(1), to: &file)
    append(UInt16(1), to: &file)
    append(UInt32(rate), to: &file)
    append(UInt32(rate * 2), to: &file)
    append(UInt16(2), to: &file)
    append(UInt16(16), to: &file)
    file += Data("data".utf8)
    append(UInt32(samples.count), to: &file)
    return file + samples
  }

  private static func append(_ n: some FixedWidthInteger, to data: inout Data) {
    withUnsafeBytes(of: n.littleEndian) { data.append(contentsOf: $0) }
  }
}
