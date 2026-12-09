import SwiftUI

/// The outcome row: five outcome buttons (Answered, No answer, Voicemail,
/// Callback, Skipped) plus an optional note field. Logging an outcome sets
/// the current item's status, records an undo row, then auto-advances to the
/// next pending contact — the same behaviour as the Android outcome bar.
///
/// Buttons use `TactileButtonStyle`: a quick scale-down on press and a spring
/// pulse when the outcome lands, so the dialing loop feels physical.
struct OutcomeControls: View {
    @EnvironmentObject var model: AppModel
    @State private var note: String = ""

    var body: some View {
        VStack(spacing: 12) {
            // Outcome buttons in a 3×2 grid.
            HStack(spacing: 10) {
                outcomeButton("Answered", .answered, "checkmark.circle.fill")
                outcomeButton("No answer", .noAnswer, "xmark.circle")
                outcomeButton("Voicemail", .voicemail, "record.circle")
            }
            HStack(spacing: 10) {
                outcomeButton("Callback", .callback, "arrow.uturn.left.circle")
                outcomeButton("Skipped", .skipped, "forward.end.alt")
            }

            // Optional note (attached to the logged outcome).
            TextField("Note (optional)", text: $note, axis: .vertical)
                .lineLimit(1...2)
                .textFieldStyle(.roundedBorder)
        }
        .padding(.horizontal, 4)
        .onAppear { note = model.currentItem?.note ?? "" }
    }

    private func outcomeButton(_ title: String,
                               _ status: QueueItem.Status,
                               _ symbol: String) -> some View {
        Button {
            model.logOutcome(status, note: note)
            note = ""
        } label: {
            VStack(spacing: 6) {
                Image(systemName: symbol)
                    .font(.title3)
                Text(title)
                    .font(.caption2)
                    .lineLimit(1)
            }
        }
        .buttonStyle(TactileButtonStyle(color: Theme.color(for: status)))
    }
}

// MARK: - Tactile button style

/// Scales down while pressed and gives a short spring pulse when the tap
/// releases (i.e. when the outcome is logged). Colours come from the theme so
/// each outcome keeps its identity in both appearances.
struct TactileButtonStyle: ButtonStyle {
    var color: Color

    func makeBody(configuration: Configuration) -> some View {
        TactileButtonBody(configuration: configuration, color: color)
    }

    private struct TactileButtonBody: View {
        let configuration: ButtonStyle.Configuration
        let color: Color
        @State private var pulse = false

        var body: some View {
            configuration.label
                .padding(.vertical, 10)
                .padding(.horizontal, 4)
                .frame(maxWidth: .infinity)
                .foregroundStyle(color)
                .background(
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .fill(pulse ? color.opacity(0.22) : Color(.secondarySystemBackground))
                )
                .overlay(
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .strokeBorder(color.opacity(configuration.isPressed ? 0.45 : 0.15),
                                      lineWidth: configuration.isPressed ? 1.5 : 1)
                )
                .scaleEffect(configuration.isPressed ? 0.88 : (pulse ? 1.05 : 1.0))
                .animation(
                    configuration.isPressed ? .easeOut(duration: 0.08) : Animation.tactileSpring,
                    value: configuration.isPressed
                )
                .animation(pulse ? Animation.standardEase : .easeInOut(duration: 0.3),
                           value: pulse)
                .onChange(of: configuration.isPressed) { _, pressed in
                    if !pressed {
                        // The button was released — the outcome just landed.
                        pulse = true
                        Task { @MainActor in
                            try? await Task.sleep(nanoseconds: 260_000_000)
                            pulse = false
                        }
                    }
                }
                .contentShape(Rectangle())
        }
    }
}
