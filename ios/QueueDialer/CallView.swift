import SwiftUI

/// The primary dialing screen: shows the current contact, the big **Dial**
/// button (opens `tel://`), the session timer, and the outcome controls.
/// This is where most of `MainActivity`'s state machine lives, driven by
/// the `AppModel` phase.
struct CallView: View {
    @EnvironmentObject var model: AppModel

    var body: some View {
        TabRoot {
            Group {
                if model.queue.isEmpty {
                    emptyState
                } else if model.phase == .completed {
                    completedState
                } else {
                    dialScreen
                }
            }
            .navigationTitle("Call")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItemGroup(placement: .navigationBarTrailing) {
                    if !model.queue.isEmpty && model.phase != .completed {
                        Button {
                            model.startTimer()
                        } label: {
                            Image(systemName: model.isRunning ? "pause.circle" : "play.circle")
                        }
                        .accessibilityLabel(model.isRunning ? "Pause timer" : "Start timer")
                    }
                }
            }
        }
    }

    // MARK: - States

    private var emptyState: some View {
        ContentUnavailableView("No active queue",
                                systemImage: "dial.toggle",
                                description: Text("Import contacts, add numbers by hand, or apply a saved group, then start the call session."))
            .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private var completedState: some View {
        VStack(spacing: 16) {
            Image(systemName: "checkmark.seal.fill")
                .font(.system(size: 52))
                .foregroundStyle(Theme.success)
            Text("All calls logged")
                .font(.title2.bold())
            Text("\(model.queue.count) contacts · \(model.queue.filter { $0.isLogged }.count) logged")
                .foregroundStyle(.secondary)
            Button("Finish & save to history") { model.finishSession() }
                .themedPrimaryButton()
        }
        .padding()
    }

    private var dialScreen: some View {
        VStack(spacing: 20) {
            // Current contact.
            VStack(spacing: 6) {
                if let item = model.currentItem {
                    Text(item.name.isEmpty ? "Unknown" : item.name)
                        .font(.largeTitle.weight(.semibold))
                        .lineLimit(1)
                    Text(item.phone)
                        .font(.title3)
                        .foregroundStyle(.secondary)
                    Text(positionText)
                        .font(.caption)
                        .foregroundStyle(.tertiary)
                } else {
                    Text("No contacts remaining").font(.title3).foregroundStyle(.secondary)
                }
            }
            .frame(maxWidth: .infinity)
            .padding(.top, 24)

            // Timer.
            Text(model.isRunning ? Timecode(elapsed: model.elapsed).display : Timecode(elapsed: model.elapsed).display)
                .font(.system(.title, design: .rounded).monospacedDigit())
                .foregroundStyle(.secondary)

            Spacer()

            // Outcome section (only once there is a live item).
            if model.currentItem != nil {
                OutcomeControls()
            }

            Spacer()

            // The dial button.
            if model.currentItem != nil {
                Button {
                    model.dial()
                } label: {
                    Label("Dial", systemImage: "phone.fill")
                        .font(.title2.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 6)
                }
                .themedPrimaryButton()
                .padding(.horizontal)
            }
        }
        .padding(.bottom, 12)
    }

    private var positionText: String {
        "\(model.currentIndex + 1) of \(model.queue.count)"
    }
}

/// A formatted timer string: `mm:ss` under an hour, `h:mm:ss` after.
struct Timecode: Equatable {
    let elapsed: TimeInterval
    var display: String {
        let s = Int(elapsed)
        if s >= 3600 {
            return String(format: "%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
        }
        return String(format: "%02d:%02d", s / 60, s % 60)
    }
}
