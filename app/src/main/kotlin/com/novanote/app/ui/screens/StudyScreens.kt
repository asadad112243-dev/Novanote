package com.novanote.app.ui.screens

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.FilterChip
import com.novanote.app.data.ProfileStore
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.novanote.app.domain.Grade
import com.novanote.app.ui.components.GlassCard
import com.novanote.app.ui.components.NovaIconButton
import com.novanote.app.ui.components.NovaPillButton
import com.novanote.app.ui.theme.NovaColors
import com.novanote.app.ui.theme.novaScreenBackground
import com.novanote.app.ui.viewmodels.QuizViewModel
import com.novanote.app.ui.viewmodels.ReviewViewModel
import com.novanote.app.ui.viewmodels.StudyViewModel

private enum class PickMode { Offline, Ai }

@Composable
fun StudyScreen(
    vm: StudyViewModel,
    onReview: () -> Unit,
    onQuiz: () -> Unit,
    onPracticeTopic: (String) -> Unit,
    onAskTutor: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val weak by vm.weakTopics.collectAsStateWithLifecycle()
    val todayPlan by vm.todayPlan.collectAsStateWithLifecycle()
    val profileState by vm.profileState.collectAsStateWithLifecycle()
    var showProfile by remember { mutableStateOf(false) }
    val cards by vm.cards.collectAsStateWithLifecycle()
    val due by vm.dueCount.collectAsStateWithLifecycle()
    val pages by vm.pages.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var pickMode by remember { mutableStateOf<PickMode?>(null) }
    var showNew by remember { mutableStateOf(false) }

    LazyColumn(
        modifier.fillMaxSize().novaScreenBackground().statusBarsPadding(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column {
                Text("Study", style = MaterialTheme.typography.headlineMedium, color = NovaColors.TextPrimary)
                Spacer(Modifier.height(6.dp))
                Text("Flashcards scheduled with spaced repetition.", style = MaterialTheme.typography.bodyMedium, color = NovaColors.TextSecondary)
            }
        }
        item {
            GlassCard(Modifier.fillMaxWidth(), glow = true) {
                Column(Modifier.padding(20.dp)) {
                    Text("$due due today", style = MaterialTheme.typography.titleLarge, color = NovaColors.TextPrimary)
                    Text("${cards.size} cards in total", style = MaterialTheme.typography.labelMedium, color = NovaColors.TextSecondary)
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (due > 0) NovaPillButton("Review", onReview, height = 40.dp)
                        if (cards.size >= 4) NovaPillButton("Quiz", onQuiz, height = 40.dp)
                    }
                    if (cards.size < 4) {
                        Spacer(Modifier.height(8.dp))
                        Text("Quizzes unlock at 4 cards.", style = MaterialTheme.typography.labelSmall, color = NovaColors.TextSecondary)
                    }
                }
            }
        }
        if (todayPlan.isNotEmpty()) {
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Today's plan", style = MaterialTheme.typography.titleMedium, color = NovaColors.Amber)
                        todayPlan.forEach {
                            Text(
                                "${if (it.kind == "revise") "Revise" else "Read"} ${it.title}, pages ${it.startPage}–${it.endPage}",
                                style = MaterialTheme.typography.bodyMedium, color = NovaColors.TextPrimary,
                            )
                        }
                    }
                }
            }
        }
        if (weak.isNotEmpty()) {
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Needs work", style = MaterialTheme.typography.titleMedium, color = NovaColors.Amber)
                        Text("Topics you miss most often in reviews.", style = MaterialTheme.typography.labelMedium, color = NovaColors.TextSecondary)
                        weak.forEach { t ->
                            Column {
                                Text(t.topic, style = MaterialTheme.typography.bodyMedium, color = NovaColors.TextPrimary, maxLines = 1)
                                Text(
                                    "Missed ${t.lapses} of ${t.reviews} reviews (${(t.missRate * 100).toInt()}%)",
                                    style = MaterialTheme.typography.labelSmall, color = NovaColors.TextSecondary,
                                )
                                Row {
                                    TextButton(onClick = { onPracticeTopic(t.topic) }) { Text("Practice", color = NovaColors.Ember) }
                                    TextButton(onClick = { onAskTutor(t.topic) }) { Text("Ask tutor", color = NovaColors.Ember) }
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { showProfile = true }) { Text("Personalize", color = NovaColors.Ember) }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { pickMode = PickMode.Offline }, enabled = !busy) { Text("From a note", color = NovaColors.Ember) }
                TextButton(onClick = { pickMode = PickMode.Ai }, enabled = !busy) { Text("With AI", color = NovaColors.Ember) }
                TextButton(onClick = { showNew = true }) { Text("New card", color = NovaColors.Ember) }
            }
        }
        message?.let { msg ->
            item { Text(msg, style = MaterialTheme.typography.bodyMedium, color = NovaColors.Amber, modifier = Modifier.clickable(onClick = vm::dismissMessage)) }
        }
        if (cards.isEmpty()) {
            item { Text("No cards yet. Generate some from a note or add your own.", style = MaterialTheme.typography.bodyMedium, color = NovaColors.TextSecondary) }
        }
        items(cards, key = { it.id }) { c ->
            GlassCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.front, style = MaterialTheme.typography.titleMedium, color = NovaColors.TextPrimary, maxLines = 2)
                        Text(c.back, style = MaterialTheme.typography.bodyMedium, color = NovaColors.TextSecondary, maxLines = 2)
                        Text(c.deck, style = MaterialTheme.typography.labelSmall, color = NovaColors.Amber)
                    }
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button) { vm.delete(c.id) },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Outlined.DeleteOutline, "Delete card", tint = NovaColors.TextSecondary) }
                }
            }
        }
    }

    if (showProfile) {
        var level by remember { mutableStateOf(profileState.first) }
        var goal by remember { mutableStateOf(profileState.second) }
        var style by remember { mutableStateOf(profileState.third) }
        AlertDialog(
            onDismissRequest = { showProfile = false },
            title = { Text("Personalize Nova") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text("Stays on your phone. It only shapes how Nova answers.", style = MaterialTheme.typography.bodyMedium)
                    Text("Level", style = MaterialTheme.typography.labelMedium)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ProfileStore.LEVELS.forEach { l -> FilterChip(selected = level == l, onClick = { level = if (level == l) "" else l }, label = { Text(l) }) }
                    }
                    OutlinedTextField(goal, { goal = it.take(80) }, label = { Text("Studying for (e.g. Biology final)") }, singleLine = true)
                    Text("Answer style", style = MaterialTheme.typography.labelMedium)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ProfileStore.STYLES.forEach { st -> FilterChip(selected = style == st, onClick = { style = if (style == st) "" else st }, label = { Text(st) }) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { vm.saveProfile(level, goal, style); showProfile = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { showProfile = false }) { Text("Cancel") } },
        )
    }

    pickMode?.let { mode ->
        AlertDialog(
            onDismissRequest = { pickMode = null },
            title = { Text(if (mode == PickMode.Ai) "Generate with AI from…" else "Create cards from…") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (pages.isEmpty()) Text("Write a note first.")
                    pages.forEach { p ->
                        TextButton(onClick = {
                            if (mode == PickMode.Ai) vm.generateWithAi(p.id) else vm.generateFromNote(p.id)
                            pickMode = null
                        }) { Text(p.title.ifBlank { "Untitled" }, maxLines = 1) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pickMode = null }) { Text("Close") } },
        )
    }
    if (showNew) {
        var front by remember { mutableStateOf("") }
        var back by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNew = false },
            title = { Text("New card") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(front, { front = it }, label = { Text("Front") })
                    OutlinedTextField(back, { back = it }, label = { Text("Back") })
                }
            },
            confirmButton = { TextButton(onClick = { vm.addManual(front, back); showNew = false }) { Text("Add") } },
            dismissButton = { TextButton(onClick = { showNew = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun ReviewScreen(vm: ReviewViewModel, onBack: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().novaScreenBackground().statusBarsPadding().navigationBarsPadding().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NovaIconButton(Icons.AutoMirrored.Outlined.ArrowBack, "Back", onBack)
            Text("${s.remaining} left", style = MaterialTheme.typography.titleMedium, color = NovaColors.TextSecondary)
        }
        val card = s.card
        if (s.loading) {
            Spacer(Modifier.weight(1f))
        } else if (card == null) {
            Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("All done", style = MaterialTheme.typography.headlineMedium, color = NovaColors.TextPrimary)
                Spacer(Modifier.height(8.dp))
                Text("You reviewed ${s.reviewed} cards.", style = MaterialTheme.typography.bodyMedium, color = NovaColors.TextSecondary)
                Spacer(Modifier.height(24.dp))
                NovaPillButton("Back to Study", onBack)
            }
        } else {
            GlassCard(Modifier.weight(1f).fillMaxWidth().padding(vertical = 20.dp)) {
                Column(
                    Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(card.front, style = MaterialTheme.typography.titleLarge, color = NovaColors.TextPrimary, textAlign = TextAlign.Center)
                    if (s.showAnswer) {
                        Spacer(Modifier.height(24.dp))
                        Text(card.back, style = MaterialTheme.typography.bodyLarge, color = NovaColors.Amber, textAlign = TextAlign.Center)
                    }
                }
            }
            if (!s.showAnswer) {
                NovaPillButton("Show answer", vm::reveal, Modifier.fillMaxWidth())
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Grade.entries.forEach { g ->
                        NovaPillButton(g.name, { vm.grade(g) }, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
fun QuizScreen(vm: QuizViewModel, onBack: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().novaScreenBackground().statusBarsPadding().navigationBarsPadding().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NovaIconButton(Icons.AutoMirrored.Outlined.ArrowBack, "Back", onBack)
            if (s.questions.isNotEmpty() && !s.finished) {
                Text("Question ${s.index + 1} of ${s.questions.size}", style = MaterialTheme.typography.titleMedium, color = NovaColors.TextSecondary)
            }
        }
        Spacer(Modifier.height(20.dp))
        when {
            s.loading -> Unit
            s.questions.isEmpty() -> Text("Add at least 4 cards with different answers to start a quiz.", style = MaterialTheme.typography.bodyMedium, color = NovaColors.TextSecondary)
            s.finished -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Score: ${s.score} / ${s.questions.size}", style = MaterialTheme.typography.headlineMedium, color = NovaColors.TextPrimary)
                Spacer(Modifier.height(24.dp))
                NovaPillButton("Try again", vm::start)
            }
            else -> {
                val q = s.questions[s.index]
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(q.prompt, style = MaterialTheme.typography.titleLarge, color = NovaColors.TextPrimary)
                    Spacer(Modifier.height(4.dp))
                    q.options.forEachIndexed { i, option ->
                        val mark = when {
                            s.selected == null -> ""
                            i == q.correctIndex -> "✓ "
                            i == s.selected -> "✗ "
                            else -> ""
                        }
                        val color = when {
                            s.selected != null && i == q.correctIndex -> NovaColors.Amber
                            s.selected == i -> NovaColors.TextSecondary
                            else -> NovaColors.TextPrimary
                        }
                        GlassCard(Modifier.fillMaxWidth(), onClick = { vm.answer(i) }) {
                            Text(mark + option, style = MaterialTheme.typography.bodyLarge, color = color, modifier = Modifier.padding(16.dp))
                        }
                    }
                }
                if (s.selected != null) NovaPillButton(if (s.index == s.questions.lastIndex) "Finish" else "Next", vm::next, Modifier.fillMaxWidth())
            }
        }
    }
}
