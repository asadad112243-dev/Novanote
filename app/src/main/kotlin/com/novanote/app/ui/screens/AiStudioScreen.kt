package com.novanote.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import com.novanote.app.ui.viewmodels.TutorMode
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.novanote.app.ai.ModelStatus
import com.novanote.app.data.DocStatus
import com.novanote.app.ui.theme.NovaColors
import com.novanote.app.ui.viewmodels.ChatViewModel

@Composable
fun AiStudioScreen(vm: ChatViewModel, onManageModels: () -> Unit, modifier: Modifier = Modifier) {
    val messages by vm.messages.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val modelName by vm.loadedModelName.collectAsStateWithLifecycle()
    val scope by vm.scope.collectAsStateWithLifecycle()
    val documents by vm.documents.collectAsStateWithLifecycle()
    val generating by vm.generating.collectAsStateWithLifecycle()
    val mode by vm.mode.collectAsStateWithLifecycle()
    val pageRange by vm.pageRange.collectAsStateWithLifecycle()
    val connect by vm.connectIdeas.collectAsStateWithLifecycle()
    var showPicker by remember { mutableStateOf(false) }
    var showPages by remember { mutableStateOf(false) }
    val ready = status == ModelStatus.Ready || status == ModelStatus.Generating

    ChatScreen(
        messages = messages,
        onBack = null,
        onNewChat = vm::newChat,
        onAttach = { showPicker = true },
        onSend = vm::send,
        generating = generating,
        onStop = vm::stop,
        modifier = modifier,
        title = "Nova AI",
        banner = {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.padding(horizontal = 20.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(
                    if (ready) "Model: ${modelName ?: "loaded"}" else "No model",
                    highlight = ready,
                    onClick = onManageModels,
                    modifier = Modifier.weight(1f),
                )
                Chip(
                    scope?.let { "Doc: ${it.title}" } ?: "No document",
                    highlight = scope != null,
                    onClick = { showPicker = true },
                    modifier = Modifier.weight(1f),
                )
            }
            if (scope != null) {
                Row(
                    Modifier.padding(horizontal = 20.dp).fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    TutorMode.entries.forEach { m ->
                        FilterChip(selected = m == mode, onClick = { vm.setMode(m) }, label = { Text(m.label) })
                    }
                    FilterChip(
                        selected = pageRange != null,
                        onClick = { showPages = true },
                        label = { Text(pageRange?.let { if (it.first == it.last) "Page ${it.first}" else "Pages ${it.first}–${it.last}" } ?: "All pages") },
                    )
                    FilterChip(selected = connect, onClick = { vm.setConnectIdeas(!connect) }, label = { Text("Connect ideas") })
                }
            }
          }
        },
        placeholder = if (scope != null) mode.hint else null,
    )

    if (showPages) {
        var from by remember { mutableStateOf(pageRange?.first?.toString() ?: "") }
        var to by remember { mutableStateOf(pageRange?.last?.toString() ?: "") }
        AlertDialog(
            onDismissRequest = { showPages = false },
            title = { Text("Limit to pages") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Leave empty to search the whole book.", style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(from, { from = it.filter(Char::isDigit).take(5) }, label = { Text("From page") }, singleLine = true)
                    OutlinedTextField(to, { to = it.filter(Char::isDigit).take(5) }, label = { Text("To page (optional)") }, singleLine = true)
                }
            },
            confirmButton = { TextButton(onClick = { vm.setPages(from.toIntOrNull(), to.toIntOrNull()); showPages = false }) { Text("Apply") } },
            dismissButton = { TextButton(onClick = { vm.setPages(null, null); showPages = false }) { Text("Clear") } },
        )
    }

    if (showPicker) {
        AlertDialog(
            onDismissRequest = { showPicker = false },
            title = { Text("Ask about a document") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    TextButton(onClick = { vm.setScope(null); showPicker = false }) { Text("None (general chat)") }
                    documents.filter { it.status != DocStatus.IMPORTING }.forEach { d ->
                        TextButton(onClick = { vm.setScope(d); showPicker = false }) { Text(d.title, maxLines = 1) }
                    }
                    if (documents.isEmpty()) {
                        Text("Import a PDF in the Library tab first.", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showPicker = false }) { Text("Close") } },
        )
    }
}

@Composable
private fun Chip(text: String, highlight: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = if (highlight) NovaColors.Amber else NovaColors.TextSecondary,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(NovaColors.Glass)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    )
}
