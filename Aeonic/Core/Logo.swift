import SwiftUI

// The Aeonic logo: an A made of three bars that each pass over one and under the next, so it could never exist in
// real life. Drawn from the same coordinates as the app icon.

/// One of the logo's three bars, in a square.
struct LogoBar: Shape {
    let index: Int
    static let count = 3
    /// Corner points on a 200×200 grid: the crossbar, the right leg, the left leg.
    private static let points: [[CGPoint]] = [
        [(151.38, 148), (107.22, 71.5), (100, 84), (129.73, 135.5), (41.4, 135.5), (48.62, 148)],
        [(107.22, 46.5), (63.05, 123), (77.48, 123), (107.22, 71.5), (151.38, 148), (158.6, 135.5)],
        [(41.4, 135.5), (129.73, 135.5), (122.52, 123), (63.05, 123), (107.22, 46.5), (92.78, 46.5)],
    ].map { $0.map { CGPoint(x: $0.0, y: $0.1) } }

    func path(in r: CGRect) -> Path {
        let s = min(r.width, r.height) / 120        // the logo is about 117 wide
        var p = Path()
        p.addLines(Self.points[index].map { CGPoint(x: r.midX + ($0.x - 100) * s, y: r.midY + ($0.y - 97.25) * s) })
        p.closeSubpath()
        return p
    }
    static func color(_ i: Int) -> Color { [Theme.logoLight, Theme.accent, Theme.logoGrey][i] }
}

struct AeonicLogo: View {
    var ground: Color = Theme.bg        // shows through the fine gaps between the bars
    var body: some View {
        GeometryReader { g in
            ZStack {
                ForEach(0..<LogoBar.count, id: \.self) { i in
                    LogoBar(index: i).fill(LogoBar.color(i))
                        .overlay(LogoBar(index: i).stroke(ground, style: StrokeStyle(lineWidth: min(g.size.width, g.size.height) / 48, lineJoin: .round)))
                }
            }
        }
        .aspectRatio(1, contentMode: .fit)
        .accessibilityElement().accessibilityLabel("Aeonic")
    }
}

/// One letter of the wordmark, as a single line that can be drawn in. The A's have no crossbar, like the logo's legs.
struct LogoLetter: Shape {
    let letter: Character
    static let word = Array("AEONIC")
    static func width(_ c: Character) -> CGFloat {
        switch c { case "A": 32; case "E": 24; case "O": 40; case "N": 28; case "I": 4.8; default: 34 }
    }
    func path(in r: CGRect) -> Path {
        let s = r.height / 40
        func p(_ x: CGFloat, _ y: CGFloat) -> CGPoint { CGPoint(x: r.minX + x * s, y: r.minY + y * s) }
        var l = Path()
        switch letter {
        case "A": l.addLines([p(0, 40), p(16, 0), p(32, 40)])
        case "E":
            l.addLines([p(24, 0), p(0, 0), p(0, 40), p(24, 40)]); l.move(to: p(0, 20)); l.addLine(to: p(20, 20))
        case "O":
            l.addArc(center: p(20, 20), radius: 20 * s, startAngle: .degrees(-90), endAngle: .degrees(270), clockwise: false)
        case "N": l.addLines([p(0, 40), p(0, 5), p(28, 35), p(28, 0)])     // its sharp corners end level with the other letters
        case "I": l.move(to: p(2.4, 0)); l.addLine(to: p(2.4, 40))
        default:
            l.addArc(center: p(19.72, 20), radius: 20 * s, startAngle: .degrees(-44.43), endAngle: .degrees(44.43), clockwise: true)
        }
        return l
    }
}

/// "AEONIC" in the logo's own letters.
struct AeonicWordmark: View {
    var height: CGFloat = 20
    var drawn: CGFloat = 1          // 0 = nothing yet, 1 = fully written
    var stagger = 0.0               // seconds between letters while it's being drawn
    var body: some View {
        let s = height / 40
        HStack(spacing: 17 * s) {
            ForEach(Array(LogoLetter.word.enumerated()), id: \.offset) { i, c in
                LogoLetter(letter: c).trim(from: 0, to: drawn)
                    .stroke(Theme.logoLight, style: StrokeStyle(lineWidth: 4.8 * s, lineJoin: .miter, miterLimit: 8))
                    .frame(width: LogoLetter.width(c) * s, height: height)
                    .animation(stagger > 0 ? .easeInOut(duration: 0.42).delay(Double(i) * stagger) : nil, value: drawn)
            }
        }
        .accessibilityElement().accessibilityLabel("Aeonic")
    }
}
