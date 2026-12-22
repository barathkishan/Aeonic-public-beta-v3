#if os(iOS)
import SwiftUI
import UIKit

/// Launch: one fine line draws the impossible A while colour flows into it, and the name writes itself underneath.
/// Drawn with Core Animation, so it runs outside the app's own work: loading your data can't make it stutter.
/// Always on the dark ground of the launch screen, so nothing flashes in between.
struct SplashView: View {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    var onFinished: () -> Void = {}
    var body: some View {
        ZStack {
            LaunchLayout.ground.ignoresSafeArea()
            LaunchDrawing(still: reduceMotion || CalmAnimations.never, onFinished: onFinished)
                .frame(width: LaunchLayout.size.width, height: LaunchLayout.size.height)
                .offset(y: LaunchLayout.offset)
        }
        .overlay(alignment: .bottom) { ParallaxCredit().padding(.bottom, LaunchLayout.credit) }
        .environment(\.colorScheme, .dark)
        .accessibilityElement(children: .ignore).accessibilityLabel("Aeonic")
    }
}

/// Where the logo and name stand. The lock screen uses the same places, so going from one to the other moves nothing.
enum LaunchLayout {
    static let logo: CGFloat = 132, gap: CGFloat = 34, word: CGFloat = 19, offset: CGFloat = -20, credit: CGFloat = 28
    static let size = CGSize(width: 220, height: logo + gap + word)
    static let ground = Color.black
}

private struct LaunchDrawing: UIViewRepresentable {
    let still: Bool
    let onFinished: () -> Void
    func makeUIView(context: Context) -> LaunchCanvas {
        let v = LaunchCanvas(frame: CGRect(origin: .zero, size: LaunchLayout.size))
        v.overrideUserInterfaceStyle = .dark
        v.still = still; v.onFinished = onFinished
        return v
    }
    func updateUIView(_ v: LaunchCanvas, context: Context) {}
}

final class LaunchCanvas: UIView {
    var still = false
    var onFinished: () -> Void = {}
    private var lines: [CAShapeLayer] = [], fills: [CAShapeLayer] = [], letters: [CAShapeLayer] = []
    private var started = false

    override init(frame: CGRect) {
        super.init(frame: frame)
        isUserInteractionEnabled = false
        let dark = UITraitCollection(userInterfaceStyle: .dark)
        func color(_ c: Color) -> CGColor { UIColor(c).resolvedColor(with: dark).cgColor }
        let box = CGRect(x: (frame.width - LaunchLayout.logo) / 2, y: 0, width: LaunchLayout.logo, height: LaunchLayout.logo)
        for i in 0..<LogoBar.count {
            let path = LogoBar(index: i).path(in: box).cgPath
            let fill = CAShapeLayer(); fill.path = path; fill.fillColor = color(LogoBar.color(i))
            fill.strokeColor = color(LaunchLayout.ground); fill.lineWidth = LaunchLayout.logo / 48; fill.lineJoin = .round
            let line = CAShapeLayer(); line.path = path; line.fillColor = nil; line.strokeColor = color(LogoBar.color(i))
            line.lineWidth = 1.8; line.lineCap = .round; line.lineJoin = .round; line.opacity = 0
            fills.append(fill); lines.append(line)
        }
        (fills + lines).forEach(layer.addSublayer)
        let s = LaunchLayout.word / 40, widths = LogoLetter.word.map { LogoLetter.width($0) * s }
        var x = (frame.width - widths.reduce(0, +) - 17 * s * CGFloat(widths.count - 1)) / 2
        for (c, w) in zip(LogoLetter.word, widths) {
            let l = CAShapeLayer()
            l.path = LogoLetter(letter: c).path(in: CGRect(x: x, y: LaunchLayout.logo + LaunchLayout.gap, width: w, height: LaunchLayout.word)).cgPath
            l.fillColor = nil; l.strokeColor = color(Theme.logoLight); l.lineWidth = 4.8 * s; l.lineJoin = .miter; l.miterLimit = 8
            layer.addSublayer(l); letters.append(l)
            x += w + 17 * s
        }
    }
    required init?(coder: NSCoder) { fatalError() }

    override func didMoveToWindow() {
        super.didMoveToWindow()
        guard window != nil, !started else { return }
        started = true
        let now = CACurrentMediaTime()
        func run(_ l: CALayer, _ key: String, _ from: Double, _ to: Double, at t: Double, for d: Double) {
            let a = CABasicAnimation(keyPath: key)
            a.fromValue = from; a.toValue = to; a.duration = d; a.beginTime = l.convertTime(now, from: nil) + t
            a.fillMode = .both; a.isRemovedOnCompletion = false
            a.timingFunction = CAMediaTimingFunction(controlPoints: 0.45, 0, 0.2, 1)
            l.add(a, forKey: key)
        }
        CATransaction.begin()
        CATransaction.setCompletionBlock { [weak self] in self?.onFinished() }
        if still {
            run(layer, "opacity", 0, 1, at: 0, for: 0.35)
        } else {
            for l in lines { run(l, "strokeEnd", 0, 1, at: 0.02, for: 0.7); let o = CAKeyframeAnimation(keyPath: "opacity")
                o.values = [1, 1, 0]; o.keyTimes = [0, 0.62, 1]; o.duration = 0.95; o.beginTime = l.convertTime(now, from: nil); o.fillMode = .both; o.isRemovedOnCompletion = false
                l.add(o, forKey: "opacity") }
            for (i, f) in fills.enumerated() { run(f, "opacity", 0, 1, at: 0.42 + Double(i) * 0.05, for: 0.42) }
            for (i, l) in letters.enumerated() { run(l, "strokeEnd", 0, 1, at: 0.15 + Double(i) * 0.035, for: 0.5) }
            run(layer, "zPosition", 0, 0, at: 0, for: 1.05)       // a short beat with everything in place
        }
        CATransaction.commit()
    }
}
#endif
