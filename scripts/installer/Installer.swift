// Small Mac window around scripts/install.sh. All install logic stays in the script.
import SwiftUI

enum Device: String, CaseIterable, Identifiable {
    case android, ipad
    var id: String { rawValue }
    var title: String { self == .android ? "گوشی" : "آیپد" }
    var icon: String { self == .android ? "iphone" : "ipad" }
}

enum Build: String, CaseIterable, Identifiable {
    case latest, release, debug
    var id: String { rawValue }
    var title: String {
        switch self {
        case .latest: "آخرین نسخهٔ گیت‌هاب"
        case .release: "رلیز از کد فعلی"
        case .debug: "دیباگ از کد فعلی"
        }
    }
    var note: String {
        switch self {
        case .latest: "فقط دانلود و نصب، بدون ساختن"
        case .release: "اول ساخته می‌شود، بعد نصب"
        case .debug: "ساخته می‌شود، به‌صورت برنامهٔ جدا با دادهٔ جدا"
        }
    }
    var icon: String {
        switch self {
        case .latest: "arrow.down.circle"
        case .release: "hammer"
        case .debug: "ladybug"
        }
    }
}

enum Outcome: Equatable {
    case idle, running, done, stopped, failed(String), profileExpired
}

/// Plain Persian reason for a failed run, from the script's output.
func failure(from log: String) -> Outcome {
    if log.contains("No valid profile for") { return .profileExpired }
    let reasons = [
        ("Cannot connect to the phone", "گوشی پیدا نشد. روی گوشی Wireless debugging را روشن کن، یا آدرسش را در کادر بالا بنویس."),
        ("A connection to this device could not be established", "اتصال به آیپد برقرار نشد. قفل آیپد را باز کن یا کابل را وصل کن و دوباره بزن."),
        ("INSTALL_FAILED_VERSION_DOWNGRADE", "نسخهٔ روی گوشی جدیدتر از این نسخه است."),
        ("INSTALL_FAILED_UPDATE_INCOMPATIBLE", "امضای نسخهٔ روی گوشی فرق دارد. برنامه را پاک نکن، چون داده‌ها هم پاک می‌شوند."),
        ("file yet.", "فایل این دستگاه هنوز به آخرین انتشار گیت‌هاب اضافه نشده. کمی بعد دوباره امتحان کن."),
        ("error connecting to", "به گیت‌هاب وصل نشد. اینترنت را بررسی کن."),
        ("gh auth login", "ورود به گیت‌هاب لازم است. در ترمینال gh auth login را بزن."),
    ]
    let reason = reasons.first { log.contains($0.0) }?.1
    return .failed(reason ?? "نصب انجام نشد. جزئیات در گزارش پایین است.")
}

@MainActor
final class Installer: ObservableObject {
    @Published var log = ""
    @Published var outcome = Outcome.idle
    @Published var status: [Device: String] = [:]
    @Published var checking = false
    private var process: Process?
    private var stopping = false

    private let root = Bundle.main.object(forInfoDictionaryKey: "RepoRoot") as? String ?? ""

    /// Runs install.sh and passes its output to `onOutput` on the main actor. Returns the exit code.
    private func run(_ args: [String], phoneIP: String, started: (Process) -> Void = { _ in },
                     onOutput: @escaping @MainActor (String) -> Void) async -> Int32 {
        let p = Process()
        p.executableURL = URL(fileURLWithPath: "/bin/zsh")
        p.arguments = [root + "/scripts/install.sh"] + args
        var env = ProcessInfo.processInfo.environment
        // Apps opened from Finder do not get the shell's PATH.
        env["PATH"] = "/opt/homebrew/bin:/usr/local/bin:/usr/bin:/bin:/usr/sbin:/sbin"
        if !phoneIP.isEmpty { env["PHONE_IP"] = phoneIP }
        p.environment = env
        p.standardInput = FileHandle.nullDevice
        let pipe = Pipe()
        p.standardOutput = pipe
        p.standardError = pipe
        let (chunks, feed) = AsyncStream<Data>.makeStream()
        pipe.fileHandleForReading.readabilityHandler = { handle in
            let data = handle.availableData
            if data.isEmpty { handle.readabilityHandler = nil } else { feed.yield(data) }
        }
        // End on exit, not on end of file: a background adb or Gradle daemon may keep the pipe open.
        p.terminationHandler = { _ in
            DispatchQueue.global().asyncAfter(deadline: .now() + 0.3) { feed.finish() }
        }
        do { try p.run() } catch {
            onOutput(error.localizedDescription)
            return 1
        }
        started(p)
        for await data in chunks { onOutput(String(decoding: data, as: UTF8.self)) }
        pipe.fileHandleForReading.readabilityHandler = nil
        return p.terminationStatus
    }

    func refresh(phoneIP: String) async {
        guard !checking, outcome != .running else { return }
        checking = true
        var out = ""
        _ = await run(["status"], phoneIP: phoneIP) { out += $0 }
        for line in out.split(separator: "\n") {
            let parts = line.split(separator: " ")
            if parts.count == 2, let device = Device(rawValue: String(parts[0])) {
                status[device] = String(parts[1])
            }
        }
        checking = false
    }

    func install(_ device: Device, _ build: Build, phoneIP: String) async {
        guard outcome != .running else { return }
        log = ""
        outcome = .running
        stopping = false
        let code = await run([device.rawValue, build.rawValue], phoneIP: phoneIP, started: { process = $0 }) {
            // Keep the tail only: an Xcode build prints megabytes.
            self.log = String((self.log + $0).suffix(60_000))
        }
        process = nil
        outcome = stopping ? .stopped : code == 0 ? .done : failure(from: log)
    }

