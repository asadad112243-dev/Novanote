package com.novanote.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.novanote.app.data.NotebookRow
import com.novanote.app.ui.components.GlassCard
import com.novanote.app.ui.components.IconBadge
import com.novanote.app.ui.components.NoteCard
import com.novanote.app.ui.components.NovaIconButton
import com.novanote.app.ui.components.NovaPillButton
import com.novanote.app.ui.components.NovaTextField
import com.novanote.app.ui.theme.NovaColors
import com.novanote.app.ui.theme.novaScreenBackground
import com.novanote.app.ui.viewmodels.NotebooksViewModel
import com.novanote.app.ui.viewmodels.PagesViewModel

@Composable
fun NotebooksScreen(
    vm: NotebooksViewModel,
    onOpenNotebook: (Long) -> Unit,
    onOpenPage: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val notebooks by vm.notebooks.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()
    var showCreate by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<NotebookRow?>(null) }

    Box(modifier.fillMaxSize().novaScreenBackground()) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Text("Notebooks", style = MaterialTheme.typography.headlineMedium, color = NovaColors.TextPrimary) }
            item { NovaTextField(query, vm::setQuery, "Search notes", leadingIcon = Icons.Outlined.Search) }

            if (query.isNotBlank()) {
                if (results.isEmpty()) {
                    item { Text("No notes match “$query”.", style = MaterialTheme.typography.bodyMedium, color = NovaColors.TextSecondary) }
                }
                items(results, key = { it.id }) { p ->
                    NoteCard(p.title, snippetOf(p.content), timeLabelOf(p.updatedAt), onClick = { onOpenPage(p.id) })
                }
            } else {
                if (notebooks.isEmpty()) {
                    item { Text("No notebooks yet. Tap New notebook to create one.", style = MaterialTheme.typography.bodyMedium, color = NovaColors.TextSecondary) }
                }
                items(notebooks, key = { it.notebook.id }) { row ->
                    GlassCard(Modifier.fillMaxWidth(), onClick = { onOpenNotebook(row.notebook.id) }) {
                        Row(Modifier.padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconBadge(Icons.Outlined.Book)
                            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                                Text(row.notebook.name, style = MaterialTheme.typography.titleMedium, color = NovaColors.TextPrimary)
                                Text(
                                    if (row.pageCount == 1) "1 page" else "${row.pageCount} pages",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = NovaColors.TextSecondary,
                                )
                            }
                            Box(
                                Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button) { toDelete = row },
                                contentAlignment = Alignment.Center,
                            ) { Icon(Icons.Outlined.DeleteOutline, "Delete notebook", tint = NovaColors.TextSecondary) }
                        }
                    }
                }
            }
        }
        NovaPillButton(
            "New notebook",
            onClick = { showCreate = true },
            icon = Icons.Outlined.Add,
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
        )
    }

    if (showCreate) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("New notebook") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }) },
            confirmButton = { TextButton(onClick = { vm.createNotebook(name); showCreate = false }) { Text("Create") } },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancel") } },
        )
    }
    toDelete?.let { row ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Delete notebook?") },
            text = { Text("“${row.notebook.name}” and its ${row.pageCount} pages will be permanently deleted.") },
            confirmButton = { TextButton(onClick = { vm.deleteNotebook(row.notebook.id); toDelete = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
fun NotebookDetailScreen(
    vm: PagesViewModel,
    onBack: () -> Unit,
    onOpenPage: (Long) -> Unit,
) {
    val name by vm.notebookName.collectAsStateWithLifecycle()
    val pages by vm.pages.collectAsStateWithLifecycle()
    var toDelete by remember { mutableStateOf<Long?>(null) }
    val importMessage by vm.importMessage.collectAsStateWithLifecycle()
    val resolver = androidx.compose.ui.platform.LocalContext.current.contentResolver
    val mdPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris -> if (uris.isNotEmpty()) vm.importMarkdown(resolver, uris) }

    Box(Modifier.fillMaxSize().novaScreenBackground()) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    NovaIconButton(Icons.AutoMirrored.Outlined.ArrowBack, "Back", onBack)
                    Text(name, style = MaterialTheme.typography.titleLarge, color = NovaColors.TextPrimary)
                }
            }
            if (pages.isEmpty()) {
                item { Text("No pages yet. Tap New page to start writing.", style = MaterialTheme.typography.bodyMedium, color = NovaColors.TextSecondary, modifier = Modifier.padding(top = 12.dp)) }
            }
            items(pages, key = { it.id }) { p ->
                NoteCard(p.title, snippetOf(p.content), timeLabelOf(p.updatedAt), onClick = { onOpenPage(p.id) }, onDelete = { toDelete = p.id })
            }
        }
        Row(
            Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            NovaPillButton(
                "Import .md",
                onClick = { mdPicker.launch(com.novanote.app.data.TextImport.PICKER_TYPES) },
                icon = Icons.Outlined.Book,
            )
            NovaPillButton(
                "New page",
                onClick = { vm.createPage(onOpenPage) },
                icon = Icons.Outlined.Add,
            )
        }
    }

    importMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = vm::dismissImportMessage,
            title = { Text("Import") },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = vm::dismissImportMessage) { Text("OK") } },
        )
    }

    toDelete?.let { id ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Delete page?") },
            text = { Text("This page will be permanently deleted.") },
            confirmButton = { TextButton(onClick = { vm.deletePage(id); toDelete = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancel") } },
        )
    }
}
