import AVFoundation
import PhotosUI
import UIKit
import YumemoKit

final class Cameras: CameraFactory {
  func build(sink: FrameSink, mode: String) -> UIViewController {
    CameraScreen(sink: sink, mode: mode)
  }
  func update(controller: UIViewController, torch: Bool, frozen: Bool) {
    (controller as? CameraScreen)?.update(torch: torch, frozen: frozen)
  }
  func stop(controller: UIViewController) { (controller as? CameraScreen)?.stop() }
}

final class CameraScreen: UIViewController, AVCaptureVideoDataOutputSampleBufferDelegate,
  AVCapturePhotoCaptureDelegate, PHPickerViewControllerDelegate
{
  private let mode: String
  private let sink: FrameSink
  private let reader = ImageReader()
  private let queue = DispatchQueue(label: "yumemo.frames", qos: .userInitiated)
  private let session = AVCaptureSession()
  private let context = CIContext()
  private lazy var preview = AVCaptureVideoPreviewLayer(session: session)
  private let still = UIImageView()
  private let cameraPhoto = AVCapturePhotoOutput()
  private let shutter = UIButton(type: .system)
  private var processing = false
  private let permission = UIButton(type: .system)
  private let photos = UIButton(type: .system)
  private let resume = UIButton(type: .system)
  private var camera: AVCaptureDevice?
  private var stopped = false
  private var frozen = false
  private var light = false
  private var last = CACurrentMediaTime()

  init(sink: FrameSink, mode: String) {
    self.sink = sink
    self.mode = mode
    super.init(nibName: nil, bundle: nil)
  }
  required init?(coder: NSCoder) { nil }

  override func viewDidLoad() {
    super.viewDidLoad()
    view.backgroundColor = .black
    preview.videoGravity = .resizeAspectFill
    view.layer.addSublayer(preview)
    still.contentMode = .scaleToFill
    view.addSubview(still)
    for button in [permission, photos, resume, shutter] {
      button.configuration = .filled()
      button.configuration?.baseBackgroundColor = .white
      button.configuration?.baseForegroundColor = .black
      view.addSubview(button)
    }
    permission.setTitle(mode == "Scan" ? "Разрешить чтение кода" : "Разрешить камеру", for: .normal)
    permission.addTarget(self, action: #selector(start), for: .touchUpInside)
    photos.setTitle("Фото", for: .normal)
    photos.addTarget(self, action: #selector(pick), for: .touchUpInside)
    resume.setTitle("К камере", for: .normal)
    resume.addTarget(self, action: #selector(start), for: .touchUpInside)
    resume.isHidden = true
    shutter.setTitle("Снять", for: .normal)
    shutter.addTarget(self, action: #selector(capture), for: .touchUpInside)
    shutter.isHidden = true
    if AVCaptureDevice.authorizationStatus(for: .video) == .authorized {
      start()
    } else if AVCaptureDevice.authorizationStatus(for: .video) == .denied {
      permission.setTitle("Открыть настройки", for: .normal)
    }
  }
  override func viewDidLayoutSubviews() {
    super.viewDidLayoutSubviews()
    preview.frame = view.bounds
    still.frame = view.bounds
    permission.frame = CGRect(
      x: 20, y: view.bounds.midY - 28, width: view.bounds.width - 40, height: 56)
    photos.frame = CGRect(x: 10, y: view.bounds.height - 54, width: 78, height: 44)
    shutter.frame = CGRect(
      x: view.bounds.width - 106, y: view.bounds.height - 54, width: 96, height: 44)
    resume.frame = CGRect(x: 100, y: view.bounds.height - 54, width: 130, height: 44)
  }
  @objc private func start() {
    still.image = nil
    resume.isHidden = true
    if mode == "Inspect" || mode == "Learn" {
      sink.accept(grid: KotlinIntArray(size: 0), codes: [], positions: [], texts: [], centers: [])
    }
    switch AVCaptureDevice.authorizationStatus(for: .video) {
    case .notDetermined:
      AVCaptureDevice.requestAccess(for: .video) { ok in
        DispatchQueue.main.async {
          if ok {
            self.start()
          } else {
            self.permission.setTitle("Открыть настройки", for: .normal)
          }
        }
      }
    case .authorized:
      permission.isHidden = true
      queue.async { self.configure() }
    default:
      if let url = URL(string: UIApplication.openSettingsURLString) {
        UIApplication.shared.open(url)
      }
    }
  }
  private func configure() {
    if session.inputs.isEmpty {
      guard let device = AVCaptureDevice.default(for: .video),
        let input = try? AVCaptureDeviceInput(device: device), session.canAddInput(input)
      else {
        DispatchQueue.main.async {
          self.permission.isHidden = false
          self.permission.setTitle("Нет камеры · выберите фото", for: .normal)
        }
        return
      }
      session.sessionPreset = session.canSetSessionPreset(.photo) ? .photo : .high
      camera = device
      session.addInput(input)
      let output = AVCaptureVideoDataOutput()
      output.alwaysDiscardsLateVideoFrames = true
      output.setSampleBufferDelegate(self, queue: queue)
      guard session.canAddOutput(output) else { return }
      session.addOutput(output)
      if session.canAddOutput(cameraPhoto) { session.addOutput(cameraPhoto) }
      if let connection = output.connection(with: .video),
        connection.isVideoRotationAngleSupported(90)
      {
        connection.videoRotationAngle = 90
      }
    }
    if !session.isRunning { session.startRunning() }
    let available = cameraPhoto.connection(with: .video) != nil
    DispatchQueue.main.async { self.shutter.isHidden = !available || self.still.image != nil }
  }
  func stop() {
    stopped = true
    queue.async { self.session.stopRunning() }
  }
  func update(torch: Bool, frozen: Bool) {
    if self.frozen && !frozen && mode == "Label" {
      if AVCaptureDevice.authorizationStatus(for: .video) == .authorized {
        start()
      } else {
        still.image = nil
        resume.isHidden = true
        permission.isHidden = false
      }
    }
    self.frozen = frozen
    photos.isEnabled = !frozen && !processing
    resume.isEnabled = !frozen
    guard light != torch else { return }
    light = torch
    queue.async {
      guard let camera = self.camera, camera.hasTorch else { return }
      do {
        try camera.lockForConfiguration()
        defer { camera.unlockForConfiguration() }
        camera.torchMode = torch ? .on : .off
      } catch { return }
    }
  }
  func captureOutput(
    _ output: AVCaptureOutput, didOutput sample: CMSampleBuffer,
    from connection: AVCaptureConnection
  ) {
    guard CACurrentMediaTime() - last > 0.15, let buffer = CMSampleBufferGetImageBuffer(sample)
    else { return }
    last = CACurrentMediaTime()
    let original = CIImage(cvPixelBuffer: buffer)
    let scale = min(1, 1280 / max(original.extent.width, original.extent.height))
    let ci = original.transformed(by: CGAffineTransform(scaleX: scale, y: scale))
    guard let image = context.createCGImage(ci, from: ci.extent) else { return }
    let data = reader.read(image, mode: mode, still: false)
    DispatchQueue.main.async {
      guard !self.stopped, !self.processing, !self.frozen, self.still.image == nil else { return }
      data.send(to: self.sink)
      if self.mode == "Label" && !IosEntryKt.labelSuggestions(lines: data.texts).isEmpty {
        self.still.image = UIImage(cgImage: image)
        self.shutter.isHidden = true
      }
    }
  }
  @objc private func pick() {
    var configuration = PHPickerConfiguration()
    configuration.filter = .images
    let picker = PHPickerViewController(configuration: configuration)
    picker.delegate = self
    present(picker, animated: true)
  }
  @objc private func capture() {
    guard !processing, !stopped else { return }
    setProcessing(true)
    queue.async {
      if let connection = self.cameraPhoto.connection(with: .video),
        connection.isVideoRotationAngleSupported(90)
      {
        connection.videoRotationAngle = 90
      }
      self.cameraPhoto.capturePhoto(with: AVCapturePhotoSettings(), delegate: self)
    }
  }

  func photoOutput(
    _ output: AVCapturePhotoOutput, didFinishProcessingPhoto photo: AVCapturePhoto, error: Error?
  ) {
    let data = photo.fileDataRepresentation()
    process(data.flatMap { UIImage(data: $0) })
  }

  private func setProcessing(_ busy: Bool) {
    processing = busy
    photos.isEnabled = !busy && !frozen
    shutter.isEnabled = !busy
    shutter.setTitle(busy ? "Читаю…" : "Снять", for: .normal)
  }

  func picker(_ picker: PHPickerViewController, didFinishPicking results: [PHPickerResult]) {
    picker.dismiss(animated: true)
    guard let provider = results.first?.itemProvider else { return }
    setProcessing(true)
    provider.loadObject(ofClass: UIImage.self) { [weak self] object, _ in
      self?.process(object as? UIImage)
    }
  }

  private func process(_ photo: UIImage?) {
    queue.async {
      defer { DispatchQueue.main.async { self.setProcessing(false) } }
      guard let photo else { return }
      let scale = min(photo.scale, 3200 / max(photo.size.width, photo.size.height))
      let format = UIGraphicsImageRendererFormat()
      format.scale = 1
      format.preferredRange = .standard
      let size = CGSize(width: photo.size.width * scale, height: photo.size.height * scale)
      let image = UIGraphicsImageRenderer(size: size, format: format).image { _ in
        photo.draw(in: CGRect(origin: .zero, size: size))
      }
      guard let cg = image.cgImage else { return }
      let data = self.reader.read(cg, mode: self.mode, still: true)
      self.session.stopRunning()
      DispatchQueue.main.async {
        guard !self.stopped else { return }
        self.permission.isHidden = true
        self.resume.isHidden = false
        self.shutter.isHidden = true
        self.still.image = image
        data.send(to: self.sink)
      }
    }
  }
}
