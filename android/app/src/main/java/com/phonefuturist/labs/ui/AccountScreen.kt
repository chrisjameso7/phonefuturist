package com.phonefuturist.labs.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.phonefuturist.labs.account.AccountViewModel
import com.phonefuturist.labs.account.AuthLinks

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountScreen(open: (Screen) -> Unit = {}) {
    val vm: AccountViewModel = viewModel()
    val session by vm.session.collectAsStateWithLifecycle()
    val ui by vm.ui.collectAsStateWithLifecycle()
    val code by AuthLinks.code.collectAsStateWithLifecycle()
    LaunchedEffect(code) { code?.let { AuthLinks.code.value = null; vm.finishLink(it) } }
    val context = LocalContext.current

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp).widthIn(max = 560.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        PageHeader("Account")
        val s = session
        if (s != null) {
            var confirm by rememberSaveable { mutableStateOf(false) }
            Card(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionLabel("Signed in")
                    Text(s.email ?: "PhoneFuturist account", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("Same account as phonefuturist.com. Results you post are linked to it.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = vm::signOut, modifier = Modifier.fillMaxWidth()) { Text("Sign out") }
                }
            }
            TextButton(onClick = { confirm = true }) { Text("Delete account", color = MaterialTheme.colorScheme.error) }
            if (confirm) AlertDialog(
                onDismissRequest = { confirm = false },
                title = { Text("Delete your account?") },
                text = { Text("Deletes your account and its posted results everywhere. Cancel Pro first if you pay for it.") },
                confirmButton = {
                    TextButton(onClick = { confirm = false; vm.delete() }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
            )
        } else {
            var mode by rememberSaveable { mutableStateOf(0) }
            var email by rememberSaveable { mutableStateOf("") }
            var password by rememberSaveable { mutableStateOf("") }
            Text("Optional. Keeps your posted results and, later, Pro.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            PillButton("Continue with Google", Modifier.fillMaxWidth(), primary = false, enabled = !ui.busy) {
                (context as? android.app.Activity)?.let { vm.google(it) }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outline)
                Text("or with email", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outline)
            }
            Segmented(listOf("Sign in", "Create account"), mode, { mode = it; vm.clearMessage() }, height = 52.dp)
            OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), label = { Text("Email") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
            OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Password") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                supportingText = { if (mode == 1) Text("8 to 128 characters") })
            Button(
                onClick = { if (mode == 0) vm.signIn(email, password) else vm.signUp(email, password) },
                enabled = !ui.busy, modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(if (ui.busy) "Please wait…" else if (mode == 0) "Sign in" else "Create account", fontWeight = FontWeight.SemiBold) }
            if (mode == 0) TextButton(onClick = { vm.recover(email) }) { Text("Forgot password?") }
        }
        ui.message?.let {
            Text(it, color = if (ui.error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.bodyMedium)
        }
        TextButton(onClick = { open(Screen.Licences) }) { Text("Licences") }
        // Testers quote this in bug reports.
        Text(
            com.phonefuturist.labs.i18n.tr("PF Labs version {0}", com.phonefuturist.labs.update.AppUpdates.versionName(context)),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
        )
    }
}
