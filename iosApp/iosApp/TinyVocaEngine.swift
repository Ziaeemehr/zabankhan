import Foundation
import ComposeApp
import EspeakNG

final class TinyVocaEngine {
    static let shared = TinyVocaEngine()

    private let lock = NSLock()
    private var environment: ORTEnv?
    private var session: ORTSession?

    private init() {}

    func install() {
        let bridge = IosTinyVocaBridge.shared
        bridge.load = { [weak self] path in
            self?.load(modelPath: path) ?? false
        }
        bridge.phonemize = { piece in
            piece.withCString { pointer in
                String(cString: tv_espeak_phonemize(pointer))
            }
        }
        bridge.infer = { [weak self] ids, stress, voice, speed in
            guard let self else { return [] }
            do {
                return try self.infer(ids: ids.map(Int64.init), stress: stress.map(Int64.init),
                                      voice: Int64(voice), speed: speed)
            } catch {
                return []
            }
        }
        bridge.close = { [weak self] in self?.close() }
    }

    private func load(modelPath: String) -> Bool {
        lock.lock()
        defer { lock.unlock() }
        do {
            let dataURL = try espeakDataURL()
            guard dataURL.path.withCString({ tv_espeak_init($0) }) != 0 else { return false }
            let env = try ORTEnv(loggingLevel: .warning)
            let session = try ORTSession(env: env, modelPath: modelPath, sessionOptions: nil)
            self.environment = env
            self.session = session
            return true
        } catch {
            self.session = nil
            self.environment = nil
            return false
        }
    }

    private func infer(ids: [Int64], stress: [Int64], voice: Int64, speed: Float) throws -> [Float] {
        lock.lock()
        defer { lock.unlock() }
        guard let environment, let session else {
            throw NSError(domain: "TinyVoca", code: 1, userInfo: [NSLocalizedDescriptionKey: "Tiny-voca model is not loaded."])
        }
        let tokens = try tensor(ids, shape: [1, Int64(ids.count)], type: .int64)
        let stressTensor = try tensor(stress, shape: [1, Int64(stress.count)], type: .int64)
        let voiceTensor = try tensor([voice], shape: [1], type: .int64)
        let speedTensor = try tensor([speed], shape: [1], type: .float)
        let pitchShift = try tensor([Float(0)], shape: [1], type: .float)
        let pitchRange = try tensor([Float(1)], shape: [1], type: .float)
        let output = try session.run(withInputs: [
            "tokens": tokens,
            "stress": stressTensor,
            "voice": voiceTensor,
            "speed": speedTensor,
            "pitch_shift": pitchShift,
            "pitch_range": pitchRange,
        ], outputNames: ["audio"], runOptions: nil)
        guard let audio = output["audio"] else {
            throw NSError(domain: "TinyVoca", code: 2, userInfo: [NSLocalizedDescriptionKey: "ONNX model returned no audio."])
        }
        let data = try audio.tensorData() as Data
        let count = data.count / MemoryLayout<Float>.size
        return data.withUnsafeBytes { bytes in
            Array(bytes.bindMemory(to: Float.self).prefix(count))
        }
    }

    private func tensor<T>(_ values: [T], shape: [Int64], type: ORTTensorElementDataType) throws -> ORTValue {
        let data = values.withUnsafeBytes { Data($0) }
        return try ORTValue(tensorData: NSMutableData(data: data), elementType: type,
                            shape: shape.map { NSNumber(value: $0) })
    }

    private func espeakDataURL() throws -> URL {
        guard let url = Bundle.main.resourceURL?.appendingPathComponent("espeak-ng-data", isDirectory: true),
              FileManager.default.fileExists(atPath: url.path) else {
            throw NSError(domain: "TinyVoca", code: 3, userInfo: [NSLocalizedDescriptionKey: "Bundled eSpeak data is missing."])
        }
        return url
    }

    private func close() {
        lock.lock()
        session = nil
        environment = nil
        lock.unlock()
    }
}
