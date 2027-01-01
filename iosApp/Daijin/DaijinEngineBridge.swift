import Foundation
import AVFoundation
import Accelerate
import CoreML
import NexioShared

/// Kotlin `DaijinIosNativeEngine` 的 Swift 实现：
///  1. 可选裁剪（trimStart/trimEnd，分块读写不整段入内存）→ `SourceSeparator`（aduoer-uvr，原生 Core ML 跑 UVR-MDX-NET Inst HQ 3）
///  2. 采样率/声道归一（混音重采样到模型输出格式，避免 48k/mono 输入相减错位）→ UVR 导出约定的 1.021 补偿
///  3. 写成 16-bit PCM WAV：`<outputDir>/<jobId>_vocals.wav` / `<jobId>_instrumental.wav`
///  4. 支持取消（`cancel(jobId:)` → 取消 Swift Task，SourceSeparator 在分块边界 checkCancellation 抛错）
///  5. 模型单测（probeModel）、编译产物缓存失效（clearCompiledModels）与音频时长（audioDuration）
final class DaijinEngineBridge: NSObject, DaijinIosNativeEngine {

    private let compensate: Float = 1.021
    private let taskLock = NSLock()
    private var tasks: [String: Task<Void, Never>] = [:]
    private let compileLock = NSLock()

    // MARK: - DaijinIosNativeEngine

    func separateMdx(request: DaijinMdxRequest, listener: DaijinMdxListener) -> DaijinMdxOutcome {
        let semaphore = DispatchSemaphore(value: 0)
        let box = OutcomeBox()
        let jobId = request.jobId
        let task = Task.detached(priority: .userInitiated) {
            let outcome: DaijinMdxOutcome
            do {
                outcome = try await self.run(request: request, listener: listener)
            } catch is CancellationError {
                outcome = DaijinMdxOutcome(ok: false, vocalsPath: "", instrumentalPath: "", error: "已取消")
            } catch {
                outcome = DaijinMdxOutcome(
                    ok: false,
                    vocalsPath: "",
                    instrumentalPath: "",
                    error: Self.describe(error)
                )
            }
            box.outcome = outcome
            semaphore.signal()
        }
        taskLock.lock()
        tasks[jobId] = task
        taskLock.unlock()
        semaphore.wait()
        taskLock.lock()
        tasks.removeValue(forKey: jobId)
        taskLock.unlock()
        return box.outcome ?? DaijinMdxOutcome(ok: false, vocalsPath: "", instrumentalPath: "", error: "推理未返回结果")
    }

    func cancel(jobId: String) {
        taskLock.lock()
        let task = tasks[jobId]
        taskLock.unlock()
        task?.cancel()
    }

    func waveformPeaks(path: String, buckets: Int32) -> String {
        let count = max(16, min(600, Int(buckets)))
        do {
            let url = URL(fileURLWithPath: path)
            let file = try AVAudioFile(forReading: url, commonFormat: .pcmFormatFloat32, interleaved: false)
            let frames = file.length
            guard frames > 0, let buf = AVAudioPCMBuffer(pcmFormat: file.processingFormat, frameCapacity: 65536) else {
                return ""
            }
            let channels = Int(file.processingFormat.channelCount)
            var peaks = [Float](repeating: 0, count: count)
            let total = Double(frames)
            var pos: AVAudioFramePosition = 0
            while pos < frames {
                let n = AVAudioFrameCount(min(AVAudioFramePosition(65536), frames - pos))
                try file.read(into: buf, frameCount: n)
                let got = Int(buf.frameLength)
                guard got > 0, let data = buf.floatChannelData else { break }
                for i in 0..<got {
                    var m: Float = 0
                    for ch in 0..<channels {
                        let v = abs(data[ch][i])
                        if v > m { m = v }
                    }
                    let idx = min(count - 1, Int(Double(pos + AVAudioFramePosition(i)) / total * Double(count)))
                    if m > peaks[idx] { peaks[idx] = m }
                }
                pos += AVAudioFramePosition(got)
            }
            // 归一化到 0..1（按最大峰值缩放），保留 3 位小数
            let maxPeak = max(peaks.max() ?? 0, 0.0001)
            return peaks.map { String(format: "%.3f", $0 / maxPeak) }.joined(separator: ",")
        } catch {
            return ""
        }
    }

