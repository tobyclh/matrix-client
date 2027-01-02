package chat.schildi.revenge.model

import chat.schildi.matrixsdk.ImagePackImageSource
import chat.schildi.matrixsdk.ImagePackWithSource
import chat.schildi.revenge.actions.UserIdSuggestionsProvider
import chat.schildi.revenge.compose.util.EmojiUtil.containsOnlyEmojis
import chat.schildi.revenge.compose.util.EmojiUtil.findSingleEmoji
import io.element.android.libraries.matrix.api.room.RoomMembershipState
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import org.kodein.emoji.Emoji
import org.kodein.emoji.smileys_emotion.allSmileysEmotion
import org.kodein.emoji.people_body.allPeopleBody
import org.kodein.emoji.animals_nature.allAnimalsNature
import org.kodein.emoji.food_drink.allFoodDrink
import org.kodein.emoji.travel_places.allTravelPlaces
import org.kodein.emoji.activities.allActivities
import org.kodein.emoji.objects.allObjects
import org.kodein.emoji.symbols.allSymbols
import org.kodein.emoji.flags.allFlags
import org.matrix.rustcomponents.sdk.RecentEmoji

private val unicodeSections by lazy {
    listOf(
        "Smileys" to Emoji.allSmileysEmotion(),
        "People" to Emoji.allPeopleBody(),
        "Nature" to Emoji.allAnimalsNature(),
        "Food" to Emoji.allFoodDrink(),
        "Travel" to Emoji.allTravelPlaces(),
        "Activities" to Emoji.allActivities(),
        "Objects" to Emoji.allObjects(),
        "Symbols" to Emoji.allSymbols(),
        "Flags" to Emoji.allFlags(),
    ).map { (name, emojis) ->
        name to emojis.map { emoji ->
            val (value, description) = emoji.details
            ComposerEmojiSuggestion(value, emoji.details.reactionAliases() + extraEmojiAliases[value.replace("\uFE0F", "")].orEmpty(), description)
        }
    }
}

private val emojiCatalog by lazy { unicodeSections.flatMap { it.second } }

internal fun emojiSections(packs: List<ImagePackWithSource>): List<EmojiSection> {
    val custom = packs.packEmojis().groupBy { it.source?.info?.displayName ?: "Custom" }
    return custom.map { EmojiSection(it.key, it.value) } + unicodeSections.map { EmojiSection(it.first, it.second) }
}

internal val suggestedEmojis = listOf(
    "\uD83D\uDC4D", "\uD83D\uDC4E", "❤️", "👏", "😂", "🎉"
)

internal fun String.reactionEmojiForShortcode(): String? = when (trim().removeSurrounding(":")) {
    "+1" -> "👍"
    "-1" -> "👎"
    else -> null
}

private fun Emoji.Details.reactionAliases(): List<String> = when (string) {
    "👍" -> aliases - "-1" + "+1"
    "👎" -> aliases + "-1"
    else -> aliases
}

