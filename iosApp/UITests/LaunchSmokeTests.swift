import XCTest

/// Rauchtest im iOS-Simulator (CI): Die App startet und zeigt die gemeinsame Compose-Oberflaeche.
final class LaunchSmokeTests: XCTestCase {
    func testAppLaunchesAndShowsUi() throws {
        let app = XCUIApplication()
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30))
        // Compose Multiplatform stellt seine Inhalte ueber die Bedienungshilfen bereit.
        let anyText = app.staticTexts.firstMatch
        XCTAssertTrue(anyText.waitForExistence(timeout: 30), "Keine Oberflaeche sichtbar")
    }
}
