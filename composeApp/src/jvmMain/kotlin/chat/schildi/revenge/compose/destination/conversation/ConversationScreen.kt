package chat.schildi.revenge.compose.destination.conversation

import chat.schildi.revenge.RoomOpenTrace
import chat.schildi.revenge.model.conversation.confirmedMainTimeline
import chat.schildi.revenge.traceRoomDraw
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.unit.dp
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import chat.schildi.revenge.compose.composer.EmojiPicker
import chat.schildi.revenge.model.reactionKey
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.viewmodel.compose.rememberViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import chat.schildi.lib.preferences.ScPrefs
import chat.schildi.resources.toStringHolder
import chat.schildi.revenge.Anim
import chat.schildi.revenge.model.conversation.ConversationViewModel
import chat.schildi.revenge.Destination
import chat.schildi.revenge.DestinationStateHolder
import chat.schildi.revenge.Dimens
import chat.schildi.revenge.LocalDestinationState
import chat.schildi.revenge.LocalMatrixBodyDrawStyle
import chat.schildi.revenge.LocalMatrixBodyFormatter
import chat.schildi.revenge.NavigationPreference
import chat.schildi.revenge.UiState
import chat.schildi.revenge.actions.AppMessage
import chat.schildi.revenge.actions.FocusRole
import chat.schildi.revenge.actions.LocalKeyboardActionHandler
import chat.schildi.revenge.actions.LocalKeyboardActionProvider
import chat.schildi.revenge.actions.LocalListActionProvider
import chat.schildi.revenge.actions.LocalRoomContextSuggestionsProvider
import chat.schildi.revenge.actions.LocalUserIdSuggestionsProvider
import chat.schildi.revenge.actions.currentActionContext
import chat.schildi.revenge.actions.hierarchicalKeyboardActionProvider
import chat.schildi.revenge.actions.rememberListActions
import chat.schildi.revenge.compose.composer.ComposerRow
import chat.schildi.revenge.compose.destination.SplashScreenContent
import chat.schildi.revenge.compose.destination.conversation.event.EventHighlight
import chat.schildi.revenge.compose.destination.conversation.event.message.LocalUrlPreviewStateProvider
import chat.schildi.revenge.compose.destination.conversation.virtual.PagingIndicator
import chat.schildi.revenge.compose.destination.split.requireSinglePaneLayout
import chat.schildi.revenge.compose.focus.FocusContainer
import chat.schildi.revenge.compose.focus.shouldAutoRequestFocus
import chat.schildi.revenge.compose.search.LocalSearchProvider
import chat.schildi.revenge.config.keybindings.Action
import chat.schildi.revenge.config.keybindings.DestinationEnum
import chat.schildi.revenge.matrixBodyDrawStyle
import chat.schildi.revenge.matrixBodyFormatter
import chat.schildi.revenge.model.CheckpointLoadState
import chat.schildi.revenge.model.LoadCheckPoint
import chat.schildi.revenge.model.LocalMediaPolicy
import chat.schildi.revenge.model.conversation.EventJumpTarget
import chat.schildi.revenge.model.conversation.LocalEventActionViewModel
import chat.schildi.revenge.preferences.value
import chat.schildi.revenge.publishTitle
import chat.schildi.revenge.viewModelKey
import chat.schildi.theme.LocalMessageStyle
import co.touchlab.kermit.Logger
import io.element.android.libraries.matrix.api.room.CreateTimelineParams
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.timeline.MatrixTimelineItem
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.matrix.api.timeline.item.event.EventOrTransactionId
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.stringResource
import shire.res.generated.resources.Res
import shire.res.generated.resources.action_jump_to_bottom
import shire.res.generated.resources.action_jump_to_unread
import shire.res.generated.resources.pin_unavailable
import kotlin.math.absoluteValue
import kotlin.math.sign

