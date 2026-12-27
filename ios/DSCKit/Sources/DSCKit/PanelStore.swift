import Foundation
import Observation

/// The panel as the app shows it: kept current from the event stream,
/// reconnecting as needed.
@MainActor @Observable
public final class PanelStore {
  public enum Phase: Equatable, Sendable {
    case stopped
    case connecting
    case live
    /// The connection was lost; what `state` holds may be old.
    case reconnecting(PanelError)
    /// The server refused to sign us in. Trying again won't help until the
    /// credentials change.
    case refused(PanelError)
  }

  /// What the panel did after a command the IT-100 acknowledged.
  public enum Outcome: Equatable, Sendable {
    case confirmed
    case refused(Refusal)
    /// The panel hasn't said, or its answer was lost. It may have acted, or
    /// still act.
    case unconfirmed
  }

  public enum Refusal: String, Sendable {
    case invalidCode = "invalid_access_code"
    case failedToArm = "fail_to_arm"
    case notAvailable = "function_not_available"
    case lockedOut = "keypad_lockout"
  }

  public struct Timing: Sendable {
    /// How long to wait for the panel to act on a command.
    public var outcome: Duration = .seconds(10)
    public var firstRetry: Duration = .seconds(1)
    public var maxRetry: Duration = .seconds(30)
    public init() {}
  }

  public private(set) var phase = Phase.stopped
  /// The last known state; see `isCurrent`.
  public private(set) var state: PanelState?
  /// When dscd last sent anything: how old `state` is once it isn't live.
  public private(set) var lastHeard: Date?
  /// Recent activity, newest first.
  public private(set) var activity: [Activity] = []

  /// Whether `state` is live: we hear from dscd, and dscd from the panel.
  public var isCurrent: Bool { phase == .live && state?.isReachable == true }

  /// Called for each new event, e.g. to play a sound. Not called for what a
  /// new connection restates.
  @ObservationIgnored public var onEvent: (@MainActor (PanelEvent) -> Void)?

  private let client: any PanelClient
  private let timing: Timing
  @ObservationIgnored private var connection: Task<Void, Never>?
  @ObservationIgnored private var waiters: [UUID: Waiter] = [:]

  private static let maxActivity = 300

  public init(client: any PanelClient, timing: Timing = Timing()) {
    self.client = client
    self.timing = timing
  }

  isolated deinit { connection?.cancel() }

  /// Connects, and stays connected until `stop`. Call it again to retry at
  /// once instead of waiting.
  public func start() {
    if phase == .live { return }
    connection?.cancel()
    if case .reconnecting = phase {} else { phase = .connecting }
    connection = Task { [weak self, client, timing] in
      var delay = timing.firstRetry
      while !Task.isCancelled {
        var failure: any Error = PanelError.unreachable(.networkConnectionLost)
        do {
          for try await event in client.events() {
            guard let self, !Task.isCancelled else { return }
            self.receive(event)
            delay = timing.firstRetry
          }
        } catch { failure = error }
        // A canceled task mustn't touch the phase its successor set.
        guard !Task.isCancelled else { return }
        let error = failure as? PanelError ?? .unreachable(.unknown)
        self?.disconnected(error)
        if case .unauthorized = error { return }
        try? await Task.sleep(for: delay)
        delay = min(delay * 2, timing.maxRetry)
      }
    }
  }

  /// Disconnects, e.g. when the app goes to the background. The state is
  /// kept but no longer current.
  public func stop() {
    connection?.cancel()
    connection = nil
    phase = .stopped
  }

  private func disconnected(_ error: PanelError) {
    if case .unauthorized = error {
      phase = .refused(error)
    } else {
      phase = .reconnecting(error)
    }
  }

  private func receive(_ event: PanelEvent) {
    lastHeard = .now
    if event == .ping { return }
    if case .state(let s) = event {
      state = s
      phase = .live
      loadActivity()
    } else {
      state?.apply(event)
      if case .activity(let a) = event { merge([a]) }
      onEvent?(event)
    }
    for (id, waiter) in waiters {
      if let outcome = waiter.outcome(of: event) { finish(id, outcome) }
    }
  }

