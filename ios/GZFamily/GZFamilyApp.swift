import SwiftUI

@main
struct GZFamilyApp: App {
    @StateObject private var store = FamilyStore()
    var body: some Scene {
        WindowGroup {
            RootView().environmentObject(store)
                .preferredColorScheme(store.isLight ? .light : .dark)
        }
    }
}
