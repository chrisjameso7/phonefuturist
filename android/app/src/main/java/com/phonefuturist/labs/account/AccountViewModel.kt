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

data class AccountUi(val busy: Boolean = false, val message: String? = null, val error: Boolean = false)

class AccountViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = AccountRepository.get(app)
    val session: StateFlow<Session?> = repo.session
    private val _ui = MutableStateFlow(AccountUi())
    val ui: StateFlow<AccountUi> = _ui.asStateFlow()

    private fun run(block: suspend () -> AccountRepository.Result, ok: String? = null, confirm: String? = null) {
        if (_ui.value.busy) return
        _ui.value = AccountUi(busy = true)
        viewModelScope.launch {
            _ui.value = when (val r = block()) {
                AccountRepository.Result.Ok -> AccountUi(message = ok)
                AccountRepository.Result.ConfirmEmail -> AccountUi(message = confirm ?: "Check your email to confirm your account, then sign in.")
                is AccountRepository.Result.Error -> AccountUi(message = r.message, error = true)
            }
        }
    }

    fun signIn(email: String, password: String) = run({ repo.signIn(email.trim(), password) })
    fun signUp(email: String, password: String) = run({ repo.signUp(email.trim(), password) }, ok = "Account created.", confirm = "Check your email and tap the link on this phone. It brings you back here, signed in.")
    fun recover(email: String) {
        if (email.isBlank()) _ui.value = AccountUi(message = "Enter your email first.", error = true)
        else run({ repo.recover(email.trim()) }, ok = "If that email has an account, a reset link is on its way.")
    }
    fun google(activity: android.app.Activity) {
        if (_ui.value.busy) return
        _ui.value = AccountUi(busy = true)
        viewModelScope.launch {
            _ui.value = when (val r = repo.googleInApp(activity)) {
                is AccountRepository.GoogleStart.Done -> when (val x = r.result) {
                    AccountRepository.Result.Ok -> AccountUi()
                    is AccountRepository.Result.Error -> AccountUi(message = x.message, error = true)
                    else -> AccountUi()
                }
                AccountRepository.GoogleStart.Cancelled -> AccountUi()
                AccountRepository.GoogleStart.UseBrowser -> { repo.startGoogle(activity); AccountUi() }
            }
        }
    }
    fun finishLink(code: String) = run({ repo.finishLink(code) }, ok = "Signed in.")
    fun signOut() { viewModelScope.launch { repo.signOut(); _ui.value = AccountUi() } }
    fun delete() = run({ repo.deleteAccount() }, ok = "Your account was deleted.")
    fun clearMessage() { _ui.value = _ui.value.copy(message = null) }
}
