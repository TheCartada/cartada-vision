package com.decartada.mural.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.decartada.mural.FreelasViewModel
import com.decartada.mural.MuralViewModel
import com.decartada.mural.R
import com.decartada.mural.UpdateViewModel

@Composable
fun MuralTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFFC8372F),
            onPrimary = Color(0xFFF6F4EF),
            primaryContainer = Color(0xFF3A1614),
            onPrimaryContainer = Color(0xFFF6F4EF),
            secondary = Color(0xFFF6F4EF),
            secondaryContainer = Color(0xFF2B2E33),
            onSecondaryContainer = Color(0xFFF6F4EF),
            background = Color(0xFF17191C),
            onBackground = Color(0xFFF6F4EF),
            surface = Color(0xFF17191C),
            onSurface = Color(0xFFF6F4EF),
            surfaceContainer = Color(0xFF1F2227),
            surfaceContainerHighest = Color(0xFF262A30),
            onSurfaceVariant = Color(0xFFA8ACB3),
            outline = Color(0xFF2F333A),
        ),
        content = content,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(
    vm: MuralViewModel = viewModel(),
    freelas: FreelasViewModel = viewModel(),
    update: UpdateViewModel = viewModel(),
) {
    var tab by rememberSaveable { mutableStateOf(0) }
    var configuring by rememberSaveable { mutableStateOf(false) }
    var addingSite by rememberSaveable { mutableStateOf(false) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshIfStale() }
    LaunchedEffect(tab) {
        when (tab) {
            1 -> vm.loadSites()
            2 -> freelas.refresh()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Image(
                            painter = painterResource(R.drawable.logo_cartada),
                            contentDescription = "Logo Cartada",
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp)),
                        )
                        Column {
                            Text(
                                text = when (tab) {
                                    0 -> "Mural"
                                    1 -> "Sites"
                                    else -> "Oportunidades"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "CARTADA",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                letterSpacing = 1.2.sp,
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { configuring = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "Configurar")
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    icon = { Icon(Icons.Default.Home, contentDescription = null) },
                    label = { Text("Mural") },
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    icon = { Icon(painterResource(R.drawable.ic_globe), contentDescription = null) },
                    label = { Text("Sites") },
                )
                NavigationBarItem(
                    selected = tab == 2,
                    onClick = { tab = 2 },
                    icon = { Icon(painterResource(R.drawable.ic_briefcase), contentDescription = null) },
                    label = { Text("Oportunidades") },
                )
            }
        },
        floatingActionButton = {
            if (tab == 1) {
                FloatingActionButton(onClick = { addingSite = true }) {
                    Icon(Icons.Default.Add, contentDescription = "Cadastrar site")
                }
            }
        },
    ) { padding ->
        if (tab == 0) {
            MuralScreen(vm, Modifier.padding(padding))
        } else if (tab == 1) {
            SitesScreen(vm, Modifier.padding(padding))
        } else {
            FreelasScreen(freelas, Modifier.padding(padding))
        }
    }

    // O diálogo não abre mais sozinho: sem servidor configurado o app continua
    // navegável (Oportunidades funciona só com o Gist) e o Settings reabre isto.
    if (configuring) {
        TwoFieldsDialog(
            title = "Conectar ao servidor",
            first = "Endereço (https://...workers.dev)",
            second = "Chave do app",
            initialFirst = vm.serverUrl,
            initialSecond = vm.appKey,
            secret = true,
            onDismiss = { configuring = false },
            onSave = { url, key ->
                vm.saveConfig(url, key)
                configuring = false
            },
        )
    }

    if (addingSite) {
        TwoFieldsDialog(
            title = "Novo site",
            first = "Nome",
            second = "Endereço",
            onDismiss = { addingSite = false },
            onSave = { name, url ->
                vm.addSite(name, url)
                addingSite = false
            },
        )
    }

    UpdateDialog(update)
}

@Composable
private fun TwoFieldsDialog(
    title: String,
    first: String,
    second: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
    initialFirst: String = "",
    initialSecond: String = "",
    secret: Boolean = false,
) {
    var a by remember { mutableStateOf(initialFirst) }
    var b by remember { mutableStateOf(initialSecond) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(a, { a = it }, label = { Text(first) }, singleLine = true)
                OutlinedTextField(
                    b,
                    { b = it },
                    label = { Text(second) },
                    singleLine = true,
                    visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = a.isNotBlank() && b.isNotBlank(), onClick = { onSave(a, b) }) {
                Text("Salvar")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
