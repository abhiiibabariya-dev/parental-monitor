import Foundation
import CallKit

/// iOS SyncManager
///
/// IMPORTANT: iOS is heavily restricted compared to Android.
/// What works:
///   - CXCallObserver: Detects incoming/outgoing calls (no number access on iOS 13+)
///   - Notification Service Extension: Can intercept push notifications
///   - Screen Time API (FamilyControls): App usage, web filtering, time limits
///
/// What does NOT work on iOS:
///   - Reading SMS messages (not possible)
///   - Reading call log history (not possible)
///   - Reading WhatsApp/social media databases (not possible)
///   - Accessibility services like Android (not available)

class SyncManager {

    static let shared = SyncManager()

    private let callObserver = CXCallObserver()
    private var pendingNotifications: [[String: Any]] = []

    func startMonitoring() {
        // Monitor calls via CallKit
        callObserver.setDelegate(CallObserverDelegate.shared, queue: nil)

        // Start periodic sync
        scheduleBackgroundSync()
    }

    func syncAll(completion: @escaping (Bool) -> Void) {
        // Sync any pending call observations
        syncCallObservations { [weak self] in
            // Sync captured notifications
            self?.syncNotifications { success in
                completion(success)
            }
        }
    }

    private func syncCallObservations(completion: @escaping () -> Void) {
        let calls = CallObserverDelegate.shared.getPendingCalls()
        if calls.isEmpty { completion(); return }

        let body: [String: Any] = ["calls": calls]
        sendToServer(path: "/api/sync/calls", body: body) { success in
            if success {
                CallObserverDelegate.shared.clearPendingCalls()
            }
            completion()
        }
    }

    func addNotification(appName: String, title: String, content: String, sender: String) {
        let notification: [String: Any] = [
            "app_name": appName,
            "app_package": appName.lowercased(),
            "title": title,
            "content": content,
            "sender": sender,
            "timestamp": ISO8601DateFormatter().string(from: Date())
        ]
        pendingNotifications.append(notification)
    }

    private func syncNotifications(completion: @escaping (Bool) -> Void) {
        if pendingNotifications.isEmpty { completion(true); return }

        let body: [String: Any] = ["notifications": pendingNotifications]
        sendToServer(path: "/api/sync/notifications", body: body) { [weak self] success in
            if success { self?.pendingNotifications.removeAll() }
            completion(success)
        }
    }

    private func sendToServer(path: String, body: [String: Any], completion: @escaping (Bool) -> Void) {
        let defaults = UserDefaults.standard
        guard let serverUrl = defaults.string(forKey: "server_url"),
              let apiKey = defaults.string(forKey: "api_key"),
              let url = URL(string: serverUrl + path) else {
            completion(false)
            return
        }

        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.setValue(apiKey, forHTTPHeaderField: "X-API-Key")
        request.timeoutInterval = 15

        do {
            request.httpBody = try JSONSerialization.data(withJSONObject: body)
        } catch {
            completion(false)
            return
        }

        URLSession.shared.dataTask(with: request) { _, response, error in
            let httpResponse = response as? HTTPURLResponse
            completion(error == nil && httpResponse?.statusCode == 200)
        }.resume()
    }

    private func scheduleBackgroundSync() {
        // Background sync via BGTaskScheduler would go here
        // Requires registering BGTaskScheduler in Info.plist
        Timer.scheduledTimer(withTimeInterval: 300, repeats: true) { [weak self] _ in
            self?.syncAll { _ in }
        }
    }
}

// ─── Call Observer ───
class CallObserverDelegate: NSObject, CXCallObserverDelegate {

    static let shared = CallObserverDelegate()
    private var pendingCalls: [[String: Any]] = []

    func callObserver(_ callObserver: CXCallObserver, callChanged call: CXCall) {
        // iOS does NOT provide the phone number for privacy reasons (iOS 13+)
        // We can only detect that a call happened
        let callType: String
        if call.isOutgoing {
            callType = "outgoing"
        } else if !call.hasConnected && call.hasEnded {
            callType = "missed"
        } else {
            callType = "incoming"
        }

        let callData: [String: Any] = [
            "phone_number": "Unknown (iOS restricted)",
            "contact_name": "",
            "call_type": callType,
            "duration": 0,
            "timestamp": ISO8601DateFormatter().string(from: Date())
        ]
        pendingCalls.append(callData)
    }

    func getPendingCalls() -> [[String: Any]] { return pendingCalls }
    func clearPendingCalls() { pendingCalls.removeAll() }
}
