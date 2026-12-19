import Foundation

/// The few numbers the widgets need. The app writes them after every change; the widgets only ever see this,
/// never your transactions or bank details.
struct WidgetSnapshot: Codable, Equatable {
    static let group = Bundle.main.object(forInfoDictionaryKey: "AppGroup") as? String ?? "group.local.sprout.public"
    var money: Double           // bank and cash
    var bills: Double           // still to be paid before the end date
    var toSave: Double          // still to be put aside this month
    var lastDay: String         // the last day it has to last, like 2026-12-31
    var payday: Bool            // the day after is payday; otherwise it's simply the end of the month
    var hasBank: Bool
    var synced: Date?
    var rentLeftOut: Double?    // rent due before the end date that you chose not to count

    var free: Double { money - bills - toSave }

    private static var calendar: Calendar { var c = Calendar(identifier: .gregorian); c.timeZone = .current; return c }
    private static func date(_ s: String) -> Date? {
        let p = s.split(separator: "-").compactMap { Int($0) }
        return p.count == 3 ? calendar.date(from: DateComponents(year: p[0], month: p[1], day: p[2])) : nil
    }
    /// The day after the last one: your payday, or the 1st.
    var until: Date? { Self.date(lastDay).flatMap { Self.calendar.date(byAdding: .day, value: 1, to: $0) } }
    /// Days left including the given one. 0 once the period is over, when the numbers need a fresh look.
    func days(on now: Date) -> Int {
        guard let u = until else { return 0 }
        return max(0, Self.calendar.dateComponents([.day], from: Self.calendar.startOfDay(for: now), to: u).day ?? 0)
    }
    func perDay(on now: Date) -> Double { let d = days(on: now); return d > 0 ? free / Double(d) : 0 }

    // MARK: Kept where both the app and the widgets can read it

    private static var url: URL? {
        FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: group)?.appendingPathComponent("widget.json")
    }
    static func load() -> WidgetSnapshot? {
        url.flatMap { try? Data(contentsOf: $0) }.flatMap { try? JSONDecoder().decode(WidgetSnapshot.self, from: $0) }
    }
    /// nil removes it. Says whether anything changed.
    @discardableResult static func save(_ s: WidgetSnapshot?) -> Bool {
        guard let url, s != load() else { return false }
        guard let s, let d = try? JSONEncoder().encode(s) else { try? FileManager.default.removeItem(at: url); return true }
        #if os(iOS)
        // Readable for the Lock Screen widget, but only once the iPhone has been unlocked after starting up.
        return (try? d.write(to: url, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])) != nil
        #else
        return (try? d.write(to: url, options: .atomic)) != nil
        #endif
    }
}
