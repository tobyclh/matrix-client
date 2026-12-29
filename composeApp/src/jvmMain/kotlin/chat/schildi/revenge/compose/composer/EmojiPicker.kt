package chat.schildi.revenge.compose.composer

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import chat.schildi.revenge.compose.destination.conversation.event.message.InlineImage
import chat.schildi.revenge.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun EmojiGlyph(item: ComposerSuggestion) {
    val image = item.previewImage
    if (image == null) {
        Text(item.value, style = MaterialTheme.typography.headlineSmall, fontFamily = FontFamily.Default)
    } else {
        InlineImage(image, MaterialTheme.typography.headlineSmall, MaterialTheme.colorScheme.onSurface, Modifier.size(26.dp))
    }
}

@Composable
internal fun EmojiPicker(
    model: ComposerViewModel,
    title: String,
    dismiss: () -> Unit,
    pick: (ComposerSuggestion) -> Unit,
) {
    val recent by model.quickReactionEmojis.collectAsState()
    val packs by model.imagePacks.collectAsState()
    val catalog by produceState<List<EmojiSection>>(emptyList(), packs) {
        value = withContext(Dispatchers.Default) {
            val groups = emojiSections(packs.orEmpty())
            val known = groups.flatMap { it.items }.filterIsInstance<ComposerCustomEmoteSuggestion>()
                .mapTo(mutableSetOf()) { it.reactionKey }
            val local = model.timelineEmoji().filter { it.reactionKey !in known }
            if (local.isEmpty()) groups else listOf(EmojiSection("In this chat", local)) + groups
        }
    }
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf<String?>(null) }
    val sections by produceState<List<EmojiSection>>(emptyList(), catalog, query, category, recent) {
        value = withContext(Dispatchers.Default) {
            filterEmojis(catalog, recent, query, category)
        }
    }
    Dialog(onDismissRequest = dismiss) {
        Surface(shape = MaterialTheme.shapes.extraLarge, tonalElevation = 4.dp) {
            Column(Modifier.widthIn(max = 440.dp).heightIn(max = 500.dp).padding(16.dp)) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    IconButton(onClick = dismiss) { Icon(Icons.Default.Close, "Close") }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search emoji") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (name in listOf(null) + catalog.map { it.title }.distinct()) {
                        FilterChip(
                            selected = name == category,
                            onClick = { category = name },
                            label = { Text(name ?: "All") },
                        )
                    }
                }
                if (sections.isEmpty()) {
                    if (catalog.isEmpty()) LinearProgressIndicator() else Text("No emoji found")
                }
                key(query, category) {
                    LazyVerticalGrid(GridCells.Adaptive(48.dp), Modifier.weight(1f)) {
                        for (section in sections) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Text(section.title, Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.labelLarge)
                            }
                            items(section.items) { item ->
                                IconButton(onClick = { pick(item) }) {
                                    EmojiGlyph(item)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
