import SwiftUI

/// The outcome row: five outcome buttons (Answered, No answer, Voicemail,
/// Callback, Skipped) plus an optional note field. Logging an outcome sets
/// the current item's status, records an undo row, then auto-advances to the
/// next pending contact — the same behaviour as the Android outcome bar.
struct OutcomeControls: View {
    @EnvironmentObject var model: AppModel
    @State private var note: String = ""

    var body: some View {
        VStack(spacing: 12) {
            // Outcome buttons in a 3×2 grid.
            HStack(spacing: 10) {
                outcomeButton("Answered", .answered, "checkmark.circle.fill", .green)
                outcomeButton("No answer", .noAnswer, "xmark.circle", .orange)
                outcomeButton("Voicemail", .voicemail, "record.circle", .purple)
            }
            HStack(spacing: 10) {
                outcomeButton("Callback", .callback, "arrow.uturn.left.circle", .blue)
                outcomeButton("Skipped", .skipped, "forward.end.alt", .secondary)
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
                              _ symbol: String,
                              _ tint: Color) -> some View {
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
            .frame(maxWidth: .infinity)
            .padding(.vertical, 10)
            .foregroundStyle(tint)
            .background(Color(.secondarySystemBackground), in: RoundedRectangle(cornerRadius: 10))
        }
        .buttonStyle(.plain)
    }
}
