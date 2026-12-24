package com.novanote.app.ui.screens

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.novanote.app.ui.components.EmberBrush
import com.novanote.app.ui.components.NovaIconButton
import com.novanote.app.ui.theme.NovaColors
import com.novanote.app.ui.theme.NovaTheme
import com.novanote.app.ui.theme.novaScreenBackground

// ---- UI models (map from domain models in the ViewModel) ----

data class Attachment(val name: String, val sizeLabel: String, val pages: Int)

enum class SectionIcon { Overview, KeyConcepts }

data class SummarySection(
    val heading: String,
    val icon: SectionIcon,
    val paragraph: String? = null,
    val bullets: List<String> = emptyList(),
)

data class SummaryDoc(val title: String, val meta: List<String>, val sections: List<SummarySection>)

sealed interface ChatMessage {
    val id: String
    data class User(override val id: String, val text: String, val attachment: Attachment? = null) : ChatMessage
    data class Assistant(override val id: String, val summary: SummaryDoc) : ChatMessage
    data class AssistantText(
        override val id: String,
        val text: String,
        val streaming: Boolean = false,
        val sources: List<String> = emptyList(),
    ) : ChatMessage
}

@Composable
fun ChatScreen(
    messages: List<ChatMessage>,
    onBack: (() -> Unit)?,
    onNewChat: () -> Unit,
    onAttach: () -> Unit,
    onSend: (String) -> Unit,
    modifier: Modifier = Modifier,
    generating: Boolean = false,
    onStop: () -> Unit = {},
    title: String = "Nova AI",
    banner: (@Composable () -> Unit)? = null,
    placeholder: String? = null,
) {
    val listState = rememberLazyListState()
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (result.resultCode == Activity.RESULT_OK && !spoken.isNullOrBlank()) {
            text = if (text.isBlank()) spoken else text.trimEnd() + " " + spoken
        }
    }
    val onMic = {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your question")
        }
        try { speech.launch(intent) } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, "No speech recognizer is installed on this phone.", Toast.LENGTH_LONG).show()
        }
    }
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    Column(modifier.fillMaxSize().novaScreenBackground().statusBarsPadding().imePadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) NovaIconButton(Icons.AutoMirrored.Outlined.ArrowBack, "Back", onBack) else Spacer(Modifier.size(48.dp))
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = NovaColors.TextPrimary,
                modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            NovaIconButton(Icons.Outlined.Edit, "New chat", onNewChat)
        }
        banner?.invoke()

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            items(messages.size, key = { messages[it].id }) { index ->
                when (val m = messages[index]) {
                    is ChatMessage.User -> UserMessage(m)
                    is ChatMessage.Assistant -> AssistantSummary(m.summary)
                    is ChatMessage.AssistantText -> AssistantTextView(m)
                }
            }
        }

        ChatInputBar(
            text = text, onTextChange = { text = it },
            onAttach = onAttach, onMic = onMic,
            generating = generating, onStop = onStop,
            onSend = { t -> onSend(t); text = "" },
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            placeholder = placeholder ?: "Ask anything…",
        )
    }
}

@Composable
private fun AssistantTextView(m: ChatMessage.AssistantText) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.padding(top = 2.dp).size(18.dp).clip(CircleShape).background(Color.White))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                if (m.streaming && m.text.isEmpty()) "Thinking…" else m.text,
                style = MaterialTheme.typography.bodyMedium,
                color = NovaColors.TextPrimary,
            )
            if (m.sources.isNotEmpty()) {
                Text("Sources: ${m.sources.joinToString(", ")}", style = MaterialTheme.typography.labelSmall, color = NovaColors.Amber)
            }
        }
    }
}

@Composable
private fun UserMessage(m: ChatMessage.User) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        m.attachment?.let { AttachmentChip(it) }
        Text(
            m.text,
            style = MaterialTheme.typography.bodyMedium,
            color = NovaColors.TextPrimary,
            modifier = Modifier
                .widthIn(max = 280.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0x40FFFFFF))
                .padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun AttachmentChip(a: Attachment) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.widthIn(max = 280.dp).clip(shape).background(Color(0x14FFFFFF)).border(1.dp, NovaColors.Stroke, shape).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)).background(EmberBrush), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Description, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        Column {
            Text(a.name, style = MaterialTheme.typography.labelMedium, color = NovaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Size: ${a.sizeLabel} • ${a.pages} pages", style = MaterialTheme.typography.labelSmall, color = NovaColors.TextSecondary)
        }
    }
}