@Composable
fun ConversationScreen(
    destination: Destination.Conversation,
    modifier: Modifier = Modifier,
    contentModifier: Modifier = Modifier,
) {
    val destinationState = LocalDestinationState.current
    val contentDestination = if (destination.openAtUnreadThread && destination.timelineParams == null && destinationState != null) {
        val useDetailsPane = ScPrefs.PREFER_CONVERSATION_DETAILS_SPLIT.value() &&
            ScPrefs.ALLOW_THREADS_IN_DETAILS_PANE.value()
        val client = UiState.currentClientFor(destination.sessionId)
        val lookup = remember(destination, client) { destination.unreadThreadLookup?.forClient(client) }
        val conversation = remember(destination) { destination.copy(openAtUnreadThread = false) }
        LaunchedEffect(destination, useDetailsPane, client) {
            val threadId = (lookup?.await() ?: client?.latestUnreadThread(destination.roomId))
                ?.onFailure { Logger.w(it) { "Failed to find unread thread in ${destination.roomId}" } }
                ?.getOrNull()
            val state = destinationState.state.value
            if (state.destination != destination) return@LaunchedEffect
            val resolved = if (threadId == null) {
                conversation
            } else {
                val thread = conversation.copy(timelineParams = CreateTimelineParams.Threaded(threadId))
                if (useDetailsPane) {
                    Destination.ConversationDetailsMultiPane(
                        conversation = DestinationStateHolder.forInitialDestination(conversation),
                        details = DestinationStateHolder.forInitialDestination(thread),
                    )
                } else {
                    thread
                }
            }
            destinationState.replaceWith(state.copy(destination = resolved, titleOverride = null))
        }
        if (lookup?.confirmedMainTimeline() != true) {
            SplashScreenContent(modifier.then(contentModifier))
            return
        }
        conversation
    } else destination

    // Keep the same composition and model when the holder clears openAtUnreadThread.
    ConversationContent(contentDestination, modifier, contentModifier)
}

