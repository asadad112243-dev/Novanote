package com.novanote.app.ui.screens

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.novanote.app.ui.components.GlassCard
import com.novanote.app.ui.components.NovaIconButton
import com.novanote.app.ui.components.NovaPillButton
import com.novanote.app.ui.theme.NovaColors
import com.novanote.app.ui.theme.novaScreenBackground
import com.novanote.app.ui.viewmodels.ModelsViewModel

@Composable
fun ModelManagerScreen(vm: ModelsViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val models by vm.models.collectAsStateWithLifecycle()
    val loadedId by vm.loadedId.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val contexts by vm.contexts.collectAsStateWithLifecycle()
    val autoLoad by vm.autoLoad.collectAsStateWithLifecycle()
    val searchId by vm.searchModelId.collectAsStateWithLifecycle()

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.import(uri)
    }

    Box(Modifier.fillMaxSize().novaScreenBackground()) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    NovaIconButton(Icons.AutoMirrored.Outlined.ArrowBack, "Back", onBack)
                    Text("Models", style = MaterialTheme.typography.titleLarge, color = NovaColors.TextPrimary)
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Runtime: ${vm.runtimeName}", style = MaterialTheme.typography.labelMedium, color = NovaColors.TextSecondary)
                    Text("Status: ${status.name}", style = MaterialTheme.typography.labelMedium, color = NovaColors.TextSecondary)
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Load last model when the app starts", style = MaterialTheme.typography.bodyMedium, color = NovaColors.TextPrimary, modifier = Modifier.weight(1f))
                    androidx.compose.material3.Switch(checked = autoLoad, onCheckedChange = vm::setAutoLoad)
                }
            }
            message?.let { msg ->
                item {
                    Text(
                        msg,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NovaColors.Amber,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            if (models.isEmpty()) {
                item {
                    Text(
                        "No models installed. Import a .gguf file from your phone, such as a small Qwen3 build.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NovaColors.TextSecondary,
                    )
                }
            }
            items(models, key = { it.id }) { m ->
                val isEmbedding = m.kind == com.novanote.app.ai.ModelKind.Embedding
                val isLoaded = if (isEmbedding) m.id == searchId else m.id == loadedId
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(m.name, style = MaterialTheme.typography.titleMedium, color = NovaColors.TextPrimary)
                        Text(
                            "${Formatter.formatShortFileSize(context, m.sizeBytes)} • ${m.quantization}" + (if (isEmbedding) " • Search model" else "") + if (isLoaded) (if (isEmbedding) " • In use" else " • Loaded") else "",
                            style = MaterialTheme.typography.labelMedium,
                            color = NovaColors.TextSecondary,
                        )
                        if (isEmbedding) {
                            Text(
                                "Finds the right passages in your books. It does not chat.",
                                style = MaterialTheme.typography.labelMedium,
                                color = NovaColors.TextSecondary,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        } else {
                        Text(
                            "Context length (applies on next Load; larger uses more memory)",
                            style = MaterialTheme.typography.labelMedium,
                            color = NovaColors.TextSecondary,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        val chosen = contexts[m.id] ?: vm.contextFor(m)
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            vm.contextChoices(m).forEach { n ->
                                FilterChip(
                                    selected = n == chosen,
                                    onClick = { vm.setContext(m.id, n) },
                                    label = { Text(if (n >= 1024) "${n / 1024}K" else "$n") },
                                )
                            }
                        }
                        val needMb = vm.memoryNeededMb(m, chosen)
                        val freeMb = vm.memoryFreeMb()
                        Text(
                            "Estimated RAM at ${if (chosen >= 1024) "${chosen / 1024}K" else "$chosen"}: ~$needMb MB (free now: $freeMb MB)",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (needMb > freeMb && !isLoaded) NovaColors.Amber else NovaColors.TextSecondary,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        }
                        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (isEmbedding) {
                                if (isLoaded) {
                                    TextButton(onClick = vm::stopSearch, enabled = !busy) { Text("Stop using for search", color = NovaColors.Ember) }
                                } else {
                                    TextButton(onClick = { vm.useForSearch(m.id) }, enabled = !busy) { Text("Use for search", color = NovaColors.Ember) }
                                }
                            } else if (isLoaded) {
                                TextButton(onClick = vm::unload, enabled = !busy) { Text("Unload", color = NovaColors.Ember) }
                            } else {
                                TextButton(onClick = { vm.load(m.id) }, enabled = !busy) { Text("Load", color = NovaColors.Ember) }
                            }
                            TextButton(onClick = { vm.delete(m.id) }, enabled = !busy) {
                                Text("Delete", color = NovaColors.TextSecondary)
                            }
                        }
                    }
                }
            }
        }
        NovaPillButton(
            "Import model",
            onClick = { picker.launch(arrayOf("*/*")) },
            icon = Icons.Outlined.FileUpload,
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(20.dp),
        )
    }
}
