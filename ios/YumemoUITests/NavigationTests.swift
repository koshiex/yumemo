import XCTest

final class NavigationTests: XCTestCase {
  func testEmptyFridgeAndCameraWithoutPermission() throws {
    continueAfterFailure = false
    let app = XCUIApplication()
    app.launch()
    func find(_ text: String) -> XCUIElement {
      let predicate = NSPredicate(format: "label CONTAINS %@", text)
      return app.descendants(matching: .any).matching(predicate).firstMatch
    }
    let scan = find("Сканировать покупки")
    try XCTSkipUnless(scan.waitForExistence(timeout: 10), "Needs an empty inventory")
    find("Холодильник").tap()
    XCTAssertTrue(find("Где храним").waitForExistence(timeout: 4))
    find("Открыть").tap()
    XCTAssertTrue(scan.waitForExistence(timeout: 4))
    scan.tap()
    let offline = find("Вводить без сети")
    if offline.waitForExistence(timeout: 3) { offline.tap() }
    XCTAssertTrue(find("Без сети").waitForExistence(timeout: 4))
    find("Без сети").tap()
    find("Искать по коду").tap()
    XCTAssertTrue(find("MarkZnak").waitForExistence(timeout: 4))
    find("MarkZnak").tap()
    offline.tap()
    XCTAssertTrue(find("Фото").waitForExistence(timeout: 4))
    find("Выйти").tap()
    XCTAssertTrue(scan.waitForExistence(timeout: 4))
  }
}
