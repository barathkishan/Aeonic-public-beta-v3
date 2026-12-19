package local.sprout.budget

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import local.sprout.budget.data.*
import java.security.MessageDigest

/**
 * Two ways to keep a copy of your data off the phone, both encrypted with a password only you know:
 * a backup file in a folder you choose, and a copy in your own Firebase project after signing in with Google.
 * The bank's access key is never in either.
 */
object Cloud {
    private fun prefs(c: Context) = c.getSharedPreferences("sprout-cloud", Context.MODE_PRIVATE)
    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String?) = s?.let { runCatching { Base64.decode(it, Base64.NO_WRAP) }.getOrNull() }
    private const val FILE = "Sprout backup.json"

    // What the settings screen shows. Compose state, so it redraws when these change.
    var folderName by mutableStateOf<String?>(null)
    var lastBackup by mutableStateOf<Long?>(null)
    var backupError by mutableStateOf<String?>(null)
    var hasBackupPassword by mutableStateOf(false)
    var email by mutableStateOf<String?>(null)
    var lastSaved by mutableStateOf<Long?>(null)
    var hasSyncPassword by mutableStateOf(false)
    var syncError by mutableStateOf<String?>(null)
    var busy by mutableStateOf(false)

    private var session: Firebase.Session? = null

    fun load(c: Context) {
        val p = prefs(c)
        folderName = p.getString("folderName", null)
        lastBackup = p.getLong("lastBackup", 0).takeIf { it > 0 }
        email = p.getString("google.email", null)
        lastSaved = p.getLong("google.lastSaved", 0).takeIf { it > 0 }
        val s = KeystoreSecrets(c)
        hasBackupPassword = s.get("backup.key") != null
        hasSyncPassword = s.get("sync.key") != null
    }

    /** Saves a fresh copy in the background: when you leave the app and after a bank sync. */
    fun saveSoon(c: Context) {
        if (prefs(c).getString("folder", null) == null && email == null) return
        WorkManager.getInstance(c).enqueueUniqueWork("cloud", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<CloudWorker>().build())
    }

    suspend fun saveAll(c: Context) { backUp(c); saveToGoogle(c) }

    // ---- Backup to a folder ----

    suspend fun setBackupPassword(c: Context, password: String) {
        if (password.length < 8) throw AppError("Use at least 8 characters.")
        val salt = CloudCrypto.newSalt()
        val key = withContext(Dispatchers.Default) { CloudCrypto.key(password, salt) }
        prefs(c).edit(commit = true) { putString("backup.salt", b64(salt)) }
        KeystoreSecrets(c).set("backup.key", b64(key))
        hasBackupPassword = true
    }

    /** You picked a folder: remember it and back up straight away. */
    suspend fun chooseFolder(c: Context, tree: Uri) {
        c.contentResolver.takePersistableUriPermission(tree, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        val name = runCatching {
            val doc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            c.contentResolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull() ?: "your folder"
        prefs(c).edit(commit = true) { putString("folder", tree.toString()); putString("folderName", name) }
        folderName = name
        backUp(c)
    }

    fun stopBackups(c: Context) {
        prefs(c).getString("folder", null)?.let { runCatching { c.contentResolver.releasePersistableUriPermission(Uri.parse(it), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } }
        prefs(c).edit(commit = true) { remove("folder"); remove("folderName") }
        folderName = null
    }

    suspend fun backUp(c: Context) {
        val tree = prefs(c).getString("folder", null)?.let(Uri::parse) ?: return
        val key = unb64(KeystoreSecrets(c).get("backup.key"))
        val salt = unb64(prefs(c).getString("backup.salt", null))
        if (key == null || salt == null) { backupError = "Backups are paused: choose a backup password first."; return }
        val plain = Core.run(c) { exportBackup() }.toByteArray()
        try {
            val file = withContext(Dispatchers.Default) { BackupFile.write(plain, salt, key) }
            withContext(Dispatchers.IO) {
                val r = c.contentResolver
                val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
                val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
                val existing = r.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { cur ->
                    generateSequence { if (cur.moveToNext()) cur.getString(0) to cur.getString(1) else null }.firstOrNull { it.second == FILE }?.first
                }
                val target = existing?.let { DocumentsContract.buildDocumentUriUsingTree(tree, it) }
                    ?: DocumentsContract.createDocument(r, parent, "application/json", FILE) ?: throw AppError("no file")
                r.openOutputStream(target, "wt")!!.use { it.write(file) }
            }
            lastBackup = System.currentTimeMillis()
            prefs(c).edit { putLong("lastBackup", lastBackup!!) }
            backupError = null
        } catch (e: Exception) {
            backupError = "Couldn't save the backup. Choose the folder again."
        }
    }

    // ---- Google account ----

    fun config(): FirebaseConfig? = BuildConfig.FIREBASE_API_KEY.takeIf { it.isNotEmpty() && BuildConfig.GOOGLE_WEB_CLIENT.isNotEmpty() }
        ?.let { FirebaseConfig(it, BuildConfig.FIREBASE_PROJECT, BuildConfig.GOOGLE_WEB_CLIENT) }

    /** The fingerprint Firebase needs for this app (Project settings → Your apps → SHA certificate fingerprints). */
    fun fingerprint(c: Context): String = runCatching {
        val sig = if (Build.VERSION.SDK_INT >= 28) c.packageManager.getPackageInfo(c.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo!!.apkContentsSigners[0]
        else @Suppress("DEPRECATION") c.packageManager.getPackageInfo(c.packageName, PackageManager.GET_SIGNATURES).signatures!![0]
        MessageDigest.getInstance("SHA-1").digest(sig.toByteArray()).joinToString(":") { "%02X".format(it) }
    }.getOrDefault("")

    private fun firebase(c: Context): Firebase {
        val cfg = config() ?: throw AppError("Add your Firebase file first (see the steps).")
        return Firebase(cfg, RealHttp, mapOf("X-Android-Package" to c.packageName, "X-Android-Cert" to fingerprint(c).replace(":", "")))
    }

    private suspend fun session(c: Context): Firebase.Session {
        val p = prefs(c)
        val s = session ?: Firebase.Session(p.getString("google.uid", null) ?: throw AppError("Sign in with Google first."), email ?: "",
            "", KeystoreSecrets(c).get("google.refresh") ?: throw AppError("Sign in with Google again."), 0)
        return firebase(c).refresh(s).also {
            session = it
            if (it.refreshToken != s.refreshToken) KeystoreSecrets(c).set("google.refresh", it.refreshToken)
        }
    }

    /** Android's own Google account picker, then Firebase. Returns whether a saved copy is waiting in your account. */
    suspend fun signIn(activity: Activity): Boolean {
        val cfg = config() ?: throw AppError("Add your Firebase file first (see the steps).")
        busy = true
        try {
            val option = GetGoogleIdOption.Builder().setServerClientId(cfg.webClientId).setFilterByAuthorizedAccounts(false).setAutoSelectEnabled(false).build()
            val result = try {
                CredentialManager.create(activity).getCredential(activity, GetCredentialRequest.Builder().addCredentialOption(option).build())
            } catch (e: GetCredentialCancellationException) { return false }
            catch (e: NoCredentialException) { throw AppError("Add a Google account to this phone first (Settings → Passwords & accounts).") }
            catch (e: GetCredentialException) { throw AppError("Google sign-in didn't work: ${e.message ?: e.type}. Check the SHA-1 fingerprint in your Firebase project.") }
            val idToken = runCatching { GoogleIdTokenCredential.createFrom(result.credential.data).idToken }.getOrNull() ?: throw AppError("Google didn't sign you in.")
            val s = firebase(activity).signIn(idToken)
            session = s
            KeystoreSecrets(activity).set("google.refresh", s.refreshToken)
            prefs(activity).edit(commit = true) { putString("google.uid", s.uid); putString("google.email", s.email) }
            email = s.email
            syncError = null
            return runCatching { firebase(activity).fetch(s) }.getOrNull() != null
        } finally { busy = false }
    }

    fun signOut(c: Context) {
        val s = KeystoreSecrets(c)
        s.set("google.refresh", null); s.set("sync.key", null)
        prefs(c).edit(commit = true) { remove("google.uid"); remove("google.email"); remove("google.lastSaved"); remove("sync.salt") }
        session = null; email = null; lastSaved = null; hasSyncPassword = false
    }

    suspend fun hasSavedCopy(c: Context): Boolean = firebase(c).fetch(session(c)) != null

    /** Sets the sync password on this phone. With a saved copy in your account, the password must open it. */
    suspend fun setSyncPassword(c: Context, password: String) {
        val saved = firebase(c).fetch(session(c))
        val salt = saved?.salt ?: unb64(prefs(c).getString("sync.salt", null)) ?: CloudCrypto.newSalt()
        if (saved == null && password.length < 8) throw AppError("Use at least 8 characters.")
        val key = withContext(Dispatchers.Default) { CloudCrypto.key(password, salt) }
        if (saved != null) withContext(Dispatchers.Default) {
            try { CloudCrypto.open(saved.data, key) } catch (e: AppError) { throw AppError("That isn't your sync password.") }
        }
        prefs(c).edit(commit = true) { putString("sync.salt", b64(salt)) }
        KeystoreSecrets(c).set("sync.key", b64(key))
        hasSyncPassword = true
    }

    suspend fun saveToGoogle(c: Context, quiet: Boolean = true) {
        if (email == null) return
        val key = unb64(KeystoreSecrets(c).get("sync.key")) ?: return
        val salt = unb64(prefs(c).getString("sync.salt", null)) ?: return
        try {
            val plain = Core.run(c) { exportBackup() }.toByteArray()
            val sealed = withContext(Dispatchers.Default) { CloudCrypto.seal(plain, key) }
            firebase(c).save(session(c), sealed, salt, Build.MODEL)
            lastSaved = System.currentTimeMillis()
            prefs(c).edit { putLong("google.lastSaved", lastSaved!!) }
            syncError = null
        } catch (e: AppError) { syncError = e.message; if (!quiet) throw e }
    }

    /** The copy in your account, decrypted and ready to put in place. */
    suspend fun download(c: Context): Pair<LocalData, String?> {
        val saved = firebase(c).fetch(session(c)) ?: throw AppError("There's nothing saved in your Google account yet.")
        val key = unb64(KeystoreSecrets(c).get("sync.key")) ?: throw AppError("Enter your sync password first.")
        val plain = withContext(Dispatchers.Default) { CloudCrypto.open(saved.data, key) }
        return (BackupFile.decodeData(plain) ?: throw AppError("That saved copy is damaged.")) to saved.savedAt
    }
}

class CloudWorker(c: Context, p: androidx.work.WorkerParameters) : androidx.work.CoroutineWorker(c, p) {
    override suspend fun doWork(): Result {
        if (Core.file(applicationContext).exists()) { Cloud.load(applicationContext); Cloud.saveAll(applicationContext) }
        return Result.success()
    }
}
