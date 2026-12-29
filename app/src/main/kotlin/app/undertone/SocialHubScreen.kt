package app.undertone

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.undertone.core.domain.repository.FeedRepository
import app.undertone.core.domain.repository.FriendsRepository
import app.undertone.core.domain.repository.SettingsRepository
import app.undertone.core.domain.repository.SocialRepository
import app.undertone.core.model.ChatRoomSummary
import app.undertone.core.model.FeedDisplayStatus
import app.undertone.core.model.FeedItem
import app.undertone.core.model.FriendRequestItem
import app.undertone.core.model.FriendSummary
import app.undertone.core.model.TrackSummary
import app.undertone.core.player.PreviewPlayer
import app.undertone.core.ui.LiveSignalBars
import app.undertone.core.ui.UndertoneAccentMuted
import app.undertone.core.ui.UndertoneBg
import app.undertone.core.ui.UndertoneCircleIconButton
import app.undertone.core.ui.UndertoneHairline
import app.undertone.core.ui.UndertoneHeader
import app.undertone.core.ui.UndertoneLabelStyle
import app.undertone.core.ui.UndertoneOnPrimary
import app.undertone.core.ui.UndertonePrimary
import app.undertone.core.ui.UndertoneRadius
import app.undertone.core.ui.UndertoneSegmentedBar
import app.undertone.core.ui.UndertoneSurface
import app.undertone.core.ui.UndertoneSurfaceHigh
import app.undertone.core.ui.UndertoneTextPrimary
import app.undertone.core.ui.UndertoneTextSecondary
import app.undertone.core.ui.UndertoneTextTertiary
import app.undertone.feature.chat.ChatScreen
import app.undertone.feature.friends.FriendsScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Unified Friends hub: combines live listening friends strip, incoming friend requests,
 * Chats & Groups inbox, and People directory inside one cohesive Onda screen.
 */
