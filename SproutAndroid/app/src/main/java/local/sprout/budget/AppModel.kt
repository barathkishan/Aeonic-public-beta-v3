package local.sprout.budget

import android.app.Application
import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import local.sprout.budget.data.*
import local.sprout.budget.ui.Entry
import local.sprout.budget.ui.Kind
import local.sprout.budget.ui.Screen
import local.sprout.budget.ui.kind
import java.io.File
import java.security.KeyStore
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Keeps the bank key encrypted with a key that lives in Android's Keystore and can't be copied off this phone. */
class KeystoreSecrets(context: Context) : Secrets {
    private val prefs = context.getSharedPreferences("sprout-secrets", Context.MODE_PRIVATE)
    private val alias = "sprout-secrets"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }

    override fun get(name: String): String? {
        val (iv, text) = prefs.getString(name, null)?.split(':') ?: return null
        return runCatching {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
            String(c.doFinal(Base64.decode(text, Base64.NO_WRAP)))
        }.getOrNull()
    }

    override fun set(name: String, value: String?) {
        if (value == null) { prefs.edit(commit = true) { remove(name) }; return }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
        prefs.edit(commit = true) { putString(name, b64(c.iv) + ":" + b64(c.doFinal(value.toByteArray()))) }
    }
}

/** The one engine, used by the screens and by background sync, always on its own thread. */
object Core {
    private val thread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private var engine: Engine? = null

    fun file(c: Context) = File(c.filesDir, "sprout-data.json")

    suspend fun <T> run(context: Context, work: suspend Engine.() -> T): T = withContext(thread) {
        val e = engine ?: Engine(LocalStore(file(context)), KeystoreSecrets(context.applicationContext)).also { engine = it }
        e.work()
    }
}

object Prefs {
    const val LOCK = "lock"
    const val PURCHASES = "alertsPurchases"
    const val BUDGETS = "alertsBudgets"
    const val RECAP = "recapReminder"
    const val RECAP_SHOWN = "recapShownFor"
    const val APPEARANCE = "appearance"
    fun of(c: Context) = c.getSharedPreferences("sprout", Context.MODE_PRIVATE)!!
    fun on(c: Context, key: String) = of(c).getBoolean(key, true)
}

class AppModel(private val app: Application) : AndroidViewModel(app) {
    var isSetUp by mutableStateOf(Core.file(app).exists())
        private set
    var state by mutableStateOf<AppState?>(null)
        private set
    /** Goes up whenever the data changes, so screens reload. */
    var version by mutableIntStateOf(0)
        private set
    var syncing by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
    var tab by mutableIntStateOf(0)
    var locked by mutableStateOf(Prefs.on(app, Prefs.LOCK))
    /** Set just before opening a file picker or the phone's PIN screen, so coming back doesn't lock. */
    var skipNextLock = false
    var celebrations by mutableIntStateOf(0)
    var appearance by mutableStateOf(Prefs.of(app).getString(Prefs.APPEARANCE, "dark")!!)
        private set
    /** Goes up when you come back after a while, so every tab starts fresh, like the iPhone app. */
    var freshStart by mutableIntStateOf(0)
        private set
    private var awaySince = 0L

    /** A backup waiting for you to say "replace": the data, what the question says, and whether "keep mine" is offered. */
    class PendingRestore(val data: LocalData, val text: String, val keep: Boolean)
    var pendingRestore by mutableStateOf<PendingRestore?>(null)

    init { Cloud.load(app) }

    fun wentAway() { awaySince = System.currentTimeMillis(); Cloud.saveSoon(app) }
    fun cameBack() {
        val away = awaySince
        awaySince = 0
        if (away == 0L || System.currentTimeMillis() - away < 15_000) return
        freshStart++
        // A bank login or the guide may be waiting for you; everything else starts again from the tabs.
        if (stack.none { it.screen is Screen.BankLogin || it.screen is Screen.Banks || it.screen is Screen.Guide || it.screen is Screen.Password }) stack.clear()
    }

