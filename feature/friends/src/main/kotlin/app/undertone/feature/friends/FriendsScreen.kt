package app.undertone.feature.friends

import android.content.Intent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.undertone.core.domain.repository.FeedRepository
import app.undertone.core.domain.repository.FriendsRepository
import app.undertone.core.model.FeedDisplayStatus
import app.undertone.core.model.FeedItem
import app.undertone.core.model.FriendRequestItem
import app.undertone.core.model.FriendSummary
import app.undertone.core.ui.LiveSignalBars
import app.undertone.core.ui.QrCodeCanvas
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
import app.undertone.core.ui.UndertoneSection
import app.undertone.core.ui.UndertoneSegmentedBar
import app.undertone.core.ui.UndertoneSpacing
import app.undertone.core.ui.UndertoneSurface
import app.undertone.core.ui.UndertoneSurfaceHigh
import app.undertone.core.ui.UndertoneTextPrimary
import app.undertone.core.ui.UndertoneTextSecondary
import app.undertone.core.ui.UndertoneTextTertiary
import app.undertone.core.ui.UndertoneWarning
import app.undertone.core.ui.UndertoneWarningMuted
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class InviteModalTab {
    SEND,
    REDEEM,
}

private enum class AvatarTone {
    IDLE,
    LIVE,
    PAUSED,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FriendsScreen(
    friendsRepository: FriendsRepository,
    onOpenProfile: (String) -> Unit,
    currentUserId: String? = null,
    onRequestsCountChanged: (Int) -> Unit = {},
    feedRepository: FeedRepository? = null,
    onOpenAuth: () -> Unit = {},
    onMessageFriend: ((String) -> Unit)? = null,
    embedded: Boolean = false,
    inviteTrigger: Int = 0,
    refreshTrigger: Int = 0,
    initialFriends: List<FriendSummary> = emptyList(),
    initialRequests: List<FriendRequestItem> = emptyList(),
    initialFeedByUser: Map<String, FeedItem> = emptyMap(),
    hasLoadedInitially: Boolean = false,
    onDataChanged: (List<FriendSummary>, List<FriendRequestItem>) -> Unit = { _, _ -> },
    topContent: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val isSignedIn = !currentUserId.isNullOrBlank()

    var friends by remember { mutableStateOf(initialFriends) }
    var requests by remember { mutableStateOf(initialRequests) }
    var feedByUser by remember { mutableStateOf(initialFeedByUser) }
    var hasLoaded by remember {
        mutableStateOf(hasLoadedInitially || initialFriends.isNotEmpty() || initialRequests.isNotEmpty())
    }
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<FriendSummary>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }

    var showInviteModal by remember { mutableStateOf(false) }
    var inviteTab by remember { mutableStateOf(InviteModalTab.SEND) }
    var inviteUrl by remember { mutableStateOf<String?>(null) }
    var isLoadingInvite by remember { mutableStateOf(false) }
    var inviteError by remember { mutableStateOf<String?>(null) }
    var copiedInvite by remember { mutableStateOf(false) }

    var inviteCodeInput by remember { mutableStateOf("") }
    var isRedeeming by remember { mutableStateOf(false) }
    var redeemError by remember { mutableStateOf<String?>(null) }

    var feedback by remember { mutableStateOf<String?>(null) }
    var feedbackIsError by remember { mutableStateOf(false) }
    var isRefreshing by remember { mutableStateOf(false) }

    suspend fun load() {
        try {
            coroutineScope {
                val friendsDef = async { friendsRepository.listFriends() }
                val requestsDef = async { friendsRepository.listRequests() }
                val feedDef = feedRepository?.let { repo -> async { repo.getFeed() } }

                friendsDef.await().onSuccess { friends = it }
                requestsDef.await().onSuccess {
                    requests = it
                    onRequestsCountChanged(it.count { r -> r.incoming })
                }
                feedDef?.await()?.onSuccess { page ->
                    feedByUser = page.items.associateBy { it.userId }
                }
            }
            hasLoaded = true
            onDataChanged(friends, requests)
        } finally {
            isRefreshing = false
        }
    }

