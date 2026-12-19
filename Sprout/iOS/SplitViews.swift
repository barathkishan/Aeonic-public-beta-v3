#if os(iOS)
import SwiftUI

private func euros(_ s: String) -> Double? { Double(s.replacingOccurrences(of: ",", with: ".")) }
private func plain(_ v: Double) -> String { String(format: "%.2f", v) }

/// Choose how many people share a payment. Only your part then counts as your spending.
struct SplitEditor: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss
    let t: Transaction
    var onSaved: () -> Void
    @State private var started = false
    @State private var made: SplitBill?        // the split you made before, when you're changing it
    @State private var people = 2
    @State private var owed = ""
    @State private var with = ""
    @State private var saving = false
    @State private var error: String?
    @FocusState private var typing: Bool

    var total: Double { -(t.fullAmount ?? t.amount) }
    var each: Double { (total / Double(people) * 100).rounded() / 100 }
    var owedValue: Double { euros(owed) ?? 0 }
    var valid: Bool { owedValue > 0 && owedValue <= total + 0.001 }

    var body: some View {
        AppForm {
            Section {
                LabeledContent(t.merchant, value: Money.format(total))
                Stepper(value: $people, in: 2...50) {
                    Text("\(people) people").font(.headline).monospacedDigit().contentTransition(.numericText(value: Double(people)))
                }
                LabeledContent("Split evenly, each pays", value: Money.format(each))
            } footer: { Text("Count yourself too.") }
            Section {
                AmountRow(title: "The others pay", text: $owed)
                LabeledContent("Your part", value: Money.format(max(0, total - owedValue)))
                TextField("Who with? (optional)", text: $with)
            } footer: {
                if let error { Text(error).foregroundStyle(Theme.bad) }
                else if !valid { Text("Enter an amount up to \(Money.format(total)).") }
                else { Text("Change the amount if it wasn't an even split. Only your part counts as your spending.") }
            }
            if let made {
                Section {
                    Button("Remove split", role: .destructive) { Task { await remove(made) } }.disabled(saving)
                } footer: { Text("The full \(Money.format(total)) counts as your spending again.") }
            }
        }
        .navigationTitle("Split bill").navigationBarTitleDisplayMode(.inline)
        .keyboardDone()
        .toolbar {
            ToolbarItem(placement: .confirmationAction) {
                Button(t.splitPeople == nil ? "Split" : "Save") { Task { await save() } }.disabled(!valid || saving)
            }
        }
        .task {
            guard !started else { return }
            if t.splitPeople != nil, let l: SplitList = try? await model.api.get("api/splits"), let s = l.splits.first(where: { $0.txId == t.id }) {
                people = s.people; owed = plain(s.owed); with = s.with ?? ""; made = s
            } else { owed = plain(total - each) }
            DispatchQueue.main.async { started = true }     // the steppers you touch from now on recalculate the split
        }
        .onChange(of: people) { _, _ in if started { owed = plain(total - each) } }
    }

    func save() async {
        saving = true; defer { saving = false }
        do {
            let _: OK = try await model.api.send("POST", "api/splits", body: ["tx_id": t.id, "people": people, "owed": owedValue, "with": with])
            model.message = "Split: your part of \(t.merchant) is \(Money.format(max(0, total - owedValue)))"
            await model.refresh()
            onSaved()
        } catch { self.error = error.localizedDescription }
    }

    private func remove(_ s: SplitBill) async {
        saving = true; defer { saving = false }
        do {
            let _: OK = try await model.api.send("DELETE", "api/splits/\(s.id)")
            model.message = "Split removed"
            await model.refresh()
            onSaved()
        } catch { self.error = error.localizedDescription }
    }
}
#endif
