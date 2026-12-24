package com.novanote.app.ui.screens

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.novanote.app.data.PageEntity
import com.novanote.app.ui.components.FeatureTile
import com.novanote.app.ui.components.GlassCard
import com.novanote.app.ui.components.NoteCard
import com.novanote.app.ui.components.NovaPillButton
import com.novanote.app.ui.theme.NovaColors
import com.novanote.app.ui.theme.novaScreenBackground

fun snippetOf(content: String): String =
    content.replace(Regex("[#>*`\\[\\]~-]"), "").replace(Regex("\\s+"), " ").trim().take(120)

fun timeLabelOf(updatedAt: Long): String =
    DateUtils.getRelativeTimeSpanString(updatedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()

@Composable
fun HomeScreen(
    recentPages: List<PageEntity>,
    onOpenNotebooks: () -> Unit,
    onOpenAiStudio: () -> Unit,
    onOpenPage: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize().novaScreenBackground().statusBarsPadding(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(Modifier.padding(bottom = 8.dp)) {
                Text("Let’s Study Smarter", style = MaterialTheme.typography.headlineMedium, color = NovaColors.TextPrimary)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Your notes just got easier to write, find, and remember.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = NovaColors.TextSecondary,
                    modifier = Modifier.fillMaxWidth(0.75f),
                )
            }
        }
        item {
            GlassCard(Modifier.fillMaxWidth(), glow = true) {
                Column(Modifier.padding(20.dp)) {
                    Text("Capture\nAnything Instantly", style = MaterialTheme.typography.titleLarge, color = NovaColors.TextPrimary)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Write in Markdown. Everything stays on your device, even offline.",
                        style = MaterialTheme.typography.labelMedium,
                        color = NovaColors.TextSecondary,
                        modifier = Modifier.fillMaxWidth(0.6f),
                    )
                    Spacer(Modifier.height(24.dp))
                    NovaPillButton("Open Notebooks", onOpenNotebooks, icon = Icons.Outlined.Book, height = 40.dp)
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FeatureTile(Icons.Outlined.Book, "Notebooks", "Your pages and folders", onOpenNotebooks, Modifier.weight(1f))
                FeatureTile(Icons.Outlined.AutoAwesome, "AI Studio", "Local model chat", onOpenAiStudio, Modifier.weight(1f))
            }
        }
        item {
            Text("Recent Notes", style = MaterialTheme.typography.titleMedium, color = NovaColors.TextPrimary, modifier = Modifier.padding(top = 8.dp))
        }
        if (recentPages.isEmpty()) {
            item { Text("No notes yet. Create a notebook to get started.", style = MaterialTheme.typography.bodyMedium, color = NovaColors.TextSecondary) }
        }
        items(recentPages, key = { it.id }) { p ->
            NoteCard(p.title, snippetOf(p.content), timeLabelOf(p.updatedAt), onClick = { onOpenPage(p.id) })
        }
    }
}