    suspend fun fetchInviteLink() {
        if (isLoadingInvite) return
        isLoadingInvite = true
        inviteError = null
        friendsRepository.createInviteLink()
            .onSuccess { url ->
                inviteUrl = url
                copiedInvite = false
            }
            .onFailure { err ->
                inviteError = err.message ?: "Could not generate invite link."
            }
        isLoadingInvite = false
    }

    fun openInviteModal(initialTab: InviteModalTab = InviteModalTab.SEND) {
        inviteTab = initialTab
        redeemError = null
        showInviteModal = true
    }

    fun closeInviteModal() {
        showInviteModal = false
        copiedInvite = false
        redeemError = null
    }

    fun submitInviteCode() {
        val cleaned = inviteCodeInput
            .trim()
            .trimEnd('/')
            .substringAfterLast('/')
            .substringBefore('?')
            .substringBefore('#')
            .trim()
        if (cleaned.isEmpty() || isRedeeming) return
        scope.launch {
            isRedeeming = true
            redeemError = null
            friendsRepository.redeemInviteCode(cleaned)
                .onSuccess {
                    inviteCodeInput = ""
                    closeInviteModal()
                    feedbackIsError = false
                    feedback = "Invite accepted. Your circle has been updated."
                    load()
                }
                .onFailure { err ->
                    redeemError = err.message ?: "This code is invalid or has expired."
                }
            isRedeeming = false
        }
    }

    LaunchedEffect(initialFriends, initialRequests, initialFeedByUser, hasLoadedInitially) {
        if (embedded) {
            if (initialFriends.isNotEmpty() || hasLoadedInitially) {
                friends = initialFriends
            }
            if (initialRequests.isNotEmpty() || hasLoadedInitially) {
                requests = initialRequests
            }
            if (initialFeedByUser.isNotEmpty() || hasLoadedInitially) {
                feedByUser = initialFeedByUser
            }
            if (hasLoadedInitially || initialFriends.isNotEmpty() || initialRequests.isNotEmpty()) {
                hasLoaded = true
            }
        }
    }

    LaunchedEffect(isSignedIn) {
        if (isSignedIn) {
            if (!embedded || !hasLoadedInitially) {
                load()
            }
        } else {
            friends = emptyList()
            requests = emptyList()
            feedByUser = emptyMap()
            hasLoaded = false
            onRequestsCountChanged(0)
        }
    }

    LaunchedEffect(searchQuery) {
        val q = searchQuery.trim()
        if (q.length >= 2) {
            isSearching = true
            delay(250L)
            friendsRepository.searchUsers(q)
                .onSuccess { list ->
                    searchResults = list.filter { it.userId != currentUserId }
                }
                .onFailure {
                    searchResults = emptyList()
                }
            isSearching = false
        } else {
            searchResults = emptyList()
            isSearching = false
        }
    }

    LaunchedEffect(showInviteModal, inviteTab) {
        if (showInviteModal && inviteTab == InviteModalTab.SEND && inviteUrl == null && !isLoadingInvite && inviteError == null) {
            fetchInviteLink()
        }
    }

    LaunchedEffect(copiedInvite) {
        if (copiedInvite) {
            delay(2200L)
            copiedInvite = false
        }
    }

    LaunchedEffect(inviteTrigger) {
        if (inviteTrigger > 0 && isSignedIn) {
            openInviteModal(InviteModalTab.SEND)
        }
    }

    LaunchedEffect(refreshTrigger) {
        if (refreshTrigger > 0 && isSignedIn) {
            isRefreshing = true
            load()
        }
    }

    val friendIds = remember(friends) { friends.map { it.userId }.toSet() }
    val incomingRequestIds = remember(requests) { requests.filter { it.incoming }.map { it.userId }.toSet() }
    val outgoingRequestIds = remember(requests) { requests.filter { !it.incoming }.map { it.userId }.toSet() }
    val incomingRequests = remember(requests) { requests.filter { it.incoming } }
    val outgoingRequests = remember(requests) { requests.filter { !it.incoming } }

