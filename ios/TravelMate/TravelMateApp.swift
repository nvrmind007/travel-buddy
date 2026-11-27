import SwiftUI

@main
struct TravelMateApp: App {
    @State private var store = ProfileStore()
    var body: some Scene {
        WindowGroup { RootView().environment(store) }
    }
}
