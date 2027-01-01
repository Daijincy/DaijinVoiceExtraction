import Foundation
import AVFoundation
import Accelerate
import CoreML
import NexioShared

/// Kotlin `DaijinIosNativeEngine` 的 Swift 实现：
///  1. 可选裁剪（trimStart/trimEnd）→ `SourceSeparator`（aduoer-uvr，原生 Core ML 跑 UVR-MDX-NET Inst HQ 3）
///  2. UVR 导出约定的 1.021 补偿：伴奏 ×1.021，人声 = 原混音 − 伴奏（aduoer 本身不做补偿）
///  3. 写成 16-bit PCM WAV：`<outputDir>/<jobId>_vocals.wav` / `<jobId>_instrumental.wav`
///  4. 模型单测（probeModel）与音频时长（audioDuration）
final class DaijinEngineBridge: NSObject, DaijinIosNativeEngine {

    private let compensate: Float = 1.021

    // MARK: - DaijinIosNativeEngine

    func separateMdx(request: DaijinMdxRequest, listener: DaijinMdxListener) -> DaijinMdxOutcome {
        // Kotlin 侧在 Dispatchers.Default 上同步调用本方法；这里用信号量等 Swift Concurrency 的异步任务。
        let semaphore = DispatchSemaphore(value: 0)
        let box = OutcomeBox()
        Task.detached(priority: .userInitiated) {
            do {
                box.outcome = try await self.run(request: request, listener: listener)
            } catch {
                box.outcome = DaijinMdxOutcome(
                    ok: false,
                    vocalsPath: "",
                    instrumentalPath: "",
                    error: Self.describe(error)
                )
            }
            semaphore.signal()
        }
        semaphore.wait()
        return box.outcome ?? DaijinMdxOutcome(ok: false, vocalsPath: "", instrumentalPath: "", error: "推理未返回结果")
    }

    func probeModel(modelPath: String, modelId: String) -> DaijinProbeOutcome {
        let started = ProcessInfo.processInfo.systemUptime
        do {
            let pkgURL = URL(fileURLWithPath: modelPath, isDirectory: true)
            let compiled = try compiledModelURL(pkgURL: pkgURL)
            let config = MLModelConfiguration()
            config.computeUnits = .all
            let model = try MLModel(contentsOf: compiled, configuration: config)
            let conf = ModelConfiguration.instHQ3
            let inputConstraint = model.modelDescription.inputDescriptionsByName[conf.inputName]?.multiArrayConstraint
            let outputConstraint = model.modelDescription.outputDescriptionsByName[conf.outputName]?.multiArrayConstraint
            let inputShape = (inputConstraint?.shape ?? []).map { $0.intValue }.map(String.init).joined(separator: "×")
            let outputShape = (outputConstraint?.shape ?? []).map { $0.intValue }.map(String.init).joined(separator: "×")
            var message = "Core ML 模型已加载"
            if let shape = inputConstraint?.shape {
                // dummy 推理：全零频谱输入，验证计算图可执行
                let zeros = try MLMultiArray(shape: shape, dataType: .float32)
                let provider = try MLDictionaryFeatureProvider(dictionary: [
                    conf.inputName: MLFeatureValue(multiArray: zeros),
                ])
                _ = try model.prediction(from: provider)
                message = "Core ML 模型已加载并完成 dummy 推理"
            }
            let elapsed = Int64((ProcessInfo.processInfo.systemUptime - started) * 1000)
            return DaijinProbeOutcome(
                ok: true,
                message: message,
                inputShape: inputShape,
                outputShape: outputShape,
                elapsedMs: elapsed
            )
        } catch {
            return DaijinProbeOutcome(
                ok: false,
                message: Self.describe(error),
                inputShape: "",
                outputShape: "",
                elapsedMs: 0
            )
        }
    }

    func audioDuration(path: String) -> Double {
        let url = URL(fileURLWithPath: path)
        if let file = try? AVAudioFile(forReading: url) {
            let rate = file.processingFormat.sampleRate
            if rate > 0 {
                return Double(file.length) / rate
            }
        }
        let asset = AVURLAsset(url: url)
        let seconds = CMTimeGetSeconds(asset.duration)
        return seconds.isFinite && seconds > 0 ? seconds : 0
    }

    // MARK: - 分离主流程

