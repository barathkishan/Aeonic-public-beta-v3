package local.sprout.budget.data

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.security.SecureRandom
import java.time.Instant
import java.util.Base64
import java.util.zip.Deflater
import java.util.zip.Inflater
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Packs your data for the cloud: compressed, then encrypted with a key made from your password. Byte for byte the
 * same as the iPhone app (CloudCrypto.swift), so a copy saved on one phone opens on the other.
 */
object CloudCrypto {
    const val ROUNDS = 310_000      // PBKDF2-SHA256, as recommended for passwords
    private val random = SecureRandom()

    fun newSalt(): ByteArray = ByteArray(16).also(random::nextBytes)

    /** The same password and salt always give the same key, on any phone. Takes a second or two: call it off the main thread. */
    fun key(password: String, salt: ByteArray): ByteArray {
        if (password.isEmpty()) throw AppError("Enter a password.")
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(password.toCharArray(), salt, ROUNDS, 256)).encoded
    }

    /** Raw DEFLATE, then AES-GCM as nonce + ciphertext + tag (what Apple's CryptoKit calls "combined"). */
    fun seal(plain: ByteArray, key: ByteArray): ByteArray {
        val d = Deflater(Deflater.DEFAULT_COMPRESSION, true)
        d.setInput(plain); d.finish()
        val small = ByteArrayOutputStream().apply { val buf = ByteArray(65536); while (!d.finished()) write(buf, 0, d.deflate(buf)) }.toByteArray()
        d.end()
        val nonce = ByteArray(12).also(random::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce)) }
        return nonce + c.doFinal(small)
    }

    fun open(sealed: ByteArray, key: ByteArray): ByteArray {
        val small = try {
            if (sealed.size < 28) throw IllegalArgumentException()
            Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, sealed, 0, 12)) }
                .doFinal(sealed, 12, sealed.size - 12)
        } catch (e: Exception) { throw AppError("That password doesn't match the one this copy was saved with.") }
        val inf = Inflater(true)
        inf.setInput(small)
        return try {
            ByteArrayOutputStream().apply {
                val buf = ByteArray(65536)
                while (!inf.finished()) {
                    val n = inf.inflate(buf)
                    if (n == 0 && (inf.needsInput() || inf.needsDictionary())) break
                    write(buf, 0, n)
                    if (size() > 200_000_000) throw AppError("That copy is damaged.")
                }
            }.toByteArray()
        } catch (e: java.util.zip.DataFormatException) { throw AppError("That copy is damaged.") } finally { inf.end() }
    }
}

/** A backup file: encrypted ({"sprout_backup":2,"salt":…,"data":…}), or an older plain copy. */
sealed interface BackupFile {
    class Sealed(val salt: ByteArray, val box: ByteArray) : BackupFile
    class Plain(val data: LocalData) : BackupFile

    companion object {
        fun write(plain: ByteArray, salt: ByteArray, key: ByteArray): ByteArray = buildJsonObject {
            put("sprout_backup", 2)
            put("salt", Base64.getEncoder().encodeToString(salt))
            put("data", Base64.getEncoder().encodeToString(CloudCrypto.seal(plain, key)))
        }.toString().toByteArray()

        fun read(bytes: ByteArray): BackupFile {
            if (bytes.size > 50_000_000) throw AppError("That isn't a Sprout backup.")
            val j = runCatching { sproutJson.parseToJsonElement(bytes.decodeToString().removePrefix("\uFEFF")) as JsonObject }
                .getOrElse { throw AppError("That isn't a Sprout backup.") }
            if (j["sprout_backup"] != null) {
                val salt = j.str("salt")?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }
                val box = j.str("data")?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }
                if (salt != null && box != null) return Sealed(salt, box)
            }
            return Plain(decodeData(bytes) ?: throw AppError("That isn't a Sprout backup."))
        }

        fun decodeData(bytes: ByteArray): LocalData? = runCatching {
            val j = sproutJson.parseToJsonElement(bytes.decodeToString().removePrefix("\uFEFF")) as JsonObject
            if (j["transactions"] == null || j["settings"] == null) null else sproutJson.decodeFromJsonElement(LocalData.serializer(), j)
        }.getOrNull()

        fun open(s: Sealed, password: String): LocalData {
            val plain = try { CloudCrypto.open(s.box, CloudCrypto.key(password, s.salt)) } catch (e: AppError) {
                throw AppError("That isn't the password this backup was saved with.")
            }
            return decodeData(plain) ?: throw AppError("That backup is damaged.")
        }
    }
}

