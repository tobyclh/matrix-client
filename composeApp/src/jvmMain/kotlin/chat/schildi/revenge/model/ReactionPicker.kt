package chat.schildi.revenge.model

import chat.schildi.matrixsdk.ImagePackImageSource
import chat.schildi.matrixsdk.ImagePackImageWithRawInfo
import java.util.Base64
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import chat.schildi.matrixsdk.ImagePackWithSource
import chat.schildi.revenge.preferences.QUICK_REACTION_COUNT

internal val ComposerSuggestion.reactionKey: String
    get() = if (this is ComposerCustomEmoteSuggestion) image.url else value

internal fun String.isCustomReaction() =
    startsWith("mxc://") && !any(Char::isWhitespace) && substringAfter("mxc://").let {
        it.substringBefore('/').isNotBlank() && it.substringAfter('/', "").isNotBlank()
    }

internal fun List<ImagePackWithSource>.packEmojis(wanted: Set<String>? = null) = sequence {
    for ((pack, source) in this@packEmojis) {
        if (!pack.supportsCustomEmoji) continue
        val origin = ImagePackImageSource(source, pack.pack)
        for ((code, image) in pack.images) {
            if (wanted != null && image.url !in wanted) continue
            if (image.url.isCustomReaction()) yield(ComposerCustomEmoteSuggestion(origin, code, image))
        }
    }
}

@Serializable
internal data class RecentReaction(val key: String, val scope: String? = null, val shortcode: String? = null)

// The preference reader strips surrounding quotes without unescaping TOML strings.
internal fun encodeReactions(items: List<RecentReaction>): String =
    "v1:" + Base64.getUrlEncoder().withoutPadding().encodeToString(Json.encodeToString(items).toByteArray())

internal fun decodeReactions(value: String?): List<RecentReaction> = when {
    value.isNullOrBlank() -> emptyList()
    !value.startsWith("v1:") -> value.split(' ').map { RecentReaction(it) }
    else -> try {
        Json.decodeFromString<List<RecentReaction>>(Base64.getUrlDecoder().decode(value.drop(3)).decodeToString())
    } catch (_: IllegalArgumentException) {
        emptyList()
    }
}

internal fun bridgeEmoji(key: String, code: String?) = ComposerCustomEmoteSuggestion(
    source = null,
    shortcode = code?.trim(':')?.takeIf { it.isNotBlank() } ?: "custom",
    image = ImagePackImageWithRawInfo(key),
)

// Resolve only the bounded history. Pack entries follow pack availability.
// Images seen only on bridged messages stay within the originating workspace.
internal fun quickReactions(
    history: List<RecentReaction>,
    usage: List<String>,
    packs: List<ImagePackWithSource>,
    scope: String? = null,
): List<ComposerSuggestion> {
    val wanted = history.map { it.key }.filterTo(mutableSetOf()) { it.isCustomReaction() }
    val custom = if (wanted.isEmpty()) emptyMap() else packs.packEmojis(wanted).associateBy { it.image.url }
    val recent = history.asSequence().mapNotNull {
        when {
            it.key !in wanted -> recentEmojiSuggestion(it.key)
            it.key in custom -> custom[it.key]
            scope != null && scope == it.scope -> bridgeEmoji(it.key, it.shortcode)
            else -> null
        }
    }
    val fallback = (usage.asSequence() + suggestedEmojis.asSequence()).mapNotNull(::recentEmojiSuggestion)
    return (recent + fallback).distinctBy { it.reactionKey }.take(QUICK_REACTION_COUNT).toList()
}

internal data class EmojiSection(val title: String, val items: List<ComposerSuggestion>)

internal fun filterEmojis(
    catalog: List<EmojiSection>,
    recent: List<ComposerSuggestion>,
    query: String,
    category: String?,
): List<EmojiSection> {
    val term = query.trim().removeSurrounding(":")
    val groups = if (category == null) catalog else catalog.filter { it.title == category }
    if (term.isEmpty()) {
        return if (category == null && recent.isNotEmpty()) listOf(EmojiSection("Recent", recent)) + groups else groups
    }
    val usage = recent.mapIndexed { i, item -> item.reactionKey to (recent.size - i).toULong() }.toMap()
    val matches = searchEmoji(groups.asSequence().flatMap { it.items }, term, usage)
    return if (matches.isEmpty()) emptyList() else listOf(EmojiSection("Results", matches))
}

private val separators = Regex("[ _-]+")
internal fun String.emojiTerm(): String {
    val token = trim().trim(':').lowercase().replace("\uFE0F", "")
    return if (token == "-1") token else token.replace(separators, " ")
}

internal fun searchEmoji(
    items: Sequence<ComposerSuggestion>,
    query: String,
    usage: Map<String, ULong> = emptyMap(),
): List<ComposerSuggestion> {
    val term = query.emojiTerm()
    return items.mapNotNull { item ->
        val names = when (item) {
            is ComposerEmojiSuggestion -> item.searchTerms
            is ComposerCustomEmoteSuggestion -> item.searchTerms
            else -> return@mapNotNull null
        }
        val rank = names.minOf { name ->
            when {
                name == term -> 0
                name.startsWith(term) -> 1
                name.contains(" $term") -> 2
                name.contains(term) -> 3
                else -> 4
            }
        }
        if (rank == 4) null else rank to item
    }.sortedWith(compareBy<Pair<Int, ComposerSuggestion>> { it.first }
        .thenByDescending { usage[it.second.reactionKey] ?: 0uL })
        .map { it.second }.toList()
}
