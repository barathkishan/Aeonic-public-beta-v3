import SwiftUI
#if os(iOS)
import UIKit

/// Pull to sync with the logo: one line draws it as you pull, its bars light up in turn while your bank is asked,
/// and it's whole once the answer is in.
private struct LogoRefresh: ViewModifier {
    let action: @MainActor () async -> Void
    @Environment(\.accessibilityReduceMotion) private var systemReduce
    private var reduceMotion: Bool { systemReduce || CalmAnimations.never }
    @State private var pull: CGFloat = 0            // how far the page is pulled below its top
    @State private var top: CGFloat?                // the page's normal top inset (it grows while refreshing)
    @State private var idle = true
    @State private var busy = false
    @State private var finished = 0

    func body(content: Content) -> some View {
        content
            .refreshable {
                busy = true
                await action()
                busy = false
                finished += 1
                try? await Task.sleep(for: .seconds(0.35))      // a moment to see it whole
            }
            .onScrollPhaseChange { _, p in idle = p == .idle }
            .onScrollGeometryChange(for: CGFloat.self) { $0.contentInsets.top } action: { _, t in if idle && !busy { top = t } }
            // Stays 0 during normal scrolling, so it costs nothing then.
            .onScrollGeometryChange(for: CGFloat.self) { [top] g in max(0, -g.contentOffset.y - (top ?? g.contentInsets.top)) } action: { _, p in pull = p }
            .overlay(alignment: .top) {
                if pull > 6 {
                    let drawn = busy || finished > 0 && pull < 70 ? 1 : min(1, (pull - 6) / 95)
                    LogoLoader(line: reduceMotion ? 1 : drawn, busy: busy, whole: finished > 0 && !busy)
                        .frame(width: 34, height: 34)
                        .opacity(min(1, Double(pull - 6) / 24))
                        .offset(y: max(4, pull / 2 - 17))
                        .allowsHitTesting(false).accessibilityHidden(true)
                }
            }
            .onChange(of: pull <= 0) { _, home in if home && !busy { finished = 0 } }
            .sensoryFeedback(.success, trigger: finished) { _, n in n > 0 }
    }
}

private struct LogoLoader: View {
    let line: CGFloat
    let busy: Bool
    let whole: Bool
    @Environment(\.accessibilityReduceMotion) private var systemReduce
    private var reduceMotion: Bool { systemReduce || CalmAnimations.never }
    var body: some View {
        ZStack {
            ForEach(0..<LogoBar.count, id: \.self) { i in
                LogoBar(index: i).trim(from: 0, to: line)
                    .stroke(LogoBar.color(i), style: StrokeStyle(lineWidth: 1.4, lineCap: .round, lineJoin: .round))
            }
            if busy && !reduceMotion {
                PhaseAnimator([0, 1, 2]) { lit in
                    ZStack { ForEach(0..<LogoBar.count, id: \.self) { i in LogoBar(index: i).fill(LogoBar.color(i)).opacity(i == lit ? 1 : 0.2) } }
                } animation: { _ in .easeInOut(duration: 0.28) }
                .transition(.opacity)
            }
            AeonicLogo().opacity(whole || (busy && reduceMotion) ? 1 : 0)
        }
        .animation(.easeOut(duration: 0.2), value: busy)
        .animation(.easeOut(duration: 0.2), value: whole)
    }
}
#endif

extension View {
    /// Pull down to refresh, with the logo instead of the usual spinner on iPhone.
    @ViewBuilder func logoRefresh(_ action: @escaping @MainActor () async -> Void) -> some View {
        #if os(iOS)
        modifier(LogoRefresh(action: action))
        #else
        refreshable { await action() }
        #endif
    }
}
