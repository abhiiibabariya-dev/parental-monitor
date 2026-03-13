import UserNotifications

/// Notification Service Extension
///
/// This intercepts push notifications BEFORE they are displayed.
/// It can capture WhatsApp, Instagram, etc. message notifications.
///
/// SETUP: Create a "Notification Service Extension" target in Xcode
/// and add this file to that target (not the main app target).

class NotificationService: UNNotificationServiceExtension {

    override func didReceive(_ request: UNNotificationRequest, withContentHandler contentHandler: @escaping (UNNotificationContent) -> Void) {
        let content = request.content

        // Determine the source app from the notification
        let appName = determineAppName(from: content)

        if !appName.isEmpty {
            // Log the notification to the server
            SyncManager.shared.addNotification(
                appName: appName,
                title: content.title,
                content: content.body,
                sender: content.title
            )
        }

        // Pass through the notification unchanged
        contentHandler(content)
    }

    private func determineAppName(from content: UNNotificationContent) -> String {
        let category = content.categoryIdentifier.lowercased()
        let threadId = content.threadIdentifier.lowercased()

        // Try to identify the app from notification metadata
        if category.contains("whatsapp") || threadId.contains("whatsapp") {
            return "WhatsApp"
        } else if category.contains("instagram") || threadId.contains("instagram") {
            return "Instagram"
        } else if category.contains("messenger") || threadId.contains("messenger") {
            return "Messenger"
        } else if category.contains("telegram") || threadId.contains("telegram") {
            return "Telegram"
        } else if category.contains("snapchat") || threadId.contains("snapchat") {
            return "Snapchat"
        }

        return content.categoryIdentifier
    }

    override func serviceExtensionTimeWillExpire() {
        // Called just before the extension will be terminated by the system
    }
}
