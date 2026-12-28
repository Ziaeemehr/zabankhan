import SwiftUI
import ComposeApp

@main
struct iOSApp: App {
    @Environment(\.scenePhase) private var scenePhase
    init() {
        DriveAuthorization.shared.install()
        KeyboardPaste.install()
    }
    var body: some Scene {
        WindowGroup {
            ContentView().ignoresSafeArea()
                .onOpenURL { url in
                    guard url.isFileURL else { return }
                    DispatchQueue.global(qos: .userInitiated).async {
                        let path = Self.stageDocument(url)
                        DispatchQueue.main.async {
                            MainViewControllerKt.importStagedDocument(path: path)
                        }
                    }
                }
                .onChange(of: scenePhase) { phase in
                    IosBackupLifecycle.shared.onScenePhaseChanged(active: phase == .active, backgrounded: phase == .background)
                }
        }
    }

    private static func stageDocument(_ url: URL) -> String? {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }

        let files = FileManager.default
        let folder = files.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        let target = folder.appendingPathComponent(url.lastPathComponent)
        do {
            try files.createDirectory(at: folder, withIntermediateDirectories: false)
            var coordinationError: NSError?
            var copyError: Error?
            NSFileCoordinator().coordinate(readingItemAt: url, options: [], error: &coordinationError) { source in
                do {
                    guard try source.resourceValues(forKeys: [.isRegularFileKey]).isRegularFile == true else { return }
                    try files.copyItem(at: source, to: target)
                }
                catch { copyError = error }
            }
            if let error = coordinationError { throw error }
            if let error = copyError { throw error }
            guard files.fileExists(atPath: target.path) else {
                try files.removeItem(at: folder)
                return nil
            }
            return target.path
        } catch {
            try? files.removeItem(at: folder)
            return nil
        }
    }
}
