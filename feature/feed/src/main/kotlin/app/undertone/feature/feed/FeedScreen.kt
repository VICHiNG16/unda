package app.undertone.feature.feed

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import app.undertone.core.model.AppRemoteConfig
import app.undertone.core.model.ChatRoomSummary
import app.undertone.core.model.FeedDisplayStatus
import app.undertone.core.model.FeedItem
import app.undertone.core.model.FeedPostComment
import app.undertone.core.model.FeedPostItem
import app.undertone.core.model.FeedReactionSummary
import app.undertone.core.model.StreamingPlatform
import app.undertone.core.model.TrackSummary
import app.undertone.core.model.UserPrivacySettings
import app.undertone.core.player.PreviewPlayer
import app.undertone.core.ui.FloatingPreviewMiniBar
import app.undertone.core.ui.LiveSignalBars
import app.undertone.core.ui.OndaArchiveTrackPickerModal
import app.undertone.core.ui.OndaPillChip
import app.undertone.core.ui.OndaTextInput
import app.undertone.core.ui.OndaTrackCard
import app.undertone.core.ui.TrackFeedCard
import app.undertone.core.ui.UndertoneAccentMuted
import app.undertone.core.ui.UndertoneBg
import app.undertone.core.ui.UndertoneCircleIconButton
import app.undertone.core.ui.UndertoneDisplayStyle
import app.undertone.core.ui.UndertoneError
import app.undertone.core.ui.UndertoneErrorMuted
import app.undertone.core.ui.UndertoneHairline
import app.undertone.core.ui.UndertoneLabelStyle
import app.undertone.core.ui.UndertoneModal
import app.undertone.core.ui.UndertoneMonoStyle
import app.undertone.core.ui.UndertoneOnPrimary
import app.undertone.core.ui.UndertonePrimary
import app.undertone.core.ui.UndertoneRadius
import app.undertone.core.ui.UndertoneSpacing
import app.undertone.core.ui.UndertoneSurface
import app.undertone.core.ui.UndertoneSurfaceHigh
import app.undertone.core.ui.UndertoneTextPrimary
import app.undertone.core.ui.UndertoneTextSecondary
import app.undertone.core.ui.UndertoneTextTertiary
import app.undertone.core.ui.UndertoneWarning
import app.undertone.core.ui.UndertoneWarningMuted
import app.undertone.core.ui.formatRelativeTimeCompact
import coil3.compose.AsyncImage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Wire key expected by Supabase `feed_reactions` RPC (escaped to stay emoji-free).
private const val RESONATE_WIRE_KEY = "\uD83D\uDD25"

