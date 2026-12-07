package com.phonefuturist.labs.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.phonefuturist.labs.bench.SITE
import com.phonefuturist.labs.i18n.I18n
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

@Composable
fun LanguageScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var request by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableStateOf<String?>(null) }
    var sending by rememberSaveable { mutableStateOf(false) }
    val choice = I18n.choice

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { Text("Language", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold) }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column {
                    LanguageRow("System default", selected = choice == null) { I18n.choose(context, null) }
                    I18n.languages.forEach { l ->
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        // Each language is named in itself, so nobody gets stuck in a language they can't read.
                        LanguageRow(l.name, selected = choice == l.code) { I18n.choose(context, l.code) }
                    }
                }
            }
        }
        item { Text("Translations are new and may have mistakes.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Request a language", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Don't see your language? Tell us which one you want and we'll use requests to choose the next ones.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = request,
                        onValueChange = { if (it.length <= 60) request = it; status = null },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text("Language name, e.g. Swahili") },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Send),
                    )
                    Button(
                        onClick = {
                            sending = true
                            scope.launch {
                                val ok = sendRequest(request.trim())
                                sending = false
                                status = if (ok) "Thanks, your request was sent." else "Couldn't send the request. Check your connection."
                                if (ok) request = ""
                            }
                        },
                        enabled = !sending && request.trim().length >= 2,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (sending) "Please wait…" else "Send request") }
                    status?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
    }
}

@Composable
private fun LanguageRow(name: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.RadioButton, onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(name, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
    }
}

private suspend fun sendRequest(language: String): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val conn = (URL("$SITE/api/app/language-request").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("content-type", "application/json")
        }
        val body = JSONObject()
            .put("language", language)
            .put("appLanguage", I18n.current.tag)
            .put("systemLocale", Locale.getDefault().toLanguageTag())
        conn.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = conn.responseCode
        conn.disconnect()
        code in 200..299
    }.getOrDefault(false)
}
