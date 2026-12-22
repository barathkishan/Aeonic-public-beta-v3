import SwiftUI
#if os(iOS)
import UIKit
#endif

/// The app's colour scheme: one of five, or your own colour. The logo, app icon, opening, buttons, charts and widgets
/// all follow it. The background is always black in dark mode.
struct Palette: Identifiable, Equatable {
    let id: String
    let name: String
    let light: UInt32           // the logo's three bars; the middle one is also the colour of everything you can tap
    let main: UInt32
    let deep: UInt32
    var icon: String?           // the matching app icon; nil is the one the app comes with
    /// What the cards are tinted with in dark mode; normally the main colour. Every scheme tints them equally.
    var tone: UInt32?

    static let all = [
        Palette(id: "mint", name: "Mint", light: 0xFFFFFF, main: 0x3FE0A2, deep: 0x575F5B, icon: nil),
        Palette(id: "blue", name: "Blue", light: 0xFFFFFF, main: 0x4B8DFF, deep: 0x5A5C63, icon: "IconBlue"),
        Palette(id: "aurora", name: "Aurora", light: 0xB9FFE1, main: 0x4FCBFF, deep: 0x7C6CFF, icon: "IconAurora"),
        Palette(id: "dusk", name: "Dusk", light: 0xFFD8A8, main: 0xB98CFF, deep: 0xF0728F, icon: "IconDusk"),
        Palette(id: "silver", name: "Silver", light: 0xFFFFFF, main: 0xC9CCD1, deep: 0x6C7076, icon: "IconSilver"),
    ]
    /// Simple colours for a scheme of your own. Each has an app icon to match.
    static let simple: [(name: String, hex: UInt32)] = [
        ("Red", 0xFF5A52), ("Orange", 0xFF9534), ("Yellow", 0xFFD23F), ("Lime", 0xB9E84A), ("Green", 0x34D05C),
        ("Teal", 0x2CCBBB), ("Sky", 0x62C8FF), ("Indigo", 0x7C83FF), ("Purple", 0xB57BFF), ("Pink", 0xFF6FB0),
    ]
    static func own(_ hex: UInt32) -> Palette {
        Palette(id: "own-" + String(format: "%06X", hex), name: "Your own", light: 0xFFFFFF, main: hex, deep: 0x5A5C63, icon: "Icon" + nearest(hex))
    }

    // MARK: The one in use, shared with the widgets

    static let key = "palette"
    static var store: UserDefaults {
        #if os(iOS)
        UserDefaults(suiteName: WidgetSnapshot.group) ?? .standard
        #else
        .standard
        #endif
    }
    static func from(_ id: String?) -> Palette {
        if let id, id.hasPrefix("own-"), let h = UInt32(id.dropFirst(4), radix: 16) { return own(h) }
        return all.first { $0.id == id } ?? all[0]
    }
    nonisolated(unsafe) static var current = Shades(from(store.string(forKey: key)))
    static func use(_ p: Palette) { store.set(p.id, forKey: key); current = Shades(p) }

    // MARK: Working with colours

