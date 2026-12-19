package local.sprout.budget.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import local.sprout.budget.Cloud
import local.sprout.budget.Prefs
import local.sprout.budget.data.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// ---- Your own categories ----

/** The iPhone app stores SF Symbol names for your categories' icons; these are the Android ones that match. */
val categoryIcons: List<Pair<String, ImageVector>> = listOf(
    "tag.fill" to Icons.Default.LocalOffer, "gift.fill" to Icons.Default.CardGiftcard, "cup.and.saucer.fill" to Icons.Default.LocalCafe,
    "pawprint.fill" to Icons.Default.Pets, "dumbbell.fill" to Icons.Default.FitnessCenter, "airplane" to Icons.Default.Flight,
    "car.fill" to Icons.Default.DirectionsCar, "bicycle" to Icons.Default.PedalBike, "gamecontroller.fill" to Icons.Default.SportsEsports,
    "book.fill" to Icons.Default.Book, "tshirt.fill" to Icons.Default.Checkroom, "scissors" to Icons.Default.ContentCut,
    "sparkles" to Icons.Default.AutoAwesome, "heart.fill" to Icons.Default.Favorite, "leaf.fill" to Icons.Default.Eco,
    "house.fill" to Icons.Default.Home, "graduationcap.fill" to Icons.Default.School, "music.note" to Icons.Default.MusicNote,
    "film.fill" to Icons.Default.Movie, "camera.fill" to Icons.Default.PhotoCamera, "wrench.and.screwdriver.fill" to Icons.Default.Build,
    "creditcard.fill" to Icons.Default.CreditCard, "fork.knife" to Icons.Default.Restaurant, "wineglass.fill" to Icons.Default.WineBar,
    "pills.fill" to Icons.Default.Medication, "figure.walk" to Icons.AutoMirrored.Filled.DirectionsWalk, "laptopcomputer" to Icons.Default.Laptop,
    "phone.fill" to Icons.Default.Phone, "cart.fill" to Icons.Default.ShoppingCart, "star.fill" to Icons.Default.Star,
)
fun categoryIcon(name: String) = categoryIcons.firstOrNull { it.first == name }?.second ?: Icons.Default.LocalOffer
val categoryColors = listOf("30D158", "0A84FF", "FF9F0A", "F0379B", "A34DFF", "2CC9D9", "FFDE3B", "FF4B42", "8B6CF5", "6DC8A0", "BD8E57", "8E8E93")
fun hexColor(hex: String) = Color(0xFF000000 or (hex.toLongOrNull(16) ?: 0x8E8E93))

@Composable
fun CategoriesScreen(close: () -> Unit) {
    val m = LocalModel.current
    m.version   // redraw when categories change
    val mine = Categorize.custom
    val builtIn = Categorize.base.filter { Categorize.isSpending(it.id) && it.id != "pending" }
    Page("Categories", close, large = true) {
        item {
            Group("Yours", "Your categories work like Sprout's: give them a budget, pick them for payments, and see them in Insights.") {
                mine.forEach { c ->
                    RowItem(c.label, if (c.group == "needs") "Need" else "Want", Modifier.press { m.open(Screen.CategoryEdit(c.id)) }.padding(16.dp, 10.dp),
                        { CategoryIcon(c.id, 32.dp) }, { Chevron() })
                }
                FormRow("New category", icon = Icons.Default.AddCircle, onClick = { m.open(Screen.CategoryEdit(null)) })
            }
        }
        item { Group("Sprout's") { builtIn.forEach { c -> RowItem(c.label, if (c.group == "needs") "Need" else "Want", Modifier.padding(16.dp, 10.dp), { CategoryIcon(c.id, 32.dp) }) } } }
    }
}

