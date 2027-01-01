import Foundation
import NexioShared

/// Kotlin `DaijinIosDownloader` 的 Swift 实现：
/// 每次下载一个独立的 `DownloadJob`（自带 delegate / URLSession / 信号量），因此多个模型并行下载互不干扰；
/// 流式 URLSessionDownloadTask（按字节回调进度，节流在 Kotlin 侧）、120s 请求超时、支持取消；
/// 下载完成后直接 move 到 destPath，由 Kotlin 侧做大小 + SHA256 校验与重试。
final class DaijinDownloadBridge: NSObject, DaijinIosDownloader {

    private var active: [Int: DownloadJob] = [:]
    private var nextId = 0
    private let lock = NSLock()

    func download(url: String, destPath: String, listener: DaijinDownloadListener) -> String {
        guard let u = URL(string: url) else { return "无效的下载地址" }
        let job = DownloadJob(url: u, destPath: destPath, listener: listener)
        lock.lock()
        nextId += 1
        let id = nextId
        active[id] = job
        lock.unlock()
        let result = job.run()
        lock.lock()
        active.removeValue(forKey: id)
        lock.unlock()
        return result
    }

    func cancel() {
        lock.lock()
        let jobs = Array(active.values)
        lock.unlock()
        jobs.forEach { $0.cancel() }
    }
}

private final class DownloadJob: NSObject, URLSessionDownloadDelegate {

    private let url: URL
    private let destPath: String
    private let listener: DaijinDownloadListener
    private let semaphore = DispatchSemaphore(value: 0)
    private let lock = NSLock()
    private var session: URLSession?
    private var task: URLSessionDownloadTask?
    private var errorMessage: String = ""

    init(url: URL, destPath: String, listener: DaijinDownloadListener) {
        self.url = url
        self.destPath = destPath
        self.listener = listener
    }

    func run() -> String {
        let config = URLSessionConfiguration.ephemeral
        config.timeoutIntervalForRequest = 30
        config.timeoutIntervalForResource = 1800
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        config.httpAdditionalHeaders = ["User-Agent": "DaijinVoice/1.0", "Accept": "*/*"]
        let queue = OperationQueue()
        queue.maxConcurrentOperationCount = 1
        let s = URLSession(configuration: config, delegate: self, delegateQueue: queue)
        lock.lock()
        session = s
        lock.unlock()
        let request = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 30)
        let t = s.downloadTask(with: request)
        lock.lock()
        task = t
        lock.unlock()
        t.resume()
        semaphore.wait()
        s.finishTasksAndInvalidate()
        lock.lock()
        let message = errorMessage
        lock.unlock()
        return message
    }

    func cancel() {
        lock.lock()
        task?.cancel()
        lock.unlock()
    }

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didWriteData bytesWritten: Int64,
                    totalBytesWritten: Int64, totalBytesExpectedToWrite: Int64) {
        let total = totalBytesExpectedToWrite > 0 ? totalBytesExpectedToWrite : totalBytesWritten
        listener.onProgress(bytes: totalBytesWritten, total: total)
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