    func stop() {
        guard let pid = process?.processIdentifier else { return }
        stopping = true
        // The script's children (Gradle, xcodebuild) must stop too.
        for child in descendants(of: pid) + [pid] { kill(child, SIGTERM) }
    }

    private func descendants(of pid: pid_t) -> [pid_t] {
        var buffer = [pid_t](repeating: 0, count: 1024)
        let count = proc_listchildpids(pid, &buffer, Int32(buffer.count * MemoryLayout<pid_t>.size))
        guard count > 0 else { return [] }
        return buffer.prefix(Int(count)).filter { $0 > 0 }.flatMap { descendants(of: $0) + [$0] }
    }
}

struct ContentView: View {
    @StateObject private var installer = Installer()
    @AppStorage("device") private var device = Device.android
    @AppStorage("phoneIP") private var phoneIP = ""
    private var running: Bool { installer.outcome == .running }
    private var ip: String { phoneIP.trimmingCharacters(in: .whitespaces) }

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            HStack(spacing: 12) {
                ForEach(Device.allCases) { deviceCard($0) }
                Button { Task { await installer.refresh(phoneIP: ip) } } label: {
                    Image(systemName: "arrow.clockwise")
                }
                .disabled(installer.checking || running)
                .help("بررسی دوبارهٔ دستگاه‌ها")
                .accessibilityLabel("بررسی دوبارهٔ دستگاه‌ها")
            }
            if device == .android {
                HStack {
                    Text("آدرس گوشی")
                    TextField("خودکار", text: $phoneIP)
                        .environment(\.layoutDirection, .leftToRight)
                        .frame(width: 190)
                        .onSubmit { Task { await installer.refresh(phoneIP: ip) } }
                    Text("فقط اگر خودکار پیدا نشد").foregroundStyle(.secondary)
                }
            }
            HStack(spacing: 12) {
                ForEach(Build.allCases) { buildButton($0) }
            }
            .disabled(running)
            result
            ScrollViewReader { proxy in
                ScrollView {
                    Text(installer.log)
                        .font(.system(size: 11, design: .monospaced))
                        .textSelection(.enabled)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(8)
                    Color.clear.frame(height: 1).id("end")
                }
                .onChange(of: installer.log) { proxy.scrollTo("end") }
            }
            .environment(\.layoutDirection, .leftToRight)
            .background(Color.secondary.opacity(0.08), in: RoundedRectangle(cornerRadius: 8))
        }
        .padding(20)
        .frame(minWidth: 640, minHeight: 520)
        .environment(\.layoutDirection, .rightToLeft)
        .task { await installer.refresh(phoneIP: ip) }
    }

    private func deviceCard(_ d: Device) -> some View {
        let state = installer.status[d]
        let (text, color): (String, Color) = switch state {
        case "wifi": ("وصل با وای‌فای", .green)
        case "usb": ("وصل با کابل", .green)
        case "on": ("در دسترس", .green)
        case "off": ("پیدا نشد", .orange)
        default: ("در حال بررسی", .secondary)
        }
        return Button { device = d } label: {
            HStack {
                Image(systemName: d.icon).font(.title2)
                VStack(alignment: .leading) {
                    Text(d.title).font(.headline)
                    HStack(spacing: 5) {
                        Circle().fill(color).frame(width: 8, height: 8)
                        Text(text).font(.caption).foregroundStyle(.secondary)
                    }
                }
                Spacer()
            }
            .padding(12)
            .contentShape(Rectangle())
            .background(device == d ? Color.accentColor.opacity(0.15) : Color.secondary.opacity(0.08),
                        in: RoundedRectangle(cornerRadius: 10))
            .overlay(RoundedRectangle(cornerRadius: 10)
                .stroke(device == d ? Color.accentColor : .clear, lineWidth: 2))
        }
        .buttonStyle(.plain)
        .disabled(running)
        .accessibilityAddTraits(device == d ? .isSelected : [])
    }

    private func buildButton(_ b: Build) -> some View {
        Button { Task { await installer.install(device, b, phoneIP: ip) } } label: {
            VStack(spacing: 6) {
                Image(systemName: b.icon).font(.title2)
                Text(b.title).font(.headline)
                Text(b.note).font(.caption).foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
            }
            .frame(maxWidth: .infinity, minHeight: 84)
            .padding(6)
        }
    }

    @ViewBuilder private var result: some View {
        switch installer.outcome {
        case .idle:
            Text("نصب روی \(device.title): یکی از سه نسخه را بزن.").foregroundStyle(.secondary)
        case .running:
            HStack {
                ProgressView().controlSize(.small)
                Text("در حال انجام")
                Spacer()
                Button("توقف", role: .destructive) { installer.stop() }
            }
        case .done:
            Label("نصب شد", systemImage: "checkmark.circle.fill").foregroundStyle(.green)
        case .stopped:
            Label("متوقف شد", systemImage: "stop.circle").foregroundStyle(.secondary)
        case .failed(let reason):
            Label(reason, systemImage: "exclamationmark.triangle.fill").foregroundStyle(.red)
        case .profileExpired:
            HStack {
                Label("تمدید خودکار پروفایل آیپد انجام نشد. اینترنت و ورود حساب اپل در Xcode را بررسی کن، یا رلیز را از کد فعلی بساز.",
                      systemImage: "clock.badge.exclamationmark").foregroundStyle(.orange)
                Spacer()
                Button("ساخت رلیز") { Task { await installer.install(.ipad, .release, phoneIP: ip) } }
            }
        }
    }
}

@main
struct InstallerApp: App {
    var body: some Scene {
        Window("نصب زبان‌خوان", id: "main") { ContentView() }
            .defaultSize(width: 700, height: 600)
    }
}
