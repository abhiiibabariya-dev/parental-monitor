import UIKit
import UserNotifications
import CallKit

@main
class AppDelegate: UIResponder, UIApplicationDelegate {

    var window: UIWindow?

    func application(_ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {

        // Request notification permission to monitor push notifications
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { granted, _ in
            if granted {
                print("Notification access granted")
            }
        }

        // Setup CallKit observer for call detection
        setupCallObserver()

        // Setup background fetch
        UIApplication.shared.setMinimumBackgroundFetchInterval(300) // 5 minutes

        window = UIWindow(frame: UIScreen.main.bounds)
        window?.rootViewController = UINavigationController(rootViewController: SetupViewController())
        window?.makeKeyAndVisible()

        return true
    }

    private func setupCallObserver() {
        CallDirectoryManager.shared.getEnabledStatusForExtension(
            withIdentifier: "com.parentmonitor.calldirectory"
        ) { status, error in
            print("Call directory status: \(status.rawValue)")
        }
    }

    func application(_ application: UIApplication, performFetchWithCompletionHandler completionHandler: @escaping (UIBackgroundFetchResult) -> Void) {
        SyncManager.shared.syncAll { success in
            completionHandler(success ? .newData : .noData)
        }
    }
}
