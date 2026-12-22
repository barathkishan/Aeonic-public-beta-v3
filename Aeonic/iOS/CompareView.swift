#if os(iOS)
import SwiftUI

/// Two months next to each other, one line per category: what you spent in each and how much that changed.
struct CompareView: View {
    @EnvironmentObject var model: AppModel
    @State var month: String
    @State private var other = ""
    @State private var spent: [(date: String, category: String, amount: Double)] = []
    @State private var pair: MonthPair?
    @State private var months: [String] = []
    @State private var open: TxFilter?
    @State private var grown = false
    @Environment(\.dynamicTypeSize) private var type

    private func label(_ c: String) -> String { model.state?.label(for: c) ?? c }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                if let p = pair {
                    if months.count < 2 {
                        ContentUnavailableView("Nothing to compare yet", systemImage: "arrow.left.arrow.right", description: Text("Once there are two months in Aeonic, you can compare them here.")).padding(.top, 60)
                    } else {
                        header(p)
                        if p.rows.isEmpty { Text("No spending in these two months.").font(.subheadline).foregroundStyle(.secondary).frame(maxWidth: .infinity).padding(.top, 30) } else { list(p) }
                        if let n = note(p) { Text(n).font(.footnote).foregroundStyle(.secondary).padding(.horizontal, 6) }
                    }
                } else { ProgressView().frame(maxWidth: .infinity, minHeight: 300) }
            }
            .padding(16)
        }
        .navigationTitle("Compare categories").navigationBarTitleDisplayMode(.inline)
        .screenBackground()
        .navigationDestination(item: $open) { FilteredTransactions(filter: $0) }
        .sensoryFeedback(.selection, trigger: month + other)
        .task(id: model.lastUpdated) { await load() }
        .onChange(of: month) { old, new in if new == other { other = old }; build() }
        .onChange(of: other) { old, new in if new == month { month = old }; build() }
    }

    // The two months are the key to the bars, and tapping one changes it.
    private func header(_ p: MonthPair) -> some View {
        let layout = type.isAccessibilitySize ? AnyLayout(VStackLayout(alignment: .leading, spacing: 14)) : AnyLayout(HStackLayout(spacing: 12))
        return layout {
            choice($month, p.now, Theme.accent)
            choice($other, p.before, Color.secondary.opacity(0.55))
        }
        .padding(18)
        .background(Theme.card, in: RoundedRectangle(cornerRadius: Theme.radius, style: .continuous))
    }

    private func choice(_ m: Binding<String>, _ total: Double, _ color: Color) -> some View {
        Menu {
            Picker("Month", selection: m) { ForEach(months, id: \.self) { Text(Dates.month($0)).tag($0) } }
        } label: {
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 6) {
                    Circle().fill(color).frame(width: 9, height: 9)
                    Text(Dates.monthName(m.wrappedValue) + (m.wrappedValue.prefix(4) == Day.today.prefix(4) ? "" : " " + m.wrappedValue.prefix(4))).font(.subheadline.weight(.medium))
                    Image(systemName: "chevron.up.chevron.down").font(.caption2.weight(.semibold))
                }
                .foregroundStyle(Color.secondary)
                Text(Money.format(total, whole: true)).font(.system(size: 28, weight: .bold, design: .rounded)).monospacedDigit().foregroundStyle(Color.primary).contentTransition(.numericText())
            }
            .lineLimit(1).minimumScaleFactor(0.7)
            .frame(maxWidth: .infinity, alignment: .leading).contentShape(Rectangle())
        }
        .accessibilityLabel("\(Dates.month(m.wrappedValue)), \(Money.format(total, whole: true))").accessibilityHint("Chooses another month")
    }

    private func list(_ p: MonthPair) -> some View {
        VStack(spacing: 0) {
            ForEach(p.rows) { r in
                let top = max(r.now, r.before, 0.01)
                Button { open = TxFilter(title: label(r.id), month: month, category: r.id, categories: [r.id]) } label: {
                    HStack(spacing: 12) {
                        CategoryIcon(category: r.id, size: 32)
                        VStack(alignment: .leading, spacing: 5) {
                            Text(label(r.id)).font(.subheadline.weight(.medium)).lineLimit(type.isAccessibilitySize ? 2 : 1).minimumScaleFactor(0.8)
                            VStack(alignment: .leading, spacing: 3) {
                                bar(r.now / top, Theme.style(r.id).color)
                                bar(r.before / top, Color.secondary.opacity(0.35))
                            }
                            .accessibilityHidden(true)
                        }
                        VStack(alignment: .trailing, spacing: 2) {
                            Text(Money.format(r.now, whole: true)).font(.system(.subheadline, design: .rounded, weight: .semibold)).contentTransition(.numericText())
                            change(r)
                        }
                        .monospacedDigit().lineLimit(1).frame(minWidth: 62, alignment: .trailing)
                    }
                    .padding(.horizontal, 14).padding(.vertical, 9).contentShape(Rectangle())
                }
                .buttonStyle(.press)
                .accessibilityElement(children: .ignore)
                .accessibilityAddTraits(.isButton)
                .accessibilityLabel("\(label(r.id)): \(Money.format(r.now, whole: true)) in \(Dates.monthName(month)), \(Money.format(r.before, whole: true)) in \(Dates.monthName(other))")
                if r.id != p.rows.last?.id { Divider().padding(.leading, 58) }
            }
        }
        .background(Theme.card, in: RoundedRectangle(cornerRadius: Theme.radius, style: .continuous))
        .onReveal { withReveal(.spring(response: 0.6, dampingFraction: 0.85).delay(0.1)) { grown = true } } reset: { grown = false }
    }

    private func bar(_ share: Double, _ color: Color) -> some View {
        GeometryReader { g in Capsule().fill(color).frame(width: share > 0 ? max(5, g.size.width * share * (grown ? 1 : 0)) : 0) }.frame(height: 5)
    }

    @ViewBuilder private func change(_ r: MonthPair.Row) -> some View {
        let c = r.change.rounded()
        if c == 0 { Text("same").font(.caption).foregroundStyle(Color.secondary) }
        else { Text("\(c > 0 ? "+" : "−")\(Money.format(abs(c), whole: true))").font(.caption.weight(.medium)).foregroundStyle(c > 0 ? Theme.amber : Theme.accent) }
    }

    private func note(_ p: MonthPair) -> String? {
        if let d = p.upTo { return "\(Dates.monthName(AppModel.monthString(Date()))) isn't over, so both months only count up to day \(d)." }
        if let s = p.startsOn { return "Your records start on \(Dates.dayMonth(s)), so \(Dates.monthName(String(s.prefix(7)))) isn't complete." }
        return nil
    }

    private func build() {
        guard !months.isEmpty else { return }
        withAnimation(pair == nil ? nil : Motion.spring) { pair = MonthPair(spent, month, with: other, today: Day.today) }
    }

    private func load() async {
        guard let all: [Transaction] = try? await model.api.get("api/transactions", query: ["month": "all"]), !Task.isCancelled else { return }
        let spending = Set((model.state?.categories ?? []).filter { ["needs", "wants"].contains($0.group) }.map(\.id))
        spent = all.filter { spending.contains($0.category) }.map { ($0.date, $0.category, -$0.amount) }
        months = MonthPair.months(spent, today: Day.today)
        if !months.contains(month) { month = months.first ?? month }
        // The month before, or the one after when there's nothing before it.
        if !months.contains(other) || other == month { let i = months.firstIndex(of: month) ?? 0; other = i + 1 < months.count ? months[i + 1] : months.first { $0 != month } ?? month }
        build()
    }
}
#endif
