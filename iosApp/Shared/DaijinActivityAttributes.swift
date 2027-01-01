import ActivityKit
import Foundation

/// 实时活动（锁屏 + 灵动岛）共享的数据模型：主 App 启动/更新，Widget 扩展渲染。
public struct DaijinActivityAttributes: ActivityAttributes {
    public struct ContentState: Codable, Hashable {
        public var progress: Double
        public var stage: String
        public var etaText: String

        public init(progress: Double, stage: String, etaText: String) {
            self.progress = progress
            self.stage = stage
            self.etaText = etaText
        }
    }

    public var title: String
    public var detail: String

    public init(title: String, detail: String) {
        self.title = title
        self.detail = detail
    }
}
