import ActivityKit
import SwiftUI
import WidgetKit

@main
struct DaijinLiveActivityBundle: WidgetBundle {
    var body: some Widget {
        DaijinLiveActivityWidget()
    }
}

struct DaijinLiveActivityWidget: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: DaijinActivityAttributes.self) { context in
            LockScreenView(context: context)
                .activityBackgroundTint(Color(red: 0.07, green: 0.08, blue: 0.11))
                .activitySystemActionForegroundColor(.white)
        } dynamicIsland: { context in
            let pct = Int((context.state.progress * 100).rounded())
            return DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    Image(systemName: "waveform.circle.fill")
                        .font(.title2)
                        .foregroundStyle(Color(red: 0.43, green: 0.66, blue: 1.0))
                        .padding(.leading, 4)
                }
                DynamicIslandExpandedRegion(.trailing) {
                    Text("\(pct)%")
                        .font(.title3.bold())
                        .monospacedDigit()
                        .foregroundStyle(.white)
                        .padding(.trailing, 4)
                }
                DynamicIslandExpandedRegion(.center) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(context.attributes.title)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(.white)
                            .lineLimit(1)
                        Text(context.state.stage)
                            .font(.caption)
                            .foregroundStyle(.white.opacity(0.7))
                            .lineLimit(1)
                    }
                }
                DynamicIslandExpandedRegion(.bottom) {
                    VStack(spacing: 8) {
                        ProgressView(value: context.state.progress)
                            .progressViewStyle(.linear)
                            .tint(Color(red: 0.43, green: 0.66, blue: 1.0))
                        HStack {
                            if !context.state.etaText.isEmpty {
                                Label("剩余 \(context.state.etaText)", systemImage: "clock")
                                    .font(.caption)
                                    .foregroundStyle(.white.opacity(0.75))
                            }
                            Spacer()
                            Link(destination: URL(string: "daijinvoice://cancel")!) {
                                Label("取消", systemImage: "xmark.circle.fill")
                                    .font(.caption.weight(.medium))
                                    .foregroundStyle(.red)
                            }
                        }
                    }
                    .padding(.horizontal, 4)
                }
            } compactLeading: {
                Image(systemName: "waveform")
                    .foregroundStyle(Color(red: 0.43, green: 0.66, blue: 1.0))
            } compactTrailing: {
                Text("\(pct)%")
                    .font(.caption2.bold())
                    .monospacedDigit()
                    .foregroundStyle(.white)
            } minimal: {
                Gauge(value: context.state.progress) {
                    Image(systemName: "waveform")
                }
                .gaugeStyle(.accessoryCircularCapacity)
                .tint(Color(red: 0.43, green: 0.66, blue: 1.0))
            }
        }
    }
}

private struct LockScreenView: View {
    let context: ActivityViewContext<DaijinActivityAttributes>

    var body: some View {
        let pct = Int((context.state.progress * 100).rounded())
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Image(systemName: "waveform.circle.fill")
                    .font(.title3)
                    .foregroundStyle(Color(red: 0.43, green: 0.66, blue: 1.0))
                VStack(alignment: .leading, spacing: 1) {
                    Text(context.attributes.title)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.white)
                        .lineLimit(1)
                    Text(context.attributes.detail)
                        .font(.caption2)
                        .foregroundStyle(.white.opacity(0.6))
                        .lineLimit(1)
                }
                Spacer()
                Text("\(pct)%")
                    .font(.title3.bold())
                    .monospacedDigit()
                    .foregroundStyle(.white)
            }
            ProgressView(value: context.state.progress)
                .progressViewStyle(.linear)
                .tint(Color(red: 0.43, green: 0.66, blue: 1.0))
            HStack {
                Text(context.state.stage)
                    .font(.caption)
                    .foregroundStyle(.white.opacity(0.75))
                    .lineLimit(1)
                Spacer()
                if !context.state.etaText.isEmpty {
                    Text("剩余 \(context.state.etaText)")
                        .font(.caption)
                        .monospacedDigit()
                        .foregroundStyle(.white.opacity(0.75))
                }
            }
        }
        .padding(16)
    }
}
