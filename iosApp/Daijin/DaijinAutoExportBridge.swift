import Foundation
import UniformTypeIdentifiers
import UIKit
import NexioShared

/// Kotlin `DaijinIosAutoExportBridge` 的 Swift 实现：
/// 用系统文件夹选择器选一次导出目录 → 存 security-scoped bookmark（UserDefaults）→
/// 任务完成后自动把分轨（WAV/M4A）按设置好的文件名拷进该目录。
final class DaijinAutoExportBridge: NSObject, DaijinIosAutoExportBridge, UIDocumentPickerDelegate {

    static let shared = DaijinAutoExportBridge()

    private let bookmarkKey = "daijin_auto_export_folder_bookmark"
    private let nameKey = "daijin_auto_export_folder_name"
    private var pendingPick: ((Bool) -> Void)?
    private var pickerDelegate: DaijinAutoExportBridge?

    func pickFolder() -> Bool {
        // 可能从后台线程调用（Kotlin 侧在 IO 线程等待）：UIKit 展示必须切主线程，调用线程用信号量等待选择结果
        let sem = DispatchSemaphore(value: 0)
        let delegate = DaijinAutoExportBridge()
        var picked = false
        DispatchQueue.main.async {
            guard let host = self.topViewController() else {
                sem.signal()
                return
            }
            let picker = UIDocumentPickerViewController(forOpeningContentTypes: [UTType.folder], asCopy: false)
            picker.allowsMultipleSelection = false
            picker.delegate = delegate
            self.pickerDelegate = delegate
            delegate.pendingPick = { ok in
                picked = ok
                sem.signal()
            }
            host.presentViewController(picker, animated: true, completion: nil)
        }
        _ = sem.wait(timeout: .now() + 300)
        DispatchQueue.main.async { if self.pickerDelegate === delegate { self.pickerDelegate = nil } }
        return picked
    }

    func hasFolder() -> Bool {
        return resolveFolder() != nil
    }

    func folderName() -> String {
        return UserDefaults.standard.string(forKey: nameKey) ?? ""
    }

    func clearFolder() {
        UserDefaults.standard.removeObject(forKey: bookmarkKey)
        UserDefaults.standard.removeObject(forKey: nameKey)
    }

    func exportFiles(paths: [String], names: [String]) -> Bool {
        guard let (url, scoped) = resolveFolder() else { return false }
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        let fm = FileManager.default
        var allOk = true
        for (i, srcPath) in paths.enumerated() {
            let name = i < names.count && !names[i].isEmpty ? names[i] : ((srcPath as NSString).lastPathComponent)
            let dst = url.appendingPathComponent(name)
            do {
                if fm.fileExists(atPath: dst.path) { try fm.removeItem(at: dst) }
                try fm.copyItem(at: URL(fileURLWithPath: srcPath), to: dst)
            } catch {
                allOk = false
            }
        }
        return allOk
    }

    // MARK: - UIDocumentPickerDelegate

    func documentPicker(_ controller: UIDocumentPickerViewController, didPickDocumentsAt urls: [URL]) {
        guard let url = urls.first else {
            pendingPick?(false)
            pendingPick = nil
            return
        }
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        do {
            let bookmark = try url.bookmarkData(
                options: .minimalBookmark,
                includingResourceValuesForKeys: nil,
                relativeTo: nil
            )
            UserDefaults.standard.set(bookmark, forKey: bookmarkKey)
            UserDefaults.standard.set(url.lastPathComponent, forKey: nameKey)
            pendingPick?(true)
        } catch {
            pendingPick?(false)
        }
        pendingPick = nil
    }

    func documentPickerWasCancelled(_ controller: UIDocumentPickerViewController) {
        pendingPick?(false)
        pendingPick = nil
    }

    // MARK: - Helpers

    private func resolveFolder() -> (URL, Bool)? {
        guard let data = UserDefaults.standard.data(forKey: bookmarkKey) else { return nil }
        var stale = false
        do {
            let url = try URL(
                resolvingBookmarkData: data,
                options: [],
                relativeTo: nil,
                bookmarkDataIsStale: &stale
            )
            let scoped = url.startAccessingSecurityScopedResource()
            if stale {
                // 目录移动过：重新生成 bookmark
                if let fresh = try? url.bookmarkData(options: .minimalBookmark, includingResourceValuesForKeys: nil, relativeTo: nil) {
                    UserDefaults.standard.set(fresh, forKey: bookmarkKey)
                }
            }
            return (url, scoped)
        } catch {
            return nil
        }
    }

    private func topViewController() -> UIViewController? {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        let window = scenes.flatMap { $0.windows }.first { $0.isKeyWindow } ?? scenes.first?.windows.first
        var top = window?.rootViewController
        while let presented = top?.presentedViewController { top = presented }
        return top
    }
}
