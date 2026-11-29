import UIKit
import UniformTypeIdentifiers

final class ShareViewController: UIViewController {
    static let limit = 100_000
    private static let appGroup = "group.com.ziaee.zabankhan"
    private static let documentExtensions = ["pdf", "epub", "txt", "md", "markdown"]
    private let message = UILabel()
    private let done = UIButton(type: .system)

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .systemBackground
        message.numberOfLines = 0
        message.textAlignment = .natural
        message.font = .preferredFont(forTextStyle: .body)
        message.adjustsFontForContentSizeCategory = true
        done.setTitle(NSLocalizedString("done", comment: "Finish sharing"), for: .normal)
        done.addTarget(self, action: #selector(finish), for: .touchUpInside)
        done.isEnabled = false
        let stack = UIStackView(arrangedSubviews: [message, done])
        stack.axis = .vertical
        stack.spacing = 24
        stack.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(stack)
        NSLayoutConstraint.activate([
            stack.leadingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.leadingAnchor, constant: 24),
            stack.trailingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.trailingAnchor, constant: -24),
            stack.centerYAnchor.constraint(equalTo: view.safeAreaLayoutGuide.centerYAnchor)
        ])
        let items = extensionContext?.inputItems as? [NSExtensionItem] ?? []
        let candidates = items.flatMap { item in
            (item.attachments ?? []).map { ($0, item.attributedContentText?.string) }
        }
        loadFirst(candidates[...])
    }

    private func loadFirst(_ candidates: ArraySlice<(NSItemProvider, String?)>) {
        guard let (provider, title) = candidates.first else {
            showResult(saved: false)
            return
        }
        let suggestedExtension = provider.suggestedName.map { ($0 as NSString).pathExtension.lowercased() }
        let documentType = [UTType.pdf, .epub].first {
            provider.hasItemConformingToTypeIdentifier($0.identifier)
        } ?? (["txt", "md", "markdown"].contains(suggestedExtension ?? "") ? .plainText : nil)
        if let documentType = documentType, provider.hasItemConformingToTypeIdentifier(documentType.identifier) {
            let suggestedName = provider.suggestedName
            provider.loadFileRepresentation(forTypeIdentifier: documentType.identifier) { [weak self] url, _ in
                // The provider can delete its temporary copy as soon as this callback returns.
                let saved = url.map {
                    Self.saveDocument($0, suggestedName: suggestedName, fallbackExtension: documentType.preferredFilenameExtension)
                } ?? false
                DispatchQueue.main.async {
                    if saved { self?.showResult(saved: true) }
                    else { self?.loadURLOrText(provider, title: title, remaining: candidates.dropFirst()) }
                }
            }
            return
        }
        loadURLOrText(provider, title: title, remaining: candidates.dropFirst())
    }

    private func loadURLOrText(_ provider: NSItemProvider, title: String?, remaining: ArraySlice<(NSItemProvider, String?)>) {
        // Prefer the URL representation when a provider offers both URL and text.
        let type = [UTType.fileURL, .url, .plainText].first {
            provider.hasItemConformingToTypeIdentifier($0.identifier)
        }?.identifier
        guard let type = type else {
            loadFirst(remaining)
            return
        }
        provider.loadItem(forTypeIdentifier: type, options: nil) { [weak self] value, error in
            if error == nil, let url = value as? URL, url.isFileURL {
                let saved = Self.saveDocument(url)
                DispatchQueue.main.async {
                    if saved { self?.showResult(saved: true) }
                    else { self?.loadFirst(remaining) }
                }
                return
            }
            DispatchQueue.main.async {
                guard let self = self else { return }
                var text: String?
                if error == nil {
                    if let url = value as? URL {
                        text = url.absoluteString
                    } else if let string = value as? String {
                        text = String(string.prefix(ShareViewController.limit))
                    } else if let attributed = value as? NSAttributedString {
                        text = String(attributed.string.prefix(ShareViewController.limit))
                    } else if let data = value as? Data {
                        // Decode only a bounded prefix; extensions have a small memory budget.
                        text = String(decoding: data.prefix(ShareViewController.limit * 4), as: UTF8.self)
                    }
                }
                guard var payload = text, !payload.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
                    self.loadFirst(remaining)
                    return
                }
                if type == UTType.url.identifier, let title = title,
                   !title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
                   title != payload {
                    payload += "\n" + title.prefix(1_000)
                }
                guard let defaults = UserDefaults(suiteName: Self.appGroup) else {
                    self.showResult(saved: false)
                    return
                }
                // Several shares before the app opens are kept together instead of overwriting each other.
                if let earlier = defaults.string(forKey: "pendingShare"), !earlier.isEmpty {
                    payload = String(earlier.prefix(ShareViewController.limit)) + "\n\n" + payload
                }
                defaults.set(String(payload.prefix(ShareViewController.limit)), forKey: "pendingShare")
                self.showResult(saved: true)
            }
        }
    }

    private static func saveDocument(_ source: URL, suggestedName: String? = nil, fallbackExtension: String? = nil) -> Bool {
        var name = suggestedName.map { ($0 as NSString).lastPathComponent } ?? source.lastPathComponent
        if !documentExtensions.contains((name as NSString).pathExtension.lowercased()) {
            guard let fallbackExtension = fallbackExtension else { return false }
            name += "." + fallbackExtension
        }
        let files = FileManager.default
        guard let group = files.containerURL(forSecurityApplicationGroupIdentifier: appGroup) else { return false }
        let inbox = group.appendingPathComponent("PendingDocuments", isDirectory: true)
        let id = UUID().uuidString
        let staging = group.appendingPathComponent(id, isDirectory: true)
        let scoped = source.startAccessingSecurityScopedResource()
        defer {
            if scoped { source.stopAccessingSecurityScopedResource() }
            try? files.removeItem(at: staging)
        }
        do {
            guard try source.resourceValues(forKeys: [.isRegularFileKey]).isRegularFile == true else { return false }
            try files.createDirectory(at: inbox, withIntermediateDirectories: true)
            try files.createDirectory(at: staging, withIntermediateDirectories: false)
            try files.copyItem(at: source, to: staging.appendingPathComponent(name))
            try files.moveItem(at: staging, to: inbox.appendingPathComponent(id, isDirectory: true))
            return true
        } catch {
            return false
        }
    }

    private func showResult(saved: Bool) {
        message.text = NSLocalizedString(saved ? "sent" : "error", comment: "Share result")
        done.isEnabled = true
    }

    @objc private func finish() {
        extensionContext?.completeRequest(returningItems: nil, completionHandler: nil)
    }
}