    private func run(request: DaijinMdxRequest, listener: DaijinMdxListener) async throws -> DaijinMdxOutcome {
        let fm = FileManager.default
        let outputDir = URL(fileURLWithPath: request.outputDir, isDirectory: true)
        try fm.createDirectory(at: outputDir, withIntermediateDirectories: true)
        let inputURL = URL(fileURLWithPath: request.inputPath)
        guard fm.fileExists(atPath: inputURL.path) else {
            throw BridgeError("音频文件不存在：\(request.inputPath)")
        }
        let modelDir = URL(fileURLWithPath: request.modelDirPath, isDirectory: true)
        guard fm.fileExists(atPath: modelDir.path) else {
            throw BridgeError("Core ML 模型不存在，请先在模型库下载")
        }

        let workDir = URL(fileURLWithPath: NSTemporaryDirectory(), isDirectory: true)
            .appendingPathComponent("daijin-\(UUID().uuidString)", isDirectory: true)
        try fm.createDirectory(at: workDir, withIntermediateDirectories: true)
        defer { try? fm.removeItem(at: workDir) }

        listener.onProgress(progress: 0.02, stage: "准备音频")
        let mixURL = try trimmedInput(
            input: inputURL,
            trimStart: Double(request.trimStartSec),
            trimEnd: Double(request.trimEndSec),
            workDir: workDir
        )

        listener.onProgress(progress: 0.05, stage: "加载 Core ML 模型")
        let compiled = try compiledModelURL(pkgURL: modelDir)
        let separator = SourceSeparator()
        let separated = try await separator.separate(
            input: mixURL,
            directory: workDir.appendingPathComponent("sep", isDirectory: true),
            modelURL: compiled,
            configuration: .instHQ3,
            computeUnits: .all,
            progress: { value in
                listener.onProgress(progress: Float(0.08 + 0.82 * value), stage: "Core ML 推理")
            }
        )

        listener.onProgress(progress: 0.92, stage: "1.021 补偿与混音相减")
        let (vocalsURL, instURL) = try compensateAndWrite(
            mixURL: mixURL,
            separated: separated,
            outputDir: outputDir,
            jobId: request.jobId
        )
        listener.onProgress(progress: 1.0, stage: "完成")
        return DaijinMdxOutcome(
            ok: true,
            vocalsPath: vocalsURL.path,
            instrumentalPath: instURL.path,
            error: ""
        )
    }

    /// 编译 .mlpackage 到 Caches 下并缓存（编译一次可复用；权重 SHA 校验在下载阶段已完成）。
    private func compiledModelURL(pkgURL: URL) throws -> URL {
        let fm = FileManager.default
        let cacheDir = try fm.url(for: .cachesDirectory, in: .userDomainMask, appropriateFor: nil, create: true)
            .appendingPathComponent("daijin_compiled_models", isDirectory: true)
        try fm.createDirectory(at: cacheDir, withIntermediateDirectories: true)
        let name = pkgURL.deletingPathExtension().lastPathComponent
        let target = cacheDir.appendingPathComponent("\(name).mlmodelc", isDirectory: true)
        if fm.fileExists(atPath: target.path) {
            return target
        }
        let compiled = try MLModel.compileModel(at: pkgURL)
        if fm.fileExists(atPath: target.path) {
            try? fm.removeItem(at: target)
        }
        try fm.moveItem(at: compiled, to: target)
        return target
    }

    /// 裁剪到 [trimStart, trimEnd]（秒）；不裁剪时直接返回原文件。输出 Float32 压缩 wav，仅作临时输入。
    private func trimmedInput(input: URL, trimStart: Double, trimEnd: Double, workDir: URL) throws -> URL {
        let src = try AVAudioFile(forReading: input, commonFormat: .pcmFormatFloat32, interleaved: false)
        let rate = src.processingFormat.sampleRate
        guard rate > 0, src.length > 0 else { throw BridgeError("音频为空") }
        let total = Double(src.length) / rate
        let start = max(0, min(trimStart, total))
        let end = trimEnd > start ? min(trimEnd, total) : total
        if start <= 0.001 && end >= total - 0.001 {
            return input
        }
        let startFrame = AVAudioFramePosition((start * rate).rounded())
        let endFrame = min(src.length, AVAudioFramePosition((end * rate).rounded()))
        let count = AVAudioFrameCount(max(0, endFrame - startFrame))
        guard count > 0 else { throw BridgeError("裁剪区间为空") }
        src.framePosition = startFrame
        guard let buffer = AVAudioPCMBuffer(pcmFormat: src.processingFormat, frameCapacity: count) else {
            throw BridgeError("无法分配裁剪缓冲")
        }
        try src.read(into: buffer, frameCount: count)
        let out = workDir.appendingPathComponent("trimmed.wav")
        let dst = try AVAudioFile(
            forWriting: out,
            settings: src.processingFormat.settings,
            commonFormat: .pcmFormatFloat32,
            interleaved: false
        )
        try dst.write(from: buffer)
        return out
    }

