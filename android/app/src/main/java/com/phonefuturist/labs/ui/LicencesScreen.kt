package com.phonefuturist.labs.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.phonefuturist.labs.bench.FullBenchRunner

/** Licences: the CC BY and CC BY-SA test photos require their authors to be credited. */
@Composable
fun LicencesScreen() {
    val context = LocalContext.current
    val photos = remember { FullBenchRunner(context).photoSet() }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { Text("Licences", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold) }
        item { SectionLabel("PF Bench Full photos", Modifier.padding(start = 4.dp)) }
        if (photos == null) item { Text("Not installed.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        else items(photos.credits) { c ->
            Column(Modifier.fillMaxWidth().clickable { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(c.source))) }.padding(vertical = 4.dp)) {
                androidx.compose.material3.Text(c.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                androidx.compose.material3.Text("${c.author} · ${c.licence} · cropped and resized", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 2)
            }
        }
    }
}