private val DOCK_CONTENT_PADDING = 100.dp
private val DOCK_WITH_MINI_BAR_PADDING = 168.dp
private val MINI_BAR_BOTTOM_OFFSET = 86.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedScreen(
    feedRepository: FeedRepository,
    settingsRepository: SettingsRepository,
    previewPlayer: PreviewPlayer,
    unknownPackages: Set<String>,
    onClassifyUnknownPackage: (String, Boolean) -> Unit,
    onOpenProfile: (String) -> Unit,
    isBackendConfigured: Boolean = false,
    onConnectAccount: () -> Unit = {},
    hasNotificationAccess: Boolean = true,
    onOpenNotificationSettings: () -> Unit = {},
    onOpenFriends: () -> Unit = {},
    isSignedIn: Boolean = true,
    socialRepository: SocialRepository? = null,
    friendsRepository: FriendsRepository? = null,
    currentUserId: String? = null,
    onShareTrackToChat: ((TrackSummary) -> Unit)? = null,
    pendingPostTrack: TrackSummary? = null,
    onConsumePendingPostTrack: () -> Unit = {},
    externalRefreshTrigger: Int = 0,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val previewState by previewPlayer.state.collectAsState()
    val privacy by settingsRepository.privacySettings.collectAsState(initial = UserPrivacySettings())

    var items by remember { mutableStateOf<List<FeedItem>>(emptyList()) }
    var lastServerNow by remember { mutableLongStateOf(0L) }
    var hasLoadedFeed by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var infoMessage by remember { mutableStateOf<String?>(null) }
    val feedListState = rememberLazyListState()
    var remoteConfig by remember { mutableStateOf<AppRemoteConfig?>(null) }
    var isRefreshing by remember { mutableStateOf(false) }
    var filterMode by rememberSaveable { mutableStateOf("all") }
    var viewMode by rememberSaveable { mutableStateOf("flux") }
    var focusedUserId by rememberSaveable { mutableStateOf<String?>(null) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var reportTarget by remember { mutableStateOf<FeedItem?>(null) }
    var reportNote by remember { mutableStateOf("") }

    var posts by remember { mutableStateOf<List<FeedPostItem>>(emptyList()) }
    var groupRooms by remember { mutableStateOf<List<ChatRoomSummary>>(emptyList()) }
    var showPostComposer by remember { mutableStateOf(false) }
    var composerTrack by remember { mutableStateOf<TrackSummary?>(null) }
    var composerCaption by remember { mutableStateOf("") }
    var composerGroupId by remember { mutableStateOf<String?>(null) }
    var isPublishingPost by remember { mutableStateOf(false) }
    var showComposerTrackPicker by remember { mutableStateOf(false) }
    var archiveTracks by remember { mutableStateOf<List<TrackSummary>>(emptyList()) }
    var favoriteTracks by remember { mutableStateOf<List<TrackSummary>>(emptyList()) }
    var isLoadingArchive by remember { mutableStateOf(false) }
    var commentsPostTarget by remember { mutableStateOf<FeedPostItem?>(null) }
    var deletePostTarget by remember { mutableStateOf<FeedPostItem?>(null) }

    suspend fun loadArchiveForComposer() {
        val repo = friendsRepository ?: return
        val uid = currentUserId ?: return
        isLoadingArchive = true
        repo.getProfileDetail(uid)
            .onSuccess { detail ->
                val list = buildList {
                    detail.nowPlaying?.track?.let { add(it) }
                    addAll(detail.recentListens.map { it.track })
                }
                archiveTracks = list
                favoriteTracks = detail.profile.favoriteTracks
            }
        isLoadingArchive = false
    }

    suspend fun refreshPosts() {
        val repo = socialRepository ?: return
        if (!isSignedIn) {
            posts = emptyList()
            return
        }
        repo.listFeedPosts(groupId = null, limit = 30)
            .onSuccess { posts = it }
    }

    LaunchedEffect(pendingPostTrack) {
        if (pendingPostTrack != null && isSignedIn && socialRepository != null) {
            composerTrack = pendingPostTrack
            composerCaption = ""
            composerGroupId = null
            showPostComposer = true
            onConsumePendingPostTrack()
            socialRepository.listChatRooms().onSuccess { rooms ->
                groupRooms = rooms.filter { it.kind.equals("group", ignoreCase = true) }
            }
            loadArchiveForComposer()
        }
    }

    suspend fun refresh(full: Boolean) {
        if (!isSignedIn) {
            items = emptyList()
            posts = emptyList()
            errorMessage = null
            hasLoadedFeed = true
            isRefreshing = false
            return
        }
        coroutineScope {
            val feedDef = async {
                if (full || lastServerNow == 0L) {
                    feedRepository.getFeed()
                } else {
                    feedRepository.getFeedChanges(lastServerNow)
                }
            }
            val postsDef = async { refreshPosts() }
            feedDef.await()
                .onSuccess { page ->
                    items = page.items
                    lastServerNow = page.serverNowEpochMs
                    errorMessage = null
                }
                .onFailure { errorMessage = it.message ?: "Failed to load feed" }
            postsDef.await()
        }
        hasLoadedFeed = true
        isRefreshing = false
    }

    LaunchedEffect(externalRefreshTrigger) {
        if (externalRefreshTrigger > 0 && isSignedIn) {
            isRefreshing = true
            if (feedListState.firstVisibleItemIndex > 0 || feedListState.firstVisibleItemScrollOffset > 0) {
                runCatching { feedListState.animateScrollToItem(0) }
            }
            infoMessage = "Refreshing feed \u00B7 swipe back again to exit"
            refresh(full = true)
        }
    }

    LaunchedEffect(infoMessage) {
        if (infoMessage != null) {
            delay(3_500L)
            infoMessage = null
        }
    }

    LaunchedEffect(lifecycle, isSignedIn) {
        if (!isSignedIn) {
            items = emptyList()
            errorMessage = null
            hasLoadedFeed = true
            isRefreshing = false
            return@LaunchedEffect
        }
        val cached = feedRepository.getCachedFeed()
        if (cached.isNotEmpty() && items.isEmpty()) {
            items = cached
        }
        feedRepository.getRemoteConfig().onSuccess { remoteConfig = it }
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            refresh(full = true)
            while (true) {
                delay(15_000L)
                refresh(full = false)
            }
        }
    }

    val liveItems = items.filter { it.displayStatus == FeedDisplayStatus.LISTENING_NOW }
    val pausedItems = items.filter { it.displayStatus == FeedDisplayStatus.PAUSED }
    val recentItems = items.filter { it.displayStatus == FeedDisplayStatus.RECENT }
    val showLiveSection = filterMode != "posts"
    val showPostsSection = filterMode != "live"
    val showPaused = if (filterMode == "all") pausedItems else emptyList()
    val showRecent = if (filterMode == "all") recentItems else emptyList()
    val focusList = liveItems + pausedItems + recentItems

    fun togglePostReactionOptimistic(target: FeedPostItem, emoji: String) {
        val repo = socialRepository ?: return
        val prevReactions = target.reactions
        posts = posts.map { row ->
            if (row.id != target.id) return@map row
            val existing = row.reactions.firstOrNull { it.emoji == emoji }
            val next = if (existing?.reactedByMe == true) {
                row.reactions.mapNotNull { r ->
                    if (r.emoji == emoji) {
                        val c = r.count - 1
                        if (c <= 0) null else r.copy(count = c, reactedByMe = false)
                    } else r
                }
            } else {
                val stripped = row.reactions.mapNotNull { r ->
                    if (r.reactedByMe) {
                        val c = r.count - 1
                        if (c <= 0) null else r.copy(count = c, reactedByMe = false)
                    } else r
                }
                if (stripped.any { it.emoji == emoji }) {
                    stripped.map { r ->
                        if (r.emoji == emoji) r.copy(count = r.count + 1, reactedByMe = true) else r
                    }
                } else {
                    stripped + FeedReactionSummary(emoji = emoji, count = 1, reactedByMe = true)
                }
            }
            row.copy(reactions = next)
        }
        scope.launch {
            repo.toggleFeedPostReaction(target.id, emoji)
                .onFailure { err ->
                    posts = posts.map { if (it.id == target.id) it.copy(reactions = prevReactions) else it }
                    errorMessage = err.message ?: "Could not react."
                }
        }
    }

    val ghostUntilMs = privacy.ghostUntilEpochMs
    val isGhostActive = ghostUntilMs != null && ghostUntilMs > nowMs
    val ghostUntilLabel = remember(ghostUntilMs) {
        ghostUntilMs?.let { formatClockHhMm(it) }
    }

    // Smooth 1-second ticker so active song progress bars advance continuously.
    LaunchedEffect(liveItems.isNotEmpty() || isGhostActive) {
        while (liveItems.isNotEmpty() || isGhostActive) {
            nowMs = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    fun toggleVibeOptimistic(target: FeedItem, emoji: String) {
        val previousReactions = target.reactions
        items = items.map { row ->
            if (row.userId != target.userId || row.rawKeyHex != target.rawKeyHex) return@map row
            val normalized = row.reactions
                .groupBy { it.emoji }
                .map { (key, group) ->
                    FeedReactionSummary(
                        emoji = key,
                        count = group.sumOf { it.count },
                        reactedByMe = group.any { it.reactedByMe },
                    )
                }
            val existing = normalized.firstOrNull { it.emoji == emoji }
            val next = if (existing?.reactedByMe == true) {
                normalized.mapNotNull { r ->
                    if (r.emoji == emoji) {
                        val c = r.count - 1
                        if (c <= 0) null else r.copy(count = c, reactedByMe = false)
                    } else {
                        r
                    }
                }
            } else {
                val stripped = normalized.mapNotNull { r ->
                    if (r.reactedByMe) {
                        val c = r.count - 1
                        if (c <= 0) null else r.copy(count = c, reactedByMe = false)
                    } else {
                        r
                    }
                }
                if (stripped.any { it.emoji == emoji }) {
                    stripped.map { r ->
                        if (r.emoji == emoji) r.copy(count = r.count + 1, reactedByMe = true) else r
                    }
                } else {
                    stripped + FeedReactionSummary(emoji = emoji, count = 1, reactedByMe = true)
                }
            }
            row.copy(reactions = next)
        }
        scope.launch {
            feedRepository.toggleReaction(target.userId, target.rawKeyHex, emoji)
                .onFailure { err ->
                    items = items.map { row ->
                        if (row.userId == target.userId && row.rawKeyHex == target.rawKeyHex) {
                            row.copy(reactions = previousReactions)
                        } else {
                            row
                        }
                    }
                    errorMessage = err.message
                }
        }
    }

    val headerSubtitle = when {
        !isSignedIn -> "on this device"
        liveItems.isNotEmpty() -> "${liveItems.size} live"
        items.size == 1 -> "1 friend in circle"
        items.isNotEmpty() -> "${items.size} friends in circle"
        else -> null
    }
    val showMiniPlayer = previewState.isPlaying || previewState.isLoading || previewState.isPaused
    val listBottomPadding = if (showMiniPlayer) DOCK_WITH_MINI_BAR_PADDING else DOCK_CONTENT_PADDING
    val isFocusMode = viewMode == "focus"
    val pullState = rememberPullToRefreshState()

    Scaffold(
        containerColor = UndertoneBg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            OndaFeedHeader(
                subtitle = headerSubtitle,
                isLive = isSignedIn && liveItems.isNotEmpty(),
                showStatusDot = isSignedIn && liveItems.isNotEmpty(),
                statusColor = UndertonePrimary,
                showSignInPill = !isSignedIn,
                onConnectAccount = onConnectAccount,
                ghostUntilLabel = if (isSignedIn && isGhostActive && isFocusMode) ghostUntilLabel else null,
                onStopGhost = { scope.launch { settingsRepository.setGhostUntil(null) } },
                showControls = isSignedIn,
                showToggleMode = items.isNotEmpty(),
                isFocusMode = isFocusMode,
                onShareTrack = {
                    composerTrack = null
                    composerCaption = ""
                    composerGroupId = null
                    showPostComposer = true
                    scope.launch {
                        socialRepository?.listChatRooms()?.onSuccess { rooms ->
                            groupRooms = rooms.filter { it.kind.equals("group", ignoreCase = true) }
                        }
                        loadArchiveForComposer()
                    }
                },
                onToggleMode = {
                    viewMode = if (isFocusMode) "flux" else "focus"
                },
                isRefreshing = isRefreshing,
                onRefresh = {
                    isRefreshing = true
                    scope.launch { refresh(full = true) }
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(UndertoneBg)
                .padding(padding),
        ) {
            if (!isSignedIn) {
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = UndertoneSpacing.ScreenHorizontal,
                        end = UndertoneSpacing.ScreenHorizontal,
                        top = UndertoneSpacing.Xs,
                        bottom = listBottomPadding,
                    ),
                    verticalArrangement = Arrangement.spacedBy(UndertoneSpacing.Sm),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (!hasNotificationAccess) {
                        item(key = "notification_access_banner") {
                            NotificationOffBanner(onEnable = onOpenNotificationSettings)
                        }
                    }

                    unknownPackages.firstOrNull()?.let { unknownPkg ->
                        item(key = "unknown_$unknownPkg") {
                            UnknownPackageCard(
                                packageName = unknownPkg,
                                onClassify = { allowed -> onClassifyUnknownPackage(unknownPkg, allowed) },
                            )
                        }
                    }

                    item(key = "signed_out_feed_card") {
                        SignedOutFeedCard(onSignIn = onConnectAccount)
                    }
                }
            } else {
                PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = {
                    isRefreshing = true
                    scope.launch { refresh(full = true) }
                },
                state = pullState,
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        state = pullState,
                        isRefreshing = isRefreshing,
                        modifier = Modifier.align(Alignment.TopCenter),
                        containerColor = UndertoneSurfaceHigh,
                        color = UndertonePrimary,
                    )
                },
                modifier = Modifier.fillMaxSize(),
            ) {
                AnimatedContent(
                    targetState = viewMode,
                    transitionSpec = {
                        fadeIn(tween(200, easing = FastOutSlowInEasing)) togetherWith
                            fadeOut(tween(160, easing = FastOutSlowInEasing))
                    },
                    label = "feed_view_mode",
                    modifier = Modifier.fillMaxSize(),
                ) { activeMode ->
                    if (activeMode == "focus" && focusList.isNotEmpty()) {
                        val focusedItem = focusList.firstOrNull { it.userId == focusedUserId }
                            ?: focusList.first()
                        val key = "${focusedItem.userId}_${focusedItem.track.title}_${focusedItem.track.artist}"
                        val isCurrent = previewState.activeTrackKey == key

                        OndaFocusFeedView(
                            items = focusList,
                            focusedItem = focusedItem,
                            onSelectUser = { focusedUserId = it },
                            isPlayingPreview = isCurrent && previewState.isPlaying,
                            isLoadingPreview = isCurrent && previewState.isLoading,
                            previewProgress = if (isCurrent) previewState.progress else 0f,
                            previewProviderLabel = if (isCurrent) previewState.providerLabel else null,
                            preferredPlatformName = privacy.preferredPlatform.displayName,
                            onTogglePreview = { previewPlayer.toggle(key, focusedItem.track.toTrackRef()) },
                            onToggleResonate = { toggleVibeOptimistic(focusedItem, RESONATE_WIRE_KEY) },
                            onOpenExternal = {
                                val url = privacy.preferredPlatform.buildOpenUrl(focusedItem.track.toTrackRef())
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                }
                            },
                            onShareToChat = onShareTrackToChat?.let { cb -> { cb(focusedItem.track) } },
                            onOpenProfile = { onOpenProfile(focusedItem.userId) },
                            onReportWrongMatch = if (focusedItem.track.isResolved) {
                                { reportNote = ""; reportTarget = focusedItem }
                            } else {
                                null
                            },
                            nowEpochMs = nowMs,
                            hasNotificationAccess = hasNotificationAccess,
                            onOpenNotificationSettings = onOpenNotificationSettings,
                            infoMessage = infoMessage,
                            onDismissInfo = { infoMessage = null },
                            errorMessage = errorMessage,
                            onDismissError = { errorMessage = null },
                            previewErrorMessage = previewState.errorMessage,
                            bottomPadding = listBottomPadding,
                        )
                    } else {
                        LazyColumn(
                            state = feedListState,
                            contentPadding = PaddingValues(
                                start = UndertoneSpacing.ScreenHorizontal,
                                end = UndertoneSpacing.ScreenHorizontal,
                                top = UndertoneSpacing.Xs,
                                bottom = listBottomPadding,
                            ),
                            verticalArrangement = Arrangement.spacedBy(UndertoneSpacing.Sm),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            if (remoteConfig?.killSwitch == true) {
                                item(key = "kill_switch") {
                                    KillSwitchBanner(
                                        message = remoteConfig?.killSwitchMessage
                                            ?: "This version requires an update. Check GitHub Releases.",
                                    )
                                }
                            }

                            if (!hasNotificationAccess) {
                                item(key = "notification_access_banner") {
                                    NotificationOffBanner(onEnable = onOpenNotificationSettings)
                                }
                            }

                            if (isGhostActive && ghostUntilLabel != null) {
                                item(key = "ghost_mode_banner") {
                                    IncognitoBanner(
                                        untilLabel = ghostUntilLabel,
                                        onStop = { scope.launch { settingsRepository.setGhostUntil(null) } },
                                    )
                                }
                            }

                            unknownPackages.firstOrNull()?.let { unknownPkg ->
                                item(key = "unknown_$unknownPkg") {
                                    UnknownPackageCard(
                                        packageName = unknownPkg,
                                        onClassify = { allowed -> onClassifyUnknownPackage(unknownPkg, allowed) },
                                    )
                                }
                            }

                            infoMessage?.let { msg ->
                                item(key = "info_notice") {
                                    NoticeStrip(
                                        label = "INFO",
                                        message = msg,
                                        accentColor = UndertonePrimary,
                                        backgroundColor = UndertoneAccentMuted,
                                        onDismiss = { infoMessage = null },
                                    )
                                }
                            }

                            errorMessage?.let { msg ->
                                item(key = "error_notice") {
                                    NoticeStrip(
                                        label = "ERROR",
                                        message = msg,
                                        accentColor = UndertoneError,
                                        backgroundColor = UndertoneErrorMuted,
                                        onDismiss = { errorMessage = null },
                                    )
                                }
                            }

                            previewState.errorMessage?.let { msg ->
                                item(key = "preview_error_notice") {
                                    NoticeStrip(
                                        label = "PREVIEW",
                                        message = msg,
                                        accentColor = UndertoneWarning,
                                        backgroundColor = UndertoneWarningMuted,
                                    )
                                }
                            }

                            if (items.isNotEmpty() || posts.isNotEmpty() || socialRepository != null) {
                                item(key = "filter_bar") {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        FeedFilterPill(
                                            label = "All",
                                            count = items.size + posts.size,
                                            selected = filterMode == "all",
                                            activeContainer = UndertoneSurfaceHigh,
                                            activeContent = UndertoneTextPrimary,
                                            activeCountColor = UndertoneTextSecondary,
                                            onClick = { filterMode = "all" },
                                        )
                                        FeedFilterPill(
                                            label = "Live",
                                            count = liveItems.size,
                                            selected = filterMode == "live",
                                            activeContainer = UndertoneAccentMuted,
                                            activeContent = UndertonePrimary,
                                            activeCountColor = UndertonePrimary,
                                            onClick = { filterMode = "live" },
                                        )
                                        if (socialRepository != null) {
                                            FeedFilterPill(
                                                label = "Posts",
                                                count = posts.size,
                                                selected = filterMode == "posts",
                                                activeContainer = UndertoneSurfaceHigh,
                                                activeContent = UndertoneTextPrimary,
                                                activeCountColor = UndertonePrimary,
                                                onClick = { filterMode = "posts" },
                                            )
                                        }
                                    }
                                }
                            }

                            if (!hasLoadedFeed && items.isEmpty() && posts.isEmpty() && errorMessage == null) {
                                item(key = "feed_loading_placeholders") {
                                    FeedLoadingPlaceholders()
                                }
                            }

                            if (showLiveSection && liveItems.isNotEmpty()) {
                                item(key = "header_live") {
                                    FeedSectionHeader(
                                        title = "LIVE NOW",
                                        count = liveItems.size,
                                        accentColor = UndertonePrimary,
                                        showSignalBars = true,
                                        modifier = Modifier.padding(top = 4.dp),
                                    )
                                }
                                items(liveItems, key = { "live_${it.userId}" }) { item ->
                                    val key = "${item.userId}_${item.track.title}_${item.track.artist}"
                                    val isCurrent = previewState.activeTrackKey == key
                                    TrackFeedCard(
                                        item = item,
                                        isPlayingPreview = isCurrent && previewState.isPlaying,
                                        isLoadingPreview = isCurrent && previewState.isLoading,
                                        previewProgress = if (isCurrent) previewState.progress else 0f,
                                        previewProviderLabel = if (isCurrent) previewState.providerLabel else null,
                                        preferredPlatform = privacy.preferredPlatform,
                                        onTogglePreview = { previewPlayer.toggle(key, item.track.toTrackRef()) },
                                        onUserClick = { onOpenProfile(item.userId) },
                                        onReportWrongMatch = { reportNote = ""; reportTarget = item },
                                        nowEpochMs = nowMs,
                                        onToggleVibe = { emoji -> toggleVibeOptimistic(item, emoji) },
                                    )
                                }
                            } else if (filterMode == "live" && items.isNotEmpty()) {
                                item(key = "empty_live") {
                                    EmptyLiveCard(onShowAll = { filterMode = "all" })
                                }
                            }

                            if (showPostsSection && posts.isNotEmpty()) {
                                item(key = "header_posts") {
                                    FeedSectionHeader(
                                        title = "POSTS",
                                        count = posts.size,
                                        accentColor = UndertonePrimary,
                                        modifier = Modifier.padding(top = 6.dp),
                                    )
                                }
                                items(posts, key = { "post_${it.id}" }) { post ->
                                    val postTrackKey = post.track?.let { "post_${post.id}_${it.title}_${it.artist}" }
                                    val isCurrent = postTrackKey != null && previewState.activeTrackKey == postTrackKey
                                    FeedPostCard(
                                        post = post,
                                        isOwnPost = currentUserId != null && post.authorId == currentUserId,
                                        isPlayingPreview = isCurrent && previewState.isPlaying,
                                        isLoadingPreview = isCurrent && previewState.isLoading,
                                        previewProgress = if (isCurrent) previewState.progress else 0f,
                                        previewProviderLabel = if (isCurrent) previewState.providerLabel else null,
                                        preferredPlatform = privacy.preferredPlatform,
                                        onTogglePreview = {
                                            val t = post.track
                                            if (t != null && postTrackKey != null) {
                                                previewPlayer.toggle(postTrackKey, t.toTrackRef())
                                            }
                                        },
                                        onAuthorClick = { onOpenProfile(post.authorId) },
                                        onToggleReaction = { emoji -> togglePostReactionOptimistic(post, emoji) },
                                        onOpenComments = { commentsPostTarget = post },
                                        onShareToChat = post.track?.let { t ->
                                            onShareTrackToChat?.let { cb -> { cb(t) } }
                                        },
                                        onDelete = { deletePostTarget = post },
                                        nowMs = nowMs,
                                    )
                                }
                            } else if (hasLoadedFeed && filterMode == "posts" && posts.isEmpty()) {
                                item(key = "empty_posts") {
                                    EmptyPostsCard(
                                        onShareTrack = {
                                            composerTrack = null
                                            composerCaption = ""
                                            composerGroupId = null
                                            showPostComposer = true
                                            scope.launch {
                                                socialRepository?.listChatRooms()?.onSuccess { rooms ->
                                                    groupRooms = rooms.filter { it.kind.equals("group", ignoreCase = true) }
                                                }
                                                loadArchiveForComposer()
                                            }
                                        },
                                    )
                                }
                            }

                            if (showPaused.isNotEmpty()) {
                                item(key = "header_paused") {
                                    FeedSectionHeader(
                                        title = "PAUSED",
                                        count = showPaused.size,
                                        accentColor = UndertoneWarning,
                                        modifier = Modifier.padding(top = 6.dp),
                                    )
                                }
                                items(showPaused, key = { "paused_${it.userId}" }) { item ->
                                    val key = "${item.userId}_${item.track.title}_${item.track.artist}"
                                    val isCurrent = previewState.activeTrackKey == key
                                    TrackFeedCard(
                                        item = item,
                                        isPlayingPreview = isCurrent && previewState.isPlaying,
                                        isLoadingPreview = isCurrent && previewState.isLoading,
                                        previewProgress = if (isCurrent) previewState.progress else 0f,
                                        previewProviderLabel = if (isCurrent) previewState.providerLabel else null,
                                        preferredPlatform = privacy.preferredPlatform,
                                        onTogglePreview = { previewPlayer.toggle(key, item.track.toTrackRef()) },
                                        onUserClick = { onOpenProfile(item.userId) },
                                        onReportWrongMatch = { reportNote = ""; reportTarget = item },
                                        nowEpochMs = nowMs,
                                        onToggleVibe = { emoji -> toggleVibeOptimistic(item, emoji) },
                                    )
                                }
                            }

                            if (showRecent.isNotEmpty()) {
                                item(key = "header_recent") {
                                    FeedSectionHeader(
                                        title = "RECENT",
                                        count = showRecent.size,
                                        accentColor = UndertoneTextSecondary,
                                        modifier = Modifier.padding(top = 6.dp),
                                    )
                                }
                                items(showRecent, key = { "recent_${it.userId}" }) { item ->
                                    val key = "${item.userId}_${item.track.title}_${item.track.artist}"
                                    val isCurrent = previewState.activeTrackKey == key
                                    TrackFeedCard(
                                        item = item,
                                        isPlayingPreview = isCurrent && previewState.isPlaying,
                                        isLoadingPreview = isCurrent && previewState.isLoading,
                                        previewProgress = if (isCurrent) previewState.progress else 0f,
                                        previewProviderLabel = if (isCurrent) previewState.providerLabel else null,
                                        preferredPlatform = privacy.preferredPlatform,
                                        onTogglePreview = { previewPlayer.toggle(key, item.track.toTrackRef()) },
                                        onUserClick = { onOpenProfile(item.userId) },
                                        onReportWrongMatch = { reportNote = ""; reportTarget = item },
                                        nowEpochMs = nowMs,
                                        onToggleVibe = { emoji -> toggleVibeOptimistic(item, emoji) },
                                    )
                                }
                            }

                            if (hasLoadedFeed && filterMode != "posts" && items.isEmpty() && posts.isEmpty() && errorMessage == null) {
                                item(key = "empty_feed") {
                                    EmptyFeedCard(onOpenFriends = onOpenFriends)
                                }
                            }
                        }
                    }
                }
            }
            }

            if (showMiniPlayer) {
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
                        .padding(start = 12.dp, end = 12.dp, bottom = MINI_BAR_BOTTOM_OFFSET),
                )
            }
        }
    }

    reportTarget?.let { target ->
        UndertoneModal(
            onDismissRequest = { reportTarget = null },
            eyebrow = "MATCH REPORT",
            title = "Report track match",
            confirmLabel = "Submit",
            dismissLabel = "Cancel",
            onConfirm = {
                reportTarget = null
                scope.launch {
                    feedRepository.reportWrongMatch(
                        rawKeyHex = target.rawKeyHex,
                        rawArtist = target.track.artist,
                        rawTitle = target.track.title,
                        reportedTrackId = target.track.id,
                        note = reportNote.trim(),
                    ).onSuccess {
                        infoMessage = "Report submitted."
                    }.onFailure {
                        errorMessage = it.message
                    }
                }
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(UndertoneRadius.Control))
                        .background(UndertoneBg)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = "REPORTED TRACK",
                        style = UndertoneLabelStyle.copy(
                            color = UndertoneTextTertiary,
                            fontSize = 9.sp,
                        ),
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "${target.track.artist} — ${target.track.title}",
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = UndertoneTextPrimary,
                            fontWeight = FontWeight.Medium,
                        ),
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "OPTIONAL NOTE",
                        style = UndertoneLabelStyle.copy(color = UndertoneTextSecondary),
                    )
                    Box(
                        contentAlignment = Alignment.TopStart,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 68.dp)
                            .clip(RoundedCornerShape(UndertoneRadius.Control))
                            .background(UndertoneBg)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        if (reportNote.isEmpty()) {
                            Text(
                                text = "Which track should it have matched?",
                                style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextTertiary),
                            )
                        }
                        BasicTextField(
                            value = reportNote,
                            onValueChange = { reportNote = it },
                            textStyle = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextPrimary),
                            cursorBrush = SolidColor(UndertonePrimary),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }

    if (showPostComposer && socialRepository != null) {
        UndertoneModal(
            onDismissRequest = { if (!isPublishingPost) showPostComposer = false },
            eyebrow = "SHARE TRACK",
            title = "New post",
            confirmLabel = if (isPublishingPost) "Posting..." else "Publish",
            dismissLabel = "Cancel",
            confirmEnabled = !isPublishingPost && (composerTrack != null || composerCaption.isNotBlank()),
            onConfirm = {
                scope.launch {
                    isPublishingPost = true
                    socialRepository.createFeedPost(
                        caption = composerCaption.trim(),
                        track = composerTrack,
                        groupId = composerGroupId,
                    ).onSuccess { created ->
                        posts = listOf(created) + posts
                        showPostComposer = false
                        composerTrack = null
                        composerCaption = ""
                        composerGroupId = null
                        infoMessage = "Posted to your circle."
                    }.onFailure { err ->
                        errorMessage = err.message ?: "Could not publish post."
                    }
                    isPublishingPost = false
                }
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val selectedTrack = composerTrack
                if (selectedTrack != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(UndertoneRadius.Control))
                            .background(UndertoneAccentMuted)
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = UndertonePrimary,
                            modifier = Modifier.size(16.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = selectedTrack.title,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = UndertoneTextPrimary,
                                    fontWeight = FontWeight.Medium,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = selectedTrack.artist,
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
                                .size(16.dp)
                                .clickable { composerTrack = null },
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(UndertoneRadius.Control))
                            .background(UndertoneBg)
                            .clickable {
                                showComposerTrackPicker = true
                                scope.launch { loadArchiveForComposer() }
                            }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LibraryMusic,
                            contentDescription = null,
                            tint = UndertonePrimary,
                            modifier = Modifier.size(17.dp),
                        )
                        Text(
                            text = "Pick a track",
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = UndertoneTextPrimary,
                                fontWeight = FontWeight.Medium,
                            ),
                        )
                    }
                }

                OndaTextInput(
                    label = "Caption",
                    value = composerCaption,
                    onValueChange = { composerCaption = it },
                    placeholder = "Why does this track hit right now?",
                    singleLine = false,
                    minHeight = 76.dp,
                    maxLength = 500,
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "AUDIENCE",
                        style = UndertoneLabelStyle.copy(
                            fontSize = 9.sp,
                            color = UndertoneTextTertiary,
                        ),
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item(key = "aud_all") {
                            OndaPillChip(
                                label = "All Friends",
                                selected = composerGroupId == null,
                                onClick = { composerGroupId = null },
                            )
                        }
                        items(groupRooms, key = { "aud_${it.roomId}" }) { group ->
                            OndaPillChip(
                                label = group.title,
                                selected = composerGroupId == group.roomId,
                                onClick = { composerGroupId = group.roomId },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showComposerTrackPicker) {
        OndaArchiveTrackPickerModal(
            title = "Pick a track",
            eyebrow = "ARCHIVE & FAVORITES",
            recentTracks = archiveTracks,
            favoriteTracks = favoriteTracks,
            isLoading = isLoadingArchive,
            allowCustomEntry = true,
            onSelectTrack = { track ->
                composerTrack = track
                showComposerTrackPicker = false
            },
            onDismiss = { showComposerTrackPicker = false },
        )
    }

    commentsPostTarget?.let { target ->
        if (socialRepository != null) {
            PostCommentsModal(
                post = target,
                socialRepository = socialRepository,
                onOpenProfile = {
                    commentsPostTarget = null
                    onOpenProfile(it)
                },
                onCommentAdded = { added ->
                    posts = posts.map { row ->
                        if (row.id == target.id) {
                            row.copy(
                                commentCount = row.commentCount + 1,
                                recentComments = (row.recentComments + added).takeLast(3),
                            )
                        } else row
                    }
                },
                onDismiss = { commentsPostTarget = null },
            )
        }
    }

    deletePostTarget?.let { target ->
        UndertoneModal(
            onDismissRequest = { deletePostTarget = null },
            eyebrow = "POST",
            title = "Delete this post?",
            confirmLabel = "Delete",
            dismissLabel = "Cancel",
            isDestructive = true,
            onConfirm = {
                deletePostTarget = null
                scope.launch {
                    socialRepository?.deleteFeedPost(target.id)
                        ?.onSuccess {
                            posts = posts.filterNot { it.id == target.id }
                            infoMessage = "Post deleted."
                        }
                        ?.onFailure { err ->
                            errorMessage = err.message ?: "Could not delete post."
                        }
                }
            },
        ) {
            Text(
                text = "This post will be removed from your friends' feeds.",
                style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
            )
        }
    }
}

@Composable
private fun FeedPostCard(
    post: FeedPostItem,
    isOwnPost: Boolean,
    isPlayingPreview: Boolean,
    isLoadingPreview: Boolean,
    previewProgress: Float,
    previewProviderLabel: String?,
    preferredPlatform: StreamingPlatform,
    onTogglePreview: () -> Unit,
    onAuthorClick: () -> Unit,
    onToggleReaction: (String) -> Unit,
    onOpenComments: () -> Unit,
    onShareToChat: (() -> Unit)?,
    onDelete: () -> Unit,
    nowMs: Long,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(UndertoneSurface)
            .padding(UndertoneSpacing.CardPadding),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onAuthorClick),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(UndertoneSurfaceHigh),
                ) {
                    Text(
                        text = (post.authorDisplayName ?: post.authorUsername).take(1).uppercase(),
                        style = UndertoneLabelStyle.copy(
                            color = UndertoneTextPrimary,
                            fontWeight = FontWeight.Medium,
                        ),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = post.authorDisplayName ?: post.authorUsername,
                            style = MaterialTheme.typography.titleSmall.copy(
                                color = UndertoneTextPrimary,
                                fontWeight = FontWeight.Medium,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (!post.groupName.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(UndertoneAccentMuted)
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = post.groupName!!.uppercase(),
                                    style = UndertoneLabelStyle.copy(
                                        fontSize = 8.sp,
                                        lineHeight = 10.sp,
                                        color = UndertonePrimary,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    Text(
                        text = "@${post.authorUsername} \u00B7 ${formatRelativeTimeCompact(post.createdAtEpochMs, nowMs)}",
                        style = UndertoneMonoStyle.copy(
                            fontSize = 10.sp,
                            color = UndertoneTextTertiary,
                        ),
                        maxLines = 1,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (onShareToChat != null) {
                    UndertoneCircleIconButton(
                        onClick = onShareToChat,
                        icon = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Share to chat",
                        size = 28.dp,
                        containerColor = Color.Transparent,
                        tint = UndertoneTextTertiary,
                    )
                }
                if (isOwnPost) {
                    UndertoneCircleIconButton(
                        onClick = onDelete,
                        icon = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete post",
                        size = 28.dp,
                        containerColor = Color.Transparent,
                        tint = UndertoneTextTertiary,
                    )
                }
            }
        }

        if (post.caption.isNotBlank()) {
            Text(
                text = post.caption,
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = UndertoneTextPrimary,
                ),
            )
        }

        post.track?.let { track ->
            OndaTrackCard(
                track = track,
                isPlayingPreview = isPlayingPreview,
                isLoadingPreview = isLoadingPreview,
                previewProgress = previewProgress,
                previewProviderLabel = previewProviderLabel,
                preferredPlatform = preferredPlatform,
                onTogglePreview = onTogglePreview,
                containerColor = UndertoneSurfaceHigh,
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            val likeReaction = post.reactions.firstOrNull { it.emoji == "❤️" }
            val likeCount = likeReaction?.count ?: 0
            val isLiked = likeReaction?.reactedByMe == true
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(UndertoneRadius.Pill))
                    .background(if (isLiked) UndertoneAccentMuted else UndertoneSurfaceHigh.copy(alpha = 0.72f))
                    .clickable { onToggleReaction("❤️") }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Icon(
                    imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = if (isLiked) "Unlike" else "Like",
                    tint = if (isLiked) UndertonePrimary else UndertoneTextSecondary,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = if (likeCount > 0) likeCount.toString() else "Like",
                    style = UndertoneMonoStyle.copy(
                        fontSize = 10.sp,
                        color = if (isLiked) UndertonePrimary else UndertoneTextSecondary,
                    ),
                )
            }
            Spacer(Modifier.width(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(UndertoneRadius.Pill))
                    .background(UndertoneSurfaceHigh.copy(alpha = 0.72f))
                    .clickable(onClick = onOpenComments)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChatBubbleOutline,
                    contentDescription = "Comments",
                    tint = UndertoneTextSecondary,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = post.commentCount.toString(),
                    style = UndertoneMonoStyle.copy(
                        fontSize = 10.sp,
                        color = UndertoneTextSecondary,
                    ),
                )
            }
        }
    }
}