/** Make a category, or change or remove one of yours. */
@Composable
fun CategoryEditScreen(s: Screen.CategoryEdit, close: () -> Unit) {
    val m = LocalModel.current
    val scope = rememberCoroutineScope()
    val old = remember { s.id?.let(Categorize::customInfo) }
    var name by remember { mutableStateOf(old?.label ?: "") }
    var group by remember { mutableStateOf(old?.group ?: "wants") }
    var icon by remember { mutableStateOf(old?.icon ?: "tag.fill") }
    var color by remember { mutableStateOf(old?.color ?: "30D158") }
    var error by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf(false) }
    val tint = hexColor(color)
    fun save() = scope.launch {
        var id = old?.id ?: ""
        error = m.attempt(if (old == null) "${name.trim()} added" else null) {
            if (old == null) id = addCategory(name, group, icon, color) else editCategory(old.id, name, group, icon, color)
        }
        if (error == null) { close(); s.onSaved(id) }
    }
    Page(if (old == null) "New category" else "Category", close, action = { SaveAction(if (old == null) "Add" else "Save", name.isNotBlank()) { save() } }) {
        item {
            Group(error = error) {
                Row(Modifier.padding(16.dp, 12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                    TintIcon(categoryIcon(icon), tint, 48.dp, round = false)
                    Field(name, { name = it }, "Name, e.g. Gifts", Modifier.weight(1f).padding(vertical = 12.dp), size = 18.sp)
                }
                Box(Modifier.padding(12.dp, 8.dp)) { Segmented(listOf("needs" to "Need", "wants" to "Want"), group) { group = it } }
            }
        }
        item {
            Group("Colour") {
                Grid(categoryColors, 6) { c ->
                    Box(Modifier.size(40.dp).clip(CircleShape).border(3.dp, if (c == color) pal.text else Color.Transparent, CircleShape).padding(5.dp).clip(CircleShape)
                        .background(hexColor(c)).press("Colour $c") { color = c })
                }
            }
        }
        item {
            Group("Icon") {
                Grid(categoryIcons, 6) { (n, v) ->
                    val on = n == icon
                    Box(Modifier.size(44.dp).clip(CircleShape).background(if (on) tint.copy(alpha = 0.18f) else pal.faint).press(n) { icon = n }, Alignment.Center) {
                        Icon(v, null, tint = if (on) tint else pal.second)
                    }
                }
            }
        }
        if (old != null) item { Group { FormRow("Remove category", color = pal.red, onClick = { removing = true }) } }
    }
    if (removing && old != null) Confirm("Remove ${old.label}?", "Its payments go back to the category Sprout would give them, and its budget is removed.", "Remove", { removing = false }) {
        scope.launch { error = m.attempt("${old.label} removed") { removeCategory(old.id) }; if (error == null) close() }
    }
}

@Composable
private fun <T> Grid(items: List<T>, columns: Int, cell: @Composable (T) -> Unit) =
    Column(Modifier.fillMaxWidth().padding(12.dp), Arrangement.spacedBy(10.dp)) {
        items.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                row.forEach { Box(Modifier.weight(1f), Alignment.Center) { cell(it) } }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }

// ---- Tax estimate (beta) ----

@Composable
private fun Beta() = Text("BETA", Modifier.clip(CircleShape).background(pal.orange.copy(alpha = 0.16f)).padding(horizontal = 7.dp, vertical = 3.dp),
    color = pal.orange, fontSize = 11.sp, fontWeight = FontWeight.Bold)

