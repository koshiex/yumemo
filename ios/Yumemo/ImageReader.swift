import CoreImage
import UIKit
import Vision
import YumemoKit
import ZXingCpp

struct Observations {
  var codes = [String]()
  var positions = [Float]()
  var texts = [String]()
  var centers = [Float]()
  var colors = [Int32]()

  func send(to sink: FrameSink) {
    let grid = KotlinIntArray(size: Int32(colors.count))
    for (index, color) in colors.enumerated() { grid.set(index: Int32(index), value: color) }
    sink.accept(
      grid: grid, codes: codes, positions: positions.map { KotlinFloat(value: $0) },
      texts: texts, centers: centers.map { KotlinFloat(value: $0) })
  }
}

final class ImageReader {
  private let decoder: ZXIBarcodeReader = {
    let options = ZXIReaderOptions()
    options.formats = [NSNumber(value: ZXIFormat.DATA_MATRIX.rawValue)]
    options.tryHarder = true
    options.tryRotate = true
    options.tryInvert = true
    return ZXIBarcodeReader(options: options)
  }()
  private let ci = CIContext(options: [.cacheIntermediates: false])

  func read(_ image: CGImage, mode: String, still: Bool) -> Observations {
    var result = Observations()
    if mode == "Scan" || mode == "Inspect" {
      result = barcodes(image)
      if still && result.codes.isEmpty {
        for scale in [0.36, 0.25, 0.3, 0.5, 0.75] {
          let scaled = CIImage(cgImage: image).applyingFilter(
            "CILanczosScaleTransform",
            parameters: [kCIInputScaleKey: scale, kCIInputAspectRatioKey: 1])
          for radius in [0.0, 0.9] {
            let blurred = scaled.applyingFilter(
              "CIGaussianBlur", parameters: [kCIInputRadiusKey: radius])
            guard let small = ci.createCGImage(blurred, from: scaled.extent) else { continue }
            result = barcodes(small)
            if !result.codes.isEmpty { break }
          }
          if !result.codes.isEmpty { break }
        }
      }
    }
    let readLabel = mode == "Label" || (mode == "Scan" && still && result.codes.count == 1)
    if mode == "Inspect" || readLabel {
      let request = VNRecognizeTextRequest()
      request.recognitionLevel = .accurate
      request.recognitionLanguages = ["ru-RU", "en-US"]
      request.usesLanguageCorrection = false
      try? VNImageRequestHandler(cgImage: image).perform([request])
      for row in request.results ?? [] {
        guard let line = row.topCandidates(1).first, line.confidence >= 0.5 else { continue }
        result.texts.append(line.string)
        result.centers += [Float(row.boundingBox.midX), Float(1 - row.boundingBox.midY)]
      }
    }
    if readLabel && still {
      for candidate in dotPrint(image) {
        result.texts.append(candidate)
        result.centers += [0.5, 0.5]
      }
    }
    if mode != "Scan" || !result.codes.isEmpty { result.colors = signature(image) }
    return result
  }

  private func barcodes(_ image: CGImage) -> Observations {
    if let symbols = try? decoder.read(image), !symbols.isEmpty {
      var data = Observations()
      for symbol in symbols {
        guard let code = String(data: symbol.bytes, encoding: .utf8) else { continue }
        data.codes.append(code)
        let p = symbol.position
        data.positions.append(Float(p.topLeft.x + p.bottomRight.x) * 0.5 / Float(image.width))
        data.positions.append(Float(p.topLeft.y + p.bottomRight.y) * 0.5 / Float(image.height))
      }
      return data
    }
    let request = VNDetectBarcodesRequest()
    request.symbologies = [.dataMatrix]
    try? VNImageRequestHandler(cgImage: image).perform([request])
    var result = Observations()
    for row in request.results ?? [] {
      guard let code = row.payloadStringValue else { continue }
      result.codes.append(code)
      result.positions += [Float(row.boundingBox.midX), Float(1 - row.boundingBox.midY)]
    }
    return result
  }

  private func dotPrint(_ image: CGImage) -> [String] {
    let width = image.width
    let height = image.height
    guard width * height <= 14_000_000 else { return [] }
    var rgba = [UInt8](repeating: 0, count: width * height * 4)
    rgba.withUnsafeMutableBytes { buffer in
      let canvas = CGContext(
        data: buffer.baseAddress, width: width, height: height, bitsPerComponent: 8,
        bytesPerRow: width * 4, space: CGColorSpaceCreateDeviceRGB(),
        bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)
      canvas?.draw(image, in: CGRect(x: 0, y: 0, width: width, height: height))
    }
    var light = Data(count: width * height)
    for i in light.indices { light[i] = max(rgba[i * 4], rgba[i * 4 + 1], rgba[i * 4 + 2]) }
    return IosEntryKt.printedDates(light: light, width: Int32(width), height: Int32(height))
  }

  private func signature(_ image: CGImage) -> [Int32] {
    var rgba = [UInt8](repeating: 0, count: 72 * 72 * 4)
    rgba.withUnsafeMutableBytes { buffer in
      let context = CGContext(
        data: buffer.baseAddress, width: 72, height: 72, bitsPerComponent: 8, bytesPerRow: 288,
        space: CGColorSpaceCreateDeviceRGB(),
        bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)
      context?.draw(image, in: CGRect(x: 0, y: 0, width: 72, height: 72))
    }
    return stride(from: 0, to: rgba.count, by: 4).map { i -> Int32 in
      let r = Int32(rgba[i]) << 16
      let g = Int32(rgba[i + 1]) << 8
      return r | g | Int32(rgba[i + 2])
    }
  }
}