    func transcodeToM4A(sourcePath: String, destPath: String) -> Bool {
        let src = URL(fileURLWithPath: sourcePath)
        let dst = URL(fileURLWithPath: destPath)
        let fm = FileManager.default
        guard fm.fileExists(atPath: src.path) else { return false }
        try? fm.createDirectory(at: dst.deletingLastPathComponent(), withIntermediateDirectories: true)
        if fm.fileExists(atPath: dst.path) { try? fm.removeItem(at: dst) }
        let asset = AVURLAsset(url: src)
        guard let export = AVAssetExportSession(asset: asset, presetName: AVAssetExportPresetAppleM4A) else {
            return false
        }
        export.outputURL = dst
        export.outputFileType = .m4a
        export.timeRange = CMTimeRange(start: .zero, duration: asset.duration)
        let sem = DispatchSemaphore(value: 0)
        export.exportAsynchronously { sem.signal() }
        sem.wait()
        return export.status == .completed && fm.fileExists(atPath: dst.path)
    }

    private func computeUnits(from raw: String) -> MLComputeUnits {
        switch raw {
        case "cpuAndNeuralEngine": return .cpuAndNeuralEngine
        case "cpuOnly": return .cpuOnly
        default: return .all
        }
    }

    func clearCompiledModels() {
        compileLock.lock()
        defer { compileLock.unlock() }
        if let cache = try? compiledCacheDir() {
            try? FileManager.default.removeItem(at: cache)
        }
    }