    fun askRestore(d: LocalData, text: String, keep: Boolean = false) { pendingRestore = PendingRestore(d, text, keep) }

    fun restore(d: LocalData) {
        viewModelScope.launch {
            try {
                val r = engine { restore(d) }
                if (!isSetUp) locked = false
                isSetUp = true
                message = "Restored ${r.transactions} transactions"
                refresh()
            } catch (e: AppError) { message = e.message }
        }
    }

    fun keepMine() { viewModelScope.launch { Cloud.saveToGoogle(app); Cloud.syncError?.let { message = it } } }

    /** A backup (encrypted or not), or the transfer file made on the Mac. Asks before replacing anything. */
    suspend fun openBackupFile(bytes: ByteArray) {
        val file = try { BackupFile.read(bytes) } catch (e: AppError) { null }
        val question = "What's on this phone now is replaced and can't be brought back."
        when (file) {
            is BackupFile.Sealed -> open(Screen.Password("Backup password", true, "Open", "The password you chose when you set up backups.", {
                val d = BackupFile.open(file, it)
                askRestore(d, "The backup has ${d.transactions.size} transactions. $question")
            }))
            is BackupFile.Plain -> askRestore(file.data, "The backup has ${file.data.transactions.size} transactions. $question")
            null -> {
                val r = engine { importFile(bytes) }       // the Mac's transfer file
                if (!isSetUp) locked = false
                isSetUp = true
                message = "${r.transactions} transactions moved to this phone"
                refresh()
            }
        }
    }

    /** Screens opened on top of the tabs. */
    val stack = mutableStateListOf<Entry>()
    /** Where tappable rows are on screen, so what they open can grow out of them. */
    val zoomRects = mutableMapOf<String, androidx.compose.ui.geometry.Rect>()
    var tabBarMini by mutableStateOf(false)
    /** Each tab keeps its scroll position, like the iPhone's tabs. */
    val tabLists = List(5) { androidx.compose.foundation.lazy.LazyListState() }

    /** zoom: the key of the row it was opened from (see zoomSource), so it grows out of that row. */
    fun open(s: Screen, zoom: String? = null) {
        val top = stack.lastOrNull { !it.closing }
        if (top?.screen == s) return
        val kind = s.kind
        // A page opened from a sheet slides across inside that sheet, as on iPhone.
        val host = if (kind == Kind.Push && top != null && (top.kind == Kind.Sheet || top.host != null)) (top.host ?: top) else null
        stack += Entry(s, kind, tab, zoom, zoom?.let { zoomRects[it] }, host)
    }
    fun dismiss(e: Entry) {
        e.closing = true
        stack.filter { it.host == e }.forEach { it.closing = true }
    }
    fun back() { stack.lastOrNull { !it.closing && (it.kind != Kind.Push || it.host != null || it.tab == tab) }?.let(::dismiss) }
    fun close(s: Screen) { stack.lastOrNull { it.screen == s && !it.closing }?.let(::dismiss) }

    /** Tapping the tab you're on goes back to its first page, then scrolls it to the top. */
    fun selectTab(i: Int) {
        tabBarMini = false
        if (i != tab) { tab = i; return }
        val pushed = stack.filter { it.kind == Kind.Push && it.host == null && it.tab == i && !it.closing }
        if (pushed.isNotEmpty()) pushed.forEach(::dismiss)
        else viewModelScope.launch { tabLists[i].animateScrollToItem(0) }
    }

    fun changeAppearance(v: String) { appearance = v; Prefs.of(app).edit { putString(Prefs.APPEARANCE, v) } }

    suspend fun <T> engine(work: suspend Engine.() -> T): T = Core.run(app, work)

    suspend fun refresh() {
        if (!isSetUp) return
        state = engine { state() }
        version++
    }

