package app.undertone.feature.chat

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.undertone.core.domain.repository.FriendsRepository
import app.undertone.core.domain.repository.SettingsRepository
import app.undertone.core.domain.repository.SocialRepository
import app.undertone.core.model.ChatMemberSummary
import app.undertone.core.model.ChatMessageItem
import app.undertone.core.model.ChatRoomSummary
import app.undertone.core.model.FriendSummary
import app.undertone.core.model.TrackSummary
import app.undertone.core.model.UserPrivacySettings
import app.undertone.core.player.PreviewPlayer
import app.undertone.core.ui.FloatingPreviewMiniBar
import app.undertone.core.ui.LiveSignalBars
import app.undertone.core.ui.OndaArchiveTrackPickerModal
import app.undertone.core.ui.OndaTextInput
import app.undertone.core.ui.OndaTrackCard
import app.undertone.core.ui.UndertoneAccentMuted
import app.undertone.core.ui.UndertoneBg
import app.undertone.core.ui.UndertoneCircleIconButton
import app.undertone.core.ui.UndertoneError
import app.undertone.core.ui.UndertoneErrorMuted
import app.undertone.core.ui.UndertoneHairline
import app.undertone.core.ui.UndertoneHeader
import app.undertone.core.ui.UndertoneLabelStyle
import app.undertone.core.ui.UndertoneModal
import app.undertone.core.ui.UndertoneMonoStyle
import app.undertone.core.ui.UndertoneOnPrimary
import app.undertone.core.ui.UndertonePrimary
import app.undertone.core.ui.UndertoneRadius
import app.undertone.core.ui.UndertoneSearchField
import app.undertone.core.ui.UndertoneSpacing
import app.undertone.core.ui.UndertoneSurface
import app.undertone.core.ui.UndertoneSurfaceHigh
import app.undertone.core.ui.UndertoneTextPrimary
import app.undertone.core.ui.UndertoneTextSecondary
import app.undertone.core.ui.UndertoneTextTertiary
import app.undertone.core.ui.UndertoneWarning
import app.undertone.core.ui.formatRelativeTimeCompact
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    socialRepository: SocialRepository,
    friendsRepository: FriendsRepository,
    settingsRepository: SettingsRepository,
    previewPlayer: PreviewPlayer,
    currentUserId: String?,
    isSignedIn: Boolean,
    initialRoomId: String? = null,
    onRoomOpened: () -> Unit = {},
    pendingSharedTrack: TrackSummary? = null,
    onConsumePendingSharedTrack: () -> Unit = {},
    onUnreadCountChanged: (Int) -> Unit = {},
    onConversationOpenChange: (Boolean) -> Unit = {},
    onOpenProfile: (String) -> Unit = {},
    onOpenAuth: () -> Unit = {},
    embedded: Boolean = false,
    newGroupTrigger: Int = 0,
    newMessageTrigger: Int = 0,
    refreshTrigger: Int = 0,
    initialRooms: List<ChatRoomSummary> = emptyList(),
    hasLoadedRoomsInitially: Boolean = false,
    onRoomsLoaded: (List<ChatRoomSummary>) -> Unit = {},
    isActive: Boolean = true,
    topContent: (@Composable () -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val previewState by previewPlayer.state.collectAsState()
    val privacy by settingsRepository.privacySettings.collectAsState(initial = UserPrivacySettings())

    var rooms by remember { mutableStateOf(initialRooms) }
    var hasLoadedRooms by remember { mutableStateOf(hasLoadedRoomsInitially || initialRooms.isNotEmpty()) }
    var friends by remember { mutableStateOf<List<FriendSummary>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var isRefreshing by remember { mutableStateOf(false) }
    var isLoadingRooms by remember { mutableStateOf(isSignedIn && !hasLoadedRoomsInitially && initialRooms.isEmpty()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var activeRoomId by remember { mutableStateOf<String?>(null) }
    var messages by remember { mutableStateOf<List<ChatMessageItem>>(emptyList()) }
    var isLoadingMessages by remember { mutableStateOf(false) }
    var isLoadingEarlier by remember { mutableStateOf(false) }
    var hasMoreEarlier by remember { mutableStateOf(false) }
    var draftText by remember { mutableStateOf("") }
    var attachedTrack by remember { mutableStateOf<TrackSummary?>(null) }
    var isSending by remember { mutableStateOf(false) }

    var showNewMessageModal by remember { mutableStateOf(false) }
    var showNewGroupModal by remember { mutableStateOf(false) }
    var showTrackPicker by remember { mutableStateOf(false) }
    var showGroupInfoModal by remember { mutableStateOf(false) }
    var archiveTracks by remember { mutableStateOf<List<TrackSummary>>(emptyList()) }
    var favoriteTracks by remember { mutableStateOf<List<TrackSummary>>(emptyList()) }
    var isLoadingArchive by remember { mutableStateOf(false) }

    val activeRoom = remember(rooms, activeRoomId) {
        activeRoomId?.let { id -> rooms.firstOrNull { it.roomId == id } }
    }

    LaunchedEffect(activeRoomId) {
        onConversationOpenChange(activeRoomId != null)
    }
    DisposableEffect(Unit) {
        onDispose { onConversationOpenChange(false) }
    }

    BackHandler(enabled = isActive && activeRoomId != null) {
        activeRoomId = null
        messages = emptyList()
        errorMessage = null
    }

    suspend fun refreshRooms(silent: Boolean = false) {
        if (!isSignedIn) {
            rooms = emptyList()
            onUnreadCountChanged(0)
            isRefreshing = false
            isLoadingRooms = false
            return
        }
        if (!silent) isLoadingRooms = true
        socialRepository.listChatRooms()
            .onSuccess { list ->
                rooms = list
                hasLoadedRooms = true
                onRoomsLoaded(list)
                onUnreadCountChanged(list.sumOf { it.unreadCount })
                errorMessage = null
            }
            .onFailure { err ->
                hasLoadedRooms = true
                if (!silent) errorMessage = err.message ?: "Could not load chats."
            }
        isLoadingRooms = false
        isRefreshing = false
    }

    suspend fun loadFriends() {
        if (!isSignedIn) return
        friendsRepository.listFriends().onSuccess { friends = it }
    }

    suspend fun loadArchiveIfNeeded() {
        if (currentUserId.isNullOrBlank()) return
        isLoadingArchive = true
        friendsRepository.getProfileDetail(currentUserId)
            .onSuccess { detail ->
                archiveTracks = detail.recentListens.map { it.track }
                favoriteTracks = detail.profile.favoriteTracks
            }
        isLoadingArchive = false
    }

    suspend fun openRoom(roomId: String) {
        activeRoomId = roomId
        messages = emptyList()
        hasMoreEarlier = false
        isLoadingMessages = true
        errorMessage = null
        if (pendingSharedTrack != null) {
            attachedTrack = pendingSharedTrack
            onConsumePendingSharedTrack()
        }
        socialRepository.getChatMessages(roomId = roomId, limit = 40)
            .onSuccess { list ->
                messages = list.sortedBy { it.id }
                hasMoreEarlier = list.size >= 40
            }
            .onFailure { err ->
                errorMessage = err.message ?: "Could not load messages."
            }
        isLoadingMessages = false
        refreshRooms(silent = true)
    }

    LaunchedEffect(initialRoomId, isSignedIn) {
        if (!initialRoomId.isNullOrBlank() && isSignedIn) {
            refreshRooms(silent = true)
            openRoom(initialRoomId)
            onRoomOpened()
        }
    }

    LaunchedEffect(pendingSharedTrack, activeRoomId) {
        if (pendingSharedTrack != null && activeRoomId != null) {
            attachedTrack = pendingSharedTrack
            onConsumePendingSharedTrack()
        }
    }

    LaunchedEffect(newGroupTrigger) {
        if (newGroupTrigger > 0 && isSignedIn) {
            loadFriends()
            showNewGroupModal = true
        }
    }

    LaunchedEffect(newMessageTrigger) {
        if (newMessageTrigger > 0 && isSignedIn) {
            loadFriends()
            showNewMessageModal = true
        }
    }

    LaunchedEffect(refreshTrigger) {
        if (refreshTrigger > 0 && isSignedIn) {
            isRefreshing = true
            refreshRooms(silent = false)
        }
    }

    LaunchedEffect(lifecycle, isSignedIn) {
        if (!isSignedIn) {
            rooms = emptyList()
            friends = emptyList()
            activeRoomId = null
            onUnreadCountChanged(0)
            return@LaunchedEffect
        }
        loadFriends()
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            refreshRooms(silent = rooms.isNotEmpty())
            while (true) {
                delay(15_000L)
                if (activeRoomId == null) {
                    refreshRooms(silent = true)
                }
            }
        }
    }

    // 5s delta polling inside an open room
    LaunchedEffect(activeRoomId, lifecycle, isSignedIn) {
        val roomId = activeRoomId ?: return@LaunchedEffect
        if (!isSignedIn) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (activeRoomId == roomId) {
                delay(5_000L)
                val lastId = messages.maxOfOrNull { it.id }
                socialRepository.getChatMessages(
                    roomId = roomId,
                    afterId = lastId,
                    limit = 40,
                ).onSuccess { delta ->
                    if (delta.isNotEmpty()) {
                        val existingIds = messages.map { it.id }.toSet()
                        val merged = (messages + delta.filter { it.id !in existingIds })
                            .sortedBy { it.id }
                        messages = merged
                        refreshRooms(silent = true)
                    }
                }
            }
        }
    }

    val showMiniBar = previewState.isPlaying || previewState.isLoading || previewState.isPaused
    val listState = rememberLazyListState()
    var initialScrollDoneForRoom by remember(activeRoomId) { mutableStateOf(false) }

    LaunchedEffect(messages.size, activeRoomId, isLoadingEarlier) {
        if (activeRoomId != null && messages.isNotEmpty() && !isLoadingEarlier) {
            if (!initialScrollDoneForRoom) {
                runCatching { listState.scrollToItem(messages.lastIndex) }
                initialScrollDoneForRoom = true
            } else {
                runCatching { listState.animateScrollToItem(messages.lastIndex) }
            }
        }
    }

    // Signed-out empty state
    if (!isSignedIn) {
        Scaffold(
            containerColor = UndertoneBg,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                UndertoneHeader(
                    title = "Chat",
                    subtitle = "sign in to message",
                )
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(UndertoneBg)
                    .padding(padding)
                    .padding(
                        start = UndertoneSpacing.ScreenHorizontal,
                        end = UndertoneSpacing.ScreenHorizontal,
                        top = UndertoneSpacing.Xs,
                    ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(UndertoneSurface)
                        .padding(20.dp),
                ) {
                    Text(
                        text = "DIRECT & GROUPS",
                        style = UndertoneLabelStyle.copy(color = UndertonePrimary),
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Share tracks in real time",
                        style = MaterialTheme.typography.titleLarge.copy(color = UndertoneTextPrimary),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Sign in to message friends 1-on-1 or start named listening groups with playable 30-second track cards.",
                        style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                    )
                    Spacer(Modifier.height(16.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(UndertoneRadius.Pill))
                            .background(UndertonePrimary)
                            .clickable(onClick = onOpenAuth)
                            .padding(vertical = 12.dp),
                    ) {
                        Text(
                            text = "Sign in or create account",
                            style = MaterialTheme.typography.titleSmall.copy(
                                color = UndertoneOnPrimary,
                                fontWeight = FontWeight.Medium,
                            ),
                        )
                    }
                }
            }
        }
        return
    }

    AnimatedContent(
        targetState = activeRoomId,
        transitionSpec = {
            val opening = targetState != null && initialState == null
            if (opening) {
                (slideInHorizontally(tween(200, easing = FastOutSlowInEasing)) { it / 8 } + fadeIn(tween(160))) togetherWith
                    (slideOutHorizontally(tween(180, easing = FastOutSlowInEasing)) { -it / 12 } + fadeOut(tween(140)))
            } else {
                (slideInHorizontally(tween(200, easing = FastOutSlowInEasing)) { -it / 12 } + fadeIn(tween(160))) togetherWith
                    (slideOutHorizontally(tween(180, easing = FastOutSlowInEasing)) { it / 8 } + fadeOut(tween(140)))
            }
        },
        label = "chat_room_transition",
    ) { openId ->
    if (openId != null) {
        val isGroup = activeRoom?.kind.equals("group", ignoreCase = true)
        val liveMembers = activeRoom?.members?.filter { it.isLive }.orEmpty()

        Scaffold(
            containerColor = UndertoneBg,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                val subtitle = when {
                    isGroup -> {
                        val base = "${activeRoom?.memberCount ?: activeRoom?.members?.size ?: 0} members"
                        val live = activeRoom?.liveCount ?: liveMembers.size
                        if (live > 0) "$base \u00B7 $live live" else base
                    }
                    activeRoom?.liveCount ?: 0 > 0 -> {
                        val live = liveMembers.firstOrNull()
                        if (live != null && !live.liveTrackTitle.isNullOrBlank()) {
                            "Listening \u00B7 ${live.liveTrackTitle}"
                        } else {
                            "Listening now"
                        }
                    }
                    !activeRoom?.peerUsername.isNullOrBlank() -> "@${activeRoom!!.peerUsername}"
                    else -> activeRoom?.subtitle?.takeIf { it.isNotBlank() }
                }
                UndertoneHeader(
                    title = activeRoom?.title ?: "Conversation",
                    subtitle = subtitle,
                    isLive = (activeRoom?.liveCount ?: 0) > 0,
                    showStatusDot = (activeRoom?.liveCount ?: 0) > 0,
                    onBack = {
                        activeRoomId = null
                        messages = emptyList()
                        errorMessage = null
                        scope.launch { refreshRooms(silent = true) }
                    },
                    onTitleClick = {
                        if (isGroup && activeRoom != null) {
                            scope.launch { loadFriends() }
                            showGroupInfoModal = true
                        } else if (!activeRoom?.peerUserId.isNullOrBlank()) {
                            onOpenProfile(activeRoom!!.peerUserId!!)
                        }
                    },
                    showBottomDivider = true,
                    actions = {
                        if (isGroup && activeRoom != null) {
                            UndertoneCircleIconButton(
                                onClick = {
                                    scope.launch { loadFriends() }
                                    showGroupInfoModal = true
                                },
                                icon = Icons.Rounded.Info,
                                contentDescription = "Group info",
                            )
                        } else if (!activeRoom?.peerUserId.isNullOrBlank()) {
                            UndertoneCircleIconButton(
                                onClick = { onOpenProfile(activeRoom!!.peerUserId!!) },
                                icon = Icons.Rounded.Info,
                                contentDescription = "View profile",
                            )
                        }
                    },
                )
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(UndertoneBg)
                    .padding(padding)
                    .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
            ) {
                // Live listening strip for groups
                if (isGroup && liveMembers.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(UndertoneSurface)
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = UndertoneSpacing.ScreenHorizontal, vertical = 9.dp),
                    ) {
                        LiveSignalBars(
                            color = UndertonePrimary,
                            isAnimating = true,
                            barCount = 3,
                            height = 10.dp,
                        )
                        liveMembers.forEach { member ->
                            val trackSnippet = if (!member.liveTrackTitle.isNullOrBlank()) {
                                " \u00B7 ${member.liveTrackTitle}"
                            } else {
                                ""
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(UndertoneRadius.Pill))
                                    .background(UndertoneAccentMuted)
                                    .clickable { onOpenProfile(member.userId) }
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = "${member.displayName ?: member.username}$trackSnippet",
                                    style = UndertoneMonoStyle.copy(
                                        fontSize = 10.sp,
                                        color = UndertonePrimary,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.04f))
                }

                errorMessage?.let { msg ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(UndertoneErrorMuted)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneError),
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Dismiss",
                            tint = UndertoneTextSecondary,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { errorMessage = null },
                        )
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when {
                        isLoadingMessages && messages.isEmpty() -> {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = UndertonePrimary,
                                    trackColor = UndertoneHairline,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                        messages.isEmpty() -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    tint = UndertoneTextTertiary,
                                    modifier = Modifier.size(28.dp),
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "Start the conversation",
                                    style = MaterialTheme.typography.titleSmall.copy(color = UndertoneTextPrimary),
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Send a note or tap the music button to share a track.",
                                    style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                                )
                            }
                        }
                        else -> {
                            LazyColumn(
                                state = listState,
                                contentPadding = PaddingValues(
                                    start = UndertoneSpacing.ScreenHorizontal,
                                    end = UndertoneSpacing.ScreenHorizontal,
                                    top = 12.dp,
                                    bottom = if (showMiniBar) 84.dp else 12.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                if (hasMoreEarlier) {
                                    item(key = "load_earlier") {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(bottom = 8.dp),
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(UndertoneRadius.Pill))
                                                    .background(UndertoneSurface)
                                                    .clickable(enabled = !isLoadingEarlier) {
                                                        val oldestId = messages.minOfOrNull { it.id } ?: return@clickable
                                                        scope.launch {
                                                            isLoadingEarlier = true
                                                            socialRepository.getChatMessages(
                                                                roomId = openId,
                                                                beforeId = oldestId,
                                                                limit = 40,
                                                            ).onSuccess { earlier ->
                                                                hasMoreEarlier = earlier.size >= 40
                                                                val ids = messages.map { it.id }.toSet()
                                                                messages = (earlier.filter { it.id !in ids } + messages)
                                                                    .sortedBy { it.id }
                                                            }
                                                            isLoadingEarlier = false
                                                        }
                                                    }
                                                    .padding(horizontal = 14.dp, vertical = 7.dp),
                                            ) {
                                                if (isLoadingEarlier) {
                                                    CircularProgressIndicator(
                                                        strokeWidth = 1.5.dp,
                                                        color = UndertonePrimary,
                                                        modifier = Modifier.size(12.dp),
                                                    )
                                                }
                                                Text(
                                                    text = if (isLoadingEarlier) "Loading..." else "Load earlier",
                                                    style = UndertoneLabelStyle.copy(
                                                        fontSize = 10.sp,
                                                        color = UndertoneTextSecondary,
                                                    ),
                                                )
                                            }
                                        }
                                    }
                                }

                                itemsIndexed(
                                    items = messages,
                                    key = { _, msg -> "msg_${msg.id}" },
                                ) { idx, msg ->
                                    val prev = messages.getOrNull(idx - 1)
                                    val isMine = msg.senderId == currentUserId
                                    val showDayHeader = prev == null || !isSameDay(prev.createdAtEpochMs, msg.createdAtEpochMs)
                                    val showSenderHeader = !isMine && (
                                        prev == null ||
                                            prev.senderId != msg.senderId ||
                                            msg.createdAtEpochMs - prev.createdAtEpochMs > 5 * 60_000L ||
                                            showDayHeader
                                        )

                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        if (showDayHeader && msg.createdAtEpochMs > 0L) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 8.dp),
                                            ) {
                                                Text(
                                                    text = formatDayLabel(msg.createdAtEpochMs).uppercase(),
                                                    style = UndertoneLabelStyle.copy(
                                                        fontSize = 9.sp,
                                                        color = UndertoneTextTertiary,
                                                    ),
                                                )
                                            }
                                        }
                                        if (showSenderHeader) {
                                            Text(
                                                text = msg.senderDisplayName ?: msg.senderUsername,
                                                style = UndertoneLabelStyle.copy(
                                                    fontSize = 9.sp,
                                                    color = UndertoneTextSecondary,
                                                ),
                                                modifier = Modifier
                                                    .padding(start = 6.dp, top = 6.dp, bottom = 3.dp)
                                                    .clickable { onOpenProfile(msg.senderId) },
                                            )
                                        }

                                        val previewKey = "chat_msg_${msg.id}_${msg.track?.title}_${msg.track?.artist}"
                                        val isCurrent = previewState.activeTrackKey == previewKey

                                        Row(
                                            horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Column(
                                                horizontalAlignment = if (isMine) Alignment.End else Alignment.Start,
                                                modifier = Modifier.widthIn(max = 300.dp),
                                            ) {
                                                Column(
                                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(16.dp))
                                                        .background(
                                                            if (isMine) UndertoneAccentMuted else UndertoneSurface,
                                                        )
                                                        .padding(
                                                            horizontal = if (msg.track != null) 8.dp else 12.dp,
                                                            vertical = if (msg.track != null) 8.dp else 9.dp,
                                                        ),
                                                ) {
                                                    msg.track?.let { track ->
                                                        OndaTrackCard(
                                                            track = track,
                                                            isPlayingPreview = isCurrent && previewState.isPlaying,
                                                            isLoadingPreview = isCurrent && previewState.isLoading,
                                                            previewProgress = if (isCurrent) previewState.progress else 0f,
                                                            previewProviderLabel = if (isCurrent) previewState.providerLabel else null,
                                                            preferredPlatform = privacy.preferredPlatform,
                                                            onTogglePreview = {
                                                                previewPlayer.toggle(previewKey, track.toTrackRef())
                                                            },
                                                            containerColor = if (isMine) {
                                                                UndertoneBg.copy(alpha = 0.5f)
                                                            } else {
                                                                UndertoneSurfaceHigh
                                                            },
                                                            coverSize = 46.dp,
                                                        )
                                                    }
                                                    if (msg.body.isNotBlank()) {
                                                        Text(
                                                            text = msg.body,
                                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                                color = UndertoneTextPrimary,
                                                            ),
                                                            modifier = Modifier.padding(
                                                                horizontal = if (msg.track != null) 4.dp else 0.dp,
                                                            ),
                                                        )
                                                    }
                                                }
                                                if (msg.createdAtEpochMs > 0L) {
                                                    Text(
                                                        text = formatTimeHhMm(msg.createdAtEpochMs),
                                                        style = UndertoneMonoStyle.copy(
                                                            fontSize = 9.sp,
                                                            color = UndertoneTextTertiary,
                                                        ),
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (showMiniBar) {
                        FloatingPreviewMiniBar(
                            providerLabel = previewState.providerLabel,
                            isLoading = previewState.isLoading,
                            progress = previewState.progress,
                            trackTitle = previewState.trackTitle,
                            trackArtist = previewState.trackArtist,
                            coverUrl = previewState.coverUrl,
                            isPaused = previewState.isPaused,
                            onPauseOrResume = { previewPlayer.pauseOrResume() },
                            onStop = { previewPlayer.stop() },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }

                // Composer
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(UndertoneSurface)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    attachedTrack?.let { track ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                                .clip(RoundedCornerShape(UndertoneRadius.Control))
                                .background(UndertoneAccentMuted)
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = UndertonePrimary,
                                modifier = Modifier.size(15.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = track.title,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = UndertoneTextPrimary,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = track.artist,
                                    style = UndertoneMonoStyle.copy(
                                        fontSize = 10.sp,
                                        color = UndertonePrimary,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Remove track",
                                tint = UndertoneTextSecondary,
                                modifier = Modifier
                                    .size(18.dp)
                                    .clickable { attachedTrack = null },
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        UndertoneCircleIconButton(
                            onClick = {
                                scope.launch { loadArchiveIfNeeded() }
                                showTrackPicker = true
                            },
                            icon = Icons.Rounded.MusicNote,
                            contentDescription = "Attach a track",
                            size = 40.dp,
                            containerColor = if (attachedTrack != null) UndertoneAccentMuted else UndertoneSurfaceHigh,
                            tint = if (attachedTrack != null) UndertonePrimary else UndertoneTextSecondary,
                        )

                        Box(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp, max = 100.dp)
                                .clip(RoundedCornerShape(UndertoneRadius.Pill))
                                .background(UndertoneBg)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            if (draftText.isEmpty()) {
                                Text(
                                    text = if (attachedTrack != null) "Add a note..." else "Message...",
                                    style = MaterialTheme.typography.bodyMedium.copy(color = UndertoneTextTertiary),
                                    maxLines = 1,
                                )
                            }
                            BasicTextField(
                                value = draftText,
                                onValueChange = { draftText = it.take(1000) },
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = UndertoneTextPrimary),
                                cursorBrush = SolidColor(UndertonePrimary),
                                maxLines = 4,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        val canSend = !isSending && (draftText.isNotBlank() || attachedTrack != null)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(if (canSend) UndertonePrimary else UndertoneSurfaceHigh)
                                .clickable(enabled = canSend) {
                                    val body = draftText.trim()
                                    val track = attachedTrack
                                    scope.launch {
                                        isSending = true
                                        socialRepository.sendChatMessage(
                                            roomId = openId,
                                            body = body,
                                            track = track,
                                        ).onSuccess { sent ->
                                            val ids = messages.map { it.id }.toSet()
                                            if (sent.id !in ids) {
                                                messages = (messages + sent).sortedBy { it.id }
                                            }
                                            draftText = ""
                                            attachedTrack = null
                                            errorMessage = null
                                            refreshRooms(silent = true)
                                        }.onFailure { err ->
                                            errorMessage = err.message ?: "Failed to send message."
                                        }
                                        isSending = false
                                    }
                                },
                        ) {
                            if (isSending) {
                                CircularProgressIndicator(
                                    strokeWidth = 1.75.dp,
                                    color = UndertoneOnPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = "Send",
                                    tint = if (canSend) UndertoneOnPrimary else UndertoneTextTertiary,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showTrackPicker) {
            OndaArchiveTrackPickerModal(
                title = "Share a track",
                eyebrow = "MUSIC ARCHIVE",
                recentTracks = archiveTracks,
                favoriteTracks = favoriteTracks,
                isLoading = isLoadingArchive,
                allowCustomEntry = true,
                onSelectTrack = { selected ->
                    attachedTrack = selected
                    showTrackPicker = false
                },
                onDismiss = { showTrackPicker = false },
            )
        }

        if (showGroupInfoModal && activeRoom != null) {
            GroupInfoModal(
                room = activeRoom,
                allFriends = friends,
                onOpenProfile = {
                    showGroupInfoModal = false
                    onOpenProfile(it)
                },
                onUpdateGroup = { name, subtitle ->
                    scope.launch {
                        socialRepository.updateChatGroup(activeRoom.roomId, name, subtitle)
                            .onSuccess {
                                refreshRooms(silent = true)
                                showGroupInfoModal = false
                            }
                            .onFailure { errorMessage = it.message }
                    }
                },
                onAddMembers = { memberIds ->
                    scope.launch {
                        socialRepository.addChatGroupMembers(activeRoom.roomId, memberIds)
                            .onSuccess {
                                refreshRooms(silent = true)
                            }
                            .onFailure { errorMessage = it.message }
                    }
                },
                onLeaveGroup = {
                    scope.launch {
                        socialRepository.leaveChatGroup(activeRoom.roomId)
                            .onSuccess {
                                showGroupInfoModal = false
                                activeRoomId = null
                                messages = emptyList()
                                refreshRooms(silent = true)
                            }
                            .onFailure { errorMessage = it.message }
                    }
                },
                onDismiss = { showGroupInfoModal = false },
            )
        }
    } else {

    // Inbox screen
    val filteredRooms = remember(rooms, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) rooms
        else rooms.filter {
            it.title.lowercase().contains(q) ||
                it.subtitle.lowercase().contains(q) ||
                it.lastMessagePreview.lowercase().contains(q) ||
                it.peerUsername.orEmpty().lowercase().contains(q)
        }
    }
    val totalUnread = remember(rooms) { rooms.sumOf { it.unreadCount } }

    Scaffold(
        containerColor = UndertoneBg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            if (!embedded) {
                UndertoneHeader(
                    title = "Chat",
                    subtitle = when {
                        totalUnread > 0 -> "$totalUnread unread"
                        rooms.isNotEmpty() -> "${rooms.size} conversations"
                        else -> "DMs & listening groups"
                    },
                    isLive = totalUnread > 0,
                    showStatusDot = totalUnread > 0,
                    actions = {
                        UndertoneCircleIconButton(
                            onClick = {
                                scope.launch { loadFriends() }
                                showNewGroupModal = true
                            },
                            icon = Icons.Rounded.GroupAdd,
                            contentDescription = "New group",
                        )
                        UndertoneCircleIconButton(
                            onClick = {
                                scope.launch { loadFriends() }
                                showNewMessageModal = true
                            },
                            icon = Icons.Rounded.Add,
                            contentDescription = "New message",
                            containerColor = UndertoneAccentMuted,
                            tint = UndertonePrimary,
                        )
                        UndertoneCircleIconButton(
                            onClick = {
                                isRefreshing = true
                                scope.launch { refreshRooms(silent = false) }
                            },
                            icon = Icons.Rounded.Refresh,
                            contentDescription = "Refresh chats",
                            tint = if (isRefreshing) UndertonePrimary else UndertoneTextSecondary,
                        )
                    },
                )
            }
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = {
                isRefreshing = true
                scope.launch { refreshRooms(silent = false) }
            },
            modifier = Modifier
                .fillMaxSize()
                .background(UndertoneBg)
                .padding(padding),
        ) {
            LazyColumn(
                contentPadding = PaddingValues(
                    start = UndertoneSpacing.ScreenHorizontal,
                    end = UndertoneSpacing.ScreenHorizontal,
                    top = if (embedded) 0.dp else UndertoneSpacing.Xs,
                    bottom = if (showMiniBar) 168.dp else 100.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (topContent != null) {
                    item(key = "embedded_top_content") {
                        topContent()
                    }
                }
                pendingSharedTrack?.let { pending ->
                    item(key = "pending_share_banner") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(UndertoneRadius.Control))
                                .background(UndertoneAccentMuted)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = UndertonePrimary,
                                modifier = Modifier.size(16.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "PICK A CHAT TO SHARE",
                                    style = UndertoneLabelStyle.copy(
                                        fontSize = 9.sp,
                                        color = UndertonePrimary,
                                    ),
                                )
                                Text(
                                    text = "${pending.title} \u2014 ${pending.artist}",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = UndertoneTextPrimary,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Cancel share",
                                tint = UndertoneTextSecondary,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable(onClick = onConsumePendingSharedTrack),
                            )
                        }
                    }
                }

                if (rooms.isNotEmpty()) {
                    item(key = "chat_search") {
                        UndertoneSearchField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = "Search chats or groups...",
                        )
                    }
                }

                errorMessage?.let { msg ->
                    item(key = "chat_error") {
                        Text(
                            text = msg,
                            style = UndertoneMonoStyle.copy(color = UndertoneError),
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }

                when {
                    (!hasLoadedRooms || isLoadingRooms) && rooms.isEmpty() -> {
                        item(key = "chat_loading") {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp),
                            ) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = UndertonePrimary,
                                    trackColor = UndertoneHairline,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    }
                    filteredRooms.isEmpty() -> {
                        item(key = "chat_empty") {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(UndertoneRadius.Card))
                                    .background(UndertoneSurface)
                                    .padding(20.dp),
                            ) {
                                Text(
                                    text = if (searchQuery.isNotBlank()) "No matching conversations" else "No conversations yet",
                                    style = MaterialTheme.typography.titleMedium.copy(color = UndertoneTextPrimary),
                                )
                                Text(
                                    text = "Start a direct message with a friend or create a named group to share tracks together.",
                                    style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                                )
                                if (searchQuery.isBlank()) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(UndertoneRadius.Pill))
                                                .background(UndertonePrimary)
                                                .clickable {
                                                    scope.launch { loadFriends() }
                                                    showNewMessageModal = true
                                                }
                                                .padding(vertical = 10.dp),
                                        ) {
                                            Text(
                                                text = "New message",
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    color = UndertoneOnPrimary,
                                                    fontWeight = FontWeight.Medium,
                                                ),
                                            )
                                        }
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(UndertoneRadius.Pill))
                                                .background(UndertoneSurfaceHigh)
                                                .clickable {
                                                    scope.launch { loadFriends() }
                                                    showNewGroupModal = true
                                                }
                                                .padding(vertical = 10.dp),
                                        ) {
                                            Text(
                                                text = "New group",
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    color = UndertoneTextPrimary,
                                                    fontWeight = FontWeight.Medium,
                                                ),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        itemsIndexed(
                            items = filteredRooms,
                            key = { _, room -> "room_${room.roomId}" },
                        ) { _, room ->
                            ChatRoomRow(
                                room = room,
                                onClick = {
                                    scope.launch { openRoom(room.roomId) }
                                },
                            )
                        }
                    }
                }
            }

            if (showMiniBar) {
                FloatingPreviewMiniBar(
                    providerLabel = previewState.providerLabel,
                    isLoading = previewState.isLoading,
                    progress = previewState.progress,
                    trackTitle = previewState.trackTitle,
                    trackArtist = previewState.trackArtist,
                    coverUrl = previewState.coverUrl,
                    isPaused = previewState.isPaused,
                    onPauseOrResume = { previewPlayer.pauseOrResume() },
                    onStop = { previewPlayer.stop() },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(start = 12.dp, end = 12.dp, bottom = 86.dp),
                )
            }
        }
    }

    if (showNewMessageModal) {
        NewDmModal(
            friends = friends,
            onSelectFriend = { friend ->
                showNewMessageModal = false
                scope.launch {
                    socialRepository.openOrCreateDm(friend.userId)
                        .onSuccess { roomId ->
                            refreshRooms(silent = true)
                            openRoom(roomId)
                        }
                        .onFailure { errorMessage = it.message ?: "Could not open chat." }
                }
            },
            onDismiss = { showNewMessageModal = false },
        )
    }

    if (showNewGroupModal) {
        NewGroupModal(
            friends = friends,
            onCreateGroup = { name, subtitle, memberIds ->
                scope.launch {
                    socialRepository.createChatGroup(name, subtitle, memberIds)
                        .onSuccess { roomId ->
                            showNewGroupModal = false
                            refreshRooms(silent = true)
                            openRoom(roomId)
                        }
                        .onFailure { errorMessage = it.message ?: "Could not create group." }
                }
            },
            onDismiss = { showNewGroupModal = false },
        )
    }
    }
    }
}

