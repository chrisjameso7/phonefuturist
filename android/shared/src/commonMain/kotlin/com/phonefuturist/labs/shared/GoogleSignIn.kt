package com.phonefuturist.labs.shared

object GoogleSignIn {
    private val dismissed = Regex("cancell?ed by (the )?user", RegexOption.IGNORE_CASE)

    /**
     * Android reports two different things as "cancelled": the person closing the account picker
     * ("[16] Cancelled by user."), and Google refusing the app after an account was picked
     * ("[16] Account reauth failed."). Only the first is really a cancel. No message counts as one,
     * so a closed picker never opens a browser by surprise.
     */
    fun isUserCancel(message: CharSequence?): Boolean = message.isNullOrBlank() || dismissed.containsMatchIn(message)
}
