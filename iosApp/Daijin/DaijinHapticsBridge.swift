import UIKit
import NexioShared

/// Kotlin `DaijinIosHaptics` 的 Swift 实现：系统原生触感（取代 Compose LocalHapticFeedback，受设置开关统一控制）。
final class DaijinHapticsBridge: NSObject, DaijinIosHaptics {

    func impact(kind: String) {
        let style: UIImpactFeedbackGenerator.FeedbackStyle
        switch kind {
        case "medium": style = .medium
        case "rigid": style = .rigid
        case "soft": style = .soft
        default: style = .light
        }
        let generator = UIImpactFeedbackGenerator(style: style)
        generator.prepare()
        generator.impactOccurred()
    }

    func notify(kind: String) {
        let type: UINotificationFeedbackGenerator.FeedbackType
        switch kind {
        case "success": type = .success
        case "warning": type = .warning
        default: type = .error
        }
        let generator = UINotificationFeedbackGenerator()
        generator.prepare()
        generator.notificationOccurred(type)
    }

    func selection() {
        let generator = UISelectionFeedbackGenerator()
        generator.prepare()
        generator.selectionChanged()
    }
}
