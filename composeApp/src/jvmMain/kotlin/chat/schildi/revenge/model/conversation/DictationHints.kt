package chat.schildi.revenge.model.conversation

import chat.schildi.revenge.model.DraftType
import chat.schildi.revenge.model.DraftValue
import chat.schildi.revenge.model.RevengeRoomListDataSource
import chat.schildi.revenge.model.ScopedRoomKey
import chat.schildi.revenge.model.spaces.RevengeSpaceListDataSource
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.timeline.MatrixTimelineItem
import io.element.android.libraries.matrix.api.timeline.item.EventThreadInfo
import io.element.android.libraries.matrix.api.timeline.item.event.*

internal class DictationLine(val body: String, val own: Boolean, val name: String?)
internal class DictationHints(val terms: List<String>, val phrases: List<String>)

private val words = Regex("""[\p{L}][\p{L}\p{N}_+#'-]{1,31}""")
private val skip = """about again also and are back been but can come could did does doing don don't for from get
    going good got had has have here hey how i'm into just know like love make more need now okay one our out please
    really see she should some still than that the their them then there they think this time too want was well were
    what when where which why will with would yeah yes you your""".split(Regex("\\s+")).toSet()
private val unsafe = Regex("""(?i)https?://|www\.|[/@<>=`{}|\\]|\d{4}|\b(?:password|passcode|secret|token|otp|bearer)\b|\S{33}""")
private fun clean(text: String?): String? = text?.takeIf {
    it.length in 2..512 && !unsafe.containsMatchIn(it) && '\n' !in it
}?.filter { it.isLetterOrDigit() || it in " .,+#_’'!?-()" }?.trim()?.takeIf { it.any(Char::isLetter) }

private fun candidates(text: String?) = words.findAll(text.orEmpty()).map { it.value }
    .filter { it.lowercase() !in skip && it.length >= 3 }.distinctBy { it.lowercase() }

// Newest first. Count distinct sent messages, so a single repeated string cannot become a habit.
internal fun rankDictation(lines: List<DictationLine>, reply: DictationLine?, room: String?, space: String?): DictationHints {
    val usable = lines.mapNotNull { line -> clean(line.body)?.let { DictationLine(it, line.own, line.name) } }
    val own = usable.filter { it.own }.flatMap { candidates(it.body) }
    val frequent = own.groupingBy { it.lowercase() }.eachCount().filterValues { it >= 2 }
        .entries.sortedByDescending { it.value }.take(3).map { entry -> own.first { it.equals(entry.key, true) } }
    val recent = listOfNotNull(reply?.let { clean(it.body)?.let { body -> DictationLine(body, it.own, it.name) } }) +
        usable.take(3)
    val terms = buildList {
        addAll(frequent.take(1))
        val names = recent.filterNot { it.own }.flatMap { candidates(clean(it.name)) }
        addAll(names.take(2))
        for (line in recent) {
            addAll(candidates(line.body).filter { word ->
                word.any(Char::isUpperCase) && (!line.body.startsWith(word) || word.drop(1).any(Char::isUpperCase))
            }.take(2))
        }
        addAll(frequent)
        addAll(candidates(clean(room)).take(2))
        addAll(candidates(clean(space)).take(2))
    }.distinctBy { it.lowercase() }.take(8)
    return DictationHints(terms, recent.map { it.body.take(160).let { part ->
        if (part.length < it.body.length) part.substringBeforeLast(' ', "") else part
    } }.filter(String::isNotBlank).distinct().take(3))
}

private fun MessageContent.plainLine(own: Boolean, profile: ProfileDetails): DictationLine? {
    val text = type as? TextLikeMessageType ?: return null
    if (text is NoticeMessageType) return null
    val html = text.formatted?.body
    if (html != null && (html.length > 2048 || listOf("data-mx-spoiler", "<details", "<code", "<pre").any {
            html.contains(it, ignoreCase = true)
        })) return null
    return DictationLine(text.body, own, perMessageProfile?.displayName ?: (profile as? ProfileDetails.Ready)?.displayName)
}

// No history requests or persistent second dictionary. Read only this composer's loaded timeline.
internal fun ConversationViewModel.dictationHints(): DictationHints? {
    val room = roomInfo.value ?: return null
    if (room.id != roomId || room.currentUserMembership != CurrentUserMembership.JOINED) return null
    val draft = composerState.value as? DraftValue ?: return null
    if (draft.type !in listOf(DraftType.TEXT, DraftType.EDIT, DraftType.EMOTE)) return null
    val thread = threadId.value
    val replyId = draft.inReplyTo?.eventId
    var reply: DictationLine? = null
    val lines = buildList {
        for (item in activeTimelineState.value?.items.orEmpty().asReversed().take(160)) {
            val event = (item as? MatrixTimelineItem.Event)?.event ?: continue
            val root = (event.threadInfo() as? EventThreadInfo.ThreadResponse)?.threadRootId
            if (root != thread && (thread == null || event.eventId?.value != thread.value)) continue
            if (!event.isRemote || event.forwarder != null || event.redactionSendState != null ||
                event.editSendState != null || event.eventId == null) continue
            val message = event.content as? MessageContent ?: continue
            if (!runCatching { event.messageShieldProvider(false) == null }.getOrDefault(false)) continue
            val line = message.plainLine(event.isOwn, event.senderProfile) ?: continue
            if (event.eventId == replyId) reply = line
            add(line)
        }
    }
    val space = if (room.isDirect || room.isDm) null else {
        val parents = RevengeSpaceListDataSource.parentsByChild.replayCache.lastOrNull()
        parents?.get(ScopedRoomKey(sessionId, roomId))?.singleOrNull()?.let {
            RevengeRoomListDataSource.cachedRoom(sessionId, it)?.summary?.info
        }?.takeIf { it.isSpace && it.currentUserMembership == CurrentUserMembership.JOINED }?.name
    }
    return rankDictation(lines, reply, room.name, space).takeIf { thread == threadId.value }
}
