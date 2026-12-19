#if os(iOS)
import AppIntents
import SwiftUI
import UIKit

/// Run by a Wallet automation in Shortcuts: passes on the store and amount of an Apple Pay payment straight away.
struct LogCardPaymentIntent: AppIntent {
    static var title: LocalizedStringResource = "Log card payment"
    static var description = IntentDescription("Shows an Apple Pay payment in Autarkic right away, with its store. The bank's version replaces it later.")
    @Parameter(title: "Store") var store: String
    @Parameter(title: "Amount") var amount: String
    static var parameterSummary: some ParameterSummary { Summary("Log \(\.$amount) at \(\.$store)") }

    func perform() async throws -> some IntentResult {
        // Wallet sometimes sends nothing: then the payment simply arrives with the next bank sync.
        guard let v = Self.value(amount), v > 0, !store.trimmingCharacters(in: .whitespaces).isEmpty else { return .result() }
        try await SharedEngine.engine.addCardNote(store: store, amount: v)
        await MainActor.run { NotificationCenter.default.post(name: .autarkicDataChanged, object: nil) }
        return .result()
    }

    /// "€4.99", "4,99 €", "1.234,56" and "EUR 12" all work.
    static func value(_ s: String) -> Double? {
        var t = s.filter { $0.isNumber || $0 == "." || $0 == "," }
        if let i = t.lastIndex(where: { $0 == "." || $0 == "," }), t.distance(from: i, to: t.endIndex) <= 3 {
            let cents = t[t.index(after: i)...]
            t = t[..<i].filter(\.isNumber) + "." + cents
        } else { t = t.filter(\.isNumber) }
        return Double(t)
    }
}

struct InstantStoresGuide: View {
    @Environment(\.openURL) private var openURL
    private let steps = [
        ("wallet.pass.fill", "Run it when you pay", "In the Shortcuts app, tap +, then Edit, then Automation. Choose Wallet and pick your Deutsche Bank card."),
        ("plus.circle.fill", "Add Autarkic", "Search for “Log card payment” and add it."),
        ("text.cursor", "Fill in the two blanks", "Tap Store, choose Shortcut Input, then Merchant. Tap Amount, choose Shortcut Input, then Amount."),
    ]
    var body: some View {
        AppList {
            Section {
                ForEach(steps, id: \.1) { icon, title, text in
                    HStack(alignment: .top, spacing: 14) {
                        Image(systemName: icon).foregroundStyle(Theme.accent).frame(width: 34, height: 34).background(Theme.accent.opacity(0.16), in: Circle())
                        VStack(alignment: .leading, spacing: 3) {
                            Text(title).font(.subheadline.weight(.semibold))
                            Text(text).font(.footnote).foregroundStyle(.secondary)
                        }
                    }
                    .padding(.vertical, 4)
                }
            } header: {
                Text("Your bank sends a store's name days after you pay. Apple Pay knows it right away.").textCase(nil)
            } footer: { Text("Works for Apple Pay payments. For others, tap the payment in Autarkic and choose the store yourself.") }
            Button("Open Shortcuts") { openURL(URL(string: "shortcuts://")!) }
        }
        .navigationTitle("Instant store names").navigationBarTitleDisplayMode(.inline)
        .screenBackground()
    }
}
#endif
