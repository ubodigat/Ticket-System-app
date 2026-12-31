import SwiftUI
import TicketSystemShared

@main
struct TicketSystemApp: App {
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            ContentView()
                .ignoresSafeArea(.all)
                // Datenschutz: Im App-Umschalter keine Ticketinhalte zeigen (MASVS-PLATFORM).
                .overlay {
                    if scenePhase != .active {
                        Rectangle().fill(.regularMaterial).ignoresSafeArea()
                    }
                }
        }
    }
}

/** Bindet die gemeinsame Compose-Oberflaeche (Kotlin) als UIViewController ein. */
struct ContentView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
