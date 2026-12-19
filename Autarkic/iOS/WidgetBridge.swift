#if os(iOS)
import Foundation
import WidgetKit

/// Hands the widgets fresh numbers whenever your money changes.
enum WidgetBridge {
    /// Whether rent counts in the amount per day and the spending bars. Off unless you switch it on.
    static let rentKey = "perDayCountsRent"
    static var countsRent: Bool { UserDefaults.standard.bool(forKey: rentKey) }

    static func snapshot(_ engine: LocalEngine) async -> WidgetSnapshot {
        let o = await engine.outlook()
        let stamp = DateFormatter(); stamp.locale = Locale(identifier: "en_US_POSIX"); stamp.dateFormat = "yyyy-MM-dd'T'HH:mm:ss"
        let synced = await engine.data.ebAccounts.compactMap { $0.lastSync.flatMap { stamp.date(from: String($0.prefix(19))) } }.max()
        let rent = o.bills.filter { $0.category == "housing" }.reduce(0) { $0 + $1.amount }, left = countsRent ? 0 : rent
        return WidgetSnapshot(money: o.money, bills: max(0, o.billTotal - left), toSave: o.toSave, lastDay: Day.add(Day.today, days: o.days - 1),
                               payday: o.payday != nil, hasBank: o.bank != nil, synced: synced, rentLeftOut: left > 0 ? left : nil)
    }
    static func update(_ engine: LocalEngine) async {
        if WidgetSnapshot.save(await snapshot(engine)) { WidgetCenter.shared.reloadAllTimelines() }
    }
    static func clear() {
        if WidgetSnapshot.save(nil) { WidgetCenter.shared.reloadAllTimelines() }
    }
}
#endif
