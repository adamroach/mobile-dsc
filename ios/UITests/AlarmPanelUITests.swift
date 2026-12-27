import XCTest

/// Drives the app in the simulator.
class AppTestCase: XCTestCase {
  @MainActor var app: XCUIApplication!

  @MainActor override func setUp() async throws {
    continueAfterFailure = false
    app = XCUIApplication()
    app.launchEnvironment["ALARM_RESET"] = "1"
    app.launch()
  }

  @MainActor func startDemo() {
    let demo = app.buttons["setup.demo"]
    scroll(to: demo)
    demo.tap()
    XCTAssert(status(1).waitForExistence(timeout: 5))
  }

  /// The element holding partition `n`'s status, which is read as a whole.
  @MainActor func status(_ n: Int, _ text: String? = nil) -> XCUIElement {
    let name = n == 1 ? "House" : "Workshop"
    let label = text.map { "\(name), \($0)" } ?? name
    return app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH %@", label)).firstMatch
  }

  @MainActor func scroll(to element: XCUIElement) {
    for _ in 0..<6 where !element.isHittable { app.swipeUp(velocity: .slow) }
  }

  @MainActor func enter(_ code: String) {
    for d in code { app.buttons["code.\(d)"].tap() }
    app.buttons["disarm.submit"].tap()
  }

  @MainActor func openTab(_ name: String) {
    app.tabBars.buttons[name].tap()
  }

  @MainActor func type(_ text: String, into element: XCUIElement) {
    XCTAssert(element.waitForExistence(timeout: 5))
    scroll(to: element)
    element.tap()
    element.typeText(text)
  }
}

/// The setup test needs `make backend`; `make test-ui` starts it.
final class AlarmPanelUITests: AppTestCase {
  @MainActor func testArmAndDisarm() {
    startDemo()
    app.buttons["partition.1.arm.night"].tap()
    XCTAssert(status(1, "Armed Stay").waitForExistence(timeout: 5))

    app.buttons["partition.1.disarm"].tap()
    XCTAssert(app.buttons["code.9"].waitForExistence(timeout: 5))
    enter("9999")
    let alert = app.alerts["Couldn’t Disarm"]
    XCTAssert(alert.waitForExistence(timeout: 5))
    alert.buttons.firstMatch.tap()
    enter("1234")
    XCTAssert(status(1, "Ready").waitForExistence(timeout: 5))
    XCTAssertFalse(app.buttons["code.9"].exists)
  }

  @MainActor func testPanicNeedsAFullHold() {
    startDemo()
    openTab("Keypad")
    let fire = app.descendants(matching: .any)["panic.fire"]
    scroll(to: fire)
    fire.press(forDuration: 1)
    openTab("Panel")
    XCTAssert(status(1, "Ready").waitForExistence(timeout: 5))
    openTab("Keypad")
    fire.press(forDuration: 3.6)
    let sent = expectation(
      for: NSPredicate(format: "label CONTAINS 'Sent'"), evaluatedWith: fire)
    wait(for: [sent], timeout: 5)
    openTab("Panel")
    XCTAssert(status(1, "Alarm").waitForExistence(timeout: 5))
  }

  @MainActor func testKeypadShowsWhatIsTyped() {
    startDemo()
    openTab("Keypad")
    app.buttons["key.1"].tap()
    app.buttons["key.2"].tap()
    let display = app.descendants(matching: .any)["keypad.display"]
    let typed = expectation(
      for: NSPredicate(format: "value ENDSWITH %@", " **"), evaluatedWith: display)
    wait(for: [typed], timeout: 5)
  }

  /// Holding a key and sliding off it must not swallow the next tap.
  @MainActor func testKeyWorksAfterSlidingOffIt() {
    startDemo()
    openTab("Keypad")
    let one = app.buttons["key.1"]
    one.press(forDuration: 1, thenDragTo: app.buttons["key.9"])
    one.tap()
    let display = app.descendants(matching: .any)["keypad.display"]
    let typed = expectation(
      for: NSPredicate(format: "value ENDSWITH %@", " *"), evaluatedWith: display)
    wait(for: [typed], timeout: 5)
  }

  @MainActor func testZonesAndSettings() {
    startDemo()
    openTab("Zones")
    app.buttons["Attention"].tap()
    XCTAssert(app.buttons["zone.7"].waitForExistence(timeout: 5))
    XCTAssertFalse(app.buttons["zone.1"].exists)
    app.buttons["zone.7"].tap()
    XCTAssert(app.navigationBars["Bedroom Window"].waitForExistence(timeout: 5))
    app.navigationBars.buttons.firstMatch.tap()

    app.buttons["settings"].tap()
    let leave = app.buttons["settings.leaveDemo"]
    XCTAssert(leave.waitForExistence(timeout: 5))
    leave.tap()
    XCTAssert(app.textFields["setup.address"].waitForExistence(timeout: 5))
  }

  @MainActor func testUnreachableServerIsExplained() {
    type("127.0.0.1:1\n", into: app.textFields["setup.address"])
    let error = app.descendants(matching: .any).matching(identifier: "setup.error").firstMatch
    XCTAssert(error.waitForExistence(timeout: 10))
    XCTAssert(error.label.contains("isn’t answering"), error.label)
  }