@Composable
private fun PostCommentsModal(
    post: FeedPostItem,
    socialRepository: SocialRepository,
    onOpenProfile: (String) -> Unit,
    onCommentAdded: (FeedPostComment) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var comments by remember { mutableStateOf(post.recentComments) }
    var isLoading by remember { mutableStateOf(true) }
    var draft by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(post.id) {
        isLoading = true
        socialRepository.getFeedPostComments(post.id)
            .onSuccess {
                comments = it
                errorMsg = null
            }
            .onFailure {
                errorMsg = it.message ?: "Could not load comments."
            }
        isLoading = false
    }

    UndertoneModal(
        onDismissRequest = onDismiss,
        eyebrow = "COMMENTS",
        title = post.track?.title ?: (post.authorDisplayName ?: post.authorUsername),
        dismissLabel = "Close",
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (isLoading && comments.isEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(vertical = 10.dp),
                ) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = UndertonePrimary,
                        trackColor = UndertoneHairline,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = "Loading comments...",
                        style = UndertoneMonoStyle.copy(color = UndertoneTextSecondary),
                    )
                }
            } else if (comments.isEmpty()) {
                Text(
                    text = "No comments yet. Say what you think of this track.",
                    style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                    modifier = Modifier.padding(vertical = 6.dp),
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp),
                ) {
                    items(comments, key = { "cmt_${it.id}" }) { comment ->
                        Column(
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(UndertoneRadius.Control))
                                .background(UndertoneBg)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = comment.authorDisplayName ?: comment.authorUsername,
                                    style = UndertoneLabelStyle.copy(
                                        fontSize = 10.sp,
                                        color = UndertonePrimary,
                                    ),
                                    modifier = Modifier.clickable { onOpenProfile(comment.authorId) },
                                )
                                Text(
                                    text = formatRelativeTimeCompact(comment.createdAtEpochMs),
                                    style = UndertoneMonoStyle.copy(
                                        fontSize = 9.sp,
                                        color = UndertoneTextTertiary,
                                    ),
                                )
                            }
                            Text(
                                text = comment.body,
                                style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextPrimary),
                            )
                        }
                    }
                }
            }

            errorMsg?.let {
                Text(
                    text = it,
                    style = UndertoneMonoStyle.copy(fontSize = 10.sp, color = UndertoneError),
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    OndaTextInput(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = "Reply...",
                        maxLength = 400,
                    )
                }
                val canPost = !isSubmitting && draft.isNotBlank()
                UndertoneCircleIconButton(
                    onClick = {
                        if (!canPost) return@UndertoneCircleIconButton
                        scope.launch {
                            isSubmitting = true
                            socialRepository.addFeedPostComment(post.id, draft.trim())
                                .onSuccess { added ->
                                    comments = comments + added
                                    draft = ""
                                    errorMsg = null
                                    onCommentAdded(added)
                                }
                                .onFailure { errorMsg = it.message ?: "Could not post reply." }
                            isSubmitting = false
                        }
                    },
                    icon = Icons.AutoMirrored.Rounded.Send,
                    contentDescription = "Send comment",
                    size = 40.dp,
                    containerColor = if (canPost) UndertonePrimary else UndertoneSurfaceHigh,
                    tint = if (canPost) UndertoneOnPrimary else UndertoneTextTertiary,
                )
            }
        }
    }
}