/** Your Firebase project, from the google-services.json added when Sprout is built. */
class FirebaseConfig(val apiKey: String, val projectId: String, val webClientId: String)

/** A copy in your Google account, still encrypted. */
class SavedCopy(val data: ByteArray, val salt: ByteArray, val savedAt: String?)

/**
 * Keeps an encrypted copy of your data in your own Firebase project, at the same place the iPhone app uses
 * (users/<you>/sprout/backup), so either phone can get it back. Talks to Google's web APIs directly.
 */
class Firebase(private val config: FirebaseConfig, private val http: Http, private val extraHeaders: Map<String, String>) {
    class Session(val uid: String, val email: String, val idToken: String, val refreshToken: String, val expiresAt: Long)

    private suspend fun call(method: String, url: String, body: String?, contentType: String?, token: String? = null): Pair<Int, JsonObject> {
        val headers = buildMap {
            putAll(extraHeaders)
            if (contentType != null) put("Content-Type", contentType)
            if (token != null) put("Authorization", "Bearer $token")
        }
        val r = try { http.send(method, url, headers, body) } catch (e: java.io.IOException) { throw AppError("Couldn't reach Google. Check your internet connection.") }
        val j = runCatching { sproutJson.parseToJsonElement(r.body) as JsonObject }.getOrDefault(JsonObject(emptyMap()))
        return r.status to j
    }

    private fun fail(code: Int, j: JsonObject): AppError {
        val m = j.obj("error")?.str("message") ?: j.str("error_description") ?: j.str("error") ?: ""
        return AppError(when {
            code == 403 || "PERMISSION_DENIED" in m -> "Firebase refused. Check the security rules in your Firestore database (see the steps)."
            "CONFIGURATION_NOT_FOUND" in m || "OPERATION_NOT_ALLOWED" in m -> "Turn on Google under Authentication → Sign-in method in your Firebase project."
            "NOT_FOUND" in m || code == 404 -> "Create the Firestore database in your Firebase project first."
            m.isEmpty() -> "Google answered with an error ($code)."
            else -> "Google: $m"
        })
    }

    /** Swaps the ID token from Google's sign-in for a Firebase session. */
    suspend fun signIn(googleIdToken: String): Session {
        val (code, j) = call("POST", "https://identitytoolkit.googleapis.com/v1/accounts:signInWithIdp?key=${config.apiKey}", buildJsonObject {
            put("postBody", "id_token=$googleIdToken&providerId=google.com")
            put("requestUri", "http://localhost")
            put("returnSecureToken", true)
            put("returnIdpCredential", true)
        }.toString(), "application/json")
        if (code >= 300) throw fail(code, j)
        val token = j.str("idToken"); val refresh = j.str("refreshToken"); val uid = j.str("localId")
        if (token == null || refresh == null || uid == null) throw AppError("Firebase didn't accept the sign-in. Is Google turned on under Authentication in your Firebase project?")
        return Session(uid, j.str("email") ?: "Google account", token, refresh, now() + ((j.num("expiresIn") ?: 3600.0).toLong() - 60))
    }

    /** A fresh token; they last an hour. */
    suspend fun refresh(s: Session): Session {
        if (s.expiresAt > now()) return s
        fun enc(v: String) = URLEncoder.encode(v, "UTF-8")
        val (code, j) = call("POST", "https://securetoken.googleapis.com/v1/token?key=${config.apiKey}",
            "grant_type=refresh_token&refresh_token=${enc(s.refreshToken)}", "application/x-www-form-urlencoded")
        val t = j.str("id_token")
        if (code >= 300 || t == null) throw AppError("Sign in with Google again.")
        return Session(s.uid, s.email, t, j.str("refresh_token") ?: s.refreshToken, now() + ((j.num("expires_in") ?: 3600.0).toLong() - 60))
    }

    private fun doc(uid: String) = "https://firestore.googleapis.com/v1/projects/${config.projectId}/databases/(default)/documents/users/$uid/sprout/backup"

