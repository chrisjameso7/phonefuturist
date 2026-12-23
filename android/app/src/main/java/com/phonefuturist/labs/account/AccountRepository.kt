package com.phonefuturist.labs.account

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.browser.customtabs.CustomTabsIntent
import com.phonefuturist.labs.bench.SITE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import com.phonefuturist.labs.shared.GoogleSignIn
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom

data class Session(val accessToken: String, val refreshToken: String, val expiresAt: Long, val userId: String, val email: String?)

/**
 * Optional PhoneFuturist account. The app holds no Supabase key: it calls the website's
 * /api/app/auth endpoints, which return session tokens. Tokens live in app-private storage
 * that is excluded from backups.
 */
class AccountRepository private constructor(private val context: Context) {
    private val prefs = context.getSharedPreferences("pf-auth", Context.MODE_PRIVATE)
    private val _session = MutableStateFlow(load())
    val session: StateFlow<Session?> = _session.asStateFlow()
    private val refreshLock = Mutex()

    sealed interface Result {
        data object Ok : Result
        data object ConfirmEmail : Result
        data class Error(val message: String) : Result
    }

    private fun load(): Session? {
        val access = prefs.getString("access", null) ?: return null
        return Session(access, prefs.getString("refresh", "")!!, prefs.getLong("expires", 0), prefs.getString("user", "")!!, prefs.getString("email", null))
    }

    private fun save(s: Session?) {
        prefs.edit().apply {
            if (s == null) { remove("access"); remove("refresh"); remove("expires"); remove("user"); remove("email") }
            else { putString("access", s.accessToken); putString("refresh", s.refreshToken); putLong("expires", s.expiresAt); putString("user", s.userId); putString("email", s.email) }
        }.apply()
        _session.value = s
    }

    private fun parse(o: JSONObject): Session? = o.optJSONObject("session")?.let {
        Session(it.getString("accessToken"), it.getString("refreshToken"), it.getLong("expiresAt"), it.getString("userId"), if (it.isNull("email")) null else it.getString("email"))
    }

