package chat.schildi.revenge.model.conversation

import io.element.android.libraries.matrix.api.timeline.MatrixTimelineItem
import io.element.android.libraries.matrix.api.timeline.item.event.PollContent
import io.element.android.libraries.matrix.api.timeline.item.virtual.VirtualTimelineItem
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toPersistentList

// Prepared alongside parsing on Dispatchers.Default. Keep the same event keys for scroll restoration.
internal class TimelinePresentation(val chronological: ImmutableList<ScTimelineItem>) {
    val rendered = chronological.asReversed().toPersistentList()
    val rows: ImmutableList<Row>

    class Row(
        val key: Any,
        val type: Any,
        val olderEvent: MatrixTimelineItem.Event?,
        val needsMembers: Boolean,
    )

    init {
        var older: MatrixTimelineItem.Event? = null
        rows = chronological.mapIndexed { index, entry ->
            val fallback = chronological.lastIndex - index
            when (val item = entry.item) {
                is MatrixTimelineItem.Event -> Row(
                    item.eventId ?: item.transactionId ?: fallback,
                    item.event.content.javaClass,
                    older,
                    item.event.receipts.isNotEmpty() || item.event.reactions.isNotEmpty() || item.event.content is PollContent,
                ).also { older = item }
                is MatrixTimelineItem.Virtual -> Row(
                    item.uniqueId, item.virtual.javaClass, older, item.virtual == VirtualTimelineItem.TypingNotification,
                )
                MatrixTimelineItem.Other -> Row(fallback, item.javaClass, older, false)
            }
        }.asReversed().toPersistentList()
    }
}
