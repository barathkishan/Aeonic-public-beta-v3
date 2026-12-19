package local.sprout.budget.data

import kotlin.math.abs

// Your own categories, and categories chosen for payments the bank hasn't booked yet. Port of CustomCategories.swift.

private fun Engine.checked(label: String, group: String, icon: String, color: String, except: String? = null): CustomCategory {
    val name = label.trim()
    if (name.isEmpty() || name.length > 30) throw AppError("Give the category a name (up to 30 letters).")
    if (group != "needs" && group != "wants") throw AppError("Choose Needs or Wants.")
    if (Categorize.categories.any { it.id != except && it.label.equals(name, ignoreCase = true) }) throw AppError("There's already a category called $name.")
    val hex = color.trim('#', ' ').uppercase()
    if (hex.length != 6 || hex.toLongOrNull(16) == null) throw AppError("Choose a colour.")
    return CustomCategory(except ?: ("c_" + newId().take(8).lowercase()), name, group, icon.ifEmpty { "tag.fill" }, hex)
}

fun Engine.addCategory(label: String, group: String, icon: String, color: String): String {
    val c = checked(label, group, icon, color)
    data.customCategories += c
    commit()
    return c.id
}

fun Engine.editCategory(id: String, label: String, group: String, icon: String, color: String) {
    val i = data.customCategories.indexOfFirst { it.id == id }
    if (i < 0) throw AppError("Only your own categories can be changed.")
    data.customCategories[i] = checked(label, group, icon, color, except = id)
    commit()
}

/** Payments in it go back to the category Sprout would give them. */
fun Engine.removeCategory(id: String) {
    if (data.customCategories.none { it.id == id }) throw AppError("Only your own categories can be removed.")
    data.customCategories.removeAll { it.id == id }
    data.transactions.forEach {
        if (it.categoryOverride == id) it.categoryOverride = null
        if (it.autoCategory == id) it.autoCategory = "other"
    }
    data.merchantRules.values.removeAll { it == id }
    data.budgets.remove(id)
    data.categoryPicks.values.removeAll { it.category == id }
    data.splits.forEach { if (it.category == id) it.category = "other" }
    commit()
}

fun Engine.pickCategory(txId: String, category: String) {
    val t = allTx().firstOrNull { it.id == txId } ?: throw AppError("That transaction is gone. Pull down to refresh.")
    data.categoryPicks[txId] = CategoryPick(category, t.date, r2(abs(t.paid)), Day.nowStamp())
    commit()
}

/** After a sync: your choice for a pending payment moves to the booked one, and stays there. */
fun Engine.relinkPicks() {
    val taken = mutableSetOf<String>()
    for ((id, p) in data.categoryPicks.entries.sortedBy { it.value.createdAt }) {
        val same = data.transactions.firstOrNull { it.id == id }
        val target = if (same != null) {
            if (same.pending) continue          // still waiting: nothing to do yet
            same
        } else {
            // The pending one is gone: find the booked one. Card fees can add a little.
            val from = Day.add(p.date, -3)
            val to = Day.add(p.date, 10)
            data.transactions.filter {
                it.source == "enablebanking" && !it.pending && it.amount < 0 && it.categoryOverride == null && it.id !in taken &&
                    it.date in from..to && it.createdAt >= p.createdAt.take(10) && -it.amount >= p.amount - 0.011 && -it.amount <= p.amount * 1.03 + 0.02
            }.minByOrNull { abs(-it.amount - p.amount) }
        }
        if (target != null) {
            if (target.categoryOverride == null && p.category in Categorize.ids) target.categoryOverride = p.category
            taken += target.id
            data.categoryPicks.remove(id)
        } else if (p.date < Day.add(Day.today, -21)) data.categoryPicks.remove(id)     // never booked: it was cancelled
    }
}