@Composable
private fun EmptyPostsCard(onShareTrack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(UndertoneRadius.Card))
            .background(UndertoneSurface)
            .padding(UndertoneSpacing.Md),
    ) {
        Text(
            text = "No shared posts yet",
            style = MaterialTheme.typography.titleSmall.copy(color = UndertoneTextPrimary),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Share a track from your listening archive with all friends or a named group.",
            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
        )
        Spacer(Modifier.height(12.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .clip(RoundedCornerShape(UndertoneRadius.Pill))
                .background(UndertonePrimary)
                .clickable(onClick = onShareTrack)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(
                text = "Share track",
                style = MaterialTheme.typography.bodySmall.copy(
                    color = UndertoneOnPrimary,
                    fontWeight = FontWeight.Medium,
                ),
            )
        }
    }
}

@Composable
private fun OndaFeedHeader(
    subtitle: String?,
    isLive: Boolean,
    showStatusDot: Boolean,
    statusColor: Color,
    showSignInPill: Boolean,
    onConnectAccount: () -> Unit,
    ghostUntilLabel: String?,
    onStopGhost: () -> Unit,
    showControls: Boolean,
    showToggleMode: Boolean = true,
    isFocusMode: Boolean,
    onShareTrack: () -> Unit = {},
    onToggleMode: () -> Unit,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(UndertoneBg)
            .heightIn(min = 60.dp)
            .padding(horizontal = UndertoneSpacing.ScreenHorizontal, vertical = 10.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "unda",
                style = MaterialTheme.typography.titleMedium.copy(
                    color = UndertoneTextPrimary,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = (-0.3).sp,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank() || showStatusDot) {
                Spacer(Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (showStatusDot) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(statusColor),
                        )
                    }
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = UndertoneMonoStyle.copy(
                                color = if (isLive) statusColor else UndertoneTextSecondary,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!ghostUntilLabel.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(UndertoneRadius.Pill))
                        .background(UndertoneWarningMuted)
                        .clickable(onClick = onStopGhost)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VisibilityOff,
                        contentDescription = "Incognito active",
                        tint = UndertoneWarning,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = ghostUntilLabel,
                        style = UndertoneMonoStyle.copy(
                            color = UndertoneWarning,
                            fontSize = 10.sp,
                        ),
                    )
                }
            }

            if (showSignInPill) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(UndertoneRadius.Pill))
                        .background(UndertoneAccentMuted)
                        .clickable(onClick = onConnectAccount)
                        .padding(horizontal = 13.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = "Sign in",
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = UndertonePrimary,
                            fontWeight = FontWeight.Medium,
                        ),
                    )
                }
            }

            if (showControls) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(UndertoneRadius.Pill))
                        .background(UndertoneAccentMuted)
                        .clickable(onClick = onShareTrack)
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = UndertonePrimary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "Share",
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = UndertonePrimary,
                            fontWeight = FontWeight.Medium,
                        ),
                    )
                }

                AnimatedVisibility(
                    visible = showToggleMode,
                    enter = fadeIn(tween(160)),
                    exit = fadeOut(tween(120)),
                ) {
                    UndertoneCircleIconButton(
                        onClick = onToggleMode,
                        icon = if (isFocusMode) Icons.Rounded.Layers else Icons.Rounded.Album,
                        contentDescription = if (isFocusMode) "Flux view" else "Focus view",
                        containerColor = if (isFocusMode) UndertoneAccentMuted else UndertoneSurface,
                        borderColor = Color.Transparent,
                        tint = if (isFocusMode) UndertonePrimary else UndertoneTextSecondary,
                    )
                }

                UndertoneCircleIconButton(
                    onClick = onRefresh,
                    icon = Icons.Rounded.Refresh,
                    contentDescription = "Refresh",
                    tint = if (isRefreshing) UndertonePrimary else UndertoneTextSecondary,
                )
            }
        }
    }
}

