import SwiftUI
import WidgetKit

/// The scheme you chose in the app, for the widgets. Read afresh each time a widget is drawn.
enum Theme {
    static var shades: Shades { Shades(Palette.from(Palette.store.string(forKey: Palette.key))) }
    static let bg = Color.dynamic(light: .white, dark: .black)
    static var accent: Color { shades.accent }
    static var logoLight: Color { shades.logoLight }
    static var logoGrey: Color { shades.logoDeep }
    static let bad = Color.dynamic(light: Color(hex: 0xC62828), dark: Color(hex: 0xFF6B6B))
}
extension Color {
    static func dynamic(light: Color, dark: Color) -> Color {
        Color(uiColor: UIColor { $0.userInterfaceStyle == .dark ? UIColor(dark) : UIColor(light) })
    }
    init(hex: UInt32) {
        self.init(.sRGB, red: Double((hex >> 16) & 0xFF) / 255, green: Double((hex >> 8) & 0xFF) / 255, blue: Double(hex & 0xFF) / 255)
    }
}

struct DayEntry: TimelineEntry {
    let date: Date
    let data: WidgetSnapshot?
}

struct DayProvider: TimelineProvider {
    static let sample = WidgetSnapshot(money: 870, bills: 435, toSave: 200, lastDay: {
        let c = Calendar(identifier: .gregorian), d = c.dateComponents([.year, .month, .day], from: c.date(byAdding: .day, value: 12, to: Date())!)
        return String(format: "%04d-%02d-%02d", d.year!, d.month!, d.day!)
    }(), payday: true, hasBank: true, synced: Date())

    func placeholder(in context: Context) -> DayEntry { DayEntry(date: Date(), data: Self.sample) }
    func getSnapshot(in context: Context, completion: @escaping (DayEntry) -> Void) {
        completion(DayEntry(date: Date(), data: WidgetSnapshot.load() ?? (context.isPreview ? Self.sample : nil)))
    }
    /// One entry per day, so the amount moves on at midnight even if you don't open the app.
    func getTimeline(in context: Context, completion: @escaping (Timeline<DayEntry>) -> Void) {
        let s = WidgetSnapshot.load(), c = Calendar.current, today = c.startOfDay(for: Date())
        let later = (1...7).compactMap { c.date(byAdding: .day, value: $0, to: today) }
        completion(Timeline(entries: ([Date()] + later).map { DayEntry(date: $0, data: s) }, policy: .atEnd))
    }
}

/// What every size says, worked out once.
private struct Reading {
    enum Kind { case none, over, short, last, day }
    let kind: Kind, amount: Double, until: String, bills: Double, toSave: Double, money: Double, free: Double, days: Int, old: String?, noRent: Bool

    init(_ e: DayEntry) {
        let s = e.data, n = s?.days(on: e.date) ?? 0
        noRent = s?.rentLeftOut != nil
        days = n; bills = s?.bills ?? 0; toSave = s?.toSave ?? 0; money = s?.money ?? 0; free = s?.free ?? 0
        until = s?.until.map { $0.formatted(.dateTime.day().month(.abbreviated).locale(Locale(identifier: "en_GB"))) } ?? ""
        if s == nil || (s!.money == 0 && !s!.hasBank) { kind = .none; amount = 0 }
        else if n == 0 { kind = .over; amount = 0 }
        else if free < 0 { kind = .short; amount = -free }
        else if n == 1 { kind = .last; amount = free }          // the last day: simply what's left
        else { kind = .day; amount = free / Double(n) }
        // Old numbers say so, instead of pretending to be today's.
        old = s?.synced.flatMap { e.date.timeIntervalSince($0) > 2 * 86400 ? "Synced \($0.formatted(.dateTime.day().month(.abbreviated).locale(Locale(identifier: "en_GB"))))" : nil }
    }
    /// Whole euros, rounded down, so it never promises more than there is. What's missing is rounded up.
    static func euro(_ v: Double, up: Bool = false) -> String {
        "€" + Int(up ? v.rounded(.up) : v.rounded(.down)).formatted(.number.locale(Locale(identifier: "en_GB")))
    }
    var big: String { Self.euro(amount, up: kind == .short) }
    var caption: String {
        switch kind {
        case .none: "Open Autarkic to start"
        case .over: "Open Autarkic for a fresh amount"
        case .short: "short until \(until)"
        case .last: "left for today"
        case .day: "a day until \(until)"
        }
    }
    var hasAmount: Bool { kind != .none && kind != .over }
}

