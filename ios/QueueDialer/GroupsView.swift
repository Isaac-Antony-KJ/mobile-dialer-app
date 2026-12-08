import SwiftUI

/// Saved contact lists. A group is a snapshot of the queue (name + items)
/// that can be re-applied to start a fresh session, exactly like Android's
/// `GroupStore`. Saving is done from the toolbar on the active queue.
struct GroupsView: View {
    @EnvironmentObject var model: AppModel
    @State private var showSave = false
    @State private var newGroupName = ""
    @State private var applyGroup: SavedGroup?

    var body: some View {
        TabRoot {
            Group {
                if model.groups.isEmpty {
                    ContentUnavailableView("No saved groups",
                                           systemImage: "person.2",
                                           description: Text("Save the current queue as a group so you can start it again in one tap."))
                } else {
                    List {
                        Section {
                            ForEach(model.groups) { group in
                                groupRow(group)
                            }
                            .onDelete { model.deleteGroup(at: $0) }
                        }
                    }
                    .listStyle(.insetGrouped)
                }
            }
            .navigationTitle("Groups")
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button {
                        newGroupName = ""
                        showSave = true
                    } label: {
                        Image(systemName: "plus")
                    }
                    .disabled(model.queue.isEmpty)
                }
            }
            .alert("Save current queue as a group", isPresented: $showSave) {
                TextField("Group name", text: $newGroupName)
                Button("Save") {
                    model.saveCurrentQueueAsGroup(named: newGroupName)
                    newGroupName = ""
                }
                Button("Cancel", role: .cancel) { }
            }
            .sheet(item: $applyGroup) { group in
                ApplyGroupSheet(group: group)
            }
        }
    }

    private func groupRow(_ group: SavedGroup) -> some View {
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text(group.name)
                    .font(.body)
                Text("\(group.items.count) contact\(group.items.count == 1 ? "" : "s") · \(group.createdAt, style: .date)")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            Spacer()
            Button {
                applyGroup = group
            } label: {
                Image(systemName: "arrow.right.circle")
                    .font(.title3)
                    .foregroundStyle(.tint)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Use \(group.name)")
        }
    }
}

/// A confirmation sheet shown before overwriting the live queue with a group.
private struct ApplyGroupSheet: View {
    let group: SavedGroup
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            VStack(spacing: 16) {
                Text("Start a new session from “\(group.name)”?")
                    .font(.headline)
                    .multilineTextAlignment(.center)
                Text("\(group.items.count) contacts will load into the queue. The current live queue will be replaced.")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
            }
            .padding()
            .navigationTitle("Use group")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Use group") {
                        model.applyGroup(group)
                        dismiss()
                    }
                    .buttonStyle(.borderedProminent)
                }
            }
        }
        .presentationDetents([.medium])
    }
}