@Composable
private fun OndaFocusFeedView(
    items: List<FeedItem>,
    focusedItem: FeedItem,
    onSelectUser: (String) -> Unit,
    isPlayingPreview: Boolean,
    isLoadingPreview: Boolean,
    previewProgress: Float,
    previewProviderLabel: String?,
    preferredPlatformName: String,
    onTogglePreview: () -> Unit,
    onToggleResonate: () -> Unit,
    onOpenExternal: () -> Unit,
    onShareToChat: (() -> Unit)? = null,
    onOpenProfile: () -> Unit,
    onReportWrongMatch: (() -> Unit)?,
    nowEpochMs: Long,
    hasNotificationAccess: Boolean,
    onOpenNotificationSettings: () -> Unit,
    infoMessage: String?,
    onDismissInfo: () -> Unit,
    errorMessage: String?,
    onDismissError: () -> Unit,
    previewErrorMessage: String?,
    bottomPadding: androidx.compose.ui.unit.Dp,
) {
    val isLive = focusedItem.displayStatus == FeedDisplayStatus.LISTENING_NOW
    val isPaused = focusedItem.displayStatus == FeedDisplayStatus.PAUSED
    val statusColor = when {
        isLive -> UndertonePrimary
        isPaused -> UndertoneWarning
        else -> UndertoneTextSecondary
    }
    val focusedFirstName = shortFirstName(focusedItem)
    val statusPhrase = when {
        isLive -> "${focusedFirstName.uppercase()} LISTENING NOW"
        isPaused -> "${focusedFirstName.uppercase()} PAUSED"
        else -> "${focusedFirstName.uppercase()} RECENT"
    }

    val durationMs = focusedItem.track.durationMs
    val expectedEndMs = focusedItem.expectedEndAtEpochMs
    val songProgress: Float? = if (isLive && durationMs != null && durationMs > 0L && expectedEndMs != null) {
        val remaining = (expectedEndMs - nowEpochMs).coerceAtLeast(0L).toFloat()
        ((durationMs.toFloat() - remaining) / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        null
    }
    val elapsedMs: Long? = if (songProgress != null && durationMs != null) {
        (durationMs * songProgress).toLong().coerceIn(0L, durationMs)
    } else {
        null
    }

    val totalReactions = focusedItem.reactions.sumOf { it.count }
    val resonatedByMe = focusedItem.reactions.any { it.emoji == RESONATE_WIRE_KEY && it.reactedByMe }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = 6.dp, bottom = bottomPadding),
    ) {
        // Horizontal friend switcher pills
        LazyRow(
            contentPadding = PaddingValues(horizontal = UndertoneSpacing.ScreenHorizontal),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(items, key = { "focus_pill_${it.userId}" }) { friend ->
                val isSelected = friend.userId == focusedItem.userId
                val friendLive = friend.displayStatus == FeedDisplayStatus.LISTENING_NOW
                val friendPaused = friend.displayStatus == FeedDisplayStatus.PAUSED
                val dotColor = when {
                    friendLive -> UndertonePrimary
                    friendPaused -> UndertoneWarning
                    else -> UndertoneTextTertiary
                }
                val bg by animateColorAsState(
                    targetValue = if (isSelected) UndertoneSurfaceHigh else UndertoneSurface,
                    animationSpec = tween(160),
                    label = "focus_pill_bg",
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(UndertoneRadius.Pill))
                        .background(bg)
                        .clickable { onSelectUser(friend.userId) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    if (isSelected || friendLive || friendPaused) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(dotColor),
                        )
                    }
                    Text(
                        text = shortFirstName(friend),
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = if (isSelected) UndertoneTextPrimary else UndertoneTextSecondary,
                            fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                            fontSize = 13.sp,
                        ),
                        maxLines = 1,
                    )
                    if (!isSelected && !friendLive) {
                        Text(
                            text = compactAgeLabel(friend.relativeTimeLabel),
                            style = UndertoneMonoStyle.copy(
                                color = UndertoneTextTertiary,
                                fontSize = 10.sp,
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = UndertoneSpacing.ScreenHorizontal),
        ) {
            if (!hasNotificationAccess) {
                Spacer(Modifier.height(12.dp))
                NotificationOffBanner(onEnable = onOpenNotificationSettings)
            }
            infoMessage?.let { msg ->
                Spacer(Modifier.height(10.dp))
                NoticeStrip(
                    label = "INFO",
                    message = msg,
                    accentColor = UndertonePrimary,
                    backgroundColor = UndertoneAccentMuted,
                    onDismiss = onDismissInfo,
                )
            }
            errorMessage?.let { msg ->
                Spacer(Modifier.height(10.dp))
                NoticeStrip(
                    label = "ERROR",
                    message = msg,
                    accentColor = UndertoneError,
                    backgroundColor = UndertoneErrorMuted,
                    onDismiss = onDismissError,
                )
            }
            previewErrorMessage?.let { msg ->
                Spacer(Modifier.height(10.dp))
                NoticeStrip(
                    label = "PREVIEW",
                    message = msg,
                    accentColor = UndertoneWarning,
                    backgroundColor = UndertoneWarningMuted,
                )
            }

            Spacer(Modifier.height(18.dp))

            // Mono status header (tapping opens profile)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(UndertoneRadius.Pill))
                    .clickable(onClick = onOpenProfile)
                    .padding(vertical = 2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    if (isLive) {
                        LiveSignalBars(
                            color = UndertonePrimary,
                            isAnimating = true,
                            barCount = 3,
                            barWidth = 2.dp,
                            barSpacing = 1.5.dp,
                            height = 10.dp,
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(statusColor),
                        )
                    }
                    Text(
                        text = statusPhrase,
                        style = UndertoneMonoStyle.copy(
                            color = if (isLive) UndertonePrimary else statusColor,
                            letterSpacing = 0.7.sp,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = focusedItem.platform.shortLabel.uppercase(),
                    style = UndertoneMonoStyle.copy(
                        color = UndertoneTextSecondary,
                        letterSpacing = 0.6.sp,
                    ),
                )
            }

            Spacer(Modifier.height(12.dp))

            // Large borderless 16dp-rounded square album artwork (tap to play/pause preview)
            val focusOutlinePath = remember { Path() }
            val focusSegmentPath = remember { Path() }
            val focusPathMeasure = remember { PathMeasure() }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(UndertoneRadius.Card))
                    .background(UndertoneSurface)
                    .clickable(onClick = onTogglePreview)
                    .then(
                        if (isPlayingPreview && previewProgress > 0f) {
                            Modifier.drawWithContent {
                                drawContent()
                                val strokePx = 2.5.dp.toPx()
                                val inset = strokePx / 2f
                                val r = (UndertoneRadius.Card.toPx() - inset).coerceAtLeast(0f)
                                focusOutlinePath.reset()
                                focusOutlinePath.addRoundRect(
                                    RoundRect(
                                        left = inset,
                                        top = inset,
                                        right = size.width - inset,
                                        bottom = size.height - inset,
                                        cornerRadius = CornerRadius(r, r),
                                    ),
                                )
                                focusPathMeasure.setPath(focusOutlinePath, false)
                                focusSegmentPath.reset()
                                focusPathMeasure.getSegment(
                                    0f,
                                    focusPathMeasure.length * previewProgress.coerceIn(0f, 1f),
                                    focusSegmentPath,
                                    true,
                                )
                                drawPath(
                                    path = focusSegmentPath,
                                    color = UndertonePrimary,
                                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                                )
                            }
                        } else {
                            Modifier
                        },
                    ),
            ) {
                if (!focusedItem.track.coverUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = focusedItem.track.coverUrl,
                        contentDescription = focusedItem.track.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Album,
                        contentDescription = null,
                        tint = if (isLive) UndertonePrimary else UndertoneTextTertiary,
                        modifier = Modifier.size(64.dp),
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp)
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(UndertoneBg.copy(alpha = 0.72f)),
                ) {
                    if (isLoadingPreview) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = UndertonePrimary,
                            trackColor = Color.Transparent,
                            modifier = Modifier.size(16.dp),
                        )
                    } else {
                        Icon(
                            imageVector = if (isPlayingPreview) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlayingPreview) "Pause preview" else "Play preview",
                            tint = if (isPlayingPreview) UndertonePrimary else UndertoneTextPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            // Title, Artist & circular Play Preview / Resonate controls
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = focusedItem.track.title,
                        style = UndertoneDisplayStyle,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = focusedItem.track.artist,
                        style = MaterialTheme.typography.bodyLarge.copy(color = UndertoneTextSecondary),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = when {
                        (isPlayingPreview || isLoadingPreview) && !previewProviderLabel.isNullOrBlank() ->
                            "PREVIEW \u00B7 ${previewProviderLabel.uppercase()}"
                        !focusedItem.track.album.isNullOrBlank() -> focusedItem.track.album
                        else -> null
                    }
                    if (!meta.isNullOrBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = meta,
                            style = UndertoneMonoStyle.copy(
                                fontSize = 10.sp,
                                color = if (isPlayingPreview || isLoadingPreview) UndertonePrimary else UndertoneTextTertiary,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // Circular Resonate toggle button (borderless tonal); cover artwork itself handles Play/Pause preview
                val resBg by animateColorAsState(
                    targetValue = if (resonatedByMe) UndertoneAccentMuted else UndertoneSurface,
                    animationSpec = tween(160),
                    label = "focus_res_bg",
                )
                val resFg by animateColorAsState(
                    targetValue = if (resonatedByMe) UndertonePrimary else UndertoneTextSecondary,
                    animationSpec = tween(160),
                    label = "focus_res_fg",
                )
                Surface(
                    onClick = onToggleResonate,
                    shape = CircleShape,
                    color = resBg,
                    modifier = Modifier.size(42.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        FocusResonateGlyph(active = resonatedByMe, color = resFg)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // 4dp rounded-full sage progress bar or relative timestamp
            if (songProgress != null && elapsedMs != null && durationMs != null) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp),
                ) {
                    val radius = size.height / 2f
                    drawRoundRect(
                        color = UndertoneSurfaceHigh,
                        size = size,
                        cornerRadius = CornerRadius(radius, radius),
                    )
                    val activeW = (size.width * songProgress).coerceIn(0f, size.width)
                    if (activeW > 0f) {
                        drawRoundRect(
                            color = UndertonePrimary,
                            size = Size(activeW.coerceAtLeast(size.height), size.height),
                            cornerRadius = CornerRadius(radius, radius),
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = formatDurationMmSs(elapsedMs),
                        style = UndertoneMonoStyle.copy(color = UndertoneTextSecondary),
                    )
                    Text(
                        text = formatDurationMmSs(durationMs),
                        style = UndertoneMonoStyle.copy(color = UndertoneTextTertiary),
                    )
                }
            } else {
                Text(
                    text = if (isPaused) {
                        "Paused \u00B7 ${focusedItem.relativeTimeLabel}"
                    } else {
                        "Played ${focusedItem.relativeTimeLabel}"
                    },
                    style = UndertoneMonoStyle.copy(color = if (isPaused) UndertoneWarning else UndertoneTextSecondary),
                )
            }

            Spacer(Modifier.height(16.dp))

            // Full-width rounded-xl tonal "Open in <Service>" CTA + optional Send-to-chat button
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Surface(
                    onClick = onOpenExternal,
                    shape = RoundedCornerShape(UndertoneRadius.Control),
                    color = UndertoneSurfaceHigh,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            tint = UndertoneTextPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Open in $preferredPlatformName",
                            style = MaterialTheme.typography.titleSmall.copy(
                                color = UndertoneTextPrimary,
                                fontWeight = FontWeight.Medium,
                            ),
                        )
                    }
                }
                if (onShareToChat != null) {
                    Surface(
                        onClick = onShareToChat,
                        shape = RoundedCornerShape(UndertoneRadius.Control),
                        color = UndertoneSurfaceHigh,
                        modifier = Modifier.size(50.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Send to chat",
                                tint = UndertoneTextPrimary,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Subtle footer metadata row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "View profile",
                        style = UndertoneMonoStyle.copy(color = UndertoneTextSecondary),
                        modifier = Modifier
                            .clip(RoundedCornerShape(UndertoneRadius.Pill))
                            .clickable(onClick = onOpenProfile)
                            .padding(vertical = 4.dp),
                    )
                    if (totalReactions > 0) {
                        Text(
                            text = if (totalReactions == 1) "1 resonance" else "$totalReactions resonances",
                            style = UndertoneMonoStyle.copy(
                                color = if (resonatedByMe) UndertonePrimary else UndertoneTextTertiary,
                            ),
                        )
                    }
                }
                if (onReportWrongMatch != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(UndertoneRadius.Pill))
                            .clickable(onClick = onReportWrongMatch)
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Flag,
                            contentDescription = null,
                            tint = UndertoneTextTertiary,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = "Report",
                            style = UndertoneMonoStyle.copy(color = UndertoneTextTertiary),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FocusResonateGlyph(
    active: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(16.dp)) {
        val center = Offset(size.width / 2f, size.height / 2f)
        drawCircle(
            color = color,
            radius = if (active) size.minDimension * 0.21f else size.minDimension * 0.16f,
            center = center,
        )
        drawCircle(
            color = color.copy(alpha = if (active) 0.95f else 0.72f),
            radius = size.minDimension * 0.41f,
            center = center,
            style = Stroke(width = 1.4.dp.toPx()),
        )
    }
}

@Composable
private fun FeedFilterPill(
    label: String,
    count: Int,
    selected: Boolean,
    activeContainer: Color,
    activeContent: Color,
    activeCountColor: Color,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(
        targetValue = if (selected) activeContainer else Color.Transparent,
        animationSpec = tween(150),
        label = "feed_filter_bg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) activeContent else UndertoneTextSecondary,
        animationSpec = tween(150),
        label = "feed_filter_fg",
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(UndertoneRadius.Pill))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(
                color = fg,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            ),
            maxLines = 1,
        )
        Text(
            text = count.toString(),
            style = UndertoneMonoStyle.copy(
                color = if (selected) activeCountColor else UndertoneTextTertiary,
                fontSize = 11.sp,
            ),
            maxLines = 1,
        )
    }
}