    private suspend fun call(action: String, body: JSONObject?, token: String? = null): Pair<Int, JSONObject> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL("$SITE/api/app/auth/$action").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; connectTimeout = 15_000; readTimeout = 20_000
                setRequestProperty("content-type", "application/json")
                token?.let { setRequestProperty("authorization", "Bearer $it") }
                doOutput = true
            }
            conn.outputStream.use { it.write((body ?: JSONObject()).toString().toByteArray()) }
            val code = conn.responseCode
            val text = (if (code < 400) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: "{}"
            conn.disconnect()
            code to runCatching { JSONObject(text) }.getOrDefault(JSONObject())
        }.getOrElse { 0 to JSONObject().put("error", "Couldn't reach PhoneFuturist. Check your connection.") }
    }

    private fun error(o: JSONObject) = Result.Error(o.optString("error").ifEmpty { "Something went wrong. Try again." })

    suspend fun signIn(email: String, password: String): Result {
        val (code, o) = call("signin", JSONObject().put("email", email).put("password", password))
        return parse(o)?.takeIf { code in 200..299 }?.let { save(it); Result.Ok } ?: error(o)
    }

    suspend fun signUp(email: String, password: String): Result {
        // The confirmation email returns to the app (PKCE), which then signs straight in.
        val (code, o) = call("signup", JSONObject().put("email", email).put("password", password).put("challenge", newPkce()))
        if (code !in 200..299) return error(o)
        if (o.optBoolean("confirmEmail")) return Result.ConfirmEmail
        return parse(o)?.let { save(it); Result.Ok } ?: Result.ConfirmEmail
    }

    suspend fun recover(email: String): Result {
        val (code, o) = call("recover", JSONObject().put("email", email))
        return if (code in 200..299) Result.Ok else error(o)
    }

    /** A valid access token, refreshing it when it is about to expire; null when signed out. */
    suspend fun accessToken(): String? = refreshLock.withLock {
        val s = _session.value ?: return null
        if (s.expiresAt - System.currentTimeMillis() / 1000 > 60) return s.accessToken
        val (code, o) = call("refresh", JSONObject().put("refreshToken", s.refreshToken))
        val fresh = parse(o)
        when {
            code in 200..299 && fresh != null -> { save(fresh); fresh.accessToken }
            code == 401 -> { save(null); null }
            else -> null // offline: keep the session, try again later
        }
    }

    suspend fun signOut() {
        val token = _session.value?.accessToken
        save(null)
        token?.let { call("signout", null, it) }
    }

    suspend fun deleteAccount(): Result {
        val token = accessToken() ?: return Result.Error("Sign in again to delete your account.")
        val (code, o) = call("delete", null, token)
        return if (code in 200..299) { save(null); Result.Ok } else error(o)
    }

    // ---- Google

    /** The Google web client ID from the website; null when Google sign-in isn't set up there. */
    private suspend fun googleClientId(): String? = withContext(Dispatchers.IO) {
        runCatching {
            val conn = URL("$SITE/api/app/auth/config").openConnection() as HttpURLConnection
            conn.connectTimeout = 10_000; conn.readTimeout = 10_000
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            JSONObject(text).optString("googleClientId").takeIf { it.endsWith(".apps.googleusercontent.com") }
        }.getOrNull()
    }

    sealed interface GoogleStart {
        data class Done(val result: Result) : GoogleStart
        /** No Google account on the phone or the picker isn't available: use the browser. */
        data class UseBrowser(val reason: String) : GoogleStart
        data object Cancelled : GoogleStart
    }

    /**
     * Google sign-in inside the app with Android's account picker (Credential Manager). Google
     * returns an ID token for a fresh nonce; the website trades it for a PhoneFuturist session.
     */
    suspend fun googleInApp(activity: android.app.Activity): GoogleStart {
        val clientId = googleClientId() ?: return GoogleStart.UseBrowser("no client id")
        val raw = ByteArray(32).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val hashed = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray()).joinToString("") { "%02x".format(it) }
        val option = com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption.Builder(clientId).setNonce(hashed).build()
        val request = androidx.credentials.GetCredentialRequest.Builder().addCredentialOption(option).build()
        val credential = try {
            androidx.credentials.CredentialManager.create(activity).getCredential(activity, request).credential
        } catch (e: androidx.credentials.exceptions.GetCredentialCancellationException) {
            if (GoogleSignIn.isUserCancel(e.errorMessage)) return GoogleStart.Cancelled
            // Google turned the app down after the account was picked. Forget the half-finished
            // sign-in so the next try starts clean, and finish in the browser.
            try {
                androidx.credentials.CredentialManager.create(activity).clearCredentialState(androidx.credentials.ClearCredentialStateRequest())
            } catch (_: androidx.credentials.exceptions.ClearCredentialException) {}
            return GoogleStart.UseBrowser(e.errorMessage?.toString() ?: "refused")
        } catch (e: androidx.credentials.exceptions.GetCredentialException) {
            return GoogleStart.UseBrowser(e.type + ": " + (e.errorMessage ?: ""))
        }
        val token = runCatching {
            com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.createFrom(credential.data).idToken
        }.getOrNull() ?: return GoogleStart.UseBrowser("not a Google ID token")
        val (code, o) = call("idtoken", JSONObject().put("idToken", token).put("nonce", raw))
        return GoogleStart.Done(parse(o)?.takeIf { code in 200..299 }?.let { save(it); Result.Ok } ?: error(o))
    }

    private fun newPkce(): String {
        val bytes = ByteArray(48).also { SecureRandom().nextBytes(it) }
        val verifier = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        prefs.edit().putString("pkce", verifier).apply()
        return Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()), Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    /** Fallback: Google in a browser tab, returning to the app through phonefuturistlabs://auth. */
    fun startGoogle(activityContext: Context) {
        val challenge = newPkce()
        CustomTabsIntent.Builder().build().launchUrl(activityContext, Uri.parse("$SITE/api/app/auth/google?challenge=$challenge"))
    }

    /**
     * Called with the phonefuturistlabs://auth?code=… link: from Google in the browser, or from
     * the confirmation email after creating an account in the app. Both hold this app's PKCE verifier.
     */
    suspend fun finishLink(code: String): Result {
        val verifier = prefs.getString("pkce", null) ?: return Result.Error("This link was opened on another phone or has expired. Sign in again.")
        val (status, o) = call("exchange", JSONObject().put("code", code).put("verifier", verifier))
        if (status in 200..299) prefs.edit().remove("pkce").apply()
        return parse(o)?.takeIf { status in 200..299 }?.let { save(it); Result.Ok } ?: error(o)
    }

    companion object {
        @Volatile private var instance: AccountRepository? = null
        fun get(context: Context): AccountRepository = instance ?: synchronized(this) {
            instance ?: AccountRepository(context.applicationContext).also { instance = it }
        }
    }
}
