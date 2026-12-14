import UIKit
import UserNotifications
import YumemoKit

final class PhoneSystem: SystemBridge {
  private let center = UNUserNotificationCenter.current()
  private var allowed = false
  var route: String?

  func consumeRoute() -> String? {
    defer { route = nil }
    return route
  }
  func settings() {
    if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
  }
  func refresh() {
    center.getNotificationSettings { settings in
      DispatchQueue.main.async {
        self.allowed = [.authorized, .provisional].contains(settings.authorizationStatus)
      }
    }
  }
  func notificationsAllowed() -> Bool { allowed }
  func requestNotifications() {
    center.requestAuthorization(options: [.alert, .sound]) { _, _ in self.refresh() }
  }
  func schedule(alerts: [Alert]) {
    center.removeAllPendingNotificationRequests()
    guard allowed else { return }
    // UNUserNotificationCenter keeps at most 64 pending requests. Refill on every foreground entry.
    for (index, alert) in alerts.prefix(64).enumerated() {
      let values = alert.at.split { "-T:".contains($0) }.compactMap { Int($0) }
      guard values.count >= 5 else { continue }
      var date = DateComponents()
      date.year = values[0]
      date.month = values[1]
      date.day = values[2]
      date.hour = values[3]
      date.minute = values[4]
      let content = UNMutableNotificationContent()
      content.title = "Yumemo · \(alert.title)"
      content.body = alert.body
      content.sound = .default
      content.userInfo = ["packages": alert.route]
      let trigger = UNCalendarNotificationTrigger(dateMatching: date, repeats: false)
      center.add(
        UNNotificationRequest(identifier: "yumemo.\(index)", content: content, trigger: trigger))
    }
  }
}
