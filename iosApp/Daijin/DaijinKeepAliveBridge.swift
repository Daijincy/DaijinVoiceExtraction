import ActivityKit
import AVFoundation
import UIKit
import UserNotifications
import NexioShared

/// Kotlin `DaijinIosKeepAliveBridge` 的 Swift 实现：
///  1. 实时活动（ActivityKit）：锁屏 + 灵动岛显示分离进度/阶段/剩余时间；
///  2. 后台音频保活：分离期间循环播放静音，配合 UIBackgroundModes: audio 让 App 退到后台/锁屏后仍继续推理；
///  3. 完成时若在后台，发本地通知提醒；
///  4. 灵动岛上的「取消」按钮经 URL Scheme `daijinvoice://cancel` 回到 App，再回调 Kotlin `KeepAliveHooks.onCancel`。
final class DaijinKeepAliveBridge: NSObject, DaijinIosKeepAliveBridge {

    private var activity: Activity<DaijinActivityAttributes>?
    private var silentPlayer: AVAudioPlayer?
    private var lastUpdate = Date.distantPast

    // MARK: - DaijinIosKeepAliveBridge

    func isAvailable() -> Bool {
        true
    }

    func start(title: String, detail: String, liveActivity: Bool, keepAudio: Bool) {
        stopSilentAudio()
        if keepAudio {
            startSilentAudio()
        }
        requestNotificationPermissionIfNeeded()
        guard liveActivity, ActivityAuthorizationInfo().areActivitiesEnabled else { return }
        // 先结束上一场（如有），避免同 App 多场实时活动并存
        if let old = activity {
            let state = DaijinActivityAttributes.ContentState(progress: 0, stage: "已结束", etaText: "")
            Task { await endActivity(old, state: state) }
            activity = nil
        }
        let attributes = DaijinActivityAttributes(title: title, detail: detail)
        let state = DaijinActivityAttributes.ContentState(progress: 0, stage: "准备中", etaText: "")
        do {
            if #available(iOS 16.2, *) {
                let content = ActivityContent(state: state, staleDate: Date().addingTimeInterval(30))
                activity = try Activity<DaijinActivityAttributes>.request(attributes: attributes, content: content, pushType: nil)
            } else {
                activity = try Activity<DaijinActivityAttributes>.request(attributes: attributes, contentState: state, pushType: nil)
            }
        } catch {
            activity = nil
        }
    }

    func update(progress: Float, stage: String, etaSec: Float) {
        guard let activity else { return }
        let p = Double(max(0, min(1, progress)))
        let now = Date()
        // 约 5Hz 节流（写入阶段回调较密）；终态不丢
        if now.timeIntervalSince(lastUpdate) < 0.2 && p < 0.995 { return }
        lastUpdate = now
        let etaText = etaSec > 0 ? formatEta(etaSec) : ""
        let state = DaijinActivityAttributes.ContentState(
            progress: p,
            stage: stage.isEmpty ? "Core ML 推理" : stage,
            etaText: etaText
        )
        Task {
            if #available(iOS 16.2, *) {
                await activity.update(ActivityContent(state: state, staleDate: Date().addingTimeInterval(30)))
            } else {
                await activity.update(using: state)
            }
        }
    }

    func end(done: Bool, message: String) {
        stopSilentAudio()
        let finalState = DaijinActivityAttributes.ContentState(
            progress: done ? 1.0 : 0.0,
            stage: done ? "分离完成" : "已结束",
            etaText: ""
        )
        if let activity {
            Task { await endActivity(activity, state: finalState, keepSeconds: done ? 4 : 1) }
            self.activity = nil
        }
        if done {
            let center = UNUserNotificationCenter.current()
            center.getNotificationSettings { settings in
                guard settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional else { return }
                let content = UNMutableNotificationContent()
                content.title = "分离完成"
                content.body = message.isEmpty ? "分轨已生成，点击查看并导出" : message
                content.sound = .default
                center.add(UNNotificationRequest(
                    identifier: "daijin.done.\(UUID().uuidString)",
                    content: content,
                    trigger: nil
                ))
            }
        }
    }

    /// 由 App 的 `.onOpenURL` 调用：灵动岛 / 锁屏「取消」按钮回到业务层。
    func handleCancelURL() {
        KeepAliveHooks.shared.onCancel?()
    }

    // MARK: - 实时活动生命周期

    private func endActivity(_ activity: Activity<DaijinActivityAttributes>, state: DaijinActivityAttributes.ContentState, keepSeconds: TimeInterval = 1) async {
        if #available(iOS 16.2, *) {
            await activity.end(
                ActivityContent(state: state, staleDate: nil),
                dismissalPolicy: .after(Date().addingTimeInterval(keepSeconds))
            )
        } else {
            await activity.end(using: state, dismissalPolicy: .after(Date().addingTimeInterval(keepSeconds)))
        }
    }

    // MARK: - 后台音频保活（循环静音）

    private func startSilentAudio() {
        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.playback, mode: .default, options: [.mixWithOthers])
            try session.setActive(true)
            let url = try silentFileURL()
            let player = try AVAudioPlayer(contentsOf: url)
            player.numberOfLoops = -1
            player.volume = 0.0
            player.prepareToPlay()
            player.play()
            silentPlayer = player
        } catch {
            silentPlayer = nil
        }
    }

    private func stopSilentAudio() {
        silentPlayer?.stop()
        silentPlayer = nil
    }

    /// 1 秒 44.1kHz 单声道 16-bit 静音 WAV（缓存复用）。
    private func silentFileURL() throws -> URL {
        let fm = FileManager.default
        let dir = try fm.url(for: .cachesDirectory, in: .userDomainMask, appropriateFor: nil, create: true)
        let url = dir.appendingPathComponent("daijin_keepalive_silence.wav")
        if fm.fileExists(atPath: url.path) { return url }
        let sampleRate: UInt32 = 44100
        let dataBytes = Int(sampleRate) * 2
        var data = Data()
        func appendLE<T: FixedWidthInteger>(_ value: T) {
            var v = value.littleEndian
            withUnsafeBytes(of: &v) { data.append(contentsOf: $0) }
        }
        data.append(contentsOf: Array("RIFF".utf8))
        appendLE(UInt32(36 + dataBytes))
        data.append(contentsOf: Array("WAVE".utf8))
        data.append(contentsOf: Array("fmt ".utf8))
        appendLE(UInt32(16))
        appendLE(UInt16(1))
        appendLE(UInt16(1))
        appendLE(sampleRate)
        appendLE(sampleRate * 2)
        appendLE(UInt16(2))
        appendLE(UInt16(16))
        data.append(contentsOf: Array("data".utf8))
        appendLE(UInt32(dataBytes))
        data.append(Data(count: dataBytes))
        try data.write(to: url, options: .atomic)
        return url
    }

    // MARK: - 权限与格式化

    private func requestNotificationPermissionIfNeeded() {
        let center = UNUserNotificationCenter.current()
        center.getNotificationSettings { settings in
            guard settings.authorizationStatus == .notDetermined else { return }
            center.requestAuthorization(options: [.alert, .sound]) { _, _ in }
        }
    }

    private func formatEta(_ sec: Float) -> String {
        let total = max(0, Int(sec))
        if total >= 3600 {
            return String(format: "%d:%02d:%02d", total / 3600, (total % 3600) / 60, total % 60)
        }
        return String(format: "%d:%02d", total / 60, total % 60)
    }
}