    private static func parts(_ h: UInt32) -> [Double] { [16, 8, 0].map { Double((h >> $0) & 0xFF) / 255 } }
    private static func hex(_ v: [Double]) -> UInt32 { v.reduce(0) { $0 << 8 | UInt32((min(1, max(0, $1)) * 255).rounded()) } }
    static func luminance(_ h: UInt32) -> Double {
        zip(parts(h).map { $0 <= 0.04045 ? $0 / 12.92 : pow(($0 + 0.055) / 1.055, 2.4) }, [0.2126, 0.7152, 0.0722]).reduce(0) { $0 + $1.0 * $1.1 }
    }
    static func contrast(_ a: UInt32, _ b: UInt32) -> Double {
        let x = luminance(a), y = luminance(b); return (max(x, y) + 0.05) / (min(x, y) + 0.05)
    }
    /// The same colour, darkened until it can be read on white, or lightened until it can be read on black.
    static func readable(_ h: UInt32, on ground: UInt32) -> UInt32 {
        let aim = ground == 0 ? 1.0 : 0.0
        var v = parts(h)
        for _ in 0..<60 where contrast(hex(v), ground) < 4.6 { v = v.map { $0 + (aim - $0) * 0.05 } }
        return hex(v)
    }
    static func mix(_ a: UInt32, _ b: UInt32, _ part: Double) -> UInt32 { hex(zip(parts(a), parts(b)).map { $0 + ($1 - $0) * part }) }
    /// A tinted dark surface that's never brighter than `upTo`, so cards are equally dark in every scheme.
    static func surface(_ base: UInt32, _ tone: UInt32, _ part: Double, upTo: Double) -> UInt32 {
        var v = parts(mix(base, tone, part))
        for _ in 0..<60 where luminance(hex(v)) > upTo { v = v.map { $0 * 0.97 } }
        return hex(v)
    }
    static func vivid(_ h: UInt32) -> Bool { hue(h).vivid > 0.25 }
    private static func hue(_ h: UInt32) -> (hue: Double, vivid: Double) {
        let v = parts(h), hi = v.max()!, d = hi - v.min()!
        guard d > 0 else { return (0, 0) }
        let x = hi == v[0] ? (v[1] - v[2]) / d : hi == v[1] ? 2 + (v[2] - v[0]) / d : 4 + (v[0] - v[1]) / d
        return ((x * 60 + 360).truncatingRemainder(dividingBy: 360), hi > 0 ? d / hi : 0)
    }
    /// iOS only allows icons that come with the app, so your own colour gets the closest one.
    static func nearest(_ h: UInt32) -> String {
        let me = hue(h)
        if me.vivid < 0.15 { return "Silver" }
        let options = simple + [("Blue", 0x4B8DFF)]
        return options.min { a, b in
            func gap(_ o: UInt32) -> Double { let d = abs(hue(o).hue - me.hue); return min(d, 360 - d) }
            return gap(a.hex) < gap(b.hex)
        }!.name
    }
}

/// A scheme's colours, worked out once for dark and light mode.
struct Shades {
    let palette: Palette
    let card: Color, raised: Color, second: Color
    let accent: Color, onAccent: Color, logoLight: Color, logoDeep: Color, bright: Color, dark: Color
    init(_ p: Palette) {
        palette = p
        let onBlack = Palette.readable(p.main, on: 0), onWhite = Palette.readable(p.main, on: 0xFFFFFF)
        accent = .dynamic(light: Color(hex: onWhite), dark: Color(hex: onBlack))
        onAccent = .dynamic(light: .white, dark: Palette.luminance(onBlack) > 0.18 ? .black : .white)
        logoLight = .dynamic(light: .black, dark: Color(hex: p.light))
        logoDeep = Color(hex: p.deep)
        card = .dynamic(light: .white, dark: Color(hex: Palette.surface(0x131316, p.tone ?? p.main, 0.09, upTo: 0.0105)))
        raised = .dynamic(light: Color(hex: 0xF0F0F3), dark: Color(hex: Palette.surface(0x242428, p.tone ?? p.main, 0.15, upTo: 0.028)))
        // A real second colour if the scheme has one, otherwise a paler (or greyer) version of the first.
        let twin = Palette.vivid(p.deep) || !Palette.vivid(p.main)
        second = .dynamic(light: Color(hex: twin ? Palette.readable(p.deep, on: 0xFFFFFF) : Palette.mix(onWhite, 0xFFFFFF, 0.4)),
                          dark: Color(hex: twin ? Palette.readable(p.deep, on: 0) : Palette.mix(onBlack, 0xFFFFFF, 0.55)))
        bright = Color(hex: onBlack); dark = Color(hex: onWhite)
    }
}