internal class ComposerSuggestionsProvider(
    queryFlow: Flow<ComposerState>,
    userIdSuggestionsProvider: UserIdSuggestionsProvider,
    canPingRoomFlow: Flow<Boolean>,
    imagePackFlow: Flow<List<ImagePackWithSource>?>,
    recentEmojiFlow: Flow<List<RecentEmoji>>,
    threadFlow: Flow<BotDirectory?> = kotlinx.coroutines.flow.flowOf(null),
) {
    private val rawSuggestions = combine(
        combine(queryFlow, threadFlow) { query, threads -> query to threads },
        userIdSuggestionsProvider.userIdInRoomSuggestions,
        canPingRoomFlow,
        imagePackFlow,
        recentEmojiFlow,
    ) { (query, threads), userIds, canPingRoom, imagePacks, recentEmojis ->
        if (query !is DraftValue) {
            return@combine ComposerSuggestionsState()
        }
        val completion = query.getCurrentCompletionEntity()
            ?: return@combine ComposerSuggestionsState()
        val currentCompletionEntity = completion.text
        when {
            threads != null && query.type == DraftType.TEXT && currentCompletionEntity.startsWith("/") ->
                ComposerSuggestionsState((if (threads.herdr) herdrCommands(currentCompletionEntity, completion.start) else shizukoCommands(currentCompletionEntity, completion.start)).toImmutableList())
            currentCompletionEntity.startsWith("@") && query.allowsMention -> {
                val search = currentCompletionEntity.substring(1)
                // Mentions
                val userSuggestions = userIds
                    .filter {
                        if (it.membership != RoomMembershipState.JOIN) return@filter false
                        it.userId.value.contains(search, ignoreCase = true) ||
                                // Allow @displayName as well
                                it.displayName?.contains(search, ignoreCase = true) == true
                    }
                    .map { ComposerUserMentionSuggestion(it.userId, it.displayName) }
                val roomSuggestions = if (canPingRoom &&
                    ComposerRoomMentionSuggestion.value.startsWith(currentCompletionEntity)
                ) {
                    listOf(ComposerRoomMentionSuggestion)
                } else {
                    emptyList()
                }
                ComposerSuggestionsState(
                    suggestions = ((if (threads != null && query.type == DraftType.TEXT)
                        (if (threads.herdr) herdrThreads(currentCompletionEntity, query.textContent.text.substring(0, completion.start), threads.rows) else shizukoThreads(currentCompletionEntity, threads.rows)) else emptyList()) +
                        userSuggestions + roomSuggestions).toImmutableList(),
                )
            }
            currentCompletionEntity.startsWith(":") && query.allowsCustomEmote ||
                query.type == DraftType.STICKER ||
                query.type == DraftType.REACTION -> {
                val shortcodePrefix = currentCompletionEntity.removePrefix(":").removeSuffix(":")

                // Recent emojis
                if (query.allowsCustomEmote && shortcodePrefix.isBlank()) {
                    val recentSuggestions = recentEmojis.mapNotNull { (emoji, _) ->
                        recentEmojiSuggestion(emoji)
                    }.distinctBy { it.value }
                    val suggestions = if (recentSuggestions.size < suggestedEmojis.size) {
                        val builtInSuggestions = suggestedEmojis.mapNotNull(::recentEmojiSuggestion)
                        (recentSuggestions + builtInSuggestions).distinctBy { it.value }
                    } else {
                        recentSuggestions
                    }
                    return@combine ComposerSuggestionsState(suggestions.toImmutableList())
                }

                val term = shortcodePrefix.emojiTerm()
                val custom = imagePacks.orEmpty().asSequence().flatMap { (pack, source) ->
                    if (query.allowsCustomEmote && pack.supportsCustomEmoji ||
                        query.type == DraftType.STICKER && pack.supportsSticker) {
                        val origin = ImagePackImageSource(source, pack.pack)
                        pack.images.asSequence().filter { (code, image) ->
                            code.emojiTerm().contains(term) || image.body?.emojiTerm()?.contains(term) == true
                        }.map { (code, image) ->
                            ComposerCustomEmoteSuggestion(origin, code, image)
                        }
                    } else emptySequence()
                }
                val standard = if (query.allowsCustomEmote) emojiCatalog.asSequence() else emptySequence()
                val suggestionsSorted = searchEmoji(standard + custom, shortcodePrefix,
                    recentEmojis.associate { it.emoji to it.count })
                ComposerSuggestionsState(suggestionsSorted.toImmutableList())
            }
            else -> ComposerSuggestionsState()
        }
    }.flowOn(Dispatchers.Default)

    val currentSelection = MutableStateFlow<ComposerSuggestion?>(null)

    val suggestionsState = combine(
        rawSuggestions,
        currentSelection,
    ) { state, selection ->
        state.copy(
            // Ensure this selection is still relevant by looking up again, clearing if no longer applicable
            selectedSuggestion = selection?.let { selected ->
                state.suggestions.firstOrNull { it.renderKey == selected.renderKey }.also {
                    if (it == null) {
                        currentSelection.compareAndSet(selection, null)
                    }
                }
            }
        )
    }.flowOn(Dispatchers.Default)
}

data class CompletionEntity(
    val start: Int,
    val end: Int,
    val text: String,
) {
    val range: IntRange
        get() = IntRange(start, end-1)
}

fun DraftValue.getCurrentCompletionEntity(): CompletionEntity? {
    // Don't suggest completions if we're in a draft span already
    if (textContent.entities.any { it.end == textSelection.start || it.textRange.intersects(textSelection) }) {
        return null
    }
    if (type == DraftType.REACTION && textContent.text.isBlank()) {
        return CompletionEntity(0, textContent.text.length, "")
    }
    val cursor = textSelection.max
    if (cursor <= 0) return null
    val textBeforeCursor = textContent.text.substring(0, cursor)
    if (textBeforeCursor.isBlank()) {
        return null
    }
    val startIndex = if (textSelection.min != cursor) {
        textSelection.min
    } else {
        val lastWhitespace = textBeforeCursor.indexOfLast { it.isWhitespace() }
        lastWhitespace + 1
    }
    val completionText = textContent.text.substring(startIndex, cursor)
    if (completionText.isBlank()) {
        return null
    }
    return CompletionEntity(startIndex, cursor, completionText)
}

internal fun recentEmojiSuggestion(value: String): ComposerEmojiSuggestion? {
    val details = value.findSingleEmoji()?.details
    if (details == null && (value.isBlank() || !value.containsOnlyEmojis())) return null

    val description = details?.description ?: value.takeIf { it.codePointCount(0, it.length) == 1 }
        ?.let { Character.getName(it.codePointAt(0)) }
        ?.lowercase()
        ?.replaceFirstChar { it.titlecase() }
    return ComposerEmojiSuggestion(value, details?.reactionAliases().orEmpty(), description)
}
