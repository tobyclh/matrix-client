package chat.schildi.revenge.compose.destination.conversation

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import chat.schildi.revenge.DateTimeFormat
import chat.schildi.revenge.Dimens
import chat.schildi.revenge.compose.destination.conversation.event.message.MessageLayout
import chat.schildi.revenge.compose.destination.conversation.event.message.TextLikeMessage
import chat.schildi.revenge.compose.destination.conversation.event.message.TimestampOverlayContent
import chat.schildi.revenge.compose.destination.conversation.event.reaction.ReactionChip
import chat.schildi.revenge.compose.destination.conversation.event.sender.SenderAvatar
import chat.schildi.revenge.compose.destination.conversation.event.sender.SenderName
import chat.schildi.revenge.model.conversation.PreparedRow
import chat.schildi.revenge.model.conversation.SnapshotRow
import chat.schildi.theme.LocalMessageStyle
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.timeline.item.event.PerMessageProfile
import io.element.android.libraries.matrix.api.timeline.item.event.ProfileDetails

@Composable
internal fun SnapshotMessage(prepared: PreparedRow, older: SnapshotRow?, modifier: Modifier) {
    val row = prepared.row
    val same = older?.sender == row.sender && older.profileId == row.profileId && older.profileName == row.profileName
    val profile = ProfileDetails.Ready(row.name, row.ambiguous, row.avatar, null)
    val custom = row.profileId?.let { PerMessageProfile(it, row.profileName, row.profileAvatar, null, false) }
    val user = UserId(row.sender)
    val style = LocalMessageStyle.current
    Column(
        modifier.fillMaxWidth().padding(horizontal = Dimens.Conversation.messageEdgePadding).padding(
            top = if (same) Dimens.Conversation.messageSameSenderPadding else Dimens.Conversation.messageOtherSenderPadding,
        ).clearAndSetSemantics { }.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
            }
        }
    ) {
        MessageLayout(
            isOwn = row.own,
            senderAvatar = { if (!same) SenderAvatar(profile, user, custom, style.avatarSize, interactive = false) },
            senderName = { if (!same) SenderName(user, profile, custom) },
        ) {
            TextLikeMessage(
                prepared.text, row.own,
                TimestampOverlayContent(DateTimeFormat.formatTime(DateTimeFormat.timestampToDateTime(row.time)), row.edited, false, null, null),
                inReplyTo = null, threadInfo = null, outlined = row.emote,
                modifier = if (row.notice) Modifier.alpha(0.7f) else Modifier,
            )
        }
        if (row.reactions.isNotEmpty()) {
            val alignment = if (row.own) Alignment.End else Alignment.Start
            FlowRow(
                Modifier.align(alignment).padding(
                    top = Dimens.Conversation.reactionPaddingVertical,
                    start = if (row.own) style.otherSideMarginOutgoing else style.avatarReservation,
                    end = if (row.own) 0.dp else style.otherSideMargin,
                ),
                horizontalArrangement = Arrangement.spacedBy(Dimens.Conversation.reactionPaddingHorizontal, alignment),
                verticalArrangement = Arrangement.spacedBy(Dimens.Conversation.reactionPaddingVertical),
            ) {
                row.reactions.forEach { ReactionChip(it.key, it.code, it.count, it.own) }
            }
        }
    }
}