struct PerDayView: View {
    @Environment(\.widgetFamily) private var family
    let entry: DayEntry
    var body: some View {
        let r = Reading(entry)
        switch family {
        case .accessoryInline:
            if r.hasAmount { Text("\(r.big) \(r.kind == .day ? "a day" : r.kind == .last ? "left today" : "short")").privacySensitive() } else { Text("Open Autarkic") }
        case .accessoryCircular: circle(r)
        case .accessoryRectangular: rectangle(r)
        case .systemMedium: medium(r)
        default: small(r)
        }
    }

    // MARK: Lock Screen

    private func circle(_ r: Reading) -> some View {
        ZStack {
            AccessoryWidgetBackground()
            if r.hasAmount {
                VStack(spacing: -1) {
                    Text(r.big).font(.system(size: 19, weight: .bold, design: .rounded)).minimumScaleFactor(0.55).lineLimit(1).privacySensitive()
                    Text(r.kind == .day ? "a day" : r.kind == .last ? "today" : "short").font(.system(size: 10, weight: .medium))
                }
                .padding(.horizontal, 5)
            } else { logo.padding(14) }
        }
        .widgetAccentable()
        .accessibilityElement(children: .ignore).accessibilityLabel("\(r.hasAmount ? r.big : "") \(r.caption)")
    }

    private func rectangle(_ r: Reading) -> some View {
        VStack(alignment: .leading, spacing: 1) {
            if r.hasAmount {
                Text("\(r.big)\(r.kind == .day ? " a day" : "")").font(.system(size: 22, weight: .bold, design: .rounded)).widgetAccentable().privacySensitive()
                Text(r.kind == .day ? "until \(r.until)" : r.caption).font(.system(size: 14, weight: .medium))
                if let o = r.old { Text(o).font(.system(size: 12)).foregroundStyle(.secondary) }
                else if r.kind == .day { Text("\(Reading.euro(r.free)) in total").font(.system(size: 13)).foregroundStyle(.secondary).privacySensitive() }
            } else { Text("Autarkic").font(.headline).widgetAccentable(); Text(r.caption).font(.system(size: 13)) }
        }
        .lineLimit(1).minimumScaleFactor(0.7)
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    // MARK: Home Screen

    private var logo: some View {
        ZStack { ForEach(0..<LogoBar.count, id: \.self) { i in LogoBar(index: i).fill(LogoBar.color(i)) } }.aspectRatio(1, contentMode: .fit)
    }

    private func amount(_ r: Reading) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            if r.hasAmount {
                Text(r.big).font(.system(size: 44, weight: .bold, design: .rounded)).monospacedDigit().minimumScaleFactor(0.5)
                    .foregroundStyle(r.kind == .short ? Theme.bad : .primary).widgetAccentable().privacySensitive()
                    .contentTransition(.numericText(value: r.amount))
            }
            Text(r.caption).font(.subheadline.weight(.medium)).foregroundStyle(.secondary).minimumScaleFactor(0.75)
                .lineLimit(r.hasAmount ? 1 : 3)
        }
    }

    private func small(_ r: Reading) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack {
                logo.frame(width: 26, height: 26)
                Spacer()
                if let o = r.old { Text(o).font(.caption2).foregroundStyle(.secondary) }
            }
            Spacer(minLength: 4)
            amount(r)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
    }

    /// The same amount, and how it's worked out.
    private func medium(_ r: Reading) -> some View {
        HStack(spacing: 18) {
            small(r)
            if r.hasAmount {
                VStack(spacing: 9) {
                    line("Bank and cash", r.money)
                    line(r.noRent ? "Bills, not rent" : "Bills to come", -r.bills)
                    line("To save", -r.toSave)
                    Divider()
                    line(r.kind == .short ? "Missing" : "To spend", r.kind == .short ? r.amount : r.free, strong: true, up: r.kind == .short)
                }
                .frame(maxWidth: .infinity)
            }
        }
    }

    private func line(_ label: String, _ v: Double, strong: Bool = false, up: Bool = false) -> some View {
        HStack(spacing: 6) {
            Text(label).foregroundStyle(strong ? .primary : .secondary)
            Spacer(minLength: 4)
            // Money in is rounded down and money out is rounded up, like the total.
            Text((v < 0 ? "−" : "") + Reading.euro(abs(v), up: v < 0 || up)).monospacedDigit().privacySensitive()
        }
        .font(.footnote.weight(strong ? .semibold : .regular)).lineLimit(1).minimumScaleFactor(0.75)
    }
}

struct PerDayWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "perDay", provider: DayProvider()) { e in
            PerDayView(entry: e).containerBackground(Theme.bg, for: .widget)
        }
        .configurationDisplayName("Per day")
        .description("What you can spend each day until you're paid, after bills and savings.")
        .supportedFamilies([.systemSmall, .systemMedium, .accessoryCircular, .accessoryRectangular, .accessoryInline])
    }
}

@main
struct AutarkicWidgets: WidgetBundle {
    var body: some Widget { PerDayWidget() }
}
