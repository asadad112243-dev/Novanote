package com.novanote.app.ui.screens

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import com.novanote.app.data.DocStatus
import com.novanote.app.data.DocumentEntity
import com.novanote.app.ui.components.GlassCard
import com.novanote.app.ui.components.IconBadge
import com.novanote.app.ui.components.NovaIconButton
import com.novanote.app.ui.components.NovaPillButton
import com.novanote.app.ui.theme.NovaColors
import com.novanote.app.ui.theme.novaScreenBackground
import com.novanote.app.ui.viewmodels.DocumentViewModel
import com.novanote.app.ui.viewmodels.LibraryViewModel

@Composable
fun LibraryScreen(vm: LibraryViewModel, onOpenDocument: (Long) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val docs by vm.documents.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    var toDelete by remember { mutableStateOf<DocumentEntity?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.import(uri)
    }

    Box(modifier.fillMaxSize().novaScreenBackground()) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column {
                    Text("Library", style = MaterialTheme.typography.headlineMedium, color = NovaColors.TextPrimary)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "PDF, Markdown and text files are read on your device. Only the extracted text is stored.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NovaColors.TextSecondary,
                    )
                }
            }
            progress?.let { p ->
                item {
                    GlassCard(Modifier.fillMaxWidth(), glow = true) {
                        Column(Modifier.padding(16.dp)) {
                            Text("Importing ${p.title}", style = MaterialTheme.typography.titleMedium, color = NovaColors.TextPrimary)
                            Spacer(Modifier.height(10.dp))
                            if (p.total > 0) {
                                LinearProgressIndicator(
                                    progress = { p.done.toFloat() / p.total },
                                    color = NovaColors.Ember,
                                    trackColor = NovaColors.Glass,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(6.dp))
                                Text("Page ${p.done} of ${p.total}", style = MaterialTheme.typography.labelMedium, color = NovaColors.TextSecondary)
                            } else {
                                LinearProgressIndicator(color = NovaColors.Ember, trackColor = NovaColors.Glass, modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            }
            message?.let { msg ->
                item {
                    Text(
                        msg,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NovaColors.Amber,
                        modifier = Modifier.fillMaxWidth().clickable(onClick = vm::dismissMessage),
                    )
                }
            }
            if (docs.isEmpty() && progress == null) {
                item { Text("No documents yet. Tap Import to add a PDF, .md or .txt file.", style = MaterialTheme.typography.bodyMedium, color = NovaColors.TextSecondary) }
            }
            items(docs.filter { it.status != DocStatus.IMPORTING }, key = { it.id }) { d ->
                GlassCard(Modifier.fillMaxWidth(), onClick = { onOpenDocument(d.id) }) {
                    Row(Modifier.padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Outlined.Description)
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            Text(d.title, style = MaterialTheme.typography.titleMedium, color = NovaColors.TextPrimary, maxLines = 1)
                            Text(
                                "${d.pageCount} pages • ${Formatter.formatShortFileSize(context, d.sizeBytes)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = NovaColors.TextSecondary,
                            )
                            if (d.status == DocStatus.NO_TEXT) {
                                Text("No selectable text (scanned PDF)", style = MaterialTheme.typography.labelSmall, color = NovaColors.Amber)
                            }
                        }
                        Box(
                            Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button) { toDelete = d },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Outlined.DeleteOutline, "Delete document", tint = NovaColors.TextSecondary) }
                    }
                }
            }
        }
        NovaPillButton(
            "Import",
            onClick = { picker.launch(arrayOf("application/pdf") + com.novanote.app.data.TextImport.PICKER_TYPES) },
            icon = Icons.Outlined.FileUpload,
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
        )
    }

    toDelete?.let { d ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Delete document?") },
            text = { Text("“${d.title}” and its extracted text will be removed from this device.") },
            confirmButton = { TextButton(onClick = { vm.delete(d.id); toDelete = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
fun DocumentViewerScreen(vm: DocumentViewModel, book: com.novanote.app.ui.viewmodels.BookViewModel, onAsk: () -> Unit, onBack: () -> Unit) {
    val doc by vm.document.collectAsStateWithLifecycle()
    val pages by vm.pages.collectAsStateWithLifecycle()

    Box(Modifier.fillMaxSize().novaScreenBackground()) {
        SelectionContainer {
            LazyColumn(
                Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        NovaIconButton(Icons.AutoMirrored.Outlined.ArrowBack, "Back", onBack)
                        Text(
                            doc?.title ?: "",
                            style = MaterialTheme.typography.titleLarge,
                            color = NovaColors.TextPrimary,
                            maxLines = 2,
                        )
                    }
                }
                item { BookHub(book, onAsk) }
                items(pages, key = { it.id }) { p ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Page ${p.pageNumber}", style = MaterialTheme.typography.labelMedium, color = NovaColors.Ember)
                        Text(
                            p.text.ifBlank { "No text found on this page." },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (p.text.isBlank()) NovaColors.TextSecondary else NovaColors.TextPrimary,
                        )
                    }
                }
            }
        }
    }
}
