import SwiftUI
import Shared

@main
struct MeridianoApp: App {
    var body: some Scene {
        WindowGroup {
            // Compose aplica los márgenes de las áreas seguras y del teclado.
            ComposeRoot().ignoresSafeArea()
        }
    }
}

private struct ComposeRoot: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ controller: UIViewController, context: Context) {}
}