    /** Runs something that can fail, shows how it went, and redraws. Returns the error message, if any. */
    suspend fun attempt(done: String? = null, work: suspend Engine.() -> Unit): String? = try {
        engine(work)
        if (done != null) message = done
        refresh()
        null
    } catch (e: CancellationException) { throw e } catch (e: Exception) { describe(e) }

    fun act(done: String? = null, work: suspend Engine.() -> Unit) { viewModelScope.launch { attempt(done, work)?.let { message = it } } }

    fun describe(e: Exception): String = (e as? AppError)?.message ?: "Something went wrong (${e.javaClass.simpleName}). Please try again."

    fun startFresh() { viewModelScope.launch { engine { commit() }; locked = false; isSetUp = true; refresh() } }

    fun opened() {
        viewModelScope.launch {
            if (!isSetUp) return@launch
            refresh()
            checkRecap()
            // You're using the app, so the bank is told you're here and its daily limit doesn't apply.
            val due = engine { ebConfigured && data.ebAccounts.isNotEmpty() }
            if (due) sync { syncIfDue(30, userPresent = true); null }
        }
    }

    /** Pull to refresh: new transactions from the bank first, then redraw. */
    fun pullToRefresh() {
        viewModelScope.launch {
            if (state?.ebConfigured == true && state?.accounts?.isNotEmpty() == true) sync {
                val r = syncAll(userPresent = true)
                r.errors.firstOrNull() ?: if (r.added > 0) "${r.added} new transaction${if (r.added == 1) "" else "s"} from your bank" else "Up to date with your bank"
            } else {
                // No bank to ask: still show the spinner for a moment, as iOS does, so the pull settles back.
                syncing = true
                try { refresh(); kotlinx.coroutines.delay(600) } finally { syncing = false }
            }
        }
    }

    private suspend fun sync(work: suspend Engine.() -> String?) {
        if (syncing) return
        syncing = true
        try {
            engine(work)?.let { message = it }
            Notify.alerts(app)
            refresh()
            Cloud.saveSoon(app)
        } catch (e: AppError) { message = e.message } finally { syncing = false }
    }

    /** The first time you open Sprout in a new month, show last month's recap once. */
    private suspend fun checkRecap() {
        val last = Day.lastMonth()
        if (Prefs.of(app).getString(Prefs.RECAP_SHOWN, null) == last) return
        if (!engine { monthTx(last).isNotEmpty() }) return
        Prefs.of(app).edit { putString(Prefs.RECAP_SHOWN, last) }
        open(Screen.Recap(last))
    }

    suspend fun read(uri: Uri): ByteArray = withContext(Dispatchers.IO) {
        try {
            app.contentResolver.openInputStream(uri)!!.use { s ->
                val b = s.readBytes()
                if (b.size > 50_000_000) throw AppError("That file is too big.")
                b
            }
        } catch (e: AppError) { throw e } catch (e: Exception) { throw AppError("That file couldn't be opened.") }
    }

    fun fileName(uri: Uri): String = runCatching {
        app.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment.orEmpty()

    fun importData(uri: Uri) {
        viewModelScope.launch {
            try { openBackupFile(read(uri)) } catch (e: AppError) { message = e.message }
        }
    }

    fun importCsv(uri: Uri) {
        viewModelScope.launch {
            try {
                val bytes = read(uri)
                val (added, skipped) = engine { importCsv(bytes) }
                message = "Imported $added new transactions ($skipped already there)"
                refresh()
            } catch (e: AppError) { message = e.message }
        }
    }

    fun saveBackup(uri: Uri) {
        viewModelScope.launch {
            try {
                val text = engine { exportBackup() }
                withContext(Dispatchers.IO) { app.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) } }
                message = "Backup saved"
            } catch (e: Exception) { message = "The backup couldn't be saved there." }
        }
    }

    fun eraseEverything() {
        viewModelScope.launch {
            engine { eraseAll() }
            Cloud.stopBackups(app)
            Cloud.signOut(app)
            stack.clear()
            tab = 0
            state = null
            isSetUp = false
        }
    }
}