@Composable
private fun FeedSectionHeader(
    title: String,
    count: Int,
    accentColor: Color,
    modifier: Modifier = Modifier,
    showSignalBars: Boolean = false,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
    ) {
        if (showSignalBars) {
            LiveSignalBars(
                color = accentColor,
                isAnimating = true,
                barCount = 3,
                barWidth = 1.75.dp,
                barSpacing = 1.5.dp,
                height = 10.dp,
            )
        }
        Text(
            text = title,
            style = UndertoneLabelStyle.copy(
                color = accentColor,
                letterSpacing = 1.sp,
            ),
        )
        Text(
            text = "\u00B7 $count",
            style = UndertoneMonoStyle.copy(
                color = UndertoneTextTertiary,
                fontSize = 10.sp,
            ),
        )
    }
}

@Composable
private fun KillSwitchBanner(message: String) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(UndertoneRadius.Control))
            .background(UndertoneWarningMuted)
            .padding(14.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Warning,
            contentDescription = null,
            tint = UndertoneWarning,
            modifier = Modifier.size(16.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = "UPDATE REQUIRED",
                style = UndertoneLabelStyle.copy(color = UndertoneWarning),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextPrimary),
            )
        }
    }
}

@Composable
private fun NotificationOffBanner(onEnable: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(UndertoneRadius.Card))
            .background(UndertoneSurface)
            .padding(14.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(UndertoneAccentMuted),
        ) {
            Icon(
                imageVector = Icons.Rounded.NotificationsOff,
                contentDescription = null,
                tint = UndertonePrimary,
                modifier = Modifier.size(17.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Audio capture off",
                style = MaterialTheme.typography.titleSmall.copy(color = UndertoneTextPrimary),
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "Allow media access so friends see what you play.",
                style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
            )
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .clip(RoundedCornerShape(UndertoneRadius.Pill))
                .background(UndertonePrimary)
                .clickable(onClick = onEnable)
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Text(
                text = "Enable",
                style = MaterialTheme.typography.bodySmall.copy(
                    color = UndertoneOnPrimary,
                    fontWeight = FontWeight.Medium,
                ),
            )
        }
    }
}

