#if os(iOS)
import SwiftUI

/// What you can spend a day until you're paid: the money you really have, minus the bills still to come and what you
/// want to save. The same amount as the widget. Underneath, how the last seven days compare with it.
struct PerDayCard: View {
    @EnvironmentObject var model: AppModel
    @State private var now: WidgetSnapshot?
    @State private var week: [Day7] = []
    @State private var picked: String?
    @State private var open = false         // how it's worked out
    @State private var grown = false
    @AppStorage(WidgetBridge.rentKey) private var rent = false

    struct Day7: Identifiable, Equatable { let id: String; let name: String; let spent: Double }

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            if let s = now, s.hasBank || s.money != 0, s.days(on: Date()) > 0 {
                headline(s)
                if !week.isEmpty { bars(max(0, s.perDay(on: Date()))) }
                working(s)
            } else {
                Text("What you can spend").font(.headline)
                Text("Connect your bank in Settings, and this shows how much you can spend each day until you're paid.").font(.subheadline).foregroundStyle(.secondary)
            }
        }
        .padding(18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Theme.card, in: RoundedRectangle(cornerRadius: Theme.radius, style: .continuous))
        .sensoryFeedback(.selection, trigger: picked)
        .task(id: model.lastUpdated) { await load() }
        .onChange(of: rent) { _, _ in Task { await load(); if let e = model.engine { await WidgetBridge.update(e) } } }
        .onReveal { withReveal(Motion.fill.delay(0.15)) { grown = true } } reset: { grown = false; picked = nil }
    }

    private func headline(_ s: WidgetSnapshot) -> some View {
        let n = s.days(on: Date()), short = s.free < 0
        // Rounded down, so it never promises more than there is.
        let amount = short ? (-s.free).rounded(.up) : s.perDay(on: Date()).rounded(.down)
        let until = s.until.map { $0.formatted(.dateTime.day().month(.wide).locale(Locale(identifier: "en_GB"))) } ?? ""
        return VStack(alignment: .leading, spacing: 4) {
            Text(short ? "You're short" : "You can spend").font(.subheadline.weight(.medium)).foregroundStyle(.secondary)
            HStack(alignment: .firstTextBaseline, spacing: 7) {
                RollingMoney(value: amount, whole: true).font(.system(size: 38, weight: .bold, design: .rounded)).foregroundStyle(short ? Theme.bad : .primary)
                if !short { Text(n == 1 ? "today" : "a day").font(.title3.weight(.semibold)).foregroundStyle(.secondary) }
            }
            Text(s.payday ? "until you're paid, around \(until)" : "until the month ends").font(.subheadline).foregroundStyle(.secondary)
            // Said up front, not only in the details: this money isn't really free.
            if let r = s.rentLeftOut { Text("\(Money.format(r, whole: true)) rent still to pay, not counted").font(.caption).foregroundStyle(Theme.orange) }
        }
        .accessibilityElement(children: .combine)
    }

    private func bars(_ perDay: Double) -> some View {
        let top = max(week.map(\.spent).max() ?? 0, perDay, 1), height: CGFloat = 84
        return VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .bottom, spacing: 8) {
                ForEach(week) { d in
                    let over = d.spent > perDay + 0.5
                    Button { withAnimation(Motion.quick) { picked = picked == d.id ? nil : d.id } } label: {
                        VStack(spacing: 6) {
                            RoundedRectangle(cornerRadius: 6, style: .continuous)
                                .fill(over ? Theme.orange : Theme.accent)
                                .frame(height: max(3, height * d.spent / top * (grown ? 1 : 0)))
                                .frame(height: height, alignment: .bottom)
                            Text(d.name).font(.caption2.weight(picked == d.id ? .bold : .regular)).foregroundStyle(picked == d.id ? .primary : .secondary)
                        }
                        .opacity(picked == nil || picked == d.id ? 1 : 0.4)
                        .frame(maxWidth: .infinity).contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("\(Dates.long(d.id)): \(Money.format(d.spent))")
                }
            }
            .overlay(alignment: .top) {
                // Your amount per day, as a line across the bars.
                if perDay > 0 {
                    Line().stroke(Color.primary.opacity(0.45), style: StrokeStyle(lineWidth: 1.5, lineCap: .round, dash: [2, 5]))
                        .frame(height: 1.5).offset(y: height * (1 - perDay / top)).allowsHitTesting(false)
                }
            }
            Group {
                if let d = week.first(where: { $0.id == picked }) { Text("\(d.id == Day.today ? "Today" : Dates.long(d.id)): \(Money.format(d.spent))").foregroundStyle(.primary) }
                else { Text("Spent each day, \(rent ? "with rent but without other bills" : "without rent and other bills"). The dotted line is your amount per day.") }
            }
            .font(.caption).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
        }
    }

    private func working(_ s: WidgetSnapshot) -> some View {
        VStack(spacing: 10) {
            Button { withAnimation(Motion.spring) { open.toggle() } } label: {
                HStack {
                    Text("How it's worked out").font(.subheadline.weight(.medium)).foregroundStyle(Theme.accent)
                    Spacer()
                    Image(systemName: "chevron.down").font(.caption.weight(.semibold)).foregroundStyle(.tertiary).rotationEffect(.degrees(open ? 180 : 0))
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            if open {
                VStack(spacing: 8) {
                    row("In the bank and cash", s.money)
                    row(s.rentLeftOut == nil ? "Bills still to come" : "Bills still to come, without rent", -s.bills)
                    row("Still to save this month", -s.toSave)
                    Divider()
                    row(s.free < 0 ? "Missing" : "To spend", abs(s.free), strong: true)
                    let n = s.days(on: Date())
                    if s.free >= 0 { Text("Shared over \(n) day\(n == 1 ? "" : "s"). Change what you want to save in Budget.").font(.caption).foregroundStyle(.secondary).frame(maxWidth: .infinity, alignment: .leading) }
                    Divider()
                    Toggle("Count rent", isOn: $rent).font(.subheadline)
                    if let r = s.rentLeftOut {
                        Text("\(Money.format(r)) rent is due before then and isn't taken off, so keep that much aside.")
                            .font(.caption).foregroundStyle(Theme.orange).frame(maxWidth: .infinity, alignment: .leading)
                    }
                }
                .transition(.opacity)
            }
        }
    }
    private func row(_ label: String, _ v: Double, strong: Bool = false) -> some View {
        HStack { Text(label).foregroundStyle(strong ? .primary : .secondary); Spacer(); Text(Money.format(v == 0 ? 0 : v)).monospacedDigit() }
            .font(.subheadline.weight(strong ? .semibold : .regular))
    }

    private struct Line: Shape {
        func path(in r: CGRect) -> Path { Path { $0.move(to: CGPoint(x: 0, y: r.midY)); $0.addLine(to: CGPoint(x: r.maxX, y: r.midY)) } }
    }

    private func load() async {
        guard let engine = model.engine else { return }
        let s = await WidgetBridge.snapshot(engine)
        let today = Day.today, days = (0..<7).reversed().map { Day.add(today, days: -$0) }
        let usual = await engine.usualRent()
        var by: [String: Double] = [:]
        for m in Set(days.map { String($0.prefix(7)) }) {
            let txs: [Transaction] = (try? await model.api.get("api/transactions", query: ["month": m])) ?? []
            // Payments the bank hasn't booked yet count too: that money is as good as gone.
            for t in txs {
                // Rent the bank hasn't booked has no category yet: the usual amount gives it away.
                let isRent = t.category == "housing" || (t.category == "pending" && usual.contains { abs($0 + t.amount) <= $0 * 0.03 })
                if isRent ? rent && t.amount < 0 : Spending.isEveryday(t.category) || (t.category == "pending" && t.amount < 0) { by[t.date, default: 0] -= t.amount }
            }
        }
        let names = DateFormatter(); names.locale = Locale(identifier: "en_GB"); names.dateFormat = "EEE"
        let w = days.map { d in Day7(id: d, name: d == today ? "Today" : Dates.date(d).map(names.string(from:)) ?? "", spent: max(0, by[d] ?? 0)) }
        if now == nil { now = s; week = w } else if now != s || week != w { withAnimation(Motion.spring) { now = s; week = w } }
    }
}
#endif