    func probeModel(modelPath: String, modelId: String) -> DaijinProbeOutcome {
        let started = ProcessInfo.processInfo.systemUptime
        do {
            let pkgURL = URL(fileURLWithPath: modelPath, isDirectory: true)
            let compiled = try compiledModelURL(pkgURL: pkgURL)
            let loadStart = ProcessInfo.processInfo.systemUptime
            let config = MLModelConfiguration()
            config.computeUnits = .all
            let model = try MLModel(contentsOf: compiled, configuration: config)
            let loadMs = Int64((ProcessInfo.processInfo.systemUptime - loadStart) * 1000)
            let conf = ModelConfiguration.instHQ3
            let inputConstraint = model.modelDescription.inputDescriptionsByName[conf.inputName]?.multiArrayConstraint
            let outputConstraint = model.modelDescription.outputDescriptionsByName[conf.outputName]?.multiArrayConstraint
            let inputShape = (inputConstraint?.shape ?? []).map { $0.intValue }.map(String.init).joined(separator: "×")
            let outputShape = (outputConstraint?.shape ?? []).map { $0.intValue }.map(String.init).joined(separator: "×")
            var message = "Core ML 模型已加载（加载 \(loadMs)ms）"
            if let shape = inputConstraint?.shape {
                // dummy 推理：全零频谱输入，验证计算图可执行
                let inferStart = ProcessInfo.processInfo.systemUptime
                let zeros = try MLMultiArray(shape: shape, dataType: .float32)
                let provider = try MLDictionaryFeatureProvider(dictionary: [
                    conf.inputName: MLFeatureValue(multiArray: zeros),
                ])
                _ = try model.prediction(from: provider)
                let inferMs = Int64((ProcessInfo.processInfo.systemUptime - inferStart) * 1000)
                message = "Core ML 模型已加载（加载 \(loadMs)ms）并完成 dummy 推理（\(inferMs)ms）"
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
        // AVAudioPlayer 支持 mp3/m4a/wav/flac/mp4 音轨且 API 未废弃
        if let player = try? AVAudioPlayer(contentsOf: url) {
            let d = player.duration
            if d.isFinite && d > 0 { return d }
        }
        if let file = try? AVAudioFile(forReading: url) {
            let rate = file.processingFormat.sampleRate
            if rate > 0 {
                let d = Double(file.length) / rate
                if d > 0 { return d }
            }
        }
        return 0
    }

    // MARK: - 分离主流程

    private func run(request: DaijinMdxRequest, listener: DaijinMdxListener) async throws -> DaijinMdxOutcome {
        try Task.checkCancellation()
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
        // 视频容器（mp4/mov/…）：先用 AVAssetExportSession 抽出 AAC 音轨，再走统一的裁剪/解码链路
        let audioInputURL = try await extractAudioIfVideo(input: inputURL, workDir: workDir)
        let mixURL = try trimmedInput(
            input: audioInputURL,
            trimStart: Double(request.trimStartSec),
            trimEnd: Double(request.trimEndSec),
            workDir: workDir
        )

        try Task.checkCancellation()
        listener.onProgress(progress: 0.05, stage: "加载 Core ML 模型")
        let compiled = try compiledModelURL(pkgURL: modelDir)
        let separator = SourceSeparator()
        let separated = try await separator.separate(
            input: mixURL,
            directory: workDir.appendingPathComponent("sep", isDirectory: true),
            modelURL: compiled,
            configuration: .instHQ3,
            computeUnits: self.computeUnits(from: request.computeUnits),
            progress: { value in
                listener.onProgress(progress: Float(0.08 + 0.82 * value), stage: "Core ML 推理")
            }
        )

        try Task.checkCancellation()
        listener.onProgress(progress: 0.92, stage: "归一混音格式")
        let (vocalsURL, instURL) = try compensateAndWrite(
            mixURL: mixURL,
            separated: separated,
            outputDir: outputDir,
            jobId: request.jobId,
            workDir: workDir,
            listener: listener
        )
        listener.onProgress(progress: 1.0, stage: "完成")
        return DaijinMdxOutcome(
            ok: true,
            vocalsPath: vocalsURL.path,
            instrumentalPath: instURL.path,
            error: ""
        )
    }

    /// 视频文件抽音轨：AVAssetExportSession(AppleM4A) → workDir/extracted.m4a；非视频或失败时回退原文件。
    private func extractAudioIfVideo(input: URL, workDir: URL) async throws -> URL {
        let videoExts: Set<String> = ["mp4", "mov", "m4v", "3gp", "avi", "mkv", "ts", "webm"]
        guard videoExts.contains(input.pathExtension.lowercased()) else { return input }
        let asset = AVURLAsset(url: input)
        do {
            let tracks = try await asset.loadTracks(withMediaType: .audio)
            guard !tracks.isEmpty else { throw BridgeError("视频里没有音轨") }
            guard let export = AVAssetExportSession(asset: asset, presetName: AVAssetExportPresetAppleM4A) else {
                return input
            }
            let out = workDir.appendingPathComponent("extracted.m4a")
            try? FileManager.default.removeItem(at: out)
            export.outputURL = out
            export.outputFileType = .m4a
            try await withCheckedThrowingContinuation { (cont: CheckedContinuation<Void, Error>) in
                export.exportAsynchronously {
                    if export.status == .completed {
                        cont.resume()
                    } else {
                        cont.resume(throwing: export.error ?? BridgeError("视频音轨提取失败"))
                    }
                }
            }
            return out
        } catch let err as BridgeError {
            throw err
        } catch {
            // 其它导出错误：回退原文件，让上游自行报错或尝试直接解码
            return input
        }
    }

    private func compiledCacheDir() throws -> URL {
        let fm = FileManager.default
        return try fm.url(for: .cachesDirectory, in: .userDomainMask, appropriateFor: nil, create: true)
            .appendingPathComponent("daijin_compiled_models", isDirectory: true)
    }

    /// 编译缓存键 = 包名 + Manifest.json 大小/时间戳（权重更新后自动失效；下载/移除时也会主动清空）。
    private func compiledModelURL(pkgURL: URL) throws -> URL {
        compileLock.lock()
        defer { compileLock.unlock() }
        let fm = FileManager.default
        let cacheDir = try compiledCacheDir()
        try fm.createDirectory(at: cacheDir, withIntermediateDirectories: true)
        let name = pkgURL.deletingPathExtension().lastPathComponent
        let manifest = pkgURL.appendingPathComponent("Manifest.json")
        let attrs = (try? fm.attributesOfItem(atPath: manifest.path)) ?? [:]
        let size = (attrs[.size] as? NSNumber)?.int64Value ?? 0
        let mtime = (attrs[.modificationDate] as? Date)?.timeIntervalSince1970 ?? 0
        let sig = String(format: "%@-%lld-%lld", name, size, Int64(mtime))
        let target = cacheDir.appendingPathComponent("\(sig).mlmodelc", isDirectory: true)
        if fm.fileExists(atPath: target.path) {
            return target
        }
        let compiled = try MLModel.compileModel(at: pkgURL)
        if fm.fileExists(atPath: target.path) {
            try? fm.removeItem(at: target)
        }
        try fm.moveItem(at: compiled, to: target)
        // 顺手清掉同名的旧签名缓存
        if let entries = try? fm.contentsOfDirectory(at: cacheDir, includingPropertiesForKeys: nil) {
            for entry in entries where entry.lastPathComponent.hasSuffix(".mlmodelc") &&
                entry.lastPathComponent != target.lastPathComponent &&
                entry.lastPathComponent.hasPrefix("\(name)-") {
                try? fm.removeItem(at: entry)
            }
        }
        return target
    }

    /// 裁剪到 [trimStart, trimEnd]（秒）；不裁剪时直接返回原文件。
    /// 分块读写（65536 帧/块），长音频不会整段读进内存。
    private func trimmedInput(input: URL, trimStart: Double, trimEnd: Double, workDir: URL) throws -> URL {
        // 无裁剪需求：直接把原文件交给 SourceSeparator（mp4/mov 等视频容器也能走它自己的解码路径，
        // 不会被 AVAudioFile 的音频格式限制卡住）。
        if trimStart <= 0.001 && trimEnd <= 0.001 {
            return input
        }
        let src: AVAudioFile
        do {
            src = try AVAudioFile(forReading: input, commonFormat: .pcmFormatFloat32, interleaved: false)
        } catch {
            throw BridgeError("这个文件不支持裁剪（仅音频容器可裁剪；请清除裁剪区间后整段处理）")
        }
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
        var remaining = endFrame - startFrame
        guard remaining > 0 else { throw BridgeError("裁剪区间为空") }
        src.framePosition = startFrame
        let out = workDir.appendingPathComponent("trimmed.wav")
        let dst = try AVAudioFile(
            forWriting: out,
            settings: src.processingFormat.settings,
            commonFormat: .pcmFormatFloat32,
            interleaved: false
        )
        let chunk: AVAudioFrameCount = 65536
        while remaining > 0 {
            try Task.checkCancellation()
            let n = AVAudioFrameCount(min(AVAudioFramePosition(chunk), remaining))
            guard let buffer = AVAudioPCMBuffer(pcmFormat: src.processingFormat, frameCapacity: n) else {
                throw BridgeError("无法分配裁剪缓冲")
            }
            try src.read(into: buffer, frameCount: n)
            let got = buffer.frameLength
            guard got > 0 else { break }
            try dst.write(from: buffer)
            remaining -= AVAudioFramePosition(got)
        }
        return out
    }

    /// 把混音归一成与模型输出一致的格式（采样率/声道）；已一致时原样返回。
    private func normalizedMix(input: URL, target: AVAudioFormat, workDir: URL) throws -> URL {
        let src = try AVAudioFile(forReading: input, commonFormat: .pcmFormatFloat32, interleaved: false)
        let sf = src.processingFormat
        if abs(sf.sampleRate - target.sampleRate) < 0.5 && sf.channelCount == target.channelCount {
            return input
        }
        guard let converter = AVAudioConverter(from: sf, to: target) else {
            throw BridgeError("无法创建混音格式转换器（\(sf.sampleRate)Hz/\(sf.channelCount)ch → \(target.sampleRate)Hz/\(target.channelCount)ch）")
        }
        let out = workDir.appendingPathComponent("mix_normalized.wav")
        let dst = try AVAudioFile(
            forWriting: out,
            settings: target.settings,
            commonFormat: .pcmFormatFloat32,
            interleaved: false
        )
        let inCap: AVAudioFrameCount = 65536
        let ratio = target.sampleRate / max(sf.sampleRate, 1)
        let outCap = AVAudioFrameCount(Double(inCap) * ratio) + 4096
        guard let inBuf = AVAudioPCMBuffer(pcmFormat: sf, frameCapacity: inCap),
              let outBuf = AVAudioPCMBuffer(pcmFormat: target, frameCapacity: outCap) else {
            throw BridgeError("无法分配混音转换缓冲")
        }
        var inputDone = false
        while true {
            outBuf.frameLength = 0
            var thrown: NSError?
            let status = converter.convert(to: outBuf, error: &thrown) { _, outStatus in
                if inputDone {
                    outStatus.pointee = .endOfStream
                    return nil
                }
                do {
                    inBuf.frameLength = 0
                    try src.read(into: inBuf, frameCount: inCap)
                    if inBuf.frameLength == 0 {
                        inputDone = true
                        outStatus.pointee = .endOfStream
                        return nil
                    }
                    outStatus.pointee = .haveData
                    return inBuf
                } catch {
                    inputDone = true
                    outStatus.pointee = .endOfStream
                    return nil
                }
            }
            if let thrown { throw thrown }
            if outBuf.frameLength > 0 {
                try dst.write(from: outBuf)
            }
            if status == .endOfStream { break }
            if status == .error { throw BridgeError("混音重采样失败") }
        }
        return out
    }

    /// 伴奏 ×1.021；人声 = 原混音 − 补偿后的伴奏；两条都写 16-bit PCM WAV。
    /// 混音先经 AVAudioConverter 归一到伴奏的采样率/声道；写入阶段按帧回报 92%→99% 的细粒度进度。
    private func compensateAndWrite(
        mixURL: URL,
        separated: SeparatedAudioFiles,
        outputDir: URL,
        jobId: String,
        workDir: URL,
        listener: DaijinMdxListener
    ) throws -> (URL, URL) {
        let inst = try AVAudioFile(forReading: separated.instrumental, commonFormat: .pcmFormatFloat32, interleaved: false)
        let format = inst.processingFormat
        let normalizedMixURL = try normalizedMix(input: mixURL, target: format, workDir: workDir)
        let mix = try AVAudioFile(forReading: normalizedMixURL, commonFormat: .pcmFormatFloat32, interleaved: false)
        let vocalsURL = outputDir.appendingPathComponent("\(jobId)_vocals.wav")
        let instURL = outputDir.appendingPathComponent("\(jobId)_instrumental.wav")
        let channels = Int(format.channelCount)
        let settings: [String: Any] = [
            AVFormatIDKey: kAudioFormatLinearPCM,
            AVSampleRateKey: format.sampleRate,
            AVNumberOfChannelsKey: channels,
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

        let totalFrames = max(inst.length, 1)
        let chunk: AVAudioFrameCount = 65536
        var remaining = inst.length
        var mixRemaining = mix.length
        var gain = compensate
        var framesDone: AVAudioFramePosition = 0
        var lastProgress = ProcessInfo.processInfo.systemUptime

        while remaining > 0 {
            try Task.checkCancellation()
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
                for ch in 0..<channels {
                    memset(mixData[ch].advanced(by: readFrames), 0, missing * MemoryLayout<Float>.size)
                }
            }

            for ch in 0..<channels {
                // 伴奏 × 1.021（UVR 导出补偿）
                vDSP_vsmul(instData[ch], 1, &gain, instData[ch], 1, vDSP_Length(got))
                // 人声 = 混音 − 伴奏
                vDSP_vsub(instData[ch], 1, mixData[ch], 1, vocData[ch], 1, vDSP_Length(got))
            }
            try instFile.write(from: instBuf)
            try vocalsFile.write(from: vocBuf)
            remaining -= AVAudioFramePosition(got)
            framesDone += AVAudioFramePosition(got)
            let now = ProcessInfo.processInfo.systemUptime
            if now - lastProgress > 0.12 || remaining <= 0 {
                lastProgress = now
                let frac = Float(framesDone) / Float(totalFrames)
                listener.onProgress(progress: 0.92 + 0.07 * frac, stage: "混音补偿并写回")
            }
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
