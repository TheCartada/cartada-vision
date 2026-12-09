package com.decartada.mural.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.decartada.mural.FreelasViewModel
import com.decartada.mural.Oportunidade
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun FreelasScreen(vm: FreelasViewModel, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize()) {
        if (!vm.configured) {
            ConfigureMessage()
            return@Column
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 8.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (vm.updatedAt.isBlank()) "Ainda não consultado" else "Atualizado em: ${formatVersao(vm.updatedAt)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (vm.loading) {
                CircularProgressIndicator(Modifier.padding(12.dp).size(20.dp), strokeWidth = 2.dp)
            } else {
                IconButton(onClick = { vm.refresh() }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Atualizar oportunidades")
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (vm.stale) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "Mostrando última versão salva.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        vm.error?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        TextButton(onClick = { vm.refresh() }, contentPadding = PaddingValues(0.dp)) {
                            Text("Tentar novamente")
                        }
                    }
                }
            } else if (vm.error != null) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(vm.error.orEmpty(), color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { vm.refresh() }, contentPadding = PaddingValues(0.dp)) {
                            Text("Tentar novamente")
                        }
                    }
                }
            }

            if (vm.items.isEmpty() && !vm.loading && vm.error == null) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Nenhuma oportunidade no momento.", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Toque no ícone de atualizar para consultar o Gist.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            items(vm.items, key = { it.id }) { item ->
                OportunidadeCard(item)
            }
        }
    }
}

@Composable
private fun ConfigureMessage() {
    Column(
        Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Nenhuma oportunidade ainda", style = MaterialTheme.typography.titleSmall)
        Text(
            "Configure a URL do Gist em FreelasConfig.kt (GIST_RAW_URL) para ver os freelas da CARTADA.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun OportunidadeCard(item: Oportunidade) {
    val uriHandler = LocalUriHandler.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Card(
        onClick = { runCatching { uriHandler.openUri(item.url) } },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                item.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )

            Text(
                listOf(item.platform, "Orçamento: ${budgetLabel(item.budget)}").joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )

            Text(
                listOfNotNull(
                    proposalsLabel(item.proposals),
                    item.publishedAt.takeIf { it.isNotBlank() }?.let { "Publicado: ${formatWhen(it)}" },
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = muted,
            )

            item.why?.let {
                Text("Por que: $it", style = MaterialTheme.typography.bodySmall, color = muted)
            }
        }
    }
}

private fun budgetLabel(budget: String?): String =
    budget?.takeIf { it.isNotBlank() } ?: "não informado"

private fun proposalsLabel(proposals: Int?): String = when {
    proposals == null -> "Propostas: não informado"
    proposals == 1 -> "1 proposta"
    else -> "$proposals propostas"
}

private fun formatWhen(iso: String): String = runCatching {
    val time = OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault())
    val pattern = if (time.toLocalDate() == LocalDate.now()) "HH:mm" else "dd/MM/yyyy HH:mm"
    time.format(DateTimeFormatter.ofPattern(pattern))
}.getOrDefault(iso)

/** Cabeçalho no formato que o Gist usa: 2026-12-09 17:30. */
private fun formatVersao(iso: String): String = runCatching {
    OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
}.getOrDefault(iso)