    val sortedFriends = remember(friends, feedByUser) {
        friends.sortedBy { friend ->
            when (feedByUser[friend.userId]?.displayStatus) {
                FeedDisplayStatus.LISTENING_NOW -> 0
                FeedDisplayStatus.PAUSED -> 1
                null -> 3
                else -> 2
            }
        }
    }
    val liveCount = remember(friends, feedByUser) {
        friends.count { feedByUser[it.userId]?.displayStatus == FeedDisplayStatus.LISTENING_NOW }
    }
    val headerSubtitle = remember(friends.size, liveCount) {
        if (liveCount > 0) {
            "${friends.size} in circle · $liveCount live"
        } else {
            "${friends.size} in circle"
        }
    }

    Scaffold(
        containerColor = UndertoneBg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            if (!embedded) {
                UndertoneHeader(
                    title = "Friends",
                    subtitle = if (isSignedIn) headerSubtitle else "sign in to connect",
                    isLive = isSignedIn && liveCount > 0,
                    showBottomDivider = false,
                    actions = {
                        if (isSignedIn) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .padding(end = UndertoneSpacing.Xs)
                                    .heightIn(min = 36.dp)
                                    .clip(CircleShape)
                                    .background(UndertoneAccentMuted)
                                    .clickable { openInviteModal(InviteModalTab.SEND) }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.QrCode2,
                                    contentDescription = null,
                                    tint = UndertonePrimary,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = "Invite",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        color = UndertonePrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp,
                                        letterSpacing = 0.2.sp,
                                    ),
                                    maxLines = 1,
                                )
                            }
                        }
                    },
                )
            }
        },
    ) { padding ->
        if (!isSignedIn) {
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
                        text = "CIRCLE",
                        style = UndertoneLabelStyle.copy(color = UndertonePrimary),
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Build your listening circle",
                        style = MaterialTheme.typography.titleLarge.copy(color = UndertoneTextPrimary),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Create an account or sign in to add friends by @username, share QR invite links, and see when someone is listening live.",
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
            return@Scaffold
        }
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = {
                isRefreshing = true
                scope.launch { load() }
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
                    bottom = 100.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(UndertoneSpacing.SectionGap),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (topContent != null) {
                    item(key = "embedded_top_content") {
                        topContent()
                    }
                }
                item(key = "search_bar") {
                    UndertoneSearchField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = "Search by name or @username...",
                        onClear = { searchQuery = "" },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    )
                }

                feedback?.let { msg ->
                    item(key = "feedback_banner") {
                        FeedbackBanner(
                            message = msg,
                            isError = feedbackIsError,
                            onDismiss = { feedback = null },
                        )
                    }
                }

                val trimmedQuery = searchQuery.trim()
                if (trimmedQuery.length >= 2) {
                    item(key = "search_results_section") {
                        UndertoneSection(
                            title = "Search results",
                            trailingLabel = when {
                                isSearching -> "Searching"
                                else -> searchResults.size.toString()
                            },
                        ) {
                            when {
                                isSearching -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = UndertoneSpacing.CardPadding, vertical = 14.dp),
                                    ) {
                                        CircularProgressIndicator(
                                            strokeWidth = 2.dp,
                                            color = UndertonePrimary,
                                            trackColor = UndertoneHairline,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = "Searching \"$trimmedQuery\"...",
                                            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                                        )
                                    }
                                }

                                searchResults.isEmpty() -> {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = UndertoneSpacing.CardPadding, vertical = 16.dp),
                                    ) {
                                        Text(
                                            text = "No users found for \"$trimmedQuery\"",
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                color = UndertoneTextPrimary,
                                                fontWeight = FontWeight.Medium,
                                            ),
                                        )
                                        Text(
                                            text = "Double-check the spelling or share an invite link instead.",
                                            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                                        )
                                    }
                                }

                                else -> {
                                    searchResults.forEachIndexed { index, user ->
                                        val alreadyFriend = user.userId in friendIds
                                        val hasIncoming = user.userId in incomingRequestIds
                                        val hasOutgoing = user.userId in outgoingRequestIds

                                        SearchResultRow(
                                            user = user,
                                            alreadyFriend = alreadyFriend,
                                            hasIncoming = hasIncoming,
                                            hasOutgoing = hasOutgoing,
                                            showDivider = false,
                                            onOpenProfile = { onOpenProfile(user.userId) },
                                            onAddFriend = {
                                                scope.launch {
                                                    friendsRepository.sendFriendRequest(user.username)
                                                        .onSuccess {
                                                            feedbackIsError = false
                                                            feedback = "Friend request sent to @${user.username}."
                                                            load()
                                                        }
                                                        .onFailure { err ->
                                                            feedbackIsError = true
                                                            feedback = err.message ?: "Could not send friend request."
                                                        }
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (incomingRequests.isNotEmpty()) {
                    item(key = "incoming_requests_section") {
                        UndertoneSection(
                            title = "Incoming requests",
                            trailingLabel = incomingRequests.size.toString(),
                        ) {
                            incomingRequests.forEachIndexed { index, req ->
                                IncomingRequestRow(
                                    request = req,
                                    showDivider = false,
                                    onOpenProfile = { onOpenProfile(req.userId) },
                                    onAccept = {
                                        scope.launch {
                                            friendsRepository.respondFriendRequest(req.userId, true)
                                                .onSuccess {
                                                    feedbackIsError = false
                                                    feedback = "@${req.username} is now in your circle."
                                                    load()
                                                }
                                                .onFailure { err ->
                                                    feedbackIsError = true
                                                    feedback = err.message ?: "Could not accept request."
                                                }
                                        }
                                    },
                                    onDecline = {
                                        scope.launch {
                                            friendsRepository.respondFriendRequest(req.userId, false)
                                                .onSuccess {
                                                    load()
                                                }
                                                .onFailure { err ->
                                                    feedbackIsError = true
                                                    feedback = err.message ?: "Could not decline request."
                                                }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }

                if (outgoingRequests.isNotEmpty()) {
                    item(key = "outgoing_requests_section") {
                        UndertoneSection(
                            title = "Sent requests",
                            trailingLabel = outgoingRequests.size.toString(),
                        ) {
                            outgoingRequests.forEachIndexed { index, req ->
                                OutgoingRequestRow(
                                    request = req,
                                    showDivider = false,
                                    onOpenProfile = { onOpenProfile(req.userId) },
                                    onCancel = {
                                        scope.launch {
                                            friendsRepository.respondFriendRequest(req.userId, false)
                                                .onSuccess {
                                                    feedbackIsError = false
                                                    feedback = "Request to @${req.username} canceled."
                                                    load()
                                                }
                                                .onFailure { err ->
                                                    feedbackIsError = true
                                                    feedback = err.message ?: "Could not cancel request."
                                                }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }

                item(key = "circle_section") {
                    UndertoneSection(
                        title = "Circle",
                        trailingLabel = if (!hasLoaded && sortedFriends.isEmpty()) "..." else "${friends.size}",
                    ) {
                        if (!hasLoaded && sortedFriends.isEmpty()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = UndertoneSpacing.CardPadding, vertical = 20.dp),
                            ) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = UndertonePrimary,
                                    trackColor = UndertoneHairline,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "Loading your circle...",
                                    style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                                )
                            }
                        } else if (sortedFriends.isEmpty()) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = UndertoneSpacing.CardPadding, vertical = 20.dp),
                            ) {
                                Text(
                                    text = "Your circle is empty",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        color = UndertoneTextPrimary,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                )
                                Text(
                                    text = "Search by name or username above, or open an invite to share a QR link or redeem a friend's code.",
                                    style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 42.dp)
                                            .clip(CircleShape)
                                            .background(UndertonePrimary)
                                            .clickable { openInviteModal(InviteModalTab.SEND) }
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.QrCode2,
                                            contentDescription = null,
                                            tint = UndertoneOnPrimary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(7.dp))
                                        Text(
                                            text = "Send invite",
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                color = UndertoneOnPrimary,
                                                fontWeight = FontWeight.SemiBold,
                                                letterSpacing = 0.2.sp,
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .heightIn(min = 42.dp)
                                            .clip(CircleShape)
                                            .background(UndertoneSurfaceHigh)
                                            .clickable { openInviteModal(InviteModalTab.REDEEM) }
                                            .padding(horizontal = 16.dp, vertical = 10.dp),
                                    ) {
                                        Text(
                                            text = "Have a code",
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                color = UndertoneTextPrimary,
                                                fontWeight = FontWeight.Medium,
                                                letterSpacing = 0.2.sp,
                                            ),
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        } else {
                            sortedFriends.forEachIndexed { _, friend ->
                                CircleFriendRow(
                                    friend = friend,
                                    presence = feedByUser[friend.userId],
                                    showDivider = false,
                                    onClick = { onOpenProfile(friend.userId) },
                                    onMessage = onMessageFriend?.let { cb -> { cb(friend.userId) } },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showInviteModal) {
        val shortCode = inviteUrl
            ?.trim()
            ?.trimEnd('/')
            ?.substringAfterLast('/')
            ?.takeIf { it.isNotBlank() }

        UndertoneModal(
            onDismissRequest = { closeInviteModal() },
            eyebrow = "Connect",
            title = "Invite",
            dismissLabel = if (inviteTab == InviteModalTab.SEND) "Close" else "Cancel",
            onDismissClick = { closeInviteModal() },
            confirmLabel = if (inviteTab == InviteModalTab.REDEEM) {
                if (isRedeeming) "Checking..." else "Accept invite"
            } else {
                null
            },
            confirmEnabled = inviteCodeInput.trim().isNotEmpty() && !isRedeeming,
            onConfirm = if (inviteTab == InviteModalTab.REDEEM) {
                { submitInviteCode() }
            } else {
                null
            },
        ) {
            UndertoneSegmentedBar(
                options = listOf(
                    InviteModalTab.SEND to "Share",
                    InviteModalTab.REDEEM to "Redeem code",
                ),
                selected = inviteTab,
                onSelect = { tab ->
                    inviteTab = tab
                    redeemError = null
                },
            )

            Spacer(Modifier.height(16.dp))

            when (inviteTab) {
                InviteModalTab.SEND -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        when {
                            isLoadingInvite -> {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(216.dp)
                                        .clip(RoundedCornerShape(UndertoneRadius.Card))
                                        .background(UndertoneBg),
                                ) {
                                    Spacer(Modifier.weight(1f))
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        color = UndertonePrimary,
                                        trackColor = UndertoneHairline,
                                        modifier = Modifier.size(24.dp),
                                    )
                                    Text(
                                        text = "Generating invite",
                                        style = UndertoneMonoStyle.copy(color = UndertoneTextSecondary),
                                    )
                                    Spacer(Modifier.weight(1f))
                                }
                            }

                            inviteError != null -> {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(UndertoneRadius.Card))
                                        .background(UndertoneErrorMuted)
                                        .padding(16.dp),
                                ) {
                                    Text(
                                        text = inviteError.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall.copy(color = UndertoneError),
                                        textAlign = TextAlign.Center,
                                    )
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(UndertoneBg.copy(alpha = 0.55f))
                                            .clickable { scope.launch { fetchInviteLink() } }
                                            .padding(horizontal = 14.dp, vertical = 8.dp),
                                    ) {
                                        Text(
                                            text = "Try again",
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                color = UndertoneError,
                                                fontWeight = FontWeight.SemiBold,
                                            ),
                                        )
                                    }
                                }
                            }

                            inviteUrl != null -> {
                                val url = inviteUrl!!
                                Text(
                                    text = "SCAN TO CONNECT",
                                    style = UndertoneLabelStyle.copy(
                                        color = UndertoneTextTertiary,
                                        letterSpacing = 1.sp,
                                    ),
                                )

                                QrCodeCanvas(
                                    content = url,
                                    label = shortCode,
                                )

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(UndertoneRadius.Control))
                                        .background(UndertoneBg)
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                ) {
                                    Text(
                                        text = url,
                                        style = UndertoneMonoStyle.copy(
                                            color = UndertoneTextSecondary,
                                            fontSize = 11.sp,
                                        ),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    val copyBg by animateColorAsState(
                                        targetValue = if (copiedInvite) UndertoneAccentMuted else UndertoneSurfaceHigh,
                                        animationSpec = tween(150),
                                        label = "copy_bg",
                                    )
                                    val copyFg by animateColorAsState(
                                        targetValue = if (copiedInvite) UndertonePrimary else UndertoneTextPrimary,
                                        animationSpec = tween(150),
                                        label = "copy_fg",
                                    )

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 42.dp)
                                            .clip(CircleShape)
                                            .background(copyBg)
                                            .clickable {
                                                clipboardManager.setText(AnnotatedString(url))
                                                copiedInvite = true
                                            }
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                    ) {
                                        Icon(
                                            imageVector = if (copiedInvite) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                            contentDescription = null,
                                            tint = copyFg,
                                            modifier = Modifier.size(15.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = if (copiedInvite) "Copied" else "Copy link",
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                color = copyFg,
                                                fontWeight = FontWeight.Medium,
                                                letterSpacing = 0.2.sp,
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 42.dp)
                                            .clip(CircleShape)
                                            .background(UndertonePrimary)
                                            .clickable {
                                                val share = Intent(Intent.ACTION_SEND).apply {
                                                    type = "text/plain"
                                                    putExtra(
                                                        Intent.EXTRA_TEXT,
                                                        "Join me on Unda to share what we're listening to: $url",
                                                    )
                                                }
                                                context.startActivity(
                                                    Intent.createChooser(share, "Share invite"),
                                                )
                                            }
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Share,
                                            contentDescription = null,
                                            tint = UndertoneOnPrimary,
                                            modifier = Modifier.size(15.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "Share",
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                color = UndertoneOnPrimary,
                                                fontWeight = FontWeight.SemiBold,
                                                letterSpacing = 0.2.sp,
                                            ),
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                InviteModalTab.REDEEM -> {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Paste the full invite link (https://viching16.github.io/unda/i/...) or just the short code.",
                            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                        )

                        InviteCodeInputField(
                            value = inviteCodeInput,
                            onValueChange = {
                                inviteCodeInput = it
                                if (redeemError != null) redeemError = null
                            },
                            onDone = { submitInviteCode() },
                        )

                        redeemError?.let { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall.copy(color = UndertoneError),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultRow(
    user: FriendSummary,
    alreadyFriend: Boolean,
    hasIncoming: Boolean,
    hasOutgoing: Boolean,
    showDivider: Boolean,
    onOpenProfile: () -> Unit,
    onAddFriend: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenProfile)
                .padding(horizontal = UndertoneSpacing.CardPadding, vertical = 12.dp),
        ) {
            CircularAvatar(
                label = user.displayName ?: user.username,
                tone = if (alreadyFriend) AvatarTone.LIVE else AvatarTone.IDLE,
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = user.displayName ?: user.username,
                    style = MaterialTheme.typography.titleSmall.copy(
                        color = UndertoneTextPrimary,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    text = "@${user.username}",
                    style = UndertoneMonoStyle.copy(
                        color = UndertoneTextSecondary,
                        fontSize = 11.sp,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            when {
                alreadyFriend -> {
                    StatusPill(
                        text = "IN CIRCLE",
                        textColor = UndertonePrimary,
                        backgroundColor = UndertoneAccentMuted,
                    )
                }

                hasIncoming || hasOutgoing -> {
                    StatusPill(
                        text = if (hasIncoming) "RECEIVED" else "PENDING",
                        textColor = if (hasIncoming) UndertoneWarning else UndertoneTextSecondary,
                        backgroundColor = if (hasIncoming) UndertoneWarningMuted else UndertoneSurfaceHigh,
                    )
                }

                else -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(UndertoneAccentMuted)
                            .clickable(onClick = onAddFriend)
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PersonAdd,
                            contentDescription = null,
                            tint = UndertonePrimary,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = "Add",
                            style = MaterialTheme.typography.labelMedium.copy(
                                color = UndertonePrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                            ),
                        )
                    }
                }
            }
        }
        if (showDivider) {
            Spacer(Modifier.height(0.dp))
        }
    }
}

@Composable
private fun IncomingRequestRow(
    request: FriendRequestItem,
    showDivider: Boolean,
    onOpenProfile: () -> Unit,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenProfile)
                .padding(horizontal = UndertoneSpacing.CardPadding, vertical = 13.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                CircularAvatar(
                    label = request.displayName ?: request.username,
                    tone = AvatarTone.LIVE,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = request.displayName ?: request.username,
                        style = MaterialTheme.typography.titleSmall.copy(
                            color = UndertoneTextPrimary,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(1.dp))
                    Text(
                        text = "@${request.username}",
                        style = UndertoneMonoStyle.copy(
                            color = UndertoneTextSecondary,
                            fontSize = 11.sp,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp)
                        .clip(CircleShape)
                        .background(UndertonePrimary)
                        .clickable(onClick = onAccept)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "Accept",
                        style = MaterialTheme.typography.labelLarge.copy(
                            color = UndertoneOnPrimary,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.2.sp,
                        ),
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp)
                        .clip(CircleShape)
                        .background(UndertoneSurfaceHigh)
                        .clickable(onClick = onDecline)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "Decline",
                        style = MaterialTheme.typography.labelLarge.copy(
                            color = UndertoneTextSecondary,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.2.sp,
                        ),
                    )
                }
            }
        }
        if (showDivider) {
            Spacer(Modifier.height(0.dp))
        }
    }
}

@Composable
private fun OutgoingRequestRow(
    request: FriendRequestItem,
    showDivider: Boolean,
    onOpenProfile: () -> Unit,
    onCancel: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenProfile)
                .padding(horizontal = UndertoneSpacing.CardPadding, vertical = 12.dp),
        ) {
            CircularAvatar(
                label = request.displayName ?: request.username,
                tone = AvatarTone.IDLE,
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = request.displayName ?: request.username,
                    style = MaterialTheme.typography.titleSmall.copy(
                        color = UndertoneTextPrimary,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    text = "@${request.username} · pending",
                    style = UndertoneMonoStyle.copy(
                        color = UndertoneTextTertiary,
                        fontSize = 11.sp,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(UndertoneSurfaceHigh)
                    .clickable(onClick = onCancel)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = "Cancel",
                    style = MaterialTheme.typography.labelMedium.copy(
                        color = UndertoneTextSecondary,
                        fontSize = 11.sp,
                    ),
                )
            }
        }
        if (showDivider) {
            Spacer(Modifier.height(0.dp))
        }
    }
}

@Composable
private fun CircleFriendRow(
    friend: FriendSummary,
    presence: FeedItem?,
    showDivider: Boolean,
    onClick: () -> Unit,
    onMessage: (() -> Unit)? = null,
) {
    val isLive = presence?.displayStatus == FeedDisplayStatus.LISTENING_NOW
    val isPaused = presence?.displayStatus == FeedDisplayStatus.PAUSED
    val avatarTone = when {
        isLive -> AvatarTone.LIVE
        isPaused -> AvatarTone.PAUSED
        else -> AvatarTone.IDLE
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = UndertoneSpacing.CardPadding, vertical = 13.dp),
        ) {
            CircularAvatar(
                label = friend.displayName ?: friend.username,
                tone = avatarTone,
            )

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = friend.displayName ?: friend.username,
                        style = MaterialTheme.typography.titleSmall.copy(
                            color = UndertoneTextPrimary,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    when {
                        presence != null && isLive -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(UndertoneAccentMuted)
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            ) {
                                LiveSignalBars(
                                    color = UndertonePrimary,
                                    isAnimating = true,
                                    barCount = 3,
                                    barWidth = 1.75.dp,
                                    barSpacing = 1.5.dp,
                                    height = 9.dp,
                                )
                                Text(
                                    text = "LIVE",
                                    style = UndertoneLabelStyle.copy(
                                        color = UndertonePrimary,
                                        fontSize = 9.sp,
                                        lineHeight = 11.sp,
                                        letterSpacing = 0.6.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                )
                            }
                        }

                        presence != null && isPaused -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(UndertoneWarningMuted)
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Pause,
                                    contentDescription = null,
                                    tint = UndertoneWarning,
                                    modifier = Modifier.size(9.dp),
                                )
                                Text(
                                    text = "PAUSED",
                                    style = UndertoneLabelStyle.copy(
                                        color = UndertoneWarning,
                                        fontSize = 9.sp,
                                        lineHeight = 11.sp,
                                        letterSpacing = 0.6.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(3.dp))

                when {
                    presence != null && (isLive || isPaused) -> {
                        Text(
                            text = "${presence.track.title} — ${presence.track.artist}",
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = if (isLive) UndertoneTextPrimary else UndertoneTextSecondary,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    presence != null -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "RECENT",
                                style = UndertoneLabelStyle.copy(
                                    color = UndertoneTextTertiary,
                                    fontSize = 9.sp,
                                    letterSpacing = 0.7.sp,
                                ),
                            )
                            Text(
                                text = "${presence.track.title} — ${presence.track.artist}",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = UndertoneTextSecondary,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    else -> {
                        Text(
                            text = "@${friend.username}",
                            style = UndertoneMonoStyle.copy(
                                color = UndertoneTextSecondary,
                                fontSize = 11.sp,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (onMessage != null) {
                UndertoneCircleIconButton(
                    onClick = onMessage,
                    icon = Icons.Rounded.ChatBubbleOutline,
                    contentDescription = "Message ${friend.displayName ?: friend.username}",
                    size = 34.dp,
                    containerColor = UndertoneAccentMuted,
                    tint = UndertonePrimary,
                )
            } else {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = UndertoneTextTertiary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        if (showDivider) {
            Spacer(Modifier.height(0.dp))
        }
    }
}

@Composable
private fun CircularAvatar(
    label: String,
    tone: AvatarTone,
    modifier: Modifier = Modifier,
) {
    val bgColor = when (tone) {
        AvatarTone.LIVE -> UndertoneAccentMuted
        AvatarTone.PAUSED -> UndertoneWarningMuted
        AvatarTone.IDLE -> UndertoneSurfaceHigh
    }
    val textColor = when (tone) {
        AvatarTone.LIVE -> UndertonePrimary
        AvatarTone.PAUSED -> UndertoneWarning
        AvatarTone.IDLE -> UndertoneTextPrimary
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(bgColor),
    ) {
        Text(
            text = label.take(1).uppercase(),
            style = MaterialTheme.typography.titleSmall.copy(
                color = textColor,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            ),
        )
    }
}

@Composable
private fun StatusPill(
    text: String,
    textColor: Color,
    backgroundColor: Color,
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(backgroundColor)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            style = UndertoneLabelStyle.copy(
                color = textColor,
                fontSize = 9.sp,
                lineHeight = 11.sp,
                letterSpacing = 0.6.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            maxLines = 1,
        )
    }
}

@Composable
private fun FeedbackBanner(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit,
) {
    val accent = if (isError) UndertoneError else UndertonePrimary
    val bg = if (isError) UndertoneErrorMuted else UndertoneAccentMuted

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(UndertoneRadius.Control))
            .background(bg)
            .padding(horizontal = 14.dp, vertical = 11.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(accent),
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall.copy(
                color = if (isError) UndertoneError else UndertoneTextPrimary,
            ),
            modifier = Modifier.weight(1f),
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .clickable(onClick = onDismiss),
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Dismiss message",
                tint = UndertoneTextSecondary,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
private fun InviteCodeInputField(
    value: String,
    onValueChange: (String) -> Unit,
    onDone: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor by animateColorAsState(
        targetValue = if (isFocused) UndertoneSurfaceHigh else UndertoneBg,
        animationSpec = tween(150),
        label = "invite_code_bg",
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .clip(RoundedCornerShape(UndertoneRadius.Control))
            .background(bgColor)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    text = "viching16.github.io/unda/i/... or code",
                    style = UndertoneMonoStyle.copy(
                        color = UndertoneTextTertiary,
                        fontSize = 12.sp,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = UndertoneMonoStyle.copy(
                    color = UndertoneTextPrimary,
                    fontSize = 12.sp,
                ),
                cursorBrush = SolidColor(UndertonePrimary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onDone() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { isFocused = it.isFocused },
            )
        }
        if (value.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(UndertoneSurfaceHigh)
                    .clickable { onValueChange("") },
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Clear code",
                    tint = UndertoneTextSecondary,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}
