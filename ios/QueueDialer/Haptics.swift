import UIKit

/// Subtle tactile feedback, driven by `UIImpactFeedbackGenerator` and friends.
/// Used on dialing, outcome logging and queue advance (per the HIG requirement).
enum Haptics {
    private static let impact = UIImpactFeedbackGenerator(style: .medium)
    private static let selector = UISelectionFeedbackGenerator()
    private static let notify = UINotificationFeedbackGenerator()

    /// Firing the phone / advancing the queue.
    static func dial() {
        impact.prepare()
        impact.impactOccurred()
    }

    /// Choosing / switching queue position.
    static func select() {
        selector.selectionChanged()
    }

    /// Logging an outcome (a "confirmed" thock).
    static func outcome() {
        notify.notificationOccurred(.success)
    }

    /// A problem (import failed, etc.).
    static func error() {
        notify.notificationOccurred(.error)
    }
}
