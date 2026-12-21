package com.phonefuturist.labs.account

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Sign-in codes arriving from the phonefuturistlabs://auth link (Google in the browser, or the confirmation email). */
object AuthLinks {
    val code = MutableStateFlow<String?>(null)
    /** Ask the UI to show the account screen. */
    val openAccount = MutableStateFlow(false)
    /** Debug builds only: open a screen by name (adb shell am start ... -e pf.screen Volume), for screenshots. */
    val openScreen = MutableStateFlow<String?>(null)
}

/** [checkEmail] holds the address a confirmation email went to; [source] says which button the message belongs to. */
data class AccountUi(val busy: Boolean = false, val message: String? = null, val error: Boolean = false, val checkEmail: String? = null, val source: String = "email")

class AccountViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = AccountRepository.get(app)
    val session: StateFlow<Session?> = repo.session
    private val _ui = MutableStateFlow(AccountUi())
    val ui: StateFlow<AccountUi> = _ui.asStateFlow()

    private fun run(block: suspend () -> AccountRepository.Result, ok: String? = null, confirm: String? = null, email: String? = null) {
        if (_ui.value.busy) return
        _ui.value = AccountUi(busy = true)
        viewModelScope.launch {
            _ui.value = when (val r = block()) {
                AccountRepository.Result.Ok -> AccountUi(message = ok)
                AccountRepository.Result.ConfirmEmail -> AccountUi(message = confirm ?: "Check your email to confirm your account, then sign in.", checkEmail = email)
                is AccountRepository.Result.Error -> AccountUi(message = r.message, error = true)
            }
        }
    }

    fun signIn(email: String, password: String) = run({ repo.signIn(email.trim(), password) })
    fun signUp(email: String, password: String) = run({ repo.signUp(email.trim(), password) }, ok = "Account created.", confirm = "Check your email and tap the link on this phone. It brings you back here, signed in.", email = email.trim())
    fun recover(email: String) {
        if (email.isBlank()) _ui.value = AccountUi(message = "Enter your email first.", error = true)
        else run({ repo.recover(email.trim()) }, ok = "If that email has an account, a reset link is on its way.")
    }
    fun google(activity: android.app.Activity) {
        if (_ui.value.busy) return
        _ui.value = AccountUi(busy = true, source = "google")
        viewModelScope.launch {
            _ui.value = when (val r = repo.googleInApp(activity)) {
                is AccountRepository.GoogleStart.Done -> when (val x = r.result) {
                    AccountRepository.Result.Ok -> AccountUi(source = "google")
                    is AccountRepository.Result.Error -> AccountUi(message = x.message, error = true, source = "google")
                    else -> AccountUi(source = "google")
                }
                // Credential Manager also reports "cancelled" when Google refuses the app (for example a
                // signing-key mismatch), so say so and offer the browser instead of failing silently.
                AccountRepository.GoogleStart.Cancelled -> AccountUi(message = "Google sign-in didn't finish. Try again, or sign in with Google in your browser.", error = true, source = "google")
                is AccountRepository.GoogleStart.UseBrowser -> {
                    repo.startGoogle(activity)
                    AccountUi(message = com.phonefuturist.labs.i18n.tr("Finishing Google sign-in in your browser ({0}).", r.reason), source = "google")
                }
            }
        }
    }
    fun googleInBrowser(activity: android.app.Activity) {
        repo.startGoogle(activity)
        _ui.value = AccountUi(message = "Finishing Google sign-in in your browser.", source = "google")
    }
    fun finishLink(code: String) = run({ repo.finishLink(code) }, ok = "Signed in.")
    fun signOut() { viewModelScope.launch { repo.signOut(); _ui.value = AccountUi() } }
    fun delete() = run({ repo.deleteAccount() }, ok = "Your account was deleted.")
    fun clearMessage() { _ui.value = AccountUi() }
}
