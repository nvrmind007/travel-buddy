import SwiftUI

struct RootView: View {
    var decoy = false
    var body: some View {
        TabView {
            HomeView().tabItem { Label("Home", systemImage: "house") }
            Placeholder(title: "Translate").tabItem { Label("Translate", systemImage: "character.bubble") }
            Placeholder(title: "Trip").tabItem { Label("Trip", systemImage: "map") }
            Placeholder(title: "AI").tabItem { Label("AI", systemImage: "sparkles") }
            MoreView(decoy: decoy).tabItem { Label("More", systemImage: "ellipsis") }
        }
    }
}

/// A tab that is not built yet. Says so plainly.
struct Placeholder: View {
    let title: String
    var body: some View {
        NavigationStack {
            ContentUnavailableView("\(title) is not built on iPhone yet", systemImage: "hammer", description: Text("It exists in the Android app and is coming in a later stage."))
                .navigationTitle(title)
        }
    }
}

struct MoreView: View {
    var decoy = false
    var body: some View {
        NavigationStack {
            List {
                Section("Money") {
                    NavigationLink("Expenses") { ExpensesView() }
                    NavigationLink("Currency") { CurrencyView() }
                    NavigationLink("Daily allowance") { AllowanceView() }
                }
                Section("Trip") {
                    NavigationLink("Time") { TimeView() }
                    NavigationLink("Packing") { PackingView() }
                    NavigationLink("Plan") { PlanView() }
                }
                Section("Safety") {
                    NavigationLink("SOS and check-in") { SosView() }
                    NavigationLink("Medical card") { MedicalCardView() }
                }
                Section("Safe") {
                    NavigationLink("Documents") { DocumentsView() }
                }
                if !decoy {
                    Section("Travelling together") {
                        NavigationLink("My details") { MyDetailsView() }
                        NavigationLink("Group") { GroupListView() }
                    }
                    Section("Backup and security") {
                        NavigationLink("Backup and PIN lock") { SecurityView() }
                    }
                }
            }.navigationTitle("More")
        }
    }
}