@Composable
private fun AssistantSummary(doc: SummaryDoc) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.padding(top = 2.dp).size(18.dp).clip(CircleShape).background(Color.White))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(doc.title, style = MaterialTheme.typography.bodyMedium, color = NovaColors.TextPrimary)
                doc.meta.forEach {
                    Text("• $it", style = MaterialTheme.typography.labelSmall, color = NovaColors.TextSecondary)
                }
            }
        }
        doc.sections.forEach { SectionBlock(it) }
    }
}

@Composable
private fun SectionBlock(s: SummarySection) {
    val icon: ImageVector = when (s.icon) {
        SectionIcon.Overview -> Icons.Outlined.Search
        SectionIcon.KeyConcepts -> Icons.Outlined.PushPin
    }
    Column(Modifier.padding(start = 28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, contentDescription = null, tint = NovaColors.Ember, modifier = Modifier.size(16.dp))
            Text(s.heading, style = MaterialTheme.typography.titleMedium, color = NovaColors.TextPrimary)
        }
        s.paragraph?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = NovaColors.TextPrimary) }
        s.bullets.forEach {
            Text("• $it", style = MaterialTheme.typography.bodyMedium, color = NovaColors.TextPrimary)
        }
    }
}

@Composable
private fun ChatInputBar(
    text: String,
    onTextChange: (String) -> Unit,
    onAttach: () -> Unit,
    onMic: () -> Unit,
    generating: Boolean,
    onStop: () -> Unit,
    onSend: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Ask anything…",
) {
    val shape = RoundedCornerShape(32.dp)
    Row(
        modifier.fillMaxWidth().clip(shape).background(Color(0x14FFFFFF)).border(1.dp, NovaColors.Stroke, shape).padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onAttach),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Outlined.Add, "Attach file", tint = Color.White) }

        BasicTextField(
            value = text,
            onValueChange = onTextChange,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = NovaColors.TextPrimary),
            cursorBrush = SolidColor(NovaColors.Ember),
            maxLines = 4,
            modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (text.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyMedium, color = NovaColors.TextSecondary)
                    inner()
                }
            },
        )

        Box(
            Modifier.size(40.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onMic),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Outlined.Mic, "Dictate", tint = NovaColors.TextSecondary) }

        Spacer(Modifier.size(4.dp))
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(EmberBrush).clickable(role = Role.Button) {
                if (generating) {
                    onStop()
                } else {
                    val t = text.trim()
                    if (t.isNotEmpty()) onSend(t)
                }
            },
            contentAlignment = Alignment.Center,
        ) {
            if (generating) Icon(Icons.Outlined.Stop, "Stop", tint = Color.White, modifier = Modifier.size(22.dp))
            else Icon(Icons.Outlined.AutoAwesome, "Send", tint = Color.White, modifier = Modifier.size(20.dp))
        }
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun ChatPreview() = NovaTheme {
    ChatScreen(
        messages = listOf(
            ChatMessage.User("1", "Please summarize this chapter for my exam", Attachment("Biology_Final_Chapter_3.pdf", "12.4 MB", 32)),
            ChatMessage.Assistant(
                "2",
                SummaryDoc(
                    "Chapter 3: Cell Division",
                    listOf("32 pages", "6 key topics", "4 min read"),
                    listOf(
                        SummarySection("Overview", SectionIcon.Overview, paragraph = "Cell division is the biological process where one cell divides into two daughter cells. This chapter explains mitosis, meiosis, and the phases of the cell cycle in detail."),
                        SummarySection("Key Concepts", SectionIcon.KeyConcepts, bullets = listOf(
                            "Interphase prepares the cell for division",
                            "Mitosis produces identical daughter cells",
                            "Meiosis creates genetic variation",
                            "Cytokinesis completes the division process",
                        )),
                    ),
                ),
            ),
        ),
        onBack = {}, onNewChat = {}, onAttach = {}, onSend = {},
    )
}
