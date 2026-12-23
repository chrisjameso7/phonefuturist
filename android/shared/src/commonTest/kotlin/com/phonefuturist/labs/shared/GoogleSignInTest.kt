package com.phonefuturist.labs.shared

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GoogleSignInTest {
    @Test fun closingThePickerIsACancel() {
        assertTrue(GoogleSignIn.isUserCancel("[16] Cancelled by user."))
        assertTrue(GoogleSignIn.isUserCancel("activity is cancelled by the user."))
        assertTrue(GoogleSignIn.isUserCancel(null))
    }

    @Test fun aRefusalByGoogleIsNot() = assertFalse(GoogleSignIn.isUserCancel("[16] Account reauth failed."))
}