    suspend fun fetch(s: Session): SavedCopy? {
        val (code, j) = call("GET", doc(s.uid), null, null, s.idToken)
        if (code == 404) return null
        if (code >= 300) throw fail(code, j)
        val f = j.obj("fields") ?: throw fail(code, j)
        fun bytes(k: String) = f.obj(k)?.str("bytesValue")?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }
        return SavedCopy(bytes("data") ?: throw AppError("The saved copy is damaged."), bytes("salt") ?: throw AppError("The saved copy is damaged."), f.obj("savedAt")?.str("timestampValue"))
    }

    suspend fun save(s: Session, sealed: ByteArray, salt: ByteArray, device: String) {
        if (sealed.size >= 950_000) throw AppError("Your data is too big for one save.")
        val body = buildJsonObject {
            putJsonObject("fields") {
                putJsonObject("data") { put("bytesValue", Base64.getEncoder().encodeToString(sealed)) }
                putJsonObject("salt") { put("bytesValue", Base64.getEncoder().encodeToString(salt)) }
                putJsonObject("savedAt") { put("timestampValue", Instant.now().toString()) }
                putJsonObject("device") { put("stringValue", device) }
                putJsonObject("version") { put("integerValue", "1") }
            }
        }
        val (code, j) = call("PATCH", doc(s.uid), body.toString(), "application/json", s.idToken)
        if (code >= 300) throw fail(code, j)
    }

    private fun now() = System.currentTimeMillis() / 1000
}

/** A rough German income tax estimate for one year (2026 rules, single, no children). Port of Tax.swift. */
data class TaxEstimate(
    val job: String = "student",            // minijob | student | employee
    val grossPerMonth: Double = 0.0,
    val months: Int = 12,
    val withheld: Double = 0.0,             // income tax already taken off your pay this year
    val ownHealthInsurance: Double = 0.0,   // per month, if you pay it yourself
    val workCosts: Double = 0.0,            // per year
    val church: Boolean = false,
) {
    companion object {
        const val YEAR = 2026
        const val BASIC = 12_348.0          // Grundfreibetrag
        const val WORK = 1_230.0            // Arbeitnehmer-Pauschbetrag
        const val SPECIAL = 36.0            // Sonderausgaben-Pauschbetrag
        const val SOLI_FREE = 20_350.0
        const val MINIJOB = 603.0           // per month

        /** § 32a EStG, 2026. */
        fun incomeTax(income: Double): Double {
            val x = kotlin.math.floor(income)
            val t = when {
                x <= BASIC -> 0.0
                x <= 17_799 -> { val y = (x - BASIC) / 10_000; (914.51 * y + 1_400) * y }
                x <= 69_878 -> { val z = (x - 17_799) / 10_000; (173.10 * z + 2_397) * z + 1_034.87 }
                x <= 277_825 -> 0.42 * x - 11_135.63
                else -> 0.45 * x - 19_470.38
            }
            return kotlin.math.floor(maxOf(0.0, t))
        }
    }

    val gross get() = maxOf(0.0, grossPerMonth) * months.coerceIn(0, 12)
    val isMinijob get() = job == "minijob" || (grossPerMonth > 0 && grossPerMonth <= MINIJOB)
    val social get() = if (isMinijob) 0.0 else when (job) { "student" -> gross * 0.093; "employee" -> gross * (0.093 + 0.0875 + 0.024 + 0.013); else -> 0.0 }
    private val precaution get() = if (isMinijob) 0.0 else maxOf(0.0, ownHealthInsurance) * 12 + when (job) {
        "student" -> gross * 0.093; "employee" -> gross * (0.093 + 0.0875 * 0.96 + 0.024); else -> 0.0
    }
    val taxableIncome get() = if (isMinijob) 0.0 else maxOf(0.0, gross - maxOf(WORK, workCosts) - SPECIAL - precaution)
    val incomeTax get() = incomeTax(taxableIncome)
    val soli get() = incomeTax.let { if (it <= SOLI_FREE) 0.0 else minOf(it * 0.055, (it - SOLI_FREE) * 0.119) }
    val churchTax get() = if (church) incomeTax * 0.09 else 0.0
    val totalTax get() = incomeTax + soli + churchTax
    val net get() = gross - social - totalTax
    /** Positive: you'd likely get money back with a tax return. */
    val refund get() = withheld - totalTax
}