  /// The server needs both sign-ins, and setup finds that out in turn.
  @MainActor func testSetupDiscoversWhatTheServerNeeds() {
    type("127.0.0.1:18082/alarm\n", into: app.textFields["setup.address"])
    type("dev", into: app.textFields["setup.username"])
    type("development\n", into: app.secureTextFields["setup.password"])
    type("wrong-token-wrong\n", into: app.secureTextFields["setup.token"])
    let error = app.descendants(matching: .any).matching(identifier: "setup.error").firstMatch
    scroll(to: error)
    XCTAssert(error.label.contains("didn’t accept the token"), error.label)
    type("development-token\n", into: app.secureTextFields["setup.token"])
    XCTAssert(app.buttons["partition.1.arm.stay"].waitForExistence(timeout: 10))

    // The sign-in survives a restart.
    app.terminate()
    app.launchEnvironment["ALARM_RESET"] = nil
    app.launch()
    XCTAssert(app.buttons["partition.1.arm.stay"].waitForExistence(timeout: 10))
  }
}

/// Apple's accessibility audit, on every screen.
final class AccessibilityTests: AppTestCase {
  @MainActor func testAccessibilityAudit() throws {
    try audit("setup")
    startDemo()
    try audit("panel")
    for tab in ["Zones", "Keypad", "Activity"] {
      openTab(tab)
      try audit(tab)
      if tab == "Zones" {
        app.buttons["zone.7"].tap()
        XCTAssert(app.navigationBars["Bedroom Window"].waitForExistence(timeout: 5))
        try audit("Zone detail")
      }
      if tab == "Keypad" {
        app.swipeUp()  // the emergency buttons start out under the tab bar
        try audit("Keypad, scrolled")
      }
    }
    app.buttons["settings"].tap()
    XCTAssert(app.buttons["settings.leaveDemo"].waitForExistence(timeout: 5))
    try audit("settings")
    app.navigationBars.buttons["Done"].tap()
    openTab("Panel")
    app.buttons["partition.2.disarm"].tap()
    XCTAssert(app.buttons["code.1"].waitForExistence(timeout: 5))
    try audit("disarm")
  }

  @MainActor private func audit(_ screen: String) throws {
    continueAfterFailure = true
    defer { continueAfterFailure = false }
    sleep(2)  // moving text can't be measured
    let shot = XCTAttachment(screenshot: app.screenshot())
    shot.name = screen
    shot.lifetime = .keepAlways
    add(shot)
    try app.performAccessibilityAudit { issue in
      // Without an element, it's text passing under a translucent bar.
      // "Nearly passed" is the system's own secondary text color. "Partially
      // unsupported" is reported for text whose layout changes with its size;
      // screenshots at the largest size show it scaling fully.
      let expected = [
        "Contrast nearly passed", "Dynamic Type font sizes are partially unsupported",
      ]
      guard let element = issue.element, !expected.contains(issue.compactDescription) else {
        return true
      }
      switch issue.auditType {
      case .contrast:
        // Disabled controls are meant to look faint, and what is under the
        // tab bar can be scrolled out.
        if !element.isEnabled { return true }
        let bar = self.app.tabBars.firstMatch
        if bar.exists, bar.frame.intersects(element.frame) { return true }
        // The system draws toolbar buttons, on glass that confuses the audit.
        let toolbar = self.app.navigationBars.firstMatch
        if element.elementType == .button, toolbar.exists,
          toolbar.frame.contains(element.frame)
        {
          return true
        }
      case .hitRegion:
        // How much of the code is entered: only to be read, not tapped.
        if element.label == "Access code" { return true }
      case .textClipped:
        // One-line fields scroll.
        if element.elementType == .textField { return true }
      default: break
      }
      print(
        "AUDIT \(screen): \(issue.compactDescription) | \(element.debugDescription.prefix(160))"
      )
      return false
    }
  }
}

/// Remembering the access code. Run by `make test-faceid`, which enrolls Face
/// ID in the simulator and keeps presenting a matching face.
final class FaceIDTests: AppTestCase {
  @MainActor func testRememberedCodeDisarms() throws {
    startDemo()
    app.buttons["settings"].tap()
    let remember = app.buttons["settings.rememberCode"]
    XCTAssert(remember.waitForExistence(timeout: 5))
    try XCTSkipUnless(remember.isEnabled, "Face ID isn’t enrolled")
    remember.tap()
    XCTAssert(app.buttons["code.1"].waitForExistence(timeout: 5))
    for d in "1234" { app.buttons["code.\(d)"].tap() }
    app.buttons["remember.save"].tap()
    XCTAssert(app.buttons["settings.forgetCode"].waitForExistence(timeout: 5))
    app.navigationBars.buttons["Done"].tap()

    app.buttons["partition.1.arm.night"].tap()
    XCTAssert(status(1, "Armed Stay").waitForExistence(timeout: 5))
    app.buttons["partition.1.disarm"].tap()
    let faceID = app.buttons["code.biometry"]
    XCTAssert(faceID.waitForExistence(timeout: 5))
    faceID.tap()
    let allow = XCUIApplication(bundleIdentifier: "com.apple.springboard").alerts.buttons["Allow"]
    if allow.waitForExistence(timeout: 2) { allow.tap() }
    XCTAssert(status(1, "Ready").waitForExistence(timeout: 15))

    // Leaving the demo forgets the code.
    app.buttons["settings"].tap()
    app.buttons["settings.leaveDemo"].tap()
    startDemo()
    app.buttons["settings"].tap()
    XCTAssert(remember.waitForExistence(timeout: 5))
  }
}
