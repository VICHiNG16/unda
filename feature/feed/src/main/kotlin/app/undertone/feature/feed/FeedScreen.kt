package app.undertone.feature.feed

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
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
import app.undertone.core.domain.repository.SettingsRepository
import app.undertone.core.model.AppRemoteConfig
import app.undertone.core.model.FeedDisplayStatus
import app.undertone.core.model.FeedItem
import app.undertone.core.model.FeedReactionSummary
import app.undertone.core.model.UserPrivacySettings
import app.undertone.core.player.PreviewPlayer
import app.undertone.core.ui.FloatingPreviewMiniBar
import app.undertone.core.ui.LiveSignalBars
import app.undertone.core.ui.TrackFeedCard
import app.undertone.core.ui.UndertoneAccentMuted
import app.undertone.core.ui.UndertoneBg
import app.undertone.core.ui.UndertoneCircleIconButton
import app.undertone.core.ui.UndertoneDisplayStyle
import app.undertone.core.ui.UndertoneError
import app.undertone.core.ui.UndertoneErrorMuted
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
import coil3.compose.AsyncImage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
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
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val previewState by previewPlayer.state.collectAsState()
    val privacy by settingsRepository.privacySettings.collectAsState(initial = UserPrivacySettings())

    var items by remember { mutableStateOf<List<FeedItem>>(emptyList()) }
    var lastServerNow by remember { mutableLongStateOf(0L) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var infoMessage by remember { mutableStateOf<String?>(null) }
    var remoteConfig by remember { mutableStateOf<AppRemoteConfig?>(null) }
    var isRefreshing by remember { mutableStateOf(false) }
    var filterMode by rememberSaveable { mutableStateOf("all") }
    var viewMode by rememberSaveable { mutableStateOf("flux") }
    var focusedUserId by rememberSaveable { mutableStateOf<String?>(null) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var reportTarget by remember { mutableStateOf<FeedItem?>(null) }
    var reportNote by remember { mutableStateOf("") }

    suspend fun refresh(full: Boolean) {
        if (!isSignedIn) {
            items = emptyList()
            errorMessage = null
            isRefreshing = false
            return
        }
        val result = if (full || lastServerNow == 0L) {
            feedRepository.getFeed()
        } else {
            feedRepository.getFeedChanges(lastServerNow)
        }
        result
            .onSuccess { page ->
                items = page.items
                lastServerNow = page.serverNowEpochMs
                errorMessage = null
            }
            .onFailure { errorMessage = it.message ?: "Failed to load feed" }
        isRefreshing = false
    }

    LaunchedEffect(lifecycle, isSignedIn) {
        if (!isSignedIn) {
            items = emptyList()
            errorMessage = null
            isRefreshing = false
            return@LaunchedEffect
        }
        feedRepository.getRemoteConfig().onSuccess { remoteConfig = it }
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            refresh(full = true)
            while (true) {
                delay(30_000L)
                refresh(full = false)
            }
        }
    }

    val liveItems = items.filter { it.displayStatus == FeedDisplayStatus.LISTENING_NOW }
    val pausedItems = items.filter { it.displayStatus == FeedDisplayStatus.PAUSED }
    val recentItems = items.filter { it.displayStatus == FeedDisplayStatus.RECENT }
    val showPaused = if (filterMode == "live") emptyList() else pausedItems
    val showRecent = if (filterMode == "live") emptyList() else recentItems
    val focusList = liveItems + pausedItems + recentItems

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
                isFocusMode = isFocusMode,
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

                            if (items.isNotEmpty()) {
                                item(key = "filter_bar") {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        FeedFilterPill(
                                            label = "All",
                                            count = items.size,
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
                                    }
                                }
                            }

                            if (liveItems.isNotEmpty()) {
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

                            if (items.isEmpty() && errorMessage == null) {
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
    isFocusMode: Boolean,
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
                UndertoneCircleIconButton(
                    onClick = onToggleMode,
                    icon = if (isFocusMode) Icons.Rounded.ViewAgenda else Icons.Rounded.Album,
                    contentDescription = if (isFocusMode) "Flux view" else "Focus view",
                    containerColor = if (isFocusMode) UndertoneAccentMuted else UndertoneSurface,
                    borderColor = Color.Transparent,
                    tint = if (isFocusMode) UndertonePrimary else UndertoneTextSecondary,
                )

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

                // Circular Play Preview button with sage progress ring
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(48.dp)) {
                    if (isLoadingPreview) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = UndertonePrimary,
                            trackColor = UndertoneSurfaceHigh,
                            modifier = Modifier.size(24.dp),
                        )
                    } else {
                        if (isPlayingPreview) {
                            CircularProgressIndicator(
                                progress = { previewProgress.coerceIn(0f, 1f) },
                                strokeWidth = 2.5.dp,
                                color = UndertonePrimary,
                                trackColor = UndertoneSurfaceHigh,
                                modifier = Modifier.size(48.dp),
                            )
                        }
                        UndertoneCircleIconButton(
                            onClick = onTogglePreview,
                            icon = if (isPlayingPreview) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlayingPreview) "Pause preview" else "Play preview",
                            size = 42.dp,
                            containerColor = if (isPlayingPreview) UndertoneAccentMuted else UndertonePrimary,
                            borderColor = Color.Transparent,
                            tint = if (isPlayingPreview) UndertonePrimary else UndertoneOnPrimary,
                        )
                    }
                }

                // Circular Resonate toggle button (borderless tonal)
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

            // Full-width rounded-xl tonal "Open in <Service>" CTA
            Surface(
                onClick = onOpenExternal,
                shape = RoundedCornerShape(UndertoneRadius.Control),
                color = UndertoneSurfaceHigh,
                modifier = Modifier
                    .fillMaxWidth()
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