@Composable
fun TaxScreen(close: () -> Unit) {
    val c = LocalContext.current
    val p = remember { Prefs.of(c) }
    fun saved(k: String) = p.getString(k, "") ?: ""
    var job by remember { mutableStateOf(p.getString("tax.job", "student")!!) }
    var gross by remember { mutableStateOf(saved("tax.gross")) }
    var months by remember { mutableIntStateOf(p.getInt("tax.months", 12)) }
    var withheld by remember { mutableStateOf(saved("tax.withheld")) }
    var health by remember { mutableStateOf(saved("tax.health")) }
    var costs by remember { mutableStateOf(saved("tax.costs")) }
    var church by remember { mutableStateOf(p.getBoolean("tax.church", false)) }
    LaunchedEffect(job, gross, months, withheld, health, costs, church) {
        p.edit { putString("tax.job", job); putString("tax.gross", gross); putInt("tax.months", months); putString("tax.withheld", withheld)
            putString("tax.health", health); putString("tax.costs", costs); putBoolean("tax.church", church) }
    }
    fun num(s: String) = parseEuro(s) ?: 0.0
    val e = TaxEstimate(job, num(gross), months, num(withheld), num(health), num(costs), church)
    Page("Tax estimate", close, large = true) {
        item {
            SCard {
                Row(verticalAlignment = Alignment.CenterVertically) { T("Tax for ${TaxEstimate.YEAR}", Modifier.weight(1f), color = pal.second, weight = FontWeight.Medium); Beta() }
                RollingMoney(e.totalTax, 40.sp)
                Small(if (e.gross == 0.0) "Enter your gross pay below to see an estimate."
                    else if (e.isMinijob) "A minijob up to €${TaxEstimate.MINIJOB.toInt()} a month: your employer pays a flat tax, so you pay none."
                    else "${Money.format(e.totalTax / 12)} a month · you'd keep about ${Money.format(e.net / 12)} a month")
                if (num(withheld) > 0 && !e.isMinijob) {
                    val r = e.refund
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (r >= 0) Icons.Default.ArrowCircleDown else Icons.Default.Error, null, tint = if (r >= 0) pal.accent else pal.orange)
                        T(if (r >= 0) "A tax return could pay you back about ${Money.format(r)}" else "You may owe about ${Money.format(-r)} more",
                            weight = FontWeight.SemiBold, color = if (r >= 0) pal.accent else pal.orange)
                    }
                }
            }
        }
        item {
            Group("Your job", "Gross pay and tax taken off are on your payslips. Your bank only shows what you got after tax.") {
                PickRow("Type", listOf("student" to "Working student", "minijob" to "Minijob", "employee" to "Employee"), job) { job = it }
                AmountRow("Gross pay a month", gross) { gross = it }
                StepRow("Months this year: $months", months, 1..12) { months = it }
                AmountRow("Tax taken off so far", withheld) { withheld = it }
            }
        }
        item {
            Group("Optional", "Work costs only count above €${TaxEstimate.WORK.toInt()}, which everyone gets anyway: travel to work, a laptop, work clothes.") {
                AmountRow("Own health insurance /month", health) { health = it }
                AmountRow("Work costs this year", costs) { costs = it }
                ToggleRow("Church tax", church) { church = it }
            }
        }
        item {
            Group("How it's worked out") {
                FormRow("Gross for the year", Money.format(e.gross))
                FormRow("Social insurance", Money.format(-e.social))
                FormRow("Taxable income", Money.format(e.taxableIncome))
                FormRow("Income tax", Money.format(-e.incomeTax))
                if (e.soli > 0) FormRow("Solidarity surcharge", Money.format(-e.soli))
                if (e.churchTax > 0) FormRow("Church tax", Money.format(-e.churchTax))
            }
        }
        item { Small("Beta: a rough estimate for a single person without children, using the 2026 rates. It isn't tax advice, and Sprout doesn't take it off your income anywhere. Check your real tax with ELSTER or a tax adviser.") }
    }
}

// ---- Passwords ----

/** Choose a password (typed twice), or type one to open something. */
@Composable
fun PasswordScreen(s: Screen.Password, close: () -> Unit) {
    val m = LocalModel.current
    val scope = rememberCoroutineScope()
    var pw by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun go() {
        if (!s.existing && pw != again) { error = "Those don't match."; return }
        scope.launch {
            busy = true
            try { s.onDone(pw); close(); s.after() }
            catch (e: CancellationException) { throw e } catch (e: Exception) { error = m.describe(e) }
            busy = false
        }
    }
    Page(s.title, close, action = { SaveAction(if (busy) "Checking…" else s.button, !busy && pw.isNotEmpty() && (s.existing || again.isNotEmpty())) { go() } }) {
        item {
            Group(error = error, footer = s.footer) {
                Secret(pw, { pw = it }, if (s.existing) s.title else "New password")
                if (!s.existing) Secret(again, { again = it }, "Type it again")
            }
        }
        if (busy) item { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Small("Working out the key… this takes a moment.") } }
    }
}

@Composable
private fun Secret(value: String, onChange: (String) -> Unit, hint: String) =
    Box(Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(horizontal = 16.dp), Alignment.CenterStart) {
        BasicTextField(value, onChange, Modifier.fillMaxWidth().padding(vertical = 14.dp).semantics { contentDescription = hint }, singleLine = true,
            textStyle = TextStyle(pal.text, 16.sp), cursorBrush = SolidColor(pal.accent), visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            decorationBox = { inner -> if (value.isEmpty()) T(hint, size = 16.sp, color = pal.second); inner() })
    }

private fun ago(ms: Long?): String = ms?.let {
    val min = (System.currentTimeMillis() - it) / 60000
    if (min < 1) "just now" else if (min < 60) "$min min ago" else if (min < 1440) "${min / 60} h ago" else DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.UK).format(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()))
} ?: "Not yet"

