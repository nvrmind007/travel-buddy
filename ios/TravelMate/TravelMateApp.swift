import SwiftUI

@main
struct TravelMateApp: App {
    @State private var store = ProfileStore()
    @State private var groups = GroupStore()
    @State private var expenses = ExpenseStore()
    @State private var rates = RateStore()
    var body: some Scene {
        WindowGroup { RootView().environment(store).environment(groups).environment(expenses).environment(rates) }
    }
}