@Composable
private fun IncognitoBanner(
    untilLabel: String,
    onStop: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(UndertoneRadius.Control))
            .background(UndertoneWarningMuted)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.VisibilityOff,
            contentDescription = null,
            tint = UndertoneWarning,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = "Incognito active until $untilLabel",
            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneWarning),
            modifier = Modifier.weight(1f),
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .clip(RoundedCornerShape(UndertoneRadius.Pill))
                .background(UndertoneBg.copy(alpha = 0.55f))
                .clickable(onClick = onStop)
                .padding(horizontal = 12.dp, vertical = 5.dp),
        ) {
            Text(
                text = "Stop",
                style = MaterialTheme.typography.bodySmall.copy(
                    color = UndertoneWarning,
                    fontWeight = FontWeight.Medium,
                ),
            )
        }
    }
}

@Composable
private fun UnknownPackageCard(
    packageName: String,
    onClassify: (Boolean) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(UndertoneRadius.Card))
            .background(UndertoneSurface)
            .padding(UndertoneSpacing.CardPadding),
    ) {
        Text(
            text = "UNKNOWN MEDIA APP",
            style = UndertoneLabelStyle.copy(color = UndertoneTextSecondary),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = packageName,
            style = UndertoneMonoStyle.copy(
                color = UndertoneTextPrimary,
                fontSize = 12.sp,
            ),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Is this a music app?",
            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(UndertoneRadius.Pill))
                    .background(UndertonePrimary)
                    .clickable { onClassify(true) }
                    .padding(horizontal = 18.dp, vertical = 8.dp),
            ) {
                Text(
                    text = "Yes",
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = UndertoneOnPrimary,
                        fontWeight = FontWeight.Medium,
                    ),
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(UndertoneRadius.Pill))
                    .background(UndertoneSurfaceHigh)
                    .clickable { onClassify(false) }
                    .padding(horizontal = 18.dp, vertical = 8.dp),
            ) {
                Text(
                    text = "No",
                    style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                )
            }
        }
    }
}

