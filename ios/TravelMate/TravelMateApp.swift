import SwiftUI

@main
struct TravelMateApp: App {
    @State private var store = ProfileStore()
    @State private var groups = GroupStore()
    var body: some Scene {
        WindowGroup { RootView().environment(store).environment(groups) }
    }
}
