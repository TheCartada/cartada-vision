package com.decartada.mural.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.decartada.mural.UpdateViewModel

@Composable
fun UpdateDialog(vm: UpdateViewModel) {
    val release = vm.release ?: return
    val hasApk = release.apkUrl != null

    AlertDialog(
        onDismissRequest = { if (!vm.downloading) vm.dismiss() },
        title = { Text("Nova versão ${release.tag}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Você está na versão ${vm.currentVersion}.", style = MaterialTheme.typography.bodyMedium)
                if (!hasApk) {
                    Text(
                        "Esta release não tem APK anexado.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                vm.error?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                if (vm.downloading) {
                    LinearProgressIndicator(
                        progress = { vm.progress / 100f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "${vm.progress}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            if (hasApk) {
                TextButton(enabled = !vm.downloading, onClick = { vm.download() }) {
                    Text(if (vm.error != null) "Tentar novamente" else "Baixar")
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !vm.downloading, onClick = { vm.dismiss() }) {
                Text("Depois")
            }
        },
    )
}