private fun when_(savedAt: String?) = savedAt?.let { runCatching { ", saved " + DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.UK).format(Instant.parse(it).atZone(ZoneId.systemDefault())) }.getOrNull() } ?: ""

// ---- Google account ----

@Composable
fun GoogleSection() {
    val m = LocalModel.current
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var signingOut by remember { mutableStateOf(false) }
    fun run(work: suspend () -> Unit) = scope.launch { try { work() } catch (e: CancellationException) { throw e } catch (e: Exception) { m.message = m.describe(e) } }
    fun askPassword(existing: Boolean) = m.open(Screen.Password(
        "Sync password", existing, if (existing) "Unlock" else "Save",
        if (existing) "Enter the sync password you chose when you first signed in, on this phone or your iPhone."
        else "Your data is encrypted with this before it leaves your phone, so not even Google can read it. If you forget it, the saved copy can't be opened: keep it in your password manager.",
        { Cloud.setSyncPassword(c, it) }) {
        run {
            if (existing) { val (d, at) = Cloud.download(c); m.askRestore(d, "Your Google account has ${d.transactions.size} transactions${when_(at)}. If you keep this phone's data instead, it replaces the saved copy.", keep = true) }
            else { Cloud.saveToGoogle(c, quiet = false); m.message = "Saved to your Google account" }
        }
    })
    Group("Google account", Cloud.syncError ?: if (Cloud.email != null) "Sprout saves an encrypted copy every time you leave the app. Sign in on another phone with the same Google account and sync password to get it back."
        else "Sign in to keep an encrypted copy of your data in your own Firebase project, and get it back on any phone, iPhone included.") {
        when {
            Cloud.config() == null -> FormRow("Set up Google sign-in", icon = Icons.Default.PersonAdd, chevron = true, onClick = { m.open(Screen.FirebaseGuide) })
            Cloud.email == null -> FormRow("Sign in with Google", enabled = !Cloud.busy, onClick = {
                run { val waiting = Cloud.signIn(c as Activity); if (Cloud.email != null) askPassword(waiting) }
            }) {
                if (Cloud.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else Box(Modifier.size(28.dp).clip(CircleShape).background(Color(0xFF4285F4)), Alignment.Center) { T("G", color = Color.White, weight = FontWeight.Bold) }
            }
            else -> {
                FormRow("Signed in as", Cloud.email)
                if (!Cloud.hasSyncPassword) FormRow("Choose your sync password", icon = Icons.Default.Key, onClick = { run { askPassword(Cloud.hasSavedCopy(c)) } })
                else {
                    FormRow("Last saved", ago(Cloud.lastSaved))
                    FormRow("Save now", color = pal.accent, onClick = { run { Cloud.saveToGoogle(c, quiet = false); m.message = "Saved to your Google account" } })
                    FormRow("Get my data back from Google", color = pal.accent, onClick = {
                        run { val (d, at) = Cloud.download(c); m.askRestore(d, "Your Google account has ${d.transactions.size} transactions${when_(at)}. What's on this phone now is replaced.") }
                    })
                }
                FormRow("Sign out", color = pal.red, onClick = { signingOut = true })
            }
        }
    }
    if (signingOut) Confirm("Sign out of Google?", "Your data stays on this phone and in your Google account. Sprout stops saving new changes there.", "Sign out", { signingOut = false }) { Cloud.signOut(c) }
}

/** The one-time setup on Firebase's website, done with your own Google account. */
@Composable
fun FirebaseGuideScreen(close: () -> Unit) {
    val c = LocalContext.current
    val m = LocalModel.current
    val rules = """
        rules_version = '2';
        service cloud.firestore {
          match /databases/{database}/documents {
            match /users/{uid}/{document=**} {
              allow read, write: if request.auth != null && request.auth.uid == uid;
            }
          }
        }
    """.trimIndent()
    val sha = remember { Cloud.fingerprint(c) }
    fun copy(label: String, v: String) { c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, v)); m.message = "$label copied" }
    val steps = listOf(
        "Create a project" to "On a computer, open console.firebase.google.com, sign in with your Google account and create a project called Sprout. You can turn Google Analytics off. Already set it up for the iPhone app? Use the same project.",
        "Turn on Google sign-in" to "Build → Authentication → Get started → Sign-in method → Google → Enable, choose your email as the support email, then Save.",
        "Create the database" to "Build → Firestore Database → Create database. Pick a location in Europe, such as Frankfurt, and start in production mode.",
        "Lock it to you" to "In Firestore, open Rules, replace everything with the rules below, and Publish. Only you, signed in, can then read or write your data.",
        "Add Sprout for Android" to "Project settings → Your apps → Add app → Android. Package name: local.sprout.budget. Paste the SHA-1 fingerprint below, then download google-services.json.",
        "Put the file in Sprout" to "Copy google-services.json into the SproutAndroid/app folder on your computer, then press Run in Android Studio.",
    )
    Page("Google sign-in", close) {
        item {
            Group("About 10 minutes, once", "Firebase's free plan is plenty for this. Do step 2 before step 5: the file only includes Google sign-in once it's turned on.") {
                steps.forEachIndexed { i, (t, d) ->
                    Row(Modifier.padding(16.dp, 10.dp), Arrangement.spacedBy(14.dp)) {
                        Box(Modifier.size(28.dp).clip(CircleShape).background(pal.accent.copy(alpha = 0.16f)), Alignment.Center) { T("${i + 1}", size = 14.sp, weight = FontWeight.Bold, color = pal.accent) }
                        Column(Modifier.weight(1f)) { T(t, weight = FontWeight.SemiBold); Small(d) }
                    }
                }
            }
        }
        item {
            Group("SHA-1 fingerprint for step 5") {
                T(sha, Modifier.padding(16.dp, 12.dp), 13.sp)
                FormRow("Copy fingerprint", icon = Icons.Default.ContentCopy, onClick = { copy("Fingerprint", sha) })
            }
        }
        item {
            Group("Security rules") {
                Text(rules, Modifier.padding(16.dp, 12.dp), fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = pal.text)
                FormRow("Copy rules", icon = Icons.Default.ContentCopy, onClick = { copy("Rules", rules) })
            }
        }
    }
}

