import Foundation
#if canImport(FoundationModels)
import FoundationModels

/// Apple's language model, running on this device. Nothing you ask and none of your numbers leave it.
@available(iOS 26.0, macOS 26.0, *)
enum AskAI {
    enum Status: Equatable { case ready, turnedOff, downloading, unsupported }

    static var status: Status {
        switch SystemLanguageModel.default.availability {
        case .available: return .ready
        case .unavailable(.appleIntelligenceNotEnabled): return .turnedOff
        case .unavailable(.modelNotReady): return .downloading
        default: return .unsupported
        }
    }

    /// What is being asked? The model only picks from lists; dates, stores and amounts are read by Autarkic, which then
    /// writes the answer itself.
    static func plan(_ question: String, after earlier: (question: String, plan: AskPlan)? = nil, engine: LocalEngine) async throws -> AskPlan {
        let cats = await engine.askCategories()
        let kinds = DynamicGenerationSchema(name: "Kind", anyOf: AskKind.allCases.map(\.rawValue))
        let category = DynamicGenerationSchema(name: "Category", anyOf: ["none"] + cats.map(\.label))
        let root = DynamicGenerationSchema(name: "Question", properties: [
            .init(name: "kind", description: "What the user wants to know", schema: kinds),
            .init(name: "category", description: "The spending category named or clearly meant, otherwise none", schema: category)])
        let schema = try GenerationSchema(root: root, dependencies: [])
        let session = LanguageModelSession(instructions: """
            You sort questions people ask their personal budgeting app. Pick the kind and the category.
            how_much_spent: a total, how much, how many times. "How much did I spend at Lidl?"
            compare_two_periods: more or less than another time. "Am I spending more than last month?"
            biggest_purchases: the largest single payments. "What was my most expensive purchase?"
            top_stores: where, which shops. "Where do I shop the most?"
            top_categories: on what, where the money goes. "What do I spend the most on?"
            last_time_at_store: when. "When did I last go to Ikea?"
            budget_left: what is left, am I on track. "How much can I still spend?"
            can_i_afford: whether a purchase fits. "Can I buy shoes for 80 euros?"
            money_received: salary, income. "Did my salary arrive?"
            bank_balance_or_cash: money owned now. "How much money do I have?"
            friends_and_owed_money: debts with friends. "Who owes me money?"
            subscriptions_and_regular_payments: monthly payments. "Which subscriptions do I have?"
            save_money_every_month: putting money aside, a savings goal. "How can I save 200 euros a month?" "I need to save money."
            how_am_i_doing_or_overview: a summary, general advice. "How am I doing?"
            something_else: anything not about the user's own money, like weather, stocks, homework or general knowledge.
            Category: only when the question names it or an obvious example of it, like food, clothes or rent. Otherwise none.
            """)
        var prompt = "Question: \(question)"
        if let earlier {
            let c = earlier.plan.category.flatMap { Categorize.label[$0] } ?? "none"
            prompt = "The question before was \"\(earlier.question)\" (kind \(earlier.plan.kind.rawValue), category \(c)). If the new question only makes sense together with it, keep its kind and category.\n" + prompt
        }
        let r = try await session.respond(to: prompt, schema: schema, options: GenerationOptions(temperature: 0)).content
        var p = AskPlan(kind: AskKind(rawValue: try r.value(String.self, forProperty: "kind")) ?? .other)
        let label = try r.value(String.self, forProperty: "category")
        p.category = cats.first { $0.label == label }?.id
        p.store = await engine.askStore(in: question)
        p.periods = AskPeriod.find(in: question)
        p.amount = AskNumbers.find(question.replacingOccurrences(of: #"20\d\d"#, with: "", options: .regularExpression)).max()
        return settle(p, question, earlier?.plan)
    }

    /// Whether anything is left of a question besides question words, periods and numbers. "How much did I spend this
    /// week?" names nothing, so it's about everything.
    private static func namesSomething(_ q: String) -> Bool {
        let filler = Set("""
            how much many money have has had i i've ive did do does am is are was were the a an my me on in at for of to so far this last past previous current month \
            months week weeks day days year years today yesterday since spend spending spent pay paid total overall ever what what's whats about and or can could \
            still left budget more less than compare compared with vs show tell please between all time times it that be get got buy bought most biggest expensive \
            purchase purchases payment payments where which when who why cost costs euro euros eur category categories store stores shop shops \
            wie viel viele habe hab ich mein meine meinen was war waren ist sind der die das den dem in im am an für von zu diese diesen dieser dieses letzte letzten \
            letzter monat monate woche wochen tag tage jahr heute gestern seit ausgegeben ausgebe ausgeben bezahlt insgesamt und oder noch mehr weniger als geld kann gekauft
            """.split { $0 == " " || $0 == "\n" }.map(String.init) + AskPeriod.monthNames.map { $0.lowercased() } + ["januar", "februar", "märz", "mai", "juni", "juli", "oktober", "dezember"])
        return AskPeriod.fixMonths(q).split { !$0.isLetter && $0 != "'" && $0 != "’" }.map { $0.replacingOccurrences(of: "’", with: "'") }.contains { !filler.contains($0) }
    }

    /// Small corrections that don't need a model.
    private static func settle(_ plan: AskPlan, _ question: String, _ before: AskPlan?) -> AskPlan {
        var p = plan
        // A category nobody mentioned: "what can I still spend" isn't about savings, "where do I shop" isn't only shopping.
        let q = question.lowercased()
        func says(_ re: String) -> Bool { q.range(of: re, options: .regularExpression) != nil }
        if !namesSomething(q) { p.category = nil }
        if p.kind == .compare && !says(#"\b(more|less|than|compare|compared|vs|versus|difference|changed?|higher|lower|usual|mehr|weniger|als|vergleich\w*)\b"#) { p.kind = .spent }
        if p.category == "savings" && !says(#"\bsavings\b|saved|invest|sparplan|gespart"#) { p.category = nil }
        if p.category == "shopping" && !says(#"shopping|cloth|shoes?\b|fashion|jacket|furniture|kleidung|schuhe|klamotten"#) { p.category = nil }
        if p.category == "other" && !says(#"\bother"#) { p.category = nil }
        if says(#"\b(food|eat(?:ing)?|essen|lebensmittel und)\b"#) && !says(#"eat(?:ing)? out|deliver|restaurant|grocer"#) && ["groceries", "dining", nil].contains(p.category) && p.store == nil {
            p.category = "groceries"; p.also = "dining"
        }
        let words = question.split { !$0.isLetter && !$0.isNumber && $0 != "&" }.count
        // "And in October?" "What about Lidl?": short follow-ups keep whatever they don't mention.
        if let before, words <= 5, question.lowercased().range(of: #"^(and|what about|how about|und|was ist mit|in|last|this|at)\b"#, options: .regularExpression) != nil {
            p.kind = before.kind
            if p.periods.isEmpty { p.periods = before.periods }
            if p.store == nil && p.category == nil { p.store = before.store; p.category = before.category; p.also = before.also }
        }
        if p.store != nil { p.category = nil; p.also = nil }                                  // the store says it more exactly
        if p.kind == .other && (p.store != nil || !p.periods.isEmpty && p.category != nil) { p.kind = .spent }
        // "I need to save 200 euros a month" is a plan to make; "how much did I save last month" is a look back.
        if says(#"\b(save|saving|put aside|set aside|sparen|zurücklegen)\b"#) && !says(#"\b(did|have) i save"#) && [.tips, .afford, .budget, .spent, .other, .income].contains(p.kind) { p.kind = .save }
        if p.kind == .save { p.category = nil; p.also = nil }
        if p.kind == .afford && p.amount == nil { p.kind = .budget }
        if p.kind == .categories && p.category != nil || [.stores, .categories].contains(p.kind) && p.store != nil { p.kind = .spent }
        if p.kind == .tips, let x = p.periods.first, x != .thisMonth() { p.kind = .categories }      // tips are about now; an older month gets its summary
        return p
    }
}
#endif
