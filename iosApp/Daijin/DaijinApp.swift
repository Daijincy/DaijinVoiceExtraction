import SwiftUI
import UIKit
import AVFoundation
import NexioShared

/// Swift 桥的强引用持有者（Kotlin 侧只存 weak/对象引用，需要 Swift 自己保活）
final class DaijinBridges {
    static let keepAlive = DaijinKeepAliveBridge()
}

@main
struct DaijinApp: App {
    init() {
        // 与 Android DaijinApplication.onCreate 对应：先注入共享层的平台能力（AppInfo / AppStorage / 语言 / 材质 / 玻璃加速 / 提示条）
        DaijinIosKt.bootstrapDaijinIos()
        // 再注册 Core ML 推理桥（iOS 版不走 ONNX Runtime）、原生触感桥、流式下载桥与后台保活/实时活动桥
        DaijinIosNative.shared.engine = DaijinEngineBridge()
        DaijinIosNative.shared.haptics = DaijinHapticsBridge()
        DaijinIosNative.shared.downloader = DaijinDownloadBridge()
        DaijinIosNative.shared.keepAlive = DaijinBridges.keepAlive
        DaijinIosNative.shared.autoExport = DaijinAutoExportBridge.shared
        // 试听选段 / 分轨回放走 playback 类别：静音键打开时也能听到
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .default)
    }

    var body: some Scene {
        WindowGroup {
            ComposeHostView()
                .ignoresSafeArea() // Compose 自己管状态栏与安全区
                .onOpenURL { url in
                    // 灵动岛 / 锁屏实时活动上的「取消」按钮：daijinvoice://cancel
                    if url.scheme == "daijinvoice", url.host == "cancel" {
                        DaijinBridges.keepAlive.handleCancelURL()
                    }
                }
        }
    }
}

/// 托管 Compose Multiplatform 根控制器（`DaijinRoot`：OOBE + MainShell）。
private struct ComposeHostView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        let controller = DaijinRootKt.mainViewController()
        // 与启动屏（UILaunchScreen → LaunchBackground）同色：冷启动到首帧 Compose 之间不闪白/闪黑
        controller.view.backgroundColor = UIColor { traits in
            traits.userInterfaceStyle == .dark
                ? UIColor(red: 0, green: 0, blue: 0, alpha: 1)
                : UIColor(red: 0xF7 / 255.0, green: 0xF7 / 255.0, blue: 0xF7 / 255.0, alpha: 1)
        }
        return controller
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