@Composable
private fun ConversationContent(
    destination: Destination.Conversation,
    modifier: Modifier,
    contentModifier: Modifier,
) {
    val destinationState = LocalDestinationState.current
    if (!destination.preferDetailsPane && requireSinglePaneLayout(DestinationEnum.ConversationDetailsSplit, ScPrefs.PREFER_CONVERSATION_DETAILS_SPLIT) { conversation ->
            Destination.ConversationDetailsMultiPane(
                conversation = conversation,
            )
        }) {
        return
    }

    val keyHandler = LocalKeyboardActionHandler.current
    val conversationKey = viewModelKey(destination)
    val openTrace = RoomOpenTrace.current(destination.sessionId, destination.roomId)
    // The window outlives a popped chat. Release its collectors and SDK lease with this destination.
    val conversationOwner = key(conversationKey) { rememberViewModelStoreOwner() }
    val viewModel: ConversationViewModel = viewModel(
        viewModelStoreOwner = conversationOwner,
        key = conversationKey,
        factory = ConversationViewModel.factory(
            destination.sessionId,
            destination.roomId,
            destination.timelineParams,
            destination.alias,
            destination.joinServerNames,
            destination.preferOpenAtUnread,
        )
    )

    publishTitle(viewModel)

    viewModel.reactionTarget.collectAsState().value?.let { target ->
        EmojiPicker(viewModel, "React", dismiss = { viewModel.reactionTarget.value = null }) {
            if (viewModel.reactionTarget.compareAndSet(target, null)) {
                viewModel.toggleReaction(target, it.reactionKey)
            }
        }
    }

    var lastThreadJump by rememberSaveable(conversationKey) { mutableStateOf<String?>(null) }

    val holderId = destinationState?.state?.collectAsState()?.value?.holderId
    DisposableEffect(keyHandler, holderId, viewModel) {
        if (holderId != null) keyHandler.activeConversationModels[holderId] = viewModel
        onDispose {
            if (holderId != null) keyHandler.activeConversationModels.remove(holderId, viewModel)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.onUiDispose()
        }
    }

    BoxWithConstraints(
        modifier.fillMaxSize().let {
            if (viewModel.modeSupportsComposer) {
                it.safeDrawingPadding()
            } else {
                it.windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                )
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        val contentHeight = maxHeight
        val density = LocalDensity.current

        val presentation = viewModel.presentation.collectAsState().value
        val ready = presentation != null
        val timelineItems = presentation?.chronological ?: persistentListOf()
        val debugLines = if (ScPrefs.SHOW_DEV_INFOS.value()) {
            viewModel.debugLines.collectAsState().value
        } else {
            null
        }
        val forwardPaginationStatus = viewModel.forwardPaginationStatus.collectAsState(null).value
        val backwardPaginationStatus = viewModel.backwardPaginationStatus.collectAsState(null).value
        val showBackwardPagingIndicator = backwardPaginationStatus?.hasMoreToLoad == true
        val showForwardPagingIndicator = forwardPaginationStatus?.hasMoreToLoad == true
        val timestampSettings = viewModel.timestampSettings.collectAsState().value

        val roomInfo = viewModel.roomInfo.collectAsState().value
        val activeTimelineState = if (ready) viewModel.activeTimelineState.collectAsState().value else null
        val isLive = activeTimelineState?.isLive != false

        // From room links we may not know if it's a space or other special type of room pre-join,
        // so allow re-navigating once we know
        if (destination.allowRoomTypeBasedReNavigation && roomInfo != null) {
            val destinationStateHolder = LocalDestinationState.current
            val isSpace = roomInfo.isSpace
            LaunchedEffect(isSpace, roomInfo.currentUserMembership) {
                if (isSpace && roomInfo.currentUserMembership == CurrentUserMembership.JOINED) {
                    destinationStateHolder?.navigate(
                        Destination.SpaceDiscovery(destination.sessionId, destination.roomId),
                        NavigationPreference.REPLACE,
                    )
                    return@LaunchedEffect
                }
            }
        }

        var prepared: List<chat.schildi.revenge.model.conversation.PreparedRow>? = null
        val lines = if (!ready) {
            val roomPreview = viewModel.roomPreview.collectAsState().value
            // Successful checkpoints need no new layout until the live presentation arrives.
            val checkpoints = viewModel.loadState.collectAsState()
            val failures by remember(checkpoints) {
                derivedStateOf { checkpoints.value.filter { it.state == CheckpointLoadState.FAILED } }
            }
            val isRoomPreview = when {
                roomInfo != null -> roomInfo.currentUserMembership != CurrentUserMembership.JOINED
                roomPreview != null -> roomPreview.membership != CurrentUserMembership.JOINED
                failures.any { it.checkpoint is LoadCheckPoint.RoomPreview } -> true
                else -> false
            }
            if (isRoomPreview) {
                RoomPreviewScreen(roomInfo, roomPreview, viewModel, Modifier.fillMaxSize(), contentModifier)
                return@BoxWithConstraints
            }
            var expired by remember(viewModel) { mutableStateOf(false) }
            val canPreview = !expired && destination.threadJump == null &&
                failures.isEmpty()
            if (canPreview) {
                val revision = viewModel.snapshots?.changes?.collectAsState()?.value
                prepared = remember(viewModel, revision, roomInfo) { viewModel.preparedSnapshot() }
            }
            val cached = if (canPreview && prepared == null) viewModel.recentLines() else null
            if (cached == null && prepared == null) {
                SplashScreenContent(contentModifier, viewModel.loadState)
                return@BoxWithConstraints
            }
            LaunchedEffect(viewModel) {
                kotlinx.coroutines.delay(1000)
                expired = true
            }
            cached
        } else null

        val actionContext = currentActionContext()
        LaunchedEffect(viewModel, destination.threadJump) {
            val jump = destination.threadJump ?: return@LaunchedEffect
            if (jump.requestId == lastThreadJump || destination.timelineParams !is CreateTimelineParams.Threaded) return@LaunchedEffect
            if (!viewModel.jumpToPin(jump.replyId, jump.requestId)) {
                keyHandler.publishMessage(AppMessage(Res.string.pin_unavailable.toStringHolder(), isError = true))
            }
            lastThreadJump = jump.requestId
        }
        var isDragging by remember { mutableStateOf(false) }
        val dragAlpha = animateFloatAsState(if (isDragging) Dimens.Editable.IN_PROGRESS_ALPHA else 1f)
        val fileDragTarget = remember {
            object : DragAndDropTarget {
                override fun onEntered(event: DragAndDropEvent) {
                    Logger.withTag("DnD").d { "Entered $event" }
                    isDragging = true
                }
                override fun onExited(event: DragAndDropEvent) {
                    Logger.withTag("DnD").d { "Exited $event" }
                    isDragging = false
                }
                override fun onDrop(event: DragAndDropEvent): Boolean {
                    isDragging = false
                    val file = event.firstDroppedFile()
                    Logger.withTag("DnD").d { "Received drop $event, file ${file != null}" }
                    return if (file != null) {
                        viewModel.attachFile(actionContext, file)
                    } else {
                        false
                    }
                }
            }
        }

        // Reverse layout keeps the current viewport anchored while live messages arrive.
        val renderedItems = presentation?.rendered ?: persistentListOf()
        var scrolledToEvent by rememberSaveable(conversationKey) { mutableStateOf<String?>(null) }
        val targetEvent = viewModel.targetEvent.collectAsState().value
        val targetKey = targetEvent?.toString()
        // Resolve the initial position before the lazy list measures its first row (upstream a9b31b87).
        val targetIndex = remember(targetEvent, timelineItems, forwardPaginationStatus) {
            if (targetEvent == null) null else
            when(targetEvent) {
                is EventJumpTarget.Event -> timelineItems.indexOfFirst { item ->
                    (item.item as? MatrixTimelineItem.Event)?.eventId == targetEvent.eventId
                }.let {
                    if (it >= 0) {
                        // Reverse list not applied here yet
                        timelineItems.size - it - 1
                    } else {
                        null
                    }
                }
                is EventJumpTarget.Index -> targetEvent.index.takeIf {
                    forwardPaginationStatus?.hasMoreToLoad == false && it in 0..<timelineItems.size
                }
            }
        }
        val targetOffset = if (targetEvent is EventJumpTarget.Event) -density.run { contentHeight.roundToPx() } / 2 else 0
        val listState = rememberSaveable(
            conversationKey,
            saver = listSaver(
                save = { state ->
                    val index = state.firstVisibleItemIndex
                    val eventId = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.key as? EventId
                    listOf(index, state.firstVisibleItemScrollOffset, eventId?.value.orEmpty())
                },
                restore = { (index, offset, eventId) ->
                    val restoredIndex = renderedItems.indexOfFirst {
                        (it.item as? MatrixTimelineItem.Event)?.eventId?.value == eventId
                    }
                    LazyListState(restoredIndex.takeIf { it >= 0 } ?: index as Int, offset as Int)
                },
            ),
        ) { LazyListState(targetIndex ?: 0, if (targetIndex == null) 0 else targetOffset) }
        if (ready) LaunchedEffect(viewModel, listState) {
            snapshotFlow { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0 }
                .collect { viewModel.atLiveBottom = it }
        }
        if (ready) DisposableEffect(viewModel, listState) {
            onDispose {
                viewModel.savePreview(listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0)
            }
        }
        var pinAnchor by remember(targetEvent) { mutableStateOf<Int?>(null) }
        LaunchedEffect(targetEvent, listState) {
            if (targetEvent is EventJumpTarget.Event && targetEvent.fromPin) {
                snapshotFlow { listState.isScrollInProgress }.first { it }
                pinAnchor = null
            }
        }
        var allowPaginateAfterInitialLoad by remember(targetEvent) {
            Logger.withTag("ConversationScreen").w("Loading for $targetEvent ($scrolledToEvent)")
            mutableStateOf(
                targetEvent == null ||
                        targetKey == scrolledToEvent ||
                        (targetEvent as? EventJumpTarget.Index)?.index == 0
            )
        }
        SideEffect(targetEvent, timelineItems, forwardPaginationStatus) {
            if ((targetKey == scrolledToEvent && pinAnchor == null) || timelineItems.isEmpty()) {
                return@SideEffect
            }
            if (targetEvent == null) {
                // Ignore / keep last
                return@SideEffect
            }
            val index = targetIndex
            if (index == null) {
                Logger.withTag("ConversationScreen").w("Cannot find target event $targetEvent in ${timelineItems.size} items")
            } else if (index != pinAnchor && (targetKey != scrolledToEvent || !listState.isScrollInProgress)) {
                Logger.withTag("ConversationScreen").d("Targetting $index for $targetEvent")
                if (listState.firstVisibleItemIndex != index || listState.firstVisibleItemScrollOffset != targetOffset) {
                    listState.requestScrollToItem(index, scrollOffset = targetOffset)
                }
                if (targetEvent is EventJumpTarget.Event && targetEvent.fromPin) pinAnchor = index
                scrolledToEvent = targetKey
            }
            allowPaginateAfterInitialLoad = true
        }

        val timelineFitsScreen = remember { mutableStateOf(true) }
        val urlPreviewProvider = if (ready) viewModel.urlPreviewStateProvider.collectAsState().value else null
        if (ready) {
            LaunchedEffect(listState, timelineItems) {
                snapshotFlow {
                    listState.layoutInfo.visibleItemsInfo
                }.collect { visible ->
                    timelineFitsScreen.value = visible.size >= timelineItems.size
                }
            }

            TimelinePaginationEffect(
                listState = listState,
                timeline = activeTimelineState?.preferredTimeline,
                itemCount = timelineItems.size,
                enabled = allowPaginateAfterInitialLoad || timelineItems.isEmpty(),
                direction = Timeline.PaginationDirection.BACKWARDS,
                status = backwardPaginationStatus,
                paginate = viewModel::paginateBackward,
            )
            TimelinePaginationEffect(
                listState = listState,
                timeline = activeTimelineState?.preferredTimeline,
                itemCount = timelineItems.size,
                enabled = allowPaginateAfterInitialLoad || timelineItems.isEmpty(),
                direction = Timeline.PaginationDirection.FORWARDS,
                status = forwardPaginationStatus,
                paginate = viewModel::paginateForward,
            )

            // Prefetch url preview metadata a window ahead of the visible items so we can avoid some visual jumps
            if (urlPreviewProvider != null) {
                LaunchedEffect(listState, urlPreviewProvider, timelineItems) {
                    snapshotFlow {
                        listState.layoutInfo.visibleItemsInfo
                            .map { it.index }
                            .takeIf { it.isNotEmpty() }
                            ?.let { it.min() to it.max() }
                    }.collect { visibleRange ->
                        visibleRange?.let { (lo, hi) ->
                            viewModel.prefetchUrlPreviews(lo, hi)
                        }
                    }
                }
            }
        }

        val isReadMarkerVisible = remember { mutableStateOf(false) }
        val isBottomVisible = remember { mutableStateOf(true) }

        val messageStyle = LocalMessageStyle.current.let {
            if (roomInfo?.isDirect == true) {
                it.maybeHideIncomingSender(
                    maxWidth,
                    isUniqueSender = roomInfo.joinedMembersCount == 2L,
                )
            } else {
                it
            }
        }

        val listAction = rememberListActions(listState, isReverseList = true)
        FocusContainer(
            LocalThreadId provides viewModel.threadId.collectAsState().value,
            LocalSearchProvider provides viewModel,
            LocalEventActionViewModel provides viewModel,
            LocalKeyboardActionProvider provides
                    viewModel.actionProvider.hierarchicalKeyboardActionProvider(),
            LocalUrlPreviewStateProvider provides urlPreviewProvider,
            LocalUserIdSuggestionsProvider provides viewModel,
            LocalRoomContextSuggestionsProvider provides viewModel.roomContextSuggestionsProvider,
            LocalListActionProvider provides listAction,
            LocalMatrixBodyFormatter provides matrixBodyFormatter(),
            LocalMatrixBodyDrawStyle provides matrixBodyDrawStyle(),
            LocalMediaPolicy provides viewModel.mediaPolicy.collectAsState().value,
            LocalMessageStyle provides messageStyle,
            role = FocusRole.DESTINATION_ROOT_CONTAINER,
            modifier = Modifier.fillMaxSize(),
        ) {
            val roomMembersById = viewModel.roomMembersById.collectAsState()
            val highlightedJumpTargetEventId = (targetEvent as? EventJumpTarget.Event)?.let {
                if (it.highlight) {
                    it.eventId
                } else {
                    null
                }
            }
            val highlightedActionEventId = viewModel.highlightedActionEventId.collectAsState().value
            Column(contentModifier
                .fillMaxSize()
                .alpha(dragAlpha.value)
                .dragAndDropTarget(
                    shouldStartDragAndDrop = { event ->
                        ready && event.hasDroppedFiles()
                    },
                    target = fileDragTarget,
                ),
            ) {
                ConversationTopNavigation(
                    viewModel,
                    hasTimeline = ready,
                    compact = this@BoxWithConstraints.maxWidth < Dimens.compactActionBarThreshold,
                )
                if (ready && viewModel.modeSupportsComposer && LocalThreadId.current == null) {
                    PinnedMessageStrip(viewModel)
                }

                ConversationTopDebugHeader(viewModel, Modifier.fillMaxWidth())

                // Box for list + floating header overlay
                Box(
                    Modifier.fillMaxWidth().weight(1f),
                ) {
                    // Track whether we see bottom or latest read message for jump-to-message FABs
                    val fullyReadEvent = if (ready) viewModel.cachedFullyRead.collectAsState().value else null
                    if (ready) LaunchedEffect(listState, fullyReadEvent, renderedItems, isLive) {
                        snapshotFlow {
                            val visible = listState.layoutInfo.visibleItemsInfo
                            val bottom = isLive && visible.firstOrNull()?.index?.let { it <= 1 } != false
                            // No read marker known counts as "visible" since we cannot jump to it anyway
                            val readMarker = fullyReadEvent?.readMarker == null || visible.any {
                                fullyReadEvent.has((renderedItems.getOrNull(it.index)?.item as? MatrixTimelineItem.Event)?.eventId)
                            }
                            Pair(bottom, readMarker)
                        }.collect {
                            isBottomVisible.value = it.first
                            isReadMarkerVisible.value = it.second
                        }
                    }

                    val shouldTrackLatestRead = when (viewModel.timelineParams) {
                        null,
                        is CreateTimelineParams.Focused,
                        is CreateTimelineParams.Threaded -> true
                        else -> false
                    }
                    if (ready && ScPrefs.AUTO_MARK_AS_READ_TRIGGER.value() != ScPrefs.AutoMarkAsReadTrigger.NEVER.name &&
                        shouldTrackLatestRead &&
                        allowPaginateAfterInitialLoad &&
                        destination.threadJump?.requestId == lastThreadJump
                    ) {
                        LaunchedEffect(listState, renderedItems) {
                            snapshotFlow {
                                listState.layoutInfo.visibleItemsInfo
                                    .sortedBy { it.index }
                                    .firstNotNullOfOrNull {
                                        // Require bottom on screen
                                        if (it.offset < 0)
                                            null
                                        else
                                            (renderedItems.getOrNull(it.index)?.item as? MatrixTimelineItem.Event)?.eventId
                                    }
                            }.collect { eventId ->
                                if (eventId != null) {
                                    viewModel.trackSeenMessage(eventId, renderedItems)
                                }
                            }
                        }
                    }

                    LazyColumn(
                        Modifier.fillMaxSize(),
                        reverseLayout = true,
                        state = listState,
                        userScrollEnabled = ready,
                        contentPadding = if (viewModel.modeSupportsComposer) {
                            PaddingValues()
                        } else {
                            WindowInsets.navigationBars
                                .only(WindowInsetsSides.Bottom)
                                .asPaddingValues()
                        }
                    ) {
                        prepared?.let { rows ->
                            // Never anchor the live list to a snapshot that omits media and virtual rows.
                            items(rows.size, key = { "snapshot/$it" }, contentType = { "snapshot" }) { index ->
                                SnapshotMessage(
                                    rows[index], rows.getOrNull(index + 1)?.row,
                                    Modifier.traceRoomDraw(openTrace, "snapshotDraw").traceRoomDraw(openTrace, "previewDraw"),
                                )
                            }
                        }
                        if (lines != null) {
                            // Preview keys are separate so a skipped media event cannot shift the live anchor.
                            val focused = destination.timelineParams is CreateTimelineParams.Focused
                            items(lines.size, key = { "preview/$it" }, contentType = { "preview" }) { index ->
                                val line = lines[index]
                                Text(
                                    line.sender,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(start = 16.dp, top = 8.dp),
                                    maxLines = 1,
                                )
                                Text(
                                    line.text,
                                    maxLines = 3,
                                    modifier = Modifier.padding(horizontal = 16.dp).traceRoomDraw(
                                        openTrace, if (focused && index == 0) "targetPreviewDraw" else "previewDraw",
                                    ),
                                )
                            }
                        }
                        val rows = presentation?.rows ?: persistentListOf()
                        itemsIndexed(
                            renderedItems,
                            key = { index, _ -> rows[index].key },
                            contentType = { index, _ -> rows[index].type },
                        ) { index, item ->
                            // Reversed list, let's not confuse us too much and still say "previous = older"
                            val next = renderedItems.getOrNull(index - 1)
                            val previous = renderedItems.getOrNull(index + 1)
                            val highlight = when {
                                item.item !is MatrixTimelineItem.Event -> EventHighlight.NONE
                                highlightedActionEventId is EventOrTransactionId.Event &&
                                        item.item.eventId == highlightedActionEventId.eventId -> EventHighlight.ACTION_TARGET

                                highlightedActionEventId is EventOrTransactionId.Transaction &&
                                        item.item.transactionId == highlightedActionEventId.id -> EventHighlight.ACTION_TARGET

                                highlightedJumpTargetEventId != null && item.item.eventId == highlightedJumpTargetEventId -> EventHighlight.JUMP_TARGET
                                else -> EventHighlight.NONE
                            }
                            // Reverse list causes reverses indices
                            val currentDebugLines = debugLines?.get(timelineItems.size - index - 1) ?: persistentListOf()
                            ConversationItemRow(
                                modifier = if (item.item is MatrixTimelineItem.Event) {
                                    Modifier.traceRoomDraw(openTrace, "liveDraw").then(
                                        if (item.item.eventId != null && item.item.eventId == (destination.timelineParams as? CreateTimelineParams.Focused)?.focusedEventId)
                                            Modifier.traceRoomDraw(openTrace, "targetDraw") else Modifier
                                    )
                                } else Modifier,
                                viewModel = viewModel,
                                item = item,
                                next = next,
                                previous = previous,
                                previousEvent = rows[index].olderEvent,
                                roomMembersById = if (rows[index].needsMembers) roomMembersById.value else persistentMapOf(),
                                highlight = highlight,
                                timestampSettings = timestampSettings,
                                showBackwardPagingIndicator = showBackwardPagingIndicator,
                                showForwardPagingIndicator = showForwardPagingIndicator,
                                debugSeparatorLines = currentDebugLines.toPersistentList(),
                            )
                        }
                        if (ready && renderedItems.isEmpty() && showBackwardPagingIndicator) {
                            item {
                                PagingIndicator(Modifier.padding(vertical = Dimens.windowPadding))
                            }
                        }
                    }

                    if (!ready) return@Box
                    if (ScPrefs.FLOATING_DATE.value()) {
                        FloatingDateHeader(listState, renderedItems)
                    }

                    // Jump-to-message FABs
                    val bottomItem = if (isLive) getNextItem(
                        0,
                        renderedItems::getOrNull,
                    ) {
                        it.item is MatrixTimelineItem.Event
                    }.first?.item as? MatrixTimelineItem.Event else null
                    val showJumpToUnread = when (viewModel.timelineParams) {
                        null,
                        is CreateTimelineParams.Focused -> fullyReadEvent != null &&
                                !isReadMarkerVisible.value &&
                                // Keep UI clean while at the bottom
                                !isBottomVisible.value &&
                                // If bottom-most message is already the latest read, then the jump-to-bottom button is enough for that
                                !fullyReadEvent.has(bottomItem?.eventId)
                        else -> false
                    }
                    val showJumpToBottom = !isBottomVisible.value ||
                            (activeTimelineState?.isMerged == true && timelineFitsScreen.value)
                    Column(
                        modifier = Modifier.align(Alignment.BottomEnd).padding(Dimens.windowPadding),
                        verticalArrangement = Dimens.verticalArrangement,
                    ) {
                        val showAnyFabs = !keyHandler.keyboardPrimaryWithoutSettingOverride.collectAsState().value
                        TimelineJumpFab(
                            Icons.Outlined.Visibility,
                            stringResource(Res.string.action_jump_to_unread),
                            action = Action.Conversation.JumpToFullyRead,
                            isVisible = showAnyFabs && showJumpToUnread,
                        )
                        TimelineJumpFab(
                            Icons.Default.KeyboardArrowDown,
                            stringResource(Res.string.action_jump_to_bottom),
                            action = Action.Conversation.JumpToBottom,
                            isVisible = showAnyFabs && showJumpToBottom,
                        )
                    }
                }

                if (!ready) {
                    Spacer(Modifier.height(56.dp))
                    return@Column
                }
                val identityStateViolations = viewModel.identityStateViolations.collectAsState(null).value ?: persistentListOf()
                IdentityStateChangesRow(
                    identityStateViolations,
                    if (identityStateViolations.isEmpty()) persistentMapOf() else roomMembersById.value,
                    acknowledge = { viewModel.acknowledgeIdentityStateChange(actionContext, it) },
                )

                RoomUpgradeRow(viewModel)

                val shouldShowComposer = viewModel.shouldShowComposer.collectAsState().value
                val shouldAutoFocusComposer = FocusRole.MESSAGE_COMPOSER.shouldAutoRequestFocus()
                LaunchedEffect(shouldShowComposer) {
                    if (shouldShowComposer && shouldAutoFocusComposer) {
                        keyHandler.focusByRole(FocusRole.MESSAGE_COMPOSER)
                    }
                }
                AnimatedVisibility(
                    visible = shouldShowComposer,
                    enter = slideInVertically(tween(Anim.DURATION)) { it } +
                            expandVertically(tween(Anim.DURATION), expandFrom = Alignment.Bottom),
                    exit = slideOutVertically(tween(Anim.DURATION)) { it } +
                            shrinkVertically(tween(Anim.DURATION), shrinkTowards = Alignment.Bottom),
                ) {
                    ComposerRow(viewModel)
                }
            }
        }
    }
}

@Composable
private fun TimelinePaginationEffect(
    listState: LazyListState,
    timeline: Timeline?,
    itemCount: Int,
    enabled: Boolean,
    direction: Timeline.PaginationDirection,
    status: Timeline.PaginationStatus?,
    paginate: suspend () -> Result<Boolean>?,
) {
    val currentItemCount by rememberUpdatedState(itemCount)
    val currentEnabled by rememberUpdatedState(enabled)
    val currentStatus by rememberUpdatedState(status)
    val currentPaginate by rememberUpdatedState(paginate)

    LaunchedEffect(listState, timeline, direction) {
        fun paginationDemand(): Triple<Int?, Int, Boolean> {
            val visible = listState.layoutInfo.visibleItemsInfo
            val index = when (direction) {
                Timeline.PaginationDirection.BACKWARDS -> visible.lastOrNull()?.index
                Timeline.PaginationDirection.FORWARDS -> visible.firstOrNull()?.index
            }
            return Triple(index, currentItemCount, currentEnabled)
        }

        snapshotFlow { paginationDemand() }.collect {
            while (true) {
                val demand = paginationDemand()
                val (index, count, allowed) = demand
                val nearEdge = count == 0 || index != null && when (direction) {
                    Timeline.PaginationDirection.BACKWARDS -> index >= count - 3
                    Timeline.PaginationDirection.FORWARDS -> index <= 3
                }
                if (!allowed || !nearEdge) return@collect

                val paginationStatus = snapshotFlow { currentStatus }
                    .first { it != null && !it.isPaginating }
                if (paginationDemand() != demand) continue
                if (paginationStatus?.canPaginate != true) return@collect

                Logger.withTag("ConversationScreen")
                    .d("Paginate $direction via $index/$count, $paginationStatus")
                if (currentPaginate()?.isSuccess != true) return@collect

                // Let composition and layout catch up before requesting another page.
                withFrameNanos { }
            }
        }
    }
}

private inline fun <T>getNextItem(
    currentIndex: Int,
    peek: (Int) -> T?,
    direction: Int = 1,
    limit: Int = 100,
    predicate: (T) -> Boolean = { true },
): Pair<T?, Int?> {
    var count = direction.absoluteValue
    val step = direction.sign
    var index = currentIndex
    for (i in 0..limit) {
        index += step
        val item = peek(index) ?: return Pair(null, null)
        if (predicate(item)) {
            count--
            if (count == 0) {
                return Pair(item, index)
            }
        }
    }
    return Pair(null, null)
}