@Composable
fun SocialHubScreen(
    socialRepository: SocialRepository,
    friendsRepository: FriendsRepository,
    feedRepository: FeedRepository,
    settingsRepository: SettingsRepository,
    previewPlayer: PreviewPlayer,
    currentUserId: String?,
    isSignedIn: Boolean,
    initialRoomId: String? = null,
    onRoomOpened: () -> Unit = {},
    initialSegment: String? = null,
    onSegmentOpened: () -> Unit = {},
    pendingSharedTrack: TrackSummary? = null,
    onConsumePendingSharedTrack: () -> Unit = {},
    unreadChatCount: Int = 0,
    onUnreadCountChanged: (Int) -> Unit = {},
    onRequestsCountChanged: (Int) -> Unit = {},
    onConversationOpenChange: (Boolean) -> Unit = {},
    onOpenProfile: (String) -> Unit = {},
    onOpenAuth: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    var segment by rememberSaveable { mutableStateOf("chats") }
    var isConversationOpen by remember { mutableStateOf(false) }
    var friends by remember { mutableStateOf<List<FriendSummary>>(emptyList()) }
    var requests by remember { mutableStateOf<List<FriendRequestItem>>(emptyList()) }
    var cachedRooms by remember { mutableStateOf<List<ChatRoomSummary>>(emptyList()) }
    var hasLoadedRooms by remember { mutableStateOf(false) }
    var feedByUser by remember { mutableStateOf<Map<String, FeedItem>>(emptyMap()) }
    var openingRoomId by remember { mutableStateOf<String?>(null) }

    var newGroupTrigger by remember { mutableIntStateOf(0) }
    var newMessageTrigger by remember { mutableIntStateOf(0) }
    var inviteTrigger by remember { mutableIntStateOf(0) }
    var refreshTrigger by remember { mutableIntStateOf(0) }

    suspend fun loadHubData() {
        if (!isSignedIn) {
            friends = emptyList()
            requests = emptyList()
            cachedRooms = emptyList()
            hasLoadedRooms = false
            feedByUser = emptyMap()
            onRequestsCountChanged(0)
            return
        }
        friendsRepository.listFriends().onSuccess { friends = it }
        friendsRepository.listRequests().onSuccess { list ->
            requests = list
            onRequestsCountChanged(list.count { it.incoming })
        }
        feedRepository.getFeed().onSuccess { page ->
            feedByUser = page.items.associateBy { it.userId }
        }
    }

    LaunchedEffect(lifecycle, isSignedIn) {
        if (!isSignedIn) {
            loadHubData()
            return@LaunchedEffect
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            loadHubData()
            while (true) {
                delay(15_000L)
                loadHubData()
            }
        }
    }

    // If a share-to-chat track arrives, jump directly to Chats
    LaunchedEffect(pendingSharedTrack) {
        if (pendingSharedTrack != null) {
            segment = "chats"
        }
    }

    LaunchedEffect(initialSegment) {
        if (!initialSegment.isNullOrBlank()) {
            segment = initialSegment
            onSegmentOpened()
        }
    }

    val openDmWith: (String) -> Unit = { friendId ->
        scope.launch {
            socialRepository.openOrCreateDm(friendId).onSuccess { roomId ->
                segment = "chats"
                openingRoomId = roomId
            }
        }
    }

    val incomingRequests = remember(requests) { requests.filter { it.incoming } }
    val sortedFriends = remember(friends, feedByUser) {
        friends.sortedWith(
            compareByDescending<FriendSummary> {
                if (feedByUser[it.userId]?.displayStatus == FeedDisplayStatus.LISTENING_NOW) 1 else 0
            }.thenBy { (it.displayName ?: it.username).lowercase() },
        )
    }
    val liveCount = remember(friends, feedByUser) {
        friends.count { feedByUser[it.userId]?.displayStatus == FeedDisplayStatus.LISTENING_NOW }
    }

    val headerSubtitle = remember(friends.size, liveCount, unreadChatCount) {
        val parts = mutableListOf<String>()
        if (liveCount > 0) parts.add("$liveCount live")
        if (unreadChatCount > 0) parts.add("$unreadChatCount unread")
        if (parts.isEmpty()) parts.add("${friends.size} in circle")
        parts.joinToString(" · ")
    }

    val effectiveInitialRoom = openingRoomId ?: initialRoomId

    if (!isSignedIn) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(UndertoneBg),
        ) {
            UndertoneHeader(
                title = "Friends",
                subtitle = "sign in to connect",
                showBottomDivider = false,
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(UndertoneSurface)
                    .padding(20.dp),
            ) {
                Text(
                    text = "CIRCLE & CHAT",
                    style = UndertoneLabelStyle.copy(color = UndertonePrimary),
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Listen & chat with friends",
                    style = MaterialTheme.typography.titleLarge.copy(color = UndertoneTextPrimary),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Sign in to see what friends are playing live, send playable tracks in DMs or groups, and add friends by username or invite link.",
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
        return
    }

    val hubTopContent: @Composable () -> Unit = {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 6.dp),
        ) {
            // Horizontal Live Listening Friends Strip (live first, 1-tap opens DM)
            if (sortedFriends.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    items(sortedFriends, key = { "live_chip_${it.userId}" }) { friend ->
                        val feed = feedByUser[friend.userId]
                        val isLive = feed?.displayStatus == FeedDisplayStatus.LISTENING_NOW
                        val displayLabel = friend.displayName?.takeIf { it.isNotBlank() } ?: friend.username
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .widthIn(min = 112.dp, max = 168.dp)
                                .clip(RoundedCornerShape(UndertoneRadius.Pill))
                                .background(if (isLive) UndertoneAccentMuted.copy(alpha = 0.72f) else UndertoneSurface)
                                .border(
                                    width = 1.dp,
                                    color = if (isLive) UndertonePrimary.copy(alpha = 0.35f) else UndertoneHairline,
                                    shape = RoundedCornerShape(UndertoneRadius.Pill),
                                )
                                .clickable { openDmWith(friend.userId) }
                                .padding(start = 7.dp, end = 12.dp, top = 7.dp, bottom = 7.dp),
                        ) {
                            Box(modifier = Modifier.size(30.dp)) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape)
                                        .background(if (isLive) UndertoneAccentMuted else UndertoneSurfaceHigh)
                                        .border(
                                            width = if (isLive) 1.5.dp else 0.dp,
                                            color = if (isLive) UndertonePrimary else UndertoneHairline,
                                            shape = CircleShape,
                                        ),
                                ) {
                                    Text(
                                        text = displayLabel.take(1).uppercase(),
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            color = if (isLive) UndertonePrimary else UndertoneTextPrimary,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.sp,
                                        ),
                                    )
                                }
                                if (isLive) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .offset(x = 1.dp, y = 1.dp)
                                            .size(9.dp)
                                            .clip(CircleShape)
                                            .background(UndertonePrimary)
                                            .border(1.5.dp, UndertoneBg, CircleShape),
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = displayLabel,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            color = UndertoneTextPrimary,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 12.sp,
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (isLive) {
                                        LiveSignalBars(
                                            color = UndertonePrimary,
                                            isAnimating = true,
                                            barCount = 3,
                                            height = 8.dp,
                                        )
                                    }
                                }
                                Text(
                                    text = if (isLive && !feed?.track?.title.isNullOrBlank()) {
                                        feed!!.track.title
                                    } else {
                                        "@${friend.username}"
                                    },
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = if (isLive) UndertonePrimary else UndertoneTextTertiary,
                                        fontSize = 10.sp,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // Inline Incoming Friend Request Banner
            if (incomingRequests.isNotEmpty()) {
                val first = incomingRequests.first()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(UndertoneRadius.Card))
                        .background(UndertoneAccentMuted)
                        .border(1.dp, UndertonePrimary.copy(alpha = 0.24f), RoundedCornerShape(UndertoneRadius.Card))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (incomingRequests.size == 1) {
                                "FRIEND REQUEST"
                            } else {
                                "${incomingRequests.size} FRIEND REQUESTS"
                            },
                            style = UndertoneLabelStyle.copy(
                                color = UndertonePrimary,
                                fontSize = 9.sp,
                            ),
                        )
                        Text(
                            text = "${first.displayName ?: first.username} @${first.username}",
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = UndertoneTextPrimary,
                                fontWeight = FontWeight.Medium,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(UndertoneSurfaceHigh)
                                .clickable {
                                    scope.launch {
                                        friendsRepository.respondFriendRequest(first.userId, accept = false)
                                        loadHubData()
                                    }
                                },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Decline request",
                                tint = UndertoneTextSecondary,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(UndertoneRadius.Pill))
                                .background(UndertonePrimary)
                                .clickable {
                                    scope.launch {
                                        friendsRepository.respondFriendRequest(first.userId, accept = true)
                                        loadHubData()
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = UndertoneOnPrimary,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = "Accept",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = UndertoneOnPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                            )
                        }
                    }
                }
            }

            // Clean Chats | People Segmented Switch
            val chatsLabel = if (unreadChatCount > 0) "Chats ($unreadChatCount)" else "Chats"
            val peopleLabel = if (incomingRequests.isNotEmpty()) "People (${incomingRequests.size})" else "People"
            UndertoneSegmentedBar(
                options = listOf(
                    "chats" to chatsLabel,
                    "people" to peopleLabel,
                ),
                selected = segment,
                onSelect = { segment = it },
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(UndertoneBg),
    ) {
        if (!isConversationOpen) {
            UndertoneHeader(
                title = "Friends",
                subtitle = headerSubtitle,
                isLive = liveCount > 0 || unreadChatCount > 0,
                showStatusDot = liveCount > 0,
                showBottomDivider = false,
                actions = {
                    UndertoneCircleIconButton(
                        onClick = {
                            segment = "chats"
                            newMessageTrigger += 1
                        },
                        icon = Icons.Rounded.Add,
                        contentDescription = "New message",
                        containerColor = UndertoneAccentMuted,
                        tint = UndertonePrimary,
                    )
                    UndertoneCircleIconButton(
                        onClick = {
                            segment = "chats"
                            newGroupTrigger += 1
                        },
                        icon = Icons.Rounded.GroupAdd,
                        contentDescription = "New group",
                    )
                    UndertoneCircleIconButton(
                        onClick = {
                            segment = "people"
                            inviteTrigger += 1
                        },
                        icon = Icons.Rounded.QrCode2,
                        contentDescription = "Invite friends",
                    )
                    UndertoneCircleIconButton(
                        onClick = {
                            refreshTrigger += 1
                            scope.launch { loadHubData() }
                        },
                        icon = Icons.Rounded.Refresh,
                        contentDescription = "Refresh",
                    )
                },
            )
        }

        Box(modifier = Modifier.weight(1f)) {
            if (segment == "chats" || isConversationOpen) {
                ChatScreen(
                    socialRepository = socialRepository,
                    friendsRepository = friendsRepository,
                    settingsRepository = settingsRepository,
                    previewPlayer = previewPlayer,
                    currentUserId = currentUserId,
                    isSignedIn = isSignedIn,
                    initialRoomId = effectiveInitialRoom,
                    onRoomOpened = {
                        openingRoomId = null
                        onRoomOpened()
                    },
                    pendingSharedTrack = pendingSharedTrack,
                    onConsumePendingSharedTrack = onConsumePendingSharedTrack,
                    onUnreadCountChanged = onUnreadCountChanged,
                    onConversationOpenChange = { open ->
                        isConversationOpen = open
                        onConversationOpenChange(open)
                    },
                    onOpenProfile = onOpenProfile,
                    onOpenAuth = onOpenAuth,
                    embedded = true,
                    newGroupTrigger = newGroupTrigger,
                    newMessageTrigger = newMessageTrigger,
                    refreshTrigger = refreshTrigger,
                    initialRooms = cachedRooms,
                    hasLoadedRoomsInitially = hasLoadedRooms,
                    onRoomsLoaded = { loaded ->
                        cachedRooms = loaded
                        hasLoadedRooms = true
                    },
                    topContent = hubTopContent,
                )
            } else {
                FriendsScreen(
                    friendsRepository = friendsRepository,
                    onOpenProfile = onOpenProfile,
                    currentUserId = currentUserId,
                    onRequestsCountChanged = onRequestsCountChanged,
                    feedRepository = feedRepository,
                    onOpenAuth = onOpenAuth,
                    onMessageFriend = openDmWith,
                    embedded = true,
                    inviteTrigger = inviteTrigger,
                    refreshTrigger = refreshTrigger,
                    topContent = hubTopContent,
                )
            }
        }
    }
}