// ---- Backup to a folder ----

@Composable
fun BackupSection() {
    val m = LocalModel.current
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    fun run(work: suspend () -> Unit) = scope.launch { try { work() } catch (e: CancellationException) { throw e } catch (e: Exception) { m.message = m.describe(e) } }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) run { Cloud.chooseFolder(c, uri); m.message = Cloud.backupError ?: "Sprout backs up to ${Cloud.folderName} now" }
    }
    fun pickFolder() { m.skipNextLock = true; folder.launch(null) }
    fun newPassword(thenFolder: Boolean) = m.open(Screen.Password("Backup password", false, "Save",
        "Your backup is encrypted with this, so nobody else can read it. If you forget it, the backup can't be opened: keep it in your password manager.",
        { Cloud.setBackupPassword(c, it) }) { if (thenFolder) pickFolder() else run { Cloud.backUp(c) } })
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) run { m.openBackupFile(m.read(uri)) }
    }
    Group("Backup", Cloud.backupError ?: "Choose a folder and Sprout saves an encrypted copy there every time you leave the app. Pick one your cloud drive app keeps in sync if you want it off this phone. Your bank access key isn't in the backup.") {
        val name = Cloud.folderName
        if (name != null) {
            if (!Cloud.hasBackupPassword) FormRow("Choose a backup password", icon = Icons.Default.Lock, color = pal.amber, onClick = { newPassword(false) })
            FormRow("Saving to", name)
            FormRow("Last backup", ago(Cloud.lastBackup))
            FormRow("Back up now", color = pal.accent, onClick = { run { Cloud.backUp(c); m.message = Cloud.backupError ?: "Backed up" } })
            FormRow("Change folder", color = pal.accent, onClick = ::pickFolder)
            if (Cloud.hasBackupPassword) FormRow("Change backup password", color = pal.accent, onClick = { newPassword(false) })
            FormRow("Stop backing up", color = pal.red, onClick = { Cloud.stopBackups(c) })
        } else FormRow("Back up to a folder", icon = Icons.Default.CloudUpload, onClick = { if (Cloud.hasBackupPassword) pickFolder() else newPassword(true) })
        FormRow("Restore from a backup", icon = Icons.Default.CloudDownload, onClick = { m.skipNextLock = true; restore.launch(arrayOf("*/*")) })
    }
}

@Composable fun BetaRow(label: String, icon: ImageVector, onClick: () -> Unit) = FormRow(label, icon = icon, chevron = true, onClick = onClick) { Beta() }
val GuideIcon = Icons.AutoMirrored.Filled.MenuBook
