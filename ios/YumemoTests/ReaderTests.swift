import XCTest
import YumemoKit

@testable import Yumemo

final class ReaderTests: XCTestCase {
  func testTwoPrintedDates() throws {
    let format = UIGraphicsImageRendererFormat()
    format.scale = 1
    let image = UIGraphicsImageRenderer(size: CGSize(width: 1200, height: 500), format: format)
      .image { context in
        UIColor.white.setFill()
        context.fill(CGRect(x: 0, y: 0, width: 1200, height: 500))
        for (i, text) in ["13.12.2026", "16.01.2027"].enumerated() {
          (text as NSString).draw(
            at: CGPoint(x: 150, y: 80 + 170 * i),
            withAttributes: [.font: UIFont.systemFont(ofSize: 90), .foregroundColor: UIColor.black])
        }
      }
    let labels = ImageReader().read(try XCTUnwrap(image.cgImage), mode: "Label", still: true).texts
    XCTAssertTrue(labels.contains("13.12.2026"))
    XCTAssertTrue(labels.contains("16.01.2027"))
  }
  func testOriginalImages() throws {
    let root = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0]
      .appendingPathComponent("fixtures")
    try XCTSkipUnless(FileManager.default.fileExists(atPath: root.path))
    let reader = ImageReader()
    var ids = Set<String>()
    for index in 0..<4 {
      let image = try XCTUnwrap(
        UIImage(contentsOfFile: root.appendingPathComponent("\(index).jpg").path)?.cgImage)
      let frame = reader.read(image, mode: "Scan", still: true)
      XCTAssertEqual(frame.codes.count, 1, "Photo \(index)")
      ids.formUnion(frame.codes.compactMap { IosEntryKt.scannedId(raw: $0) })
      let datesFound = IosEntryKt.labelSuggestions(lines: frame.texts)
      XCTAssertEqual(
        datesFound, index < 2 ? [["2027-04-13"], ["2027-01-16"]][index] : [], "Photo \(index)")
      if index < 2 {
        let expected = ["13.04.27", "16.01.27"][index]
        let dates = frame.texts
        XCTAssertTrue(dates.contains(expected), "Missing printed date in image \(index)")
      }
    }
    XCTAssertEqual(ids.count, 4)
  }
}
