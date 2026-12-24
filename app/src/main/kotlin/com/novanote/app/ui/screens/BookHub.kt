package com.novanote.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.novanote.app.domain.StudyPlanner
import com.novanote.app.ui.components.GlassCard
import com.novanote.app.ui.theme.NovaColors
import com.novanote.app.ui.viewmodels.BookViewModel
import java.time.LocalDate

/** The study tools of one book: search index, summary, cards from a topic, study plan, and tutor. */
@Composable
fun BookHub(vm: BookViewModel, onAsk: () -> Unit, modifier: Modifier = Modifier) {
    val searchOn by vm.searchModelActive.collectAsStateWithLifecycle()
    val chatReady by vm.chatModelReady.collectAsStateWithLifecycle()
    val busyWith by vm.busyWith.collectAsStateWithLifecycle()
    val index by vm.indexStatus.collectAsStateWithLifecycle()
    val indexProg by vm.indexProgress.collectAsStateWithLifecycle()
    val overview by vm.overview.collectAsStateWithLifecycle()
    val sumProg by vm.summaryProgress.collectAsStateWithLifecycle()
    val plan by vm.plan.collectAsStateWithLifecycle()
    val custom by vm.customSummaries.collectAsStateWithLifecycle()
    val graphReady by vm.graphReady.collectAsStateWithLifecycle()
    val cardBusy by vm.cardBusy.collectAsStateWithLifecycle()
    val cardLive by vm.cardLive.collectAsStateWithLifecycle()
    val cardMessage by vm.cardMessage.collectAsStateWithLifecycle()
    val doc by vm.document.collectAsStateWithLifecycle()

    var showTopic by remember { mutableStateOf(false) }
    var showPartSummary by remember { mutableStateOf(false) }
    var showPlan by remember { mutableStateOf(false) }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // ---- search index ----
        Section("Smart search") {
            val running = indexProg?.running == true
            val (done, total) = index
            when {
                !searchOn -> Body("No search model is active. Import bge-small-en-v1.5 (small, recommended) or Qwen3-Embedding-0.6B in Models, then tap “Use for search”. Until then, search uses keywords only.")
                running -> {
                    Progress(done, total, "Indexing $done of $total passages")
                    TextButton(onClick = vm::stopIndex) { Text("Pause", color = NovaColors.Ember) }
                }
                total in 1..done -> {
                    Body("Ready: all $total passages are indexed.")
                    if (graphReady) {
                        Body("Related passages are linked, so “connect ideas” questions work across the book.")
                    } else {
                        Body("Related passages are not linked yet.")
                        TextButton(onClick = vm::buildIndex) { Text("Link related passages", color = NovaColors.Ember) }
                    }
                }
                else -> {
                    Body(if (done == 0) "Not built yet ($total passages)." else "$done of $total passages indexed.")
                    TextButton(onClick = vm::buildIndex) { Text(if (done == 0) "Build search index" else "Resume", color = NovaColors.Ember) }
                }
            }
            indexProg?.message?.takeIf { !running && it != "Ready" }?.let { Body(it) }
        }

        // ---- summary ----
        Section("Summary") {
            val running = sumProg?.running == true
            if (running) {
                val p = sumProg!!
                Progress(p.step, p.total, p.label)
                if (p.live.isNotBlank()) LiveText(p.live)
                TextButton(onClick = vm::stopSummary) { Text("Stop", color = NovaColors.Ember) }
            } else {
                overview?.let { Text(it.text, style = MaterialTheme.typography.bodyMedium, color = NovaColors.TextPrimary) }
                    ?: Body("Summarizes the whole book in many small steps, so it works on any length and any context size.")
                sumProg?.error?.let { Body(it) }
                sumProg?.takeIf { !it.finished && it.error == null && it.label.isNotBlank() }?.let { Body(it.label) }
                TextButton(onClick = { vm.summarize(quick = true) }, enabled = chatReady && busyWith == null) {
                    Text("Quick summary (2–3× faster, less detail)", color = if (chatReady) NovaColors.Ember else NovaColors.TextSecondary)
                }
                TextButton(onClick = { vm.summarize(quick = false) }, enabled = chatReady && busyWith == null) {
                    Text(if (overview == null) "Full summary (slower, more detail)" else "Summarize again / continue (full)", color = if (chatReady) NovaColors.Ember else NovaColors.TextSecondary)
                }
                TextButton(onClick = { showPartSummary = true }, enabled = chatReady && busyWith == null) {
                    Text("Summarize pages or a topic…", color = if (chatReady) NovaColors.Ember else NovaColors.TextSecondary)
                }
                custom.forEach { s ->
                    Text(s.label.ifBlank { "Summary" }, style = MaterialTheme.typography.labelLarge, color = NovaColors.Amber)
                    Text(s.text, style = MaterialTheme.typography.bodyMedium, color = NovaColors.TextPrimary)
                    TextButton(onClick = { vm.deleteCustomSummary(s.id) }) { Text("Delete", color = NovaColors.TextSecondary) }
                }
                if (!chatReady) Body("Load a chat model first.")
                else if (busyWith != null) Body("The model is busy: $busyWith")
            }
        }

        // ---- flashcards ----
        Section("Flashcards") {
            if (cardBusy != null) {
                Progress(0, 0, cardBusy ?: "")
                if (cardLive.isNotBlank()) LiveText(cardLive)
            } else Body("Make cards from a topic or a page range, using only what the book says. Each answer shows its pages.")
            cardMessage?.let { Body(it) }
            TextButton(onClick = { showTopic = true }, enabled = chatReady && cardBusy == null && busyWith == null) {
                Text("Cards from a topic…", color = if (chatReady) NovaColors.Ember else NovaColors.TextSecondary)
            }
        }

        // ---- study plan ----
        Section("Study plan") {
            if (plan.isEmpty()) {
                Body("Pick your exam date and get a day-by-day reading and revision plan.")
            } else {
                val today = LocalDate.now().toEpochDay()
                plan.take(40).forEach { item ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Checkbox(item.done, { vm.setPlanDone(item.id, it) })
                        val label = when (val d = item.epochDay - today) {
                            0L -> "Today"
                            1L -> "Tomorrow"
                            -1L -> "Yesterday"
                            else -> if (d < 0) "${-d} days ago" else "In $d days"
                        }
                        Text(
                            "$label · ${if (item.kind == StudyPlanner.REVISE) "Revise" else "Read"} pages ${item.startPage}–${item.endPage}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (item.done) NovaColors.TextSecondary else NovaColors.TextPrimary,
                        )
                    }
                }
                if (plan.size > 40) Body("…and ${plan.size - 40} more days.")
            }
            Row {
                TextButton(onClick = { showPlan = true }) { Text(if (plan.isEmpty()) "Make a plan" else "New plan", color = NovaColors.Ember) }
                if (plan.isNotEmpty()) TextButton(onClick = vm::clearPlan) { Text("Clear", color = NovaColors.TextSecondary) }
            }
        }

        // ---- tutor ----
        Section("Tutor") {
            Body("Ask questions, get explanations, or be quizzed on this book. Missed quiz questions become flashcards.")
            TextButton(onClick = onAsk) { Text("Ask about this book", color = NovaColors.Ember) }
        }
    }

    if (showTopic) {
        var topic by remember { mutableStateOf("") }
        var from by remember { mutableStateOf("") }
        var to by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showTopic = false },
            title = { Text("Make flashcards") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(topic, { topic = it.take(80) }, label = { Text("Topic, e.g. photosynthesis") }, singleLine = true)
                    Text("or a page range", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(from, { from = it.filter(Char::isDigit).take(5) }, label = { Text("From") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(to, { to = it.filter(Char::isDigit).take(5) }, label = { Text("To") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = topic.isNotBlank() || from.isNotBlank(),
                    onClick = {
                        val f = from.toIntOrNull()
                        if (topic.isBlank() && f != null) vm.cardsFromPages(f, to.toIntOrNull() ?: f) else vm.cardsFromTopic(topic)
                        showTopic = false
                    },
                ) { Text("Make cards") }
            },
            dismissButton = { TextButton(onClick = { showTopic = false }) { Text("Cancel") } },
        )
    }

    if (showPartSummary) {
        var topic by remember { mutableStateOf("") }
        var from by remember { mutableStateOf("") }
        var to by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPartSummary = false },
            title = { Text("Summarize part of the book") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(topic, { topic = it.take(80) }, label = { Text("Topic (optional)") }, singleLine = true)
                    Text("Pages (optional). With a topic, the search is limited to these pages.", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(from, { from = it.filter(Char::isDigit).take(5) }, label = { Text("From") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(to, { to = it.filter(Char::isDigit).take(5) }, label = { Text("To") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = topic.isNotBlank() || from.isNotBlank(),
                    onClick = { vm.summarizePart(topic, from.toIntOrNull(), to.toIntOrNull()); showPartSummary = false },
                ) { Text("Summarize") }
            },
            dismissButton = { TextButton(onClick = { showPartSummary = false }) { Text("Cancel") } },
        )
    }

    if (showPlan) {
        var days by remember { mutableIntStateOf(14) }
        AlertDialog(
            onDismissRequest = { showPlan = false },
            title = { Text("Study plan") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Exam in $days days", style = MaterialTheme.typography.titleMedium)
                    Text("${doc?.pageCount ?: 0} pages to cover. The last days are kept for revision.", style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { days = (days - 1).coerceAtLeast(1) }) { Text("−1") }
                        TextButton(onClick = { days = (days + 1).coerceAtMost(365) }) { Text("+1") }
                        TextButton(onClick = { days = (days + 7).coerceAtMost(365) }) { Text("+7") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { vm.makePlan(days); showPlan = false }) { Text("Create plan") } },
            dismissButton = { TextButton(onClick = { showPlan = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = NovaColors.Amber)
            content()
        }
    }
}

@Composable
private fun Body(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = NovaColors.TextSecondary)
}

/** Text the model is writing right now (the tail, so it stays short on screen). */
@Composable
private fun LiveText(text: String) {
    Text(
        text.trim().takeLast(700) + " ▌",
        style = MaterialTheme.typography.bodySmall,
        color = NovaColors.TextSecondary,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun Progress(done: Int, total: Int, label: String) {
    Text(label, style = MaterialTheme.typography.bodyMedium, color = NovaColors.TextPrimary)
    if (total > 0) LinearProgressIndicator(progress = { (done.toFloat() / total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
    else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
}