  /// Fetches activity after the stream has started, so that nothing falls
  /// between the two.
  private func loadActivity() {
    Task { [client, timing, weak self] in
      for attempt in 1...3 {
        if let recent = try? await client.activity() {
          self?.merge(recent)
          return
        }
        try? await Task.sleep(for: timing.firstRetry * attempt)
      }
    }
  }

  private func merge(_ new: [Activity]) {
    let known = Set(activity)
    let added = new.filter { !known.contains($0) }
    guard !added.isEmpty else { return }
    // Entries can share a time; keep the order they came in.
    let all = (activity.reversed() + added).enumerated()
      .sorted { ($0.element.time, $0.offset) < ($1.element.time, $1.offset) }
    activity = all.suffix(Self.maxActivity).reversed().map(\.element)
  }

  // Commands.

  /// Sends a command, and for arming and disarming waits for what the panel
  /// does about it. Other commands are confirmed once acknowledged. It is
  /// never sent twice. Throws only if the command can't have worked.
  public func perform(_ command: PanelCommand) async throws -> Outcome {
    guard let waiter = Waiter(command) else {
      return try await send(command) ? .confirmed : .unconfirmed
    }
    // Wait before sending: the panel's answer can overtake dscd's.
    let id = UUID()
    waiters[id] = waiter
    defer { waiters[id] = nil }
    // Even if the acknowledgement was lost, the panel may answer.
    _ = try await send(command)

    let timeout = Task { [weak self, timing] in
      try await Task.sleep(for: timing.outcome)
      self?.finish(id, .unconfirmed)
    }
    defer { timeout.cancel() }
    return await withTaskCancellationHandler {
      await withCheckedContinuation { continuation in
        if let early = waiters[id]?.result {
          continuation.resume(returning: early)
        } else if Task.isCancelled {
          continuation.resume(returning: .unconfirmed)
        } else {
          waiters[id]?.continuation = continuation
        }
      }
    } onCancel: {
      Task { @MainActor in self.finish(id, .unconfirmed) }
    }
  }

  /// Returns whether the IT-100 acknowledged the command, or false if that
  /// isn't known.
  private func send(_ command: PanelCommand) async throws -> Bool {
    // dscd's 503 can mean that the link dropped during the command. But if
    // it was already down, dscd turned the command away.
    let wasDown = phase == .live && state?.link.connected == false
    do {
      try await client.send(command)
      return true
    } catch let error as PanelError where error.mayHaveWorked {
      if wasDown, case .server(status: 503, _) = error { throw error }
      return false
    }
  }

  private func finish(_ id: UUID, _ outcome: Outcome) {
    guard waiters[id]?.result == nil else { return }
    waiters[id]?.result = outcome
    waiters[id]?.continuation?.resume(returning: outcome)
    waiters[id]?.continuation = nil
  }
}

/// Watches events for the panel's answer to a command, by the same rules as
/// dscd's own ArmAndWait and DisarmAndWait.
private struct Waiter {
  let partition: Int
  let arming: Bool
  var result: PanelStore.Outcome?
  var continuation: CheckedContinuation<PanelStore.Outcome, Never>?

  init?(_ command: PanelCommand) {
    switch command {
    case .arm(let p, _): (partition, arming) = (p, true)
    case .disarm(let p, _): (partition, arming) = (p, false)
    default: return nil
    }
  }

  func outcome(of event: PanelEvent) -> PanelStore.Outcome? {
    switch event {
    case .partition(let p): return reached(p) ? .confirmed : nil
    case .state(let s): return s.partitions.contains(where: reached) ? .confirmed : nil
    case .activity(let a) where a.partition == nil || a.partition == partition:
      return PanelStore.Refusal(rawValue: a.event).map { .refused($0) }
    default: return nil
    }
  }

  private func reached(_ p: Partition) -> Bool {
    guard p.number == partition else { return false }
    return arming ? p.armed || p.exitDelay : !p.armed && !p.alarm && !p.exitDelay
  }
}
