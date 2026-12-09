import SwiftUI

/// Top-level navigation: a bottom `TabView` (Import · Call · Queue · Groups ·
/// History) per the HIG requirement for a multi-tab app, wrapped in a
/// `NavigationStack` for each tab. The whole UI uses semantic system colors
/// so it adapts to Light and Dark mode automatically.
struct RootView: View {
    @EnvironmentObject var model: AppModel
    @State private var tab: Tab = .call

    enum Tab: Hashable { case importTab, call, queue, groups, history }

    var body: some View {
        TabView(selection: $tab) {
            ImportView()
                .tabItem { Label("Import", systemImage: "square.and.arrow.down") }
                .tag(Tab.importTab)
            CallView()
                .tabItem { Label("Call", systemImage: "phone.fill") }
                .tag(Tab.call)
            QueueView()
                .tabItem { Label("Queue", systemImage: "list.bullet.clipboard") }
                .tag(Tab.queue)
            GroupsView()
                .tabItem { Label("Groups", systemImage: "person.2") }
                .tag(Tab.groups)
            HistoryView()
                .tabItem { Label("History", systemImage: "clock") }
                .tag(Tab.history)
        }
        .environmentObject(model)
        .tint(Theme.accent)
        .task {
            // Offer a resume after a cold start.
            if let pending = model.pendingResume {
                model.resume(pending)
            }
        }
    }
}

// A shared container so each tab keeps its own navigation state.
struct TabRoot<Content: View>: View {
    @ViewBuilder var content: () -> Content
    var body: some View {
        NavigationStack { content() }
    }
}

#Preview {
    RootView().environmentObject(AppModel())
}
