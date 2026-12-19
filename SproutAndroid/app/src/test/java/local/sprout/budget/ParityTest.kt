package local.sprout.budget

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import local.sprout.budget.data.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class MemorySecrets : Secrets {
    private val m = mutableMapOf<String, String>()
    override fun get(name: String) = m[name]
    override fun set(name: String, value: String?) { if (value == null) m.remove(name) else m[name] = value }
}

/** Writes what this engine works out from a transfer file, to compare with the iPhone app's engine. Skipped unless asked for. */
class ParityTest {
    @OptIn(ExperimentalSerializationApi::class)
    @Test fun report() {
        val dir = System.getenv("SPROUT_PARITY")
        assumeTrue(dir != null)
        val e = Engine(LocalStore(File.createTempFile("sprout", ".json").also { it.delete() }), MemorySecrets())
        e.importFile(File(dir, "transfer.json").readBytes())
        val csv = e.importCsv(File(dir, "bank.csv").readBytes())
        val tx = e.allTx().filter { it.id.startsWith("demo") && it.amount < -5 && Categorize.isSpending(it.category) && !it.pending }.sortedBy { it.id }.take(2)
        e.saveSplit(tx[0].id, 3, null, "Mia")
        val s = e.splits().first { it.txId == tx[0].id }
        e.settleSplit(s.id, 1.0, true)
        e.addBorrow("Lidl", "groceries", 7.0, 2, Day.today, "Mia", s.id, false)
        e.addOwed("Tom", 20.0, "rent", Day.today, true)
        e.pickStore(tx[1].id, "REWE")
        val gifts = e.addCategory("Gifts", "wants", "gift.fill", "F0379B")
        e.editCategory(gifts, "Presents", "wants", "gift.fill", "F0379B")
        val pets = e.addCategory("Pets", "needs", "pawprint.fill", "0A84FF")
        val shop = e.allTx().filter { it.id.startsWith("demo") && it.category == "shopping" }.sortedBy { it.id }
        e.data.transactions.first { it.id == shop[0].id }.categoryOverride = gifts
        e.data.merchantRules[shop[1].merchant] = pets
        e.data.budgets[gifts] = 40.0; e.data.budgets[pets] = 25.0
        e.data.totalBudget = 900.0
        e.commit()
        val tmp = e.addCategory("Temp", "wants", "", "#8e8e93")
        e.data.transactions.first { it.id == shop[2].id }.categoryOverride = tmp
        e.commit(); e.removeCategory(tmp)
        e.editBorrow(e.data.borrows.first().txId, "Mia K", "Aldi", pets, 12.0, 3, Day.add(Day.today, -1))
        e.editOwed(e.data.splits.first { it.manual }.id, "Tom B", "dinner", 25.0, Day.add(Day.today, -2), false)
        val p = e.data.transactions.first { it.id.startsWith("demo") && it.amount < -3 }
            .copy(id = "eb:acc:pend", source = "enablebanking", pending = true, accountId = "acc", date = Day.today, createdAt = Day.nowStamp())
        e.data.transactions += p; e.commit()
        e.pickCategory("eb:acc:pend", gifts)
        val pendingCat = e.allTx().first { it.id == "eb:acc:pend" }.category
        e.data.transactions.removeAll { it.id == "eb:acc:pend" }
        e.data.transactions += p.copy(id = "eb:acc:booked", pending = false, categoryOverride = null)
        e.relinkPicks(); e.commit()
        val bookedCat = e.allTx().first { it.id == "eb:acc:booked" }.category
        fun named(v: String) = Categorize.customInfo(v)?.label ?: v
        // Encrypted backups both ways.
        val salt = ByteArray(16) { it.toByte() }
        File(dir, "kotlin-sealed.json").writeBytes(BackupFile.write(e.exportBackup().toByteArray(), salt, CloudCrypto.key("correct horse 1", salt)))
        File(dir, "swift-sealed.json").takeIf { it.exists() }?.let { f ->
            val d = BackupFile.open(BackupFile.read(f.readBytes()) as BackupFile.Sealed, "correct horse 1")
            File(dir, "kotlin-opened.txt").writeText("KOTLIN OPENED SWIFT BACKUP: ${d.transactions.size} transactions, ${d.customCategories.map { it.label }} total budget ${d.totalBudget} picks ${d.categoryPicks.size}")
        }
        val j = Json { namingStrategy = JsonNamingStrategy.SnakeCase }
        val st = e.state()
        val monday = Day.week(Day.today).first
        val lastMonth = e.recap(Day.lastMonth())
        val out = buildJsonObject {
            put("picks", buildJsonArray { add(named(pendingCat)); add(named(bookedCat)) })
            put("taxes", buildJsonArray {
                listOf(TaxEstimate("student", 1500.0, 12, 900.0, 130.0, 0.0, false), TaxEstimate("employee", 4200.0, 10, 6000.0, 0.0, 2500.0, true),
                    TaxEstimate("employee", 9000.0, 12), TaxEstimate("student", 550.0, 12)).forEach { t ->
                    add(buildJsonArray { listOf(t.social, t.taxableIncome, t.incomeTax, t.soli, t.churchTax, t.net, t.refund).forEach { add(it) } })
                }
            })
            put("total_budget", buildJsonArray { add(st.totalBudget); add(st.categoryBudget) })
            put("categories", buildJsonArray { Categorize.categories.filter { !it.id.startsWith("c_") }.forEach { add("${it.id}|${it.label}|${it.group}") }
                Categorize.custom.forEach { add("${it.label}|${it.group}|${it.icon}|${it.color}") } })
            put("csv", csv.first)
            put("identify", buildJsonArray { File(dir, "raws.txt").readLines().forEach { l -> Categorize.identify(l, -5.0).let { add("$l|${it.first}|${it.second}") } } })
            put("tx", buildJsonArray { e.allTx().forEach { add("${it.date}|${cents(it.amount)}|${it.merchant}|${named(it.category)}") } })
            put("summary", j.encodeToJsonElement(st.summary))
            put("cash", j.encodeToJsonElement(st.cash))
            put("nums", buildJsonArray { listOf(st.spendBudget, st.remaining, st.incomeForMonth, st.owedToYou, st.billsSpent, st.everydaySpent, st.billsBudget, st.everydayBudget).forEach { add(it) } })
            put("months", j.encodeToJsonElement(e.monthTotals()))
            put("recurring", j.encodeToJsonElement(e.recurring()))
            put("current", j.encodeToJsonElement(e.planProgress(monday)))
            put("last", j.encodeToJsonElement(e.planProgress(Day.add(monday, -7))))
            put("advice", j.encodeToJsonElement(e.buildWeek(Day.today).advice))
            put("lastweek", j.encodeToJsonElement(e.buildWeek(Day.add(monday, -7)).advice))
            put("suggestions", j.encodeToJsonElement(e.budgetSuggestions()))
            put("recap", buildJsonArray { lastMonth.run { listOf(spent, income, saved, bills, everyday, kept.toDouble(), budgeted.toDouble(), purchases.toDouble(), noSpendDays.toDouble(), stores.toDouble()) }.forEach { add(it) } })
        }
        fun rename(x: JsonElement): JsonElement = when (x) {
            is JsonObject -> JsonObject(x.entries.associate { (k, v) -> named(k) to rename(v) })
            is JsonArray -> JsonArray(x.map(::rename))
            is JsonPrimitive -> if (x.isString) JsonPrimitive(named(x.content)) else x
        }
        File(dir, "kotlin.json").writeText(j.encodeToString(rename(out)))
    }
}
