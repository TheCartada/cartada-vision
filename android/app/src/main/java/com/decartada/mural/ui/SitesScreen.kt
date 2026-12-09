package com.decartada.mural.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.decartada.mural.MuralViewModel
import com.decartada.mural.Site

@Composable
fun SitesScreen(vm: MuralViewModel, modifier: Modifier = Modifier) {
    val uriHandler = LocalUriHandler.current
    var removing by remember { mutableStateOf<Site?>(null) }
    var editing by remember { mutableStateOf<Site?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        vm.sitesError?.let { message ->
            item { Text(message, color = MaterialTheme.colorScheme.error) }
        }
        if (vm.sites.isEmpty() && vm.sitesError == null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Nenhum site cadastrado.", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Toque em + para adicionar um link da Cartada.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        items(vm.sites, key = { it.id }) { site ->
            Card(
                onClick = { runCatching { uriHandler.openUri(site.url) } },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val statusColor = when (vm.siteStatus[site.id]) {
                        true -> Color(0xFF2EA043)
                        false -> Color(0xFFC8372F)
                        null -> Color(0xFF6E7681)
                    }
                    Box(
                        Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(statusColor),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(site.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            site.url,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { editing = site }) {
                        Icon(Icons.Default.Edit, contentDescription = "Editar ${site.name}")
                    }
                    IconButton(onClick = { removing = site }) {
                        Icon(Icons.Default.Delete, contentDescription = "Remover ${site.name}")
                    }
                }
            }
        }
    }

    removing?.let { site ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remover ${site.name}?") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteSite(site.id)
                    removing = null
                }) { Text("Remover") }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancelar") } },
        )
    }

    editing?.let { site ->
        var name by remember(site.id) { mutableStateOf(site.name) }
        var url by remember(site.id) { mutableStateOf(site.url) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Editar site") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text("Nome") }, singleLine = true)
                    OutlinedTextField(url, { url = it }, label = { Text("Endereço") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank() && url.isNotBlank(),
                    onClick = {
                        vm.updateSite(site.id, name, url)
                        editing = null
                    },
                ) { Text("Salvar") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancelar") } },
        )
    }
}
