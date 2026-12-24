package com.novanote.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.novanote.app.domain.Block
import com.novanote.app.domain.Markdown
import com.novanote.app.ui.components.NovaIconButton
import com.novanote.app.ui.theme.NovaColors
import com.novanote.app.ui.theme.novaScreenBackground
import com.novanote.app.ui.viewmodels.EditorViewModel
import com.novanote.app.ui.viewmodels.SaveState

private enum class EditorMode { Write, Preview }

@Composable
fun EditorScreen(vm: EditorViewModel, onBack: () -> Unit) {
    val page by vm.page.collectAsStateWithLifecycle()
    val saveState by vm.saveState.collectAsStateWithLifecycle()
    var mode by remember { mutableStateOf(EditorMode.Write) }
    val leave = { vm.flush(); onBack() }
    BackHandler(onBack = leave)

    Column(Modifier.fillMaxSize().novaScreenBackground().statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            NovaIconButton(Icons.AutoMirrored.Outlined.ArrowBack, "Back", leave)
            Text(
                if (saveState == SaveState.Saving) "Saving…" else "Saved",
                style = MaterialTheme.typography.labelMedium,
                color = NovaColors.TextSecondary,
                modifier = Modifier.weight(1f),
            )
            ModeChip("Write", mode == EditorMode.Write) { mode = EditorMode.Write }
            ModeChip("Preview", mode == EditorMode.Preview) { mode = EditorMode.Preview }
        }

        val p = page
        if (p == null) {
            Text("Loading…", color = NovaColors.TextSecondary, modifier = Modifier.padding(20.dp))
        } else {
            var title by remember(p.id) { mutableStateOf(p.title) }
            var body by remember(p.id) { mutableStateOf(TextFieldValue(p.content)) }

            BasicTextField(
                value = title,
                onValueChange = { title = it; vm.onEdit(it, body.text) },
                singleLine = true,
                textStyle = MaterialTheme.typography.headlineMedium.copy(color = NovaColors.TextPrimary),
                cursorBrush = SolidColor(NovaColors.Ember),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                decorationBox = { inner ->
                    Box {
                        if (title.isEmpty()) Text("Title", style = MaterialTheme.typography.headlineMedium, color = NovaColors.TextSecondary)
                        inner()
                    }
                },
            )
            Spacer(Modifier.height(12.dp))

            when (mode) {
                EditorMode.Write -> {
                    Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                        BasicTextField(
                            value = body,
                            onValueChange = { body = it; vm.onEdit(title, it.text) },
                            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 15.sp, lineHeight = 23.sp, color = NovaColors.TextPrimary),
                            cursorBrush = SolidColor(NovaColors.Ember),
                            modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
                            decorationBox = { inner ->
                                Box {
                                    if (body.text.isEmpty()) Text("Start writing in Markdown…", color = NovaColors.TextSecondary, fontFamily = FontFamily.Monospace, fontSize = 15.sp)
                                    inner()
                                }
                            },
                        )
                    }
                    FormatBar { transform ->
                        body = transform(body)
                        vm.onEdit(title, body.text)
                    }
                }
                EditorMode.Preview -> Preview(body.text, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Text(
        label,
        style = MaterialTheme.typography.labelMedium,
        color = if (selected) Color.White else NovaColors.TextSecondary,
        modifier = Modifier
            .clip(shape)
            .background(if (selected) NovaColors.Rust else Color.Transparent)
            .border(1.dp, NovaColors.Stroke, shape)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

// ---- Formatting toolbar (Markdown syntax helpers) ----

private fun TextFieldValue.wrap(marker: String): TextFieldValue {
    val s = selection.min
    val e = selection.max
    val newText = text.replaceRange(s, e, marker + text.substring(s, e) + marker)
    return copy(text = newText, selection = TextRange(s + marker.length, e + marker.length))
}

private fun TextFieldValue.prefixLine(prefix: String): TextFieldValue {
    val s = selection.min
    val lineStart = text.lastIndexOf('\n', s - 1) + 1
    val newText = text.substring(0, lineStart) + prefix + text.substring(lineStart)
    return copy(text = newText, selection = TextRange(selection.start + prefix.length, selection.end + prefix.length))
}

@Composable
private fun FormatBar(onApply: ((TextFieldValue) -> TextFieldValue) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ToolButton("B") { onApply { it.wrap("**") } }
        ToolButton("I") { onApply { it.wrap("*") } }
        ToolButton("S") { onApply { it.wrap("~~") } }
        ToolButton("H1") { onApply { it.prefixLine("# ") } }
        ToolButton("H2") { onApply { it.prefixLine("## ") } }
        ToolButton("•") { onApply { it.prefixLine("- ") } }
        ToolButton("1.") { onApply { it.prefixLine("1. ") } }
        ToolButton("☐") { onApply { it.prefixLine("- [ ] ") } }
        ToolButton("</>") { onApply { it.wrap("`") } }
        ToolButton("❝") { onApply { it.prefixLine("> ") } }
    }
}

@Composable
private fun ToolButton(label: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .width(48.dp).height(44.dp)
            .clip(shape)
            .background(NovaColors.Glass)
            .border(1.dp, NovaColors.Stroke, shape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = Color.White, fontWeight = FontWeight.Medium) }
}

// ---- Rich preview rendered from the block model ----

@Composable
private fun Preview(markdown: String, modifier: Modifier = Modifier) {
    val blocks = remember(markdown) { Markdown.parse(markdown) }
    val codeBg = Color(0x33FFFFFF)
    LazyColumn(modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (blocks.isEmpty()) item { Text("Nothing to preview yet.", color = NovaColors.TextSecondary) }
        itemsIndexed(blocks) { _, block -> BlockView(block, codeBg) }
    }
}

@Composable
private fun BlockView(block: Block, codeBg: Color) {
    val body = MaterialTheme.typography.bodyLarge.copy(color = NovaColors.TextPrimary)
    when (block) {
        is Block.Heading -> Text(
            Markdown.inlineText(block.text, codeBg),
            style = body.copy(fontSize = when (block.level) { 1 -> 28.sp; 2 -> 22.sp; 3 -> 18.sp; else -> 16.sp }, fontWeight = FontWeight.Medium, lineHeight = 32.sp),
        )
        is Block.Paragraph -> Text(Markdown.inlineText(block.text, codeBg), style = body)
        is Block.ListBlock -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            block.items.forEachIndexed { n, t ->
                Row {
                    Text(if (block.ordered) "${n + 1}." else "•", style = body, color = NovaColors.Ember, modifier = Modifier.width(24.dp))
                    Text(Markdown.inlineText(t, codeBg), style = body)
                }
            }
        }
        is Block.Checklist -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            block.items.forEach { item ->
                Row {
                    Text(if (item.checked) "☑" else "☐", style = body, color = NovaColors.Ember, modifier = Modifier.width(28.dp))
                    Text(
                        Markdown.inlineText(item.text, codeBg),
                        style = body.copy(
                            color = if (item.checked) NovaColors.TextSecondary else NovaColors.TextPrimary,
                            textDecoration = if (item.checked) TextDecoration.LineThrough else TextDecoration.None,
                        ),
                    )
                }
            }
        }
        is Block.Code -> Text(
            block.code,
            style = body.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0x40000000)).padding(12.dp),
        )
        is Block.Quote -> Row(Modifier.fillMaxWidth()) {
            Box(Modifier.width(3.dp).height(24.dp).background(NovaColors.Ember))
            Text(Markdown.inlineText(block.text, codeBg), style = body.copy(fontStyle = FontStyle.Italic, color = NovaColors.TextSecondary), modifier = Modifier.padding(start = 12.dp))
        }
        is Block.Math -> Text(
            block.expression,
            style = body.copy(fontFamily = FontFamily.Monospace),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(NovaColors.Glass).padding(12.dp),
        )
        Block.Divider -> HorizontalDivider(color = NovaColors.Stroke)
    }
}
