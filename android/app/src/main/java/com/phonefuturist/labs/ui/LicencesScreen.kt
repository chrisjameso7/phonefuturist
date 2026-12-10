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
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.phonefuturist.labs.bench.FullBenchRunner

/** Licences: the CC BY and CC BY-SA test photos require their authors to be credited. */
@Composable
fun LicencesScreen() {
    val context = LocalContext.current
    val photos = remember { FullBenchRunner(context).photoSet() }
    val wiki = remember { FullBenchRunner(context).wikiSet() }
    val map = remember { FullBenchRunner(context).mapSet() }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { PageHeader("Licences") }
        item { SectionLabel("Libraries", Modifier.padding(start = 4.dp)) }
        item {
            var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
            val text = androidx.compose.runtime.remember { runCatching { context.assets.open("licences/backdrop-apache.txt").bufferedReader().use { it.readText() } }.getOrDefault("") }
            Column(Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 4.dp)) {
                androidx.compose.material3.Text("Backdrop (Liquid Glass) by Kyant", style = MaterialTheme.typography.bodyMedium)
                androidx.compose.material3.Text("Apache License 2.0", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                if (open) androidx.compose.material3.Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item { SectionLabel("Fonts", Modifier.padding(start = 4.dp)) }
        items(listOf("Inter" to "inter-ofl.txt", "IBM Plex Mono" to "ibm-plex-mono-ofl.txt")) { (name, file) ->
            var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
            Column(Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 4.dp)) {
                androidx.compose.material3.Text(name, style = MaterialTheme.typography.bodyMedium)
                Text("SIL Open Font License 1.1", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                if (open) androidx.compose.material3.Text(
                    androidx.compose.runtime.remember { runCatching { context.assets.open("licences/$file").bufferedReader().use { it.readText() } }.getOrDefault("") },
                    style = Mono.copy(fontSize = 11.sp), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
        item { SectionLabel("PF Bench Full photos", Modifier.padding(start = 4.dp)) }
        if (photos == null) item { Text("Not installed.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        else items(photos.credits) { c ->
            Column(Modifier.fillMaxWidth().clickable { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(c.source))) }.padding(vertical = 4.dp)) {
                androidx.compose.material3.Text(c.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                androidx.compose.material3.Text("${c.author} · ${c.licence} · cropped and resized", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 2)
            }
        }
        item { SectionLabel("PF Bench Full map data", Modifier.padding(start = 4.dp, top = 8.dp)) }
        item {
            if (map == null) Text("Not installed.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else Column(Modifier.fillMaxWidth().clickable { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(map.copyrightUrl))) }.padding(vertical = 4.dp)) {
                Text("Toronto road network", style = MaterialTheme.typography.bodyMedium)
                androidx.compose.material3.Text("${map.attribution} · ${map.licence}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                Text("Built from OpenStreetMap data and available under the same licence.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
        item { SectionLabel("PF Bench Full Wikipedia articles", Modifier.padding(start = 4.dp, top = 8.dp)) }
        if (wiki == null) item { Text("Not installed.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        else items(wiki.articles) { a ->
            Column(Modifier.fillMaxWidth().clickable { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(a.url))) }.padding(vertical = 4.dp)) {
                androidx.compose.material3.Text(a.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                androidx.compose.material3.Text("Wikipedia contributors · ${a.licence} · plain text of revision ${a.revision}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 2)
            }
        }
    }
}
