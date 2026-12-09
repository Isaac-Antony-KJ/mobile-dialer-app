import SwiftUI

/// Central theme system — "Signal" accent with full Light/Dark support.
/// Every color is semantic so nothing breaks in either appearance mode.
enum Theme {
    // MARK: - Accent (Signal teal)

    static let accent = Color("SignalAccent")

    // MARK: - Semantic surfaces (adapt automatically)

    static let background = Color(uiColor: .systemBackground)
    static let secondaryBackground = Color(uiColor: .secondarySystemBackground)
    static let tertiaryBackground = Color(uiColor: .tertiarySystemBackground)

    static let groupedBackground = Color(uiColor: .systemGroupedBackground)
    static let secondaryGroupedBackground = Color(uiColor: .secondarySystemGroupedBackground)
    static let tertiaryGroupedBackground = Color(uiColor: .tertiarySystemGroupedBackground)

    // MARK: - Semantic text

    static let label = Color(uiColor: .label)
    static let secondaryLabel = Color(uiColor: .secondaryLabel)
    static let tertiaryLabel = Color(uiColor: .tertiaryLabel)
    static let placeholderText = Color(uiColor: .placeholderText)

    // MARK: - Separators & borders

    static let separator = Color(uiColor: .separator)
    static let opaqueSeparator = Color(uiColor: .opaqueSeparator)

    // MARK: - Status / feedback (adapt via asset catalog)

    static let success = Color("SignalSuccess")
    static let warning = Color("SignalWarning")
    static let error = Color("SignalError")
    static let info = Color("SignalInfo")

    // MARK: - Button helpers

    /// Standard prominent button tint (uses accent).
    static var primaryButton: Color { accent }
    /// Destructive button tint.
    static var destructiveButton: Color { error }
    /// Subtle button tint.
    static var subtleButton: Color { secondaryLabel }

    // MARK: - Outcome-specific colors (match QueueItem.Status)

    static func color(for status: QueueItem.Status) -> Color {
        switch status {
        case .pending:   return secondaryLabel
        case .answered:  return success
        case .noAnswer:  return warning
        case .voicemail: return Color("SignalVoicemail")
        case .callback:  return info
        case .skipped:   return secondaryLabel
        }
    }
}

// MARK: - View extensions for ergonomic theming

extension View {
    /// Applies the app's standard inset grouped list style with theme background.
    func themedList() -> some View {
        self
            .listStyle(.insetGrouped)
            .scrollContentBackground(.hidden)
            .background(Theme.groupedBackground)
    }

    /// Standard card background with subtle stroke.
    func themedCard() -> some View {
        self
            .background(Theme.secondaryGroupedBackground)
            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .stroke(Theme.separator.opacity(0.3), lineWidth: 0.5)
            )
    }

    /// Primary button style (prominent, accent-tinted).
    func themedPrimaryButton() -> some View {
        self
            .buttonStyle(.borderedProminent)
            .tint(Theme.accent)
            .controlSize(.large)
    }

    /// Destructive button style.
    func themedDestructiveButton() -> some View {
        self
            .buttonStyle(.borderedProminent)
            .tint(Theme.error)
            .controlSize(.large)
    }

    /// Subtle secondary button style.
    func themedSecondaryButton() -> some View {
        self
            .buttonStyle(.bordered)
            .tint(Theme.accent)
    }
}

// MARK: - Animation presets

extension Animation {
    /// Quick spring for tactile feedback (scale / pop).
    static let tactileSpring = Animation.spring(response: 0.22, dampingFraction: 0.7, blendDuration: 0)
    /// Gentle spring for state transitions.
    static let gentleSpring = Animation.spring(response: 0.35, dampingFraction: 0.85, blendDuration: 0)
    /// Standard ease for most UI changes.
    static let standardEase = Animation.easeInOut(duration: 0.2)
}