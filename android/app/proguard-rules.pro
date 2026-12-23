# Credential Manager finds its Google Play provider by name, so shrinking must leave it alone.
# https://developer.android.com/identity/sign-in/credential-manager-siwg
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** { *; }
