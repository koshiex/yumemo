import UIKit
import UserNotifications
import YumemoKit

@main
final class AppDelegate: UIResponder, UIApplicationDelegate, UNUserNotificationCenterDelegate {
  let system = PhoneSystem()

  func application(
    _ application: UIApplication,
    didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey: Any]?
  ) -> Bool {
    let center = UNUserNotificationCenter.current()
    center.delegate = self
    system.refresh()
    return true
  }

  func application(
    _ application: UIApplication, configurationForConnecting session: UISceneSession,
    options: UIScene.ConnectionOptions
  ) -> UISceneConfiguration {
    let configuration = UISceneConfiguration(name: nil, sessionRole: session.role)
    configuration.delegateClass = SceneDelegate.self
    return configuration
  }

  func userNotificationCenter(
    _ center: UNUserNotificationCenter, willPresent notification: UNNotification,
    withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
  ) {
    completionHandler([.banner, .sound])
  }
  func userNotificationCenter(
    _ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse,
    withCompletionHandler completionHandler: @escaping () -> Void
  ) {
    let link = response.notification.request.content.userInfo["packages"] as? String
    DispatchQueue.main.async {
      self.system.route = link
      completionHandler()
    }
  }
}

final class SceneDelegate: UIResponder, UIWindowSceneDelegate {
  var window: UIWindow?
  private var system: PhoneSystem? { (UIApplication.shared.delegate as? AppDelegate)?.system }
  func sceneDidBecomeActive(_ scene: UIScene) { system?.refresh() }
  func scene(
    _ scene: UIScene, willConnectTo session: UISceneSession, options: UIScene.ConnectionOptions
  ) {
    guard let windowScene = scene as? UIWindowScene, let system else { return }
    if let response = options.notificationResponse {
      system.route = response.notification.request.content.userInfo["packages"] as? String
    }
    do {
      var folder = try FileManager.default.url(
        for: .applicationSupportDirectory, in: .userDomainMask, appropriateFor: nil, create: true)
      var values = URLResourceValues()
      values.isExcludedFromBackup = true
      try folder.setResourceValues(values)
      let window = UIWindow(windowScene: windowScene)
      window.rootViewController = IosEntryKt.mainController(
        directory: folder.path, system: system, camera: Cameras())
      window.makeKeyAndVisible()
      self.window = window
    } catch {
      let window = UIWindow(windowScene: windowScene)
      let fallback = UIViewController()
      window.rootViewController = fallback
      window.makeKeyAndVisible()
      self.window = window
      fallback.present(
        UIAlertController(
          title: "Не удалось открыть хранилище",
          message: "Проверьте свободное место на телефоне и откройте Yumemo снова.",
          preferredStyle: .alert), animated: false)
    }
  }
}