@Composable
private fun EmptyLiveCard(onShowAll: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(UndertoneRadius.Card))
            .background(UndertoneSurface)
            .padding(UndertoneSpacing.Md),
    ) {
        Text(
            text = "No one listening live",
            style = MaterialTheme.typography.titleSmall.copy(color = UndertoneTextPrimary),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Nobody in your circle is playing music right now.",
            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
        )
        Spacer(Modifier.height(12.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .clip(RoundedCornerShape(UndertoneRadius.Pill))
                .background(UndertoneSurfaceHigh)
                .clickable(onClick = onShowAll)
                .padding(horizontal = 14.dp, vertical = 7.dp),
        ) {
            Text(
                text = "Show all",
                style = MaterialTheme.typography.bodySmall.copy(
                    color = UndertoneTextPrimary,
                    fontWeight = FontWeight.Medium,
                ),
            )
        }
    }
}

@Composable
private fun SignedOutFeedCard(onSignIn: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(UndertoneSurface)
            .padding(20.dp),
    ) {
        LiveSignalBars(
            color = UndertonePrimary,
            isAnimating = false,
            barCount = 3,
            height = 14.dp,
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = "See what your friends are playing",
            style = MaterialTheme.typography.titleLarge.copy(color = UndertoneTextPrimary),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Sign in to follow your circle across Spotify, YouTube Music, Apple Music, or Deezer and hear 30-second previews. Your own tracks are already tracked privately in Profile.",
            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
        )
        Spacer(Modifier.height(16.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(UndertoneRadius.Pill))
                .background(UndertonePrimary)
                .clickable(onClick = onSignIn)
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

@Composable
private fun FeedLoadingPlaceholders() {
    val transition = rememberInfiniteTransition(label = "feed_skeleton")
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.5f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "feed_skeleton_alpha",
    )
    Column(verticalArrangement = Arrangement.spacedBy(UndertoneSpacing.Sm)) {
        repeat(2) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(UndertoneSurface.copy(alpha = pulseAlpha))
                    .padding(UndertoneSpacing.CardPadding),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(UndertoneSurfaceHigh),
                    )
                    Box(
                        modifier = Modifier
                            .width(108.dp)
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(UndertoneSurfaceHigh),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(UndertoneSurfaceHigh),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .width(164.dp)
                                .height(13.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(UndertoneSurfaceHigh),
                        )
                        Box(
                            modifier = Modifier
                                .width(112.dp)
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(UndertoneSurfaceHigh),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyFeedCard(onOpenFriends: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(UndertoneRadius.Card))
            .background(UndertoneSurface)
            .padding(20.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(UndertoneRadius.Control))
                .background(UndertoneAccentMuted),
        ) {
            Icon(
                imageVector = Icons.Rounded.GroupAdd,
                contentDescription = null,
                tint = UndertonePrimary,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = "Your feed is quiet",
            style = MaterialTheme.typography.titleLarge.copy(color = UndertoneTextPrimary),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Add friends to see what they're playing in real time across Spotify, YT Music, Apple Music, and Deezer.",
            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
        )
        Spacer(Modifier.height(16.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(UndertoneRadius.Pill))
                .background(UndertonePrimary)
                .clickable(onClick = onOpenFriends)
                .padding(vertical = 12.dp),
        ) {
            Text(
                text = "Add friends",
                style = MaterialTheme.typography.titleSmall.copy(
                    color = UndertoneOnPrimary,
                    fontWeight = FontWeight.Medium,
                ),
            )
        }
    }
}

@Composable
private fun NoticeStrip(
    label: String,
    message: String,
    accentColor: Color,
    backgroundColor: Color,
    modifier: Modifier = Modifier,
    onDismiss: (() -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(UndertoneRadius.Control))
            .background(backgroundColor)
            .padding(start = 12.dp, end = if (onDismiss != null) 8.dp else 12.dp, top = 9.dp, bottom = 9.dp),
    ) {
        Text(
            text = label,
            style = UndertoneLabelStyle.copy(
                color = accentColor,
                fontSize = 9.sp,
            ),
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextPrimary),
            modifier = Modifier.weight(1f),
        )
        if (onDismiss != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Dismiss",
                    tint = UndertoneTextSecondary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

private fun shortFirstName(item: FeedItem): String {
    val raw = item.displayName?.takeIf { it.isNotBlank() } ?: item.username
    return raw.trim().substringBefore(' ')
}

private fun compactAgeLabel(relative: String): String {
    val trimmed = relative.trim().lowercase()
    return when {
        trimmed.startsWith("just") -> "now"
        trimmed.endsWith(" ago") -> trimmed.removeSuffix(" ago").trim()
        trimmed == "yesterday" -> "1d"
        else -> trimmed
    }
}

private fun formatDurationMmSs(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%02d:%02d".format(minutes, seconds)
}

private fun formatClockHhMm(epochMs: Long): String =
    SimpleDateFormat("HH:mm", Locale.US).format(Date(epochMs))
