package com.decartada.mural.ui

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Badge
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.decartada.mural.Commit
import com.decartada.mural.MuralViewModel
import com.decartada.mural.R
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MuralScreen(vm: MuralViewModel, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                FilterChip(
                    selected = vm.selectedRepo == null,
                    onClick = { vm.selectRepo(null) },
                    label = { Text("Todos") },
                )
            }
            items(vm.repos) { repo ->
                FilterChip(
                    selected = vm.selectedRepo == repo,
                    onClick = { vm.selectRepo(repo) },
                    label = { Text(repo) },
                )
            }
        }

        PullToRefreshBox(
            isRefreshing = vm.loading,
            onRefresh = { vm.refresh() },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                vm.error?.let { message ->
                    item { Text(message, color = MaterialTheme.colorScheme.error) }
                }
                if (vm.commits.isEmpty() && !vm.loading && vm.error == null) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                if (vm.configured) "Nenhuma mudança registrada." else "Servidor não configurado.",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                if (vm.configured) {
                                    "Puxe para atualizar ou aguarde o próximo push."
                                } else {
                                    "Toque no ícone de configuração para informar o endereço do Worker e a chave."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                items(vm.commits, key = { it.id }) { commit ->
                    CommitCard(
                        commit = commit,
                        isNew = vm.seenUntil.isNotEmpty() && commit.date > vm.seenUntil,
                        busy = commit.id in vm.summarizing,
                        error = vm.summaryErrors[commit.id],
                        onExplain = { vm.summarize(commit) },
                        modifier = Modifier.animateItem(),
                    )
                }
                if (vm.next != null) {
                    item {
                        TextButton(onClick = { vm.loadMore() }, enabled = !vm.loading) {
                            Text("Carregar mais antigos")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommitCard(
    commit: Commit,
    isNew: Boolean,
    busy: Boolean,
    error: String?,
    onExplain: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Card(onClick = onExplain, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    commit.repo,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    painterResource(R.drawable.ic_clock),
                    contentDescription = "Horário",
                    modifier = Modifier.size(14.dp),
                    tint = muted,
                )
                Spacer(Modifier.width(4.dp))
                Text(formatTime(commit.date), style = MaterialTheme.typography.labelMedium, color = muted)
            }

            if (isNew) Badge(containerColor = MaterialTheme.colorScheme.primary) { Text("Nova mudança") }

            Text(commit.message.lineSequence().first(), fontWeight = FontWeight.SemiBold)
            Text(
                listOf(commit.author, commit.branch, commit.sha.take(7))
                    .filter { it.isNotBlank() }
                    .joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = muted,
            )

            when {
                commit.summary != null -> Text(commit.summary, style = MaterialTheme.typography.bodyMedium)
                busy -> LinearProgressIndicator(Modifier.fillMaxWidth())
                else -> Text(
                    error ?: "Toque para a IA explicar",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (error != null) MaterialTheme.colorScheme.error else muted,
                )
            }

            TextButton(
                onClick = { runCatching { uriHandler.openUri(commit.url) } },
                contentPadding = PaddingValues(0.dp),
            ) {
                Text("Abrir no GitHub")
            }
        }
    }
}

private fun formatTime(iso: String): String = runCatching {
    val time = OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault())
    val pattern = if (time.toLocalDate() == LocalDate.now()) "HH:mm" else "dd/MM/yy HH:mm"
    time.format(DateTimeFormatter.ofPattern(pattern))
}.getOrDefault(iso)