@Composable
private fun ChatRoomRow(
    room: ChatRoomSummary,
    onClick: () -> Unit,
) {
    val isGroup = room.kind.equals("group", ignoreCase = true)
    val isLive = room.liveCount > 0
    val hasUnread = room.unreadCount > 0

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(UndertoneRadius.Card))
            .background(UndertoneSurface)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(if (isGroup) 14.dp else 22.dp))
                .background(if (isLive || hasUnread) UndertoneAccentMuted else UndertoneSurfaceHigh),
        ) {
            if (isGroup) {
                Icon(
                    imageVector = Icons.Rounded.Group,
                    contentDescription = null,
                    tint = if (isLive || hasUnread) UndertonePrimary else UndertoneTextPrimary,
                    modifier = Modifier.size(20.dp),
                )
            } else {
                Text(
                    text = room.title.take(1).uppercase(),
                    style = MaterialTheme.typography.titleMedium.copy(
                        color = if (isLive || hasUnread) UndertonePrimary else UndertoneTextPrimary,
                        fontWeight = FontWeight.SemiBold,
                    ),
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = room.title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        color = UndertoneTextPrimary,
                        fontWeight = if (hasUnread) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (isLive) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(UndertoneAccentMuted)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        LiveSignalBars(
                            color = UndertonePrimary,
                            isAnimating = true,
                            barCount = 3,
                            barWidth = 1.5.dp,
                            barSpacing = 1.5.dp,
                            height = 8.dp,
                        )
                        if (isGroup) {
                            Text(
                                text = "${room.liveCount}",
                                style = UndertoneMonoStyle.copy(
                                    fontSize = 9.sp,
                                    color = UndertonePrimary,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(3.dp))
            val preview = room.lastMessagePreview.ifBlank {
                if (isGroup && room.subtitle.isNotBlank()) room.subtitle
                else if (isGroup) "${room.memberCount} members"
                else "@${room.peerUsername.orEmpty()}"
            }
            Text(
                text = preview,
                style = MaterialTheme.typography.bodySmall.copy(
                    color = if (hasUnread) UndertoneTextPrimary else UndertoneTextSecondary,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (room.lastMessageAtEpochMs > 0L) {
                Text(
                    text = formatRelativeTimeCompact(room.lastMessageAtEpochMs),
                    style = UndertoneMonoStyle.copy(
                        fontSize = 10.sp,
                        color = if (hasUnread) UndertonePrimary else UndertoneTextTertiary,
                    ),
                )
            }
            if (hasUnread) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(UndertonePrimary)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = if (room.unreadCount > 99) "99+" else room.unreadCount.toString(),
                        style = UndertoneMonoStyle.copy(
                            fontSize = 10.sp,
                            lineHeight = 12.sp,
                            color = UndertoneOnPrimary,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun NewDmModal(
    friends: List<FriendSummary>,
    onSelectFriend: (FriendSummary) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(friends, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) friends
        else friends.filter {
            it.username.lowercase().contains(q) ||
                it.displayName.orEmpty().lowercase().contains(q)
        }
    }
    UndertoneModal(
        onDismissRequest = onDismiss,
        eyebrow = "NEW MESSAGE",
        title = "Pick a friend",
        dismissLabel = "Cancel",
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (friends.isEmpty()) {
                Text(
                    text = "Add friends in your Circle first to start a direct message.",
                    style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                )
            } else {
                UndertoneSearchField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "Search friends...",
                )
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                ) {
                    itemsIndexed(filtered, key = { _, f -> "dm_${f.userId}" }) { _, friend ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(UndertoneRadius.Control))
                                .background(UndertoneBg)
                                .clickable { onSelectFriend(friend) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(UndertoneSurfaceHigh),
                            ) {
                                Text(
                                    text = (friend.displayName ?: friend.username).take(1).uppercase(),
                                    style = MaterialTheme.typography.titleSmall.copy(color = UndertoneTextPrimary),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = friend.displayName ?: friend.username,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = UndertoneTextPrimary,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                )
                                Text(
                                    text = "@${friend.username}",
                                    style = UndertoneMonoStyle.copy(
                                        fontSize = 10.sp,
                                        color = UndertoneTextSecondary,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NewGroupModal(
    friends: List<FriendSummary>,
    onCreateGroup: (name: String, subtitle: String, memberIds: List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var subtitle by remember { mutableStateOf("") }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    UndertoneModal(
        onDismissRequest = onDismiss,
        eyebrow = "NAMED GROUP",
        title = "New listening group",
        confirmLabel = "Create",
        dismissLabel = "Cancel",
        confirmEnabled = name.trim().isNotEmpty(),
        onConfirm = {
            onCreateGroup(name.trim(), subtitle.trim(), selectedIds.toList())
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OndaTextInput(
                label = "Group name",
                value = name,
                onValueChange = { name = it },
                placeholder = "Group name",
                maxLength = 48,
            )
            OndaTextInput(
                label = "Subtitle (optional)",
                value = subtitle,
                onValueChange = { subtitle = it },
                placeholder = "Short description",
                maxLength = 80,
            )
            if (friends.isNotEmpty()) {
                Text(
                    text = "INVITE FRIENDS (${selectedIds.size})",
                    style = UndertoneLabelStyle.copy(
                        fontSize = 9.sp,
                        color = UndertoneTextTertiary,
                    ),
                )
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp),
                ) {
                    itemsIndexed(friends, key = { _, f -> "grp_${f.userId}" }) { _, friend ->
                        val checked = friend.userId in selectedIds
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(UndertoneRadius.Control))
                                .background(if (checked) UndertoneAccentMuted else UndertoneBg)
                                .clickable {
                                    selectedIds = if (checked) {
                                        selectedIds - friend.userId
                                    } else {
                                        selectedIds + friend.userId
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = friend.displayName ?: friend.username,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = UndertoneTextPrimary,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                )
                                Text(
                                    text = "@${friend.username}",
                                    style = UndertoneMonoStyle.copy(
                                        fontSize = 10.sp,
                                        color = UndertoneTextSecondary,
                                    ),
                                )
                            }
                            if (checked) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected",
                                    tint = UndertonePrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupInfoModal(
    room: ChatRoomSummary,
    allFriends: List<FriendSummary>,
    onOpenProfile: (String) -> Unit,
    onUpdateGroup: (name: String, subtitle: String) -> Unit,
    onAddMembers: (List<String>) -> Unit,
    onLeaveGroup: () -> Unit,
    onDismiss: () -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    var name by remember(room.title) { mutableStateOf(room.title) }
    var subtitle by remember(room.subtitle) { mutableStateOf(room.subtitle) }
    var confirmLeave by remember { mutableStateOf(false) }

    val existingIds = remember(room.members) { room.members.map { it.userId }.toSet() }
    val invitableFriends = remember(allFriends, existingIds) {
        allFriends.filter { it.userId !in existingIds }
    }

    if (confirmLeave) {
        UndertoneModal(
            onDismissRequest = { confirmLeave = false },
            eyebrow = "GROUP",
            title = "Leave \"${room.title}\"?",
            confirmLabel = "Leave",
            dismissLabel = "Cancel",
            isDestructive = true,
            onConfirm = {
                confirmLeave = false
                onLeaveGroup()
            },
        ) {
            Text(
                text = "You won't receive new messages from this group unless someone adds you back.",
                style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
            )
        }
        return
    }

    UndertoneModal(
        onDismissRequest = onDismiss,
        eyebrow = "GROUP INFO",
        title = if (editing) "Edit group" else room.title,
        dismissLabel = if (editing) "Cancel" else "Close",
        onDismissClick = {
            if (editing) editing = false else onDismiss()
        },
        confirmLabel = if (editing) "Save" else null,
        confirmEnabled = name.trim().isNotEmpty(),
        onConfirm = if (editing) {
            { onUpdateGroup(name.trim(), subtitle.trim()) }
        } else {
            null
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (editing) {
                OndaTextInput(
                    label = "Group name",
                    value = name,
                    onValueChange = { name = it },
                    placeholder = "Group name",
                    maxLength = 48,
                )
                OndaTextInput(
                    label = "Subtitle",
                    value = subtitle,
                    onValueChange = { subtitle = it },
                    placeholder = "Optional vibe subtitle",
                    maxLength = 80,
                )
            } else {
                if (room.subtitle.isNotBlank()) {
                    Text(
                        text = room.subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(UndertoneRadius.Pill))
                            .background(UndertoneSurfaceHigh)
                            .clickable { editing = true }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = null,
                            tint = UndertoneTextPrimary,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = "Edit",
                            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextPrimary),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(UndertoneRadius.Pill))
                            .background(UndertoneErrorMuted)
                            .clickable { confirmLeave = true }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = "Leave group",
                            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneError),
                        )
                    }
                }

                Text(
                    text = "MEMBERS (${room.members.size})",
                    style = UndertoneLabelStyle.copy(
                        fontSize = 9.sp,
                        color = UndertoneTextTertiary,
                    ),
                )
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 180.dp),
                ) {
                    itemsIndexed(room.members, key = { _, m -> "m_${m.userId}" }) { _, member ->
                        GroupMemberRow(
                            member = member,
                            onClick = { onOpenProfile(member.userId) },
                        )
                    }
                }

                if (invitableFriends.isNotEmpty()) {
                    Text(
                        text = "ADD FRIENDS",
                        style = UndertoneLabelStyle.copy(
                            fontSize = 9.sp,
                            color = UndertoneTextTertiary,
                        ),
                    )
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 120.dp),
                    ) {
                        itemsIndexed(invitableFriends, key = { _, f -> "inv_${f.userId}" }) { _, friend ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(UndertoneRadius.Control))
                                    .background(UndertoneBg)
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    text = friend.displayName ?: friend.username,
                                    style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextPrimary),
                                    modifier = Modifier.weight(1f),
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(UndertoneAccentMuted)
                                        .clickable { onAddMembers(listOf(friend.userId)) }
                                        .padding(horizontal = 9.dp, vertical = 4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PersonAdd,
                                        contentDescription = null,
                                        tint = UndertonePrimary,
                                        modifier = Modifier.size(12.dp),
                                    )
                                    Text(
                                        text = "Add",
                                        style = UndertoneLabelStyle.copy(
                                            fontSize = 9.sp,
                                            color = UndertonePrimary,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupMemberRow(
    member: ChatMemberSummary,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(UndertoneRadius.Control))
            .background(UndertoneBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = member.displayName ?: member.username,
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = UndertoneTextPrimary,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (member.role.equals("admin", ignoreCase = true)) {
                    Text(
                        text = "ADMIN",
                        style = UndertoneLabelStyle.copy(
                            fontSize = 8.sp,
                            color = UndertoneTextTertiary,
                        ),
                    )
                }
            }
            val sub = if (member.isLive && !member.liveTrackTitle.isNullOrBlank()) {
                "${member.liveTrackTitle} \u2014 ${member.liveTrackArtist.orEmpty()}"
            } else {
                "@${member.username}"
            }
            Text(
                text = sub,
                style = UndertoneMonoStyle.copy(
                    fontSize = 10.sp,
                    color = if (member.isLive) UndertonePrimary else UndertoneTextSecondary,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (member.isLive) {
            LiveSignalBars(
                color = UndertonePrimary,
                isAnimating = true,
                barCount = 3,
                height = 10.dp,
            )
        }
    }
}

private fun isSameDay(aMs: Long, bMs: Long): Boolean {
    if (aMs <= 0L || bMs <= 0L) return true
    val calA = Calendar.getInstance().apply { timeInMillis = aMs }
    val calB = Calendar.getInstance().apply { timeInMillis = bMs }
    return calA.get(Calendar.YEAR) == calB.get(Calendar.YEAR) &&
        calA.get(Calendar.DAY_OF_YEAR) == calB.get(Calendar.DAY_OF_YEAR)
}

private fun formatDayLabel(epochMs: Long): String {
    val cal = Calendar.getInstance().apply { timeInMillis = epochMs }
    val now = Calendar.getInstance()
    return when {
        cal.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
            cal.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR) -> "Today"
        cal.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
            cal.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR) - 1 -> "Yesterday"
        else -> SimpleDateFormat("MMM d", Locale.US).format(Date(epochMs))
    }
}

private fun formatTimeHhMm(epochMs: Long): String =
    SimpleDateFormat("HH:mm", Locale.US).format(Date(epochMs))
