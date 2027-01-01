import Foundation
import NexioShared

/// Kotlin `DaijinIosDownloader` 的 Swift 实现：
/// 流式 URLSessionDownloadTask（按字节回调进度，60ms 节流在 Kotlin 侧）、120s 请求超时、支持取消；
/// 下载完成后直接 move 到 destPath，由 Kotlin 侧做大小 + SHA256 校验与重试。
final class DaijinDownloadBridge: NSObject, DaijinIosDownloader, URLSessionDownloadDelegate {

    private var task: URLSessionDownloadTask?
    private var session: URLSession?
    private var listener: DaijinDownloadListener?
    private var destPath: String = ""
    private var errorMessage: String = ""
    private let semaphore = DispatchSemaphore(value: 0)
    private let lock = NSLock()

    func download(url: String, destPath: String, listener: DaijinDownloadListener) -> String {
        guard let u = URL(string: url) else { return "无效的下载地址" }
        lock.lock()
        self.destPath = destPath
        self.listener = listener
        self.errorMessage = ""
        lock.unlock()

        let config = URLSessionConfiguration.default
        config.timeoutIntervalForRequest = 120
        config.timeoutIntervalForResource = 300
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        let queue = OperationQueue()
        queue.maxConcurrentOperationCount = 1
        let s = URLSession(configuration: config, delegate: self, delegateQueue: queue)
        lock.lock()
        session = s
        lock.unlock()
        let t = s.downloadTask(with: u)
        task = t
        t.resume()
        semaphore.wait()
        s.finishTasksAndInvalidate()
        lock.lock()
        let message = errorMessage
        lock.unlock()
        return message
    }

    func cancel() {
        task?.cancel()
    }

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didWriteData bytesWritten: Int64,
                    totalBytesWritten: Int64, totalBytesExpectedToWrite: Int64) {
        let total = totalBytesExpectedToWrite > 0 ? totalBytesExpectedToWrite : totalBytesWritten
        listener?.onProgress(bytes: totalBytesWritten, total: total)
    }

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didFinishDownloadingTo location: URL) {
        if let http = downloadTask.response as? HTTPURLResponse, !(200...299).contains(http.statusCode) {
            lock.lock()
            errorMessage = "HTTP \(http.statusCode)"
            lock.unlock()
            return
        }
        do {
            let dest = URL(fileURLWithPath: destPath)
            try FileManager.default.createDirectory(at: dest.deletingLastPathComponent(), withIntermediateDirectories: true)
            if FileManager.default.fileExists(atPath: dest.path) {
                try FileManager.default.removeItem(at: dest)
            }
            try FileManager.default.moveItem(at: location, to: dest)
        } catch {
            lock.lock()
            errorMessage = "写入失败：\(error.localizedDescription)"
            lock.unlock()
        }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        if let error {
            lock.lock()
            if (error as NSError).code == NSURLErrorCancelled {
                errorMessage = "已取消"
            } else {
                errorMessage = error.localizedDescription
            }
            lock.unlock()
        }
        semaphore.signal()
    }
}