    /// 伴奏 ×1.021；人声 = 原混音 − 补偿后的伴奏；两条都写 16-bit PCM WAV。
    private func compensateAndWrite(
        mixURL: URL,
        separated: SeparatedAudioFiles,
        outputDir: URL,
        jobId: String
    ) throws -> (URL, URL) {
        let mix = try AVAudioFile(forReading: mixURL, commonFormat: .pcmFormatFloat32, interleaved: false)
        let inst = try AVAudioFile(forReading: separated.instrumental, commonFormat: .pcmFormatFloat32, interleaved: false)
        let format = inst.processingFormat
        let vocalsURL = outputDir.appendingPathComponent("\(jobId)_vocals.wav")
        let instURL = outputDir.appendingPathComponent("\(jobId)_instrumental.wav")
        let settings: [String: Any] = [
            AVFormatIDKey: kAudioFormatLinearPCM,
            AVSampleRateKey: format.sampleRate,
            AVNumberOfChannelsKey: 2,
            AVLinearPCMBitDepthKey: 16,
            AVLinearPCMIsFloatKey: false,
            AVLinearPCMIsBigEndianKey: false,
            AVLinearPCMIsNonInterleaved: false,
        ]
        let vocalsFile = try AVAudioFile(
            forWriting: vocalsURL,
            settings: settings,
            commonFormat: .pcmFormatFloat32,
            interleaved: false
        )
        let instFile = try AVAudioFile(
            forWriting: instURL,
            settings: settings,
            commonFormat: .pcmFormatFloat32,
            interleaved: false
        )

        let chunk: AVAudioFrameCount = 65536
        var remaining = inst.length
        var mixRemaining = mix.length
        var gain = compensate

        while remaining > 0 {
            let n = AVAudioFrameCount(min(AVAudioFramePosition(chunk), remaining))
            guard let instBuf = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: n) else {
                throw BridgeError("无法分配伴奏缓冲")
            }
            try inst.read(into: instBuf, frameCount: n)
            let got = instBuf.frameLength
            guard got > 0 else { break }
            guard let mixBuf = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: got),
                  let vocBuf = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: got),
                  let instData = instBuf.floatChannelData,
                  let mixData = mixBuf.floatChannelData,
                  let vocData = vocBuf.floatChannelData else {
                throw BridgeError("无法分配分轨缓冲")
            }
            mixBuf.frameLength = got
            vocBuf.frameLength = got

            // 读对应位置的混音（越界部分补零）
            let mixWant = AVAudioFrameCount(min(AVAudioFramePosition(got), max(0, mixRemaining)))
            if mixWant > 0 {
                try mix.read(into: mixBuf, frameCount: mixWant)
            }
            mixRemaining -= AVAudioFramePosition(mixBuf.frameLength)
            let readFrames = Int(mixBuf.frameLength)
            if readFrames < Int(got) {
                let missing = Int(got) - readFrames
                for ch in 0..<Int(format.channelCount) {
                    memset(mixData[ch].advanced(by: readFrames), 0, missing * MemoryLayout<Float>.size)
                }
            }

            for ch in 0..<Int(format.channelCount) {
                // 伴奏 × 1.021（UVR 导出补偿）
                vDSP_vsmul(instData[ch], 1, &gain, instData[ch], 1, vDSP_Length(got))
                // 人声 = 混音 − 伴奏
                vDSP_vsub(instData[ch], 1, mixData[ch], 1, vocData[ch], 1, vDSP_Length(got))
            }
            try instFile.write(from: instBuf)
            try vocalsFile.write(from: vocBuf)
            remaining -= AVAudioFramePosition(got)
        }
        return (vocalsURL, instURL)
    }

    private static func describe(_ error: Error) -> String {
        if let separation = error as? SeparationError {
            return separation.errorDescription ?? "\(separation)"
        }
        if let bridge = error as? BridgeError {
            return bridge.message
        }
        let ns = error as NSError
        return "\(ns.localizedDescription)（\(ns.domain) \(ns.code)）"
    }
}

private final class OutcomeBox {
    var outcome: DaijinMdxOutcome?
}

private struct BridgeError: Error {
    let message: String
    init(_ message: String) { self.message = message }
}
