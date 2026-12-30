package app.undertone.feature.profile

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DynamicFeed
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.undertone.core.domain.repository.FriendsRepository
import app.undertone.core.domain.repository.SettingsRepository
import app.undertone.core.domain.repository.SocialRepository
import app.undertone.core.model.AnthemTrack
import app.undertone.core.model.DetectionLabSnapshot
import app.undertone.core.model.FeedDisplayStatus
import app.undertone.core.model.FeedItem
import app.undertone.core.model.SessionPhase
import app.undertone.core.model.StreamingPlatform
import app.undertone.core.model.TrackSummary
import app.undertone.core.model.UserPrivacySettings
import app.undertone.core.model.UserProfileDetail
import app.undertone.core.player.PreviewPlayer
import app.undertone.core.ui.FloatingPreviewMiniBar
import app.undertone.core.ui.LiveSignalBars
import app.undertone.core.ui.OndaArchiveTrackPickerModal
import app.undertone.core.ui.OndaPillChip
import app.undertone.core.ui.OndaTextInput
import app.undertone.core.ui.OndaTrackCard
import app.undertone.core.ui.TrackFeedCard
import app.undertone.core.ui.trackIdentityKey
import app.undertone.core.ui.UndertoneAccentMuted
import app.undertone.core.ui.UndertoneBg
import app.undertone.core.ui.UndertoneCircleIconButton
import app.undertone.core.ui.UndertoneDisplayStyle
import app.undertone.core.ui.UndertoneError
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
import coil3.compose.AsyncImage
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    userId: String,
    friendsRepository: FriendsRepository,
    previewPlayer: PreviewPlayer,
    settingsRepository: SettingsRepository? = null,
    isOwnProfile: Boolean = false,
    onBack: (() -> Unit)? = null,
    labSnapshot: DetectionLabSnapshot = DetectionLabSnapshot(),
    hasNotificationAccess: Boolean = true,
    onOpenNotificationSettings: (() -> Unit)? = null,
    onRemoveFriend: (suspend () -> Result<Unit>)? = null,
    onBlockUser: (suspend () -> Result<Unit>)? = null,
    onRelationshipChanged: (() -> Unit)? = null,
    currentUserId: String? = null,
    isSignedIn: Boolean = true,
    onOpenAuth: (() -> Unit)? = null,
    socialRepository: SocialRepository? = null,
    onMessageUser: ((String) -> Unit)? = null,
    onSendFriendRequest: (suspend (String) -> Result<Unit>)? = null,
    onShareTrackToChat: ((TrackSummary) -> Unit)? = null,
    onPostTrackToFeed: ((TrackSummary) -> Unit)? = null,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val previewState by previewPlayer.state.collectAsState()
    val privacy by (settingsRepository?.privacySettings?.collectAsState(initial = UserPrivacySettings())
        ?: remember { mutableStateOf(UserPrivacySettings()) })

    var detail by remember(userId) { mutableStateOf<UserProfileDetail?>(null) }
    var viewerDetail by remember(userId, currentUserId) { mutableStateOf<UserProfileDetail?>(null) }
    var section by remember(userId) { mutableStateOf("stats") }
    var historyFilter by remember(userId) { mutableStateOf("") }
    var isLoading by remember(userId) { mutableStateOf(true) }
    var isRefreshing by remember(userId) { mutableStateOf(false) }
    var errorMessage by remember(userId) { mutableStateOf<String?>(null) }
    var menuExpanded by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    var confirmBlock by remember { mutableStateOf(false) }
    var showCustomizeModal by remember { mutableStateOf(false) }
    var customizeError by remember { mutableStateOf<String?>(null) }
    var friendRequestSent by remember(userId) { mutableStateOf(false) }
    var isSendingFriendRequest by remember(userId) { mutableStateOf(false) }

    suspend fun loadProfile(silent: Boolean = false) {
        if (!silent) isLoading = true
        coroutineScope {
            val targetDef = async { friendsRepository.getProfileDetail(userId) }
            val viewerDef = if (!isOwnProfile && !currentUserId.isNullOrBlank()) {
                async { friendsRepository.getProfileDetail(currentUserId) }
            } else {
                null
            }
            targetDef.await()
                .onSuccess {
                    detail = it
                    errorMessage = null
                }
                .onFailure {
                    if (!silent) errorMessage = it.message ?: "Could not load profile."
                }
            viewerDef?.await()?.onSuccess { viewerDetail = it }
        }
        isLoading = false
        isRefreshing = false
    }

    LaunchedEffect(userId) {
        loadProfile()
    }

    LaunchedEffect(lifecycle, userId, isSignedIn) {
        if (!isSignedIn) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(10_000L)
                loadProfile(silent = true)
            }
        }
    }

    val primarySession = remember(labSnapshot, isOwnProfile) {
        if (!isOwnProfile) null
        else labSnapshot.activeSessions.firstOrNull { it.isPrimary && !it.title.isNullOrBlank() }
            ?: labSnapshot.activeSessions.firstOrNull { !it.title.isNullOrBlank() }
    }

    // Refresh cover art once the server finishes resolving the active track.
    LaunchedEffect(primarySession?.title, primarySession?.artist, primarySession?.listenRecordedForCycle) {
        if (isOwnProfile && primarySession != null) {
            delay(3_500L)
            loadProfile(silent = true)
        }
    }

    val d = detail
    val nowMs = System.currentTimeMillis()
    val ghostActive = privacy.ghostUntilEpochMs != null && privacy.ghostUntilEpochMs!! > nowMs
    val isInvisible = isOwnProfile && isSignedIn && (!privacy.sharingEnabled || ghostActive)

    // Merge instant local session with resolved server metadata for the public card preview.
    val liveCardItem: FeedItem? = if (d != null) {
        if (isOwnProfile) {
            val serverNp = d.nowPlaying
            val local = primarySession
            when {
                local != null && local.phase != SessionPhase.IDLE && !local.title.isNullOrBlank() -> {
                    val matchesServer = serverNp != null &&
                        serverNp.track.title.equals(local.title, ignoreCase = true) &&
                        serverNp.track.artist.equals(local.artist, ignoreCase = true)
                    val track = if (matchesServer && serverNp != null) {
                        serverNp.track
                    } else {
                        TrackSummary(
                            title = local.title.orEmpty(),
                            artist = local.artist.orEmpty(),
                            durationMs = local.durationMs,
                        )
                    }
                    val phaseStatus = when (local.phase) {
                        SessionPhase.PLAYING, SessionPhase.CANDIDATE -> FeedDisplayStatus.LISTENING_NOW
                        else -> FeedDisplayStatus.PAUSED
                    }
                    val expectedEnd = if (
                        phaseStatus == FeedDisplayStatus.LISTENING_NOW &&
                        local.durationMs != null &&
                        local.durationMs!! > 0L
                    ) {
                        nowMs + (local.durationMs!! - local.positionMs).coerceAtLeast(0L)
                    } else {
                        null
                    }
                    FeedItem(
                        userId = d.profile.id,
                        username = d.profile.username,
                        displayName = d.profile.displayName ?: d.profile.username,
                        track = track,
                        sourceApp = StreamingPlatform.fromPackageName(local.pkg).id,
                        stateCode = if (phaseStatus == FeedDisplayStatus.LISTENING_NOW) 1 else 2,
                        startedAtEpochMs = nowMs - local.positionMs,
                        expectedEndAtEpochMs = expectedEnd,
                        updatedAtEpochMs = nowMs,
                        displayStatus = phaseStatus,
                        relativeTimeLabel = if (phaseStatus == FeedDisplayStatus.LISTENING_NOW) "Live now" else "Paused",
                    )
                }
                else -> serverNp
            }
        } else {
            d.nowPlaying
        }
    } else {
        null
    }

    val isCurrentlyLive = !isInvisible && liveCardItem?.displayStatus == FeedDisplayStatus.LISTENING_NOW
    var resolvedLiveCover by remember(liveCardItem?.track?.artist, liveCardItem?.track?.title) {
        mutableStateOf<String?>(null)
    }
    LaunchedEffect(liveCardItem?.track?.artist, liveCardItem?.track?.title, liveCardItem?.track?.coverUrl) {
        val current = liveCardItem ?: return@LaunchedEffect
        if (!current.track.coverUrl.isNullOrBlank() || current.track.title.isBlank()) return@LaunchedEffect
        val fetched = fetchItunesCoverUrl(current.track.artist, current.track.title)
        if (!fetched.isNullOrBlank()) {
            resolvedLiveCover = fetched
        }
    }
    val displayLiveCardItem = if (
        liveCardItem != null &&
        liveCardItem.track.coverUrl.isNullOrBlank() &&
        !resolvedLiveCover.isNullOrBlank()
    ) {
        liveCardItem.copy(track = liveCardItem.track.copy(coverUrl = resolvedLiveCover))
    } else {
        liveCardItem
    }
    val headerTitle = when {
        isOwnProfile -> "Profile"
        d != null -> d.profile.displayName ?: d.profile.username
        else -> "Profile"
    }
    val headerSubtitle = when {
        d == null -> null
        isInvisible -> "Incognito active"
        isCurrentlyLive -> "Live now"
        isOwnProfile && !isSignedIn && !hasNotificationAccess -> "Audio capture off"
        isOwnProfile && !isSignedIn -> "On this device"
        else -> "@${d.profile.username}"
    }
    val headerStatusColor = when {
        isInvisible -> UndertoneWarning
        isCurrentlyLive -> UndertonePrimary
        else -> UndertoneTextSecondary
    }

    val hasMiniBar = previewState.isPlaying || previewState.isLoading || previewState.isPaused

    Scaffold(
        containerColor = UndertoneBg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            UndertoneHeader(
                title = headerTitle,
                subtitle = headerSubtitle,
                isLive = isCurrentlyLive,
                statusColor = headerStatusColor,
                showStatusDot = isCurrentlyLive || isInvisible,
                onBack = onBack,
                actions = {
                    if (d != null && (!isOwnProfile || isSignedIn)) {
                        UndertoneCircleIconButton(
                            onClick = {
                                val profileUrl = "https://viching16.github.io/unda/u/${d.profile.username}"
                                val text = "Add @${d.profile.username} on Unda\n$profileUrl"
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, text)
                                }
                                context.startActivity(Intent.createChooser(share, "Share profile"))
                            },
                            icon = Icons.Rounded.Share,
                            contentDescription = "Share profile",
                        )
                    }
                    UndertoneCircleIconButton(
                        onClick = {
                            isRefreshing = true
                            scope.launch { loadProfile(silent = true) }
                        },
                        icon = Icons.Rounded.Refresh,
                        contentDescription = "Refresh",
                    )
                    if (!isOwnProfile && (onRemoveFriend != null || onBlockUser != null)) {
                        Box {
                            UndertoneCircleIconButton(
                                onClick = { menuExpanded = true },
                                icon = Icons.Rounded.MoreVert,
                                contentDescription = "Options",
                            )
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false },
                                containerColor = UndertoneSurfaceHigh,
                                border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.06f)),
                                shape = RoundedCornerShape(UndertoneRadius.Card),
                            ) {
                                if (d?.isFriend == true && onRemoveFriend != null) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "Remove friend",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = UndertoneTextPrimary,
                                            )
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            confirmRemove = true
                                        },
                                    )
                                }
                                if (onBlockUser != null) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "Block user",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = UndertoneError,
                                            )
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            confirmBlock = true
                                        },
                                    )
                                }
                            }
                        }
                    }
                },
            )
        },
    ) { padding ->
        Crossfade(
            targetState = d != null,
            animationSpec = tween(durationMillis = 180),
            label = "profile_load_crossfade",
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) { hasDetail ->
        if (!hasDetail) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = UndertonePrimary,
                            trackColor = UndertoneHairline,
                            modifier = Modifier.size(26.dp),
                        )
                        Text(
                            text = "LOADING PROFILE",
                            style = UndertoneLabelStyle.copy(color = UndertoneTextSecondary),
                        )
                    } else {
                        Text(
                            text = errorMessage ?: "Profile unavailable.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = UndertoneWarning,
                        )
                    }
                }
            }
        } else {
        val d = detail ?: return@Crossfade

        val stats = d.stats
        val peakHourLabel = stats.peakHourLocal?.let { h ->
            val next = (h + 1) % 24
            "%02d-%02d peak".format(h, next)
        } ?: "local peak"

        val maxArtistPlays = (d.topArtistsThisWeek.maxOfOrNull { it.plays } ?: 1).coerceAtLeast(1)
        val totalPlatformPlays = stats.platformBreakdown.sumOf { it.plays }.coerceAtLeast(1)
        val sharedArtists = if (!isOwnProfile && viewerDetail != null) {
            val mySet = viewerDetail!!.topArtistsThisWeek.map { it.artistName.lowercase() }.toSet()
            d.topArtistsThisWeek.filter { it.artistName.lowercase() in mySet }.map { it.artistName }
        } else {
            emptyList()
        }
        val sharedTracksCount = if (!isOwnProfile && viewerDetail != null) {
            val myTracks = viewerDetail!!.stats.topTracks
                .map { "${it.track.artist.lowercase()}::${it.track.title.lowercase()}" }
                .toSet()
            d.stats.topTracks.count {
                "${it.track.artist.lowercase()}::${it.track.title.lowercase()}" in myTracks
            }
        } else {
            0
        }
        val filteredHistory = if (historyFilter.trim().isEmpty()) {
            d.recentListens
        } else {
            val q = historyFilter.trim().lowercase()
            d.recentListens.filter { l ->
                l.track.title.lowercase().contains(q) ||
                    l.track.artist.lowercase().contains(q) ||
                    StreamingPlatform.fromId(l.sourceApp).shortLabel.lowercase().contains(q)
            }
        }

        Box(
            modifier = Modifier.fillMaxSize(),
        ) {
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = {
                    isRefreshing = true
                    scope.launch { loadProfile(silent = true) }
                },
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = UndertoneSpacing.ScreenHorizontal,
                        end = UndertoneSpacing.ScreenHorizontal,
                        top = 8.dp,
                        bottom = if (hasMiniBar) 168.dp else 100.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    // Open Editorial Identity Hero (directly on obsidian canvas)
                    item {
                        val isLocalOwn = isOwnProfile && !isSignedIn
                        val relationTag = when {
                            isLocalOwn -> "LOCAL"
                            isOwnProfile -> "YOU"
                            d.isFriend -> "FRIEND"
                            else -> "PROFILE"
                        }
                        val displayName = if (isLocalOwn) {
                            "Your listening"
                        } else {
                            d.profile.displayName ?: d.profile.username
                        }
                        val heroMonogram = if (isLocalOwn) "Y" else displayName.take(1).uppercase()
                        val heroSubtitle = if (isLocalOwn) {
                            "ON THIS DEVICE · ${d.profile.historyDays}D ARCHIVE"
                        } else {
                            "@${d.profile.username} · ${d.profile.historyDays}D ARCHIVE"
                        }
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(if (isInvisible) UndertoneWarningMuted else UndertoneAccentMuted),
                                ) {
                                    Text(
                                        text = heroMonogram,
                                        style = UndertoneDisplayStyle.copy(
                                            fontSize = 22.sp,
                                            lineHeight = 24.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = if (isInvisible) UndertoneWarning else UndertonePrimary,
                                        ),
                                    )
                                }
                                Spacer(Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = displayName,
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontSize = 20.sp,
                                                lineHeight = 24.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = UndertoneTextPrimary,
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(if (isOwnProfile || d.isFriend) UndertoneAccentMuted else UndertoneSurfaceHigh)
                                                .padding(horizontal = 8.dp, vertical = 2.dp),
                                        ) {
                                            Text(
                                                text = relationTag,
                                                style = UndertoneLabelStyle.copy(
                                                    fontSize = 9.sp,
                                                    lineHeight = 12.sp,
                                                    color = if (isOwnProfile || d.isFriend) UndertonePrimary else UndertoneTextSecondary,
                                                ),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = heroSubtitle,
                                        style = UndertoneMonoStyle.copy(
                                            color = UndertoneTextSecondary,
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (isLocalOwn && onOpenAuth != null) {
                                    Spacer(Modifier.width(10.dp))
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(UndertoneAccentMuted)
                                            .clickable(onClick = onOpenAuth)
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
                                } else if (isOwnProfile && isSignedIn && socialRepository != null) {
                                    Spacer(Modifier.width(10.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(UndertoneSurfaceHigh)
                                            .clickable {
                                                customizeError = null
                                                showCustomizeModal = true
                                            }
                                            .padding(horizontal = 12.dp, vertical = 7.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Edit,
                                            contentDescription = null,
                                            tint = UndertoneTextPrimary,
                                            modifier = Modifier.size(13.dp),
                                        )
                                        Text(
                                            text = "Customize",
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                color = UndertoneTextPrimary,
                                                fontWeight = FontWeight.Medium,
                                            ),
                                        )
                                    }
                                } else if (!isOwnProfile && d.isFriend && onMessageUser != null) {
                                    Spacer(Modifier.width(10.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(UndertoneAccentMuted)
                                            .clickable { onMessageUser(d.profile.id) }
                                            .padding(horizontal = 12.dp, vertical = 7.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ChatBubbleOutline,
                                            contentDescription = null,
                                            tint = UndertonePrimary,
                                            modifier = Modifier.size(13.dp),
                                        )
                                        Text(
                                            text = "Message",
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                color = UndertonePrimary,
                                                fontWeight = FontWeight.Medium,
                                            ),
                                        )
                                    }
                                } else if (!isOwnProfile && !d.isFriend && isSignedIn && onSendFriendRequest != null) {
                                    Spacer(Modifier.width(10.dp))
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (friendRequestSent) UndertoneSurfaceHigh else UndertonePrimary)
                                            .clickable(enabled = !friendRequestSent && !isSendingFriendRequest) {
                                                scope.launch {
                                                    isSendingFriendRequest = true
                                                    onSendFriendRequest(d.profile.username).onSuccess {
                                                        friendRequestSent = true
                                                    }
                                                    isSendingFriendRequest = false
                                                }
                                            }
                                            .padding(horizontal = 12.dp, vertical = 7.dp),
                                    ) {
                                        Text(
                                            text = when {
                                                friendRequestSent -> "Request sent"
                                                isSendingFriendRequest -> "Sending..."
                                                else -> "Add friend"
                                            },
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                color = if (friendRequestSent) UndertoneTextSecondary else UndertoneOnPrimary,
                                                fontWeight = FontWeight.Medium,
                                            ),
                                        )
                                    }
                                }
                            }

                            if (d.profile.bio.isNotBlank()) {
                                Text(
                                    text = d.profile.bio,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = UndertoneTextPrimary.copy(alpha = 0.88f),
                                    ),
                                )
                            }

                            if (isOwnProfile) {
                                when {
                                    isInvisible -> {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(UndertoneRadius.Pill))
                                                .background(UndertoneWarningMuted)
                                                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.VisibilityOff,
                                                    contentDescription = null,
                                                    tint = UndertoneWarning,
                                                    modifier = Modifier.size(15.dp),
                                                )
                                                Column {
                                                    Text(
                                                        text = "Live presence hidden",
                                                        style = MaterialTheme.typography.bodySmall.copy(
                                                            color = UndertoneWarning,
                                                            fontWeight = FontWeight.Medium,
                                                        ),
                                                    )
                                                    val sub = if (ghostActive) {
                                                        val hhmm = SimpleDateFormat("HH:mm", Locale.US)
                                                            .format(Date(privacy.ghostUntilEpochMs!!))
                                                        "Incognito until $hhmm"
                                                    } else {
                                                        "Sharing paused in Settings"
                                                    }
                                                    Text(
                                                        text = sub,
                                                        style = UndertoneMonoStyle.copy(
                                                            fontSize = 10.sp,
                                                            color = UndertoneTextSecondary,
                                                        ),
                                                    )
                                                }
                                            }
                                            if (settingsRepository != null) {
                                                Spacer(Modifier.width(10.dp))
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .background(UndertonePrimary)
                                                        .clickable {
                                                            scope.launch {
                                                                settingsRepository.setSharingEnabled(true)
                                                                settingsRepository.setGhostUntil(null)
                                                            }
                                                        }
                                                        .padding(horizontal = 14.dp, vertical = 7.dp),
                                                ) {
                                                    Text(
                                                        text = "Resume",
                                                        style = MaterialTheme.typography.labelMedium.copy(
                                                            fontFamily = FontFamily.SansSerif,
                                                            fontWeight = FontWeight.Medium,
                                                            color = UndertoneOnPrimary,
                                                        ),
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    !hasNotificationAccess -> {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(UndertoneRadius.Pill))
                                                .background(UndertoneWarningMuted)
                                                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Audio capture off",
                                                    style = MaterialTheme.typography.bodySmall.copy(
                                                        color = UndertoneWarning,
                                                        fontWeight = FontWeight.Medium,
                                                    ),
                                                )
                                                Text(
                                                    text = "Allow notification access",
                                                    style = UndertoneMonoStyle.copy(
                                                        fontSize = 10.sp,
                                                        color = UndertoneTextSecondary,
                                                    ),
                                                )
                                            }
                                            if (onOpenNotificationSettings != null) {
                                                Spacer(Modifier.width(10.dp))
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .background(UndertonePrimary)
                                                        .clickable(onClick = onOpenNotificationSettings)
                                                        .padding(horizontal = 14.dp, vertical = 7.dp),
                                                ) {
                                                    Text(
                                                        text = "Enable",
                                                        style = MaterialTheme.typography.labelMedium.copy(
                                                            fontFamily = FontFamily.SansSerif,
                                                            fontWeight = FontWeight.Medium,
                                                            color = UndertoneOnPrimary,
                                                        ),
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    primarySession != null && primarySession.phase != SessionPhase.IDLE -> {
                                        val thresholdSec = (primarySession.listenThresholdMs / 1000L).coerceAtLeast(1L)
                                        val playedSec = (primarySession.accumulatedPlayMs / 1000L).coerceAtLeast(0L)
                                        val ratio = (
                                            primarySession.accumulatedPlayMs.toFloat() /
                                                primarySession.listenThresholdMs.coerceAtLeast(1L).toFloat()
                                            ).coerceIn(0f, 1f)
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(7.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(UndertoneRadius.Control))
                                                .background(UndertoneSurface)
                                                .padding(horizontal = 14.dp, vertical = 10.dp),
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    if (primarySession.listenRecordedForCycle) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Check,
                                                            contentDescription = null,
                                                            tint = UndertonePrimary,
                                                            modifier = Modifier.size(13.dp),
                                                        )
                                                        Text(
                                                            text = "SAVED TO ARCHIVE",
                                                            style = UndertoneLabelStyle.copy(
                                                                fontSize = 10.sp,
                                                                color = UndertonePrimary,
                                                            ),
                                                        )
                                                    } else {
                                                        LiveSignalBars(
                                                            color = UndertonePrimary,
                                                            isAnimating = isCurrentlyLive,
                                                            barCount = 3,
                                                            height = 10.dp,
                                                        )
                                                        Text(
                                                            text = "SCROBBLE",
                                                            style = UndertoneLabelStyle.copy(
                                                                fontSize = 10.sp,
                                                                color = UndertoneTextSecondary,
                                                            ),
                                                        )
                                                    }
                                                }
                                                Text(
                                                    text = if (primarySession.listenRecordedForCycle) {
                                                        "${playedSec}s"
                                                    } else {
                                                        "${playedSec}s / ${thresholdSec}s"
                                                    },
                                                    style = UndertoneMonoStyle.copy(
                                                        fontSize = 10.sp,
                                                        color = if (primarySession.listenRecordedForCycle) UndertonePrimary else UndertoneTextSecondary,
                                                    ),
                                                )
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(3.dp)
                                                    .clip(CircleShape)
                                                    .background(UndertoneSurfaceHigh),
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth(
                                                            if (primarySession.listenRecordedForCycle) 1f else ratio,
                                                        )
                                                        .height(3.dp)
                                                        .clip(CircleShape)
                                                        .background(UndertonePrimary),
                                                )
                                            }
                                        }
                                    }

                                    else -> {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 2.dp),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(6.dp)
                                                    .clip(CircleShape)
                                                    .background(UndertoneTextTertiary),
                                            )
                                            Text(
                                                text = "Nothing playing right now",
                                                style = UndertoneMonoStyle.copy(
                                                    color = UndertoneTextTertiary,
                                                ),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Live Feed Card preview when visible and actively playing
                    if (!isInvisible && displayLiveCardItem != null && (!isOwnProfile || hasNotificationAccess)) {
                        item {
                            val liveKey = "profile_live_${displayLiveCardItem.userId}_${displayLiveCardItem.track.title}_${displayLiveCardItem.track.artist}"
                            val isCurrentLive = previewState.activeTrackKey == liveKey
                            TrackFeedCard(
                                item = displayLiveCardItem,
                                isPlayingPreview = isCurrentLive && previewState.isPlaying,
                                isLoadingPreview = isCurrentLive && previewState.isLoading,
                                previewProgress = if (isCurrentLive) previewState.progress else 0f,
                                previewProviderLabel = if (isCurrentLive) previewState.providerLabel else null,
                                preferredPlatform = privacy.preferredPlatform,
                                onTogglePreview = {
                                    previewPlayer.toggle(liveKey, displayLiveCardItem.track.toTrackRef())
                                },
                                onUserClick = {},
                                nowEpochMs = nowMs,
                                isOwnCard = isOwnProfile,
                            )
                        }
                    }

                    // Pinned Anthem Card (visible to owner & friends)
                    d.profile.anthem?.let { anthem ->
                        item(key = "pinned_anthem") {
                            val anthemKey = "profile_anthem_${d.profile.id}_${anthem.track.title}_${anthem.track.artist}"
                            val isCurrentAnthem = previewState.activeTrackKey == anthemKey
                            UndertoneSection(
                                title = "Pinned song",
                                trailingLabel = "PINNED",
                                contentPadding = PaddingValues(10.dp),
                            ) {
                                OndaTrackCard(
                                    track = anthem.track,
                                    note = anthem.note,
                                    isPlayingPreview = isCurrentAnthem && previewState.isPlaying,
                                    isLoadingPreview = isCurrentAnthem && previewState.isLoading,
                                    previewProgress = if (isCurrentAnthem) previewState.progress else 0f,
                                    previewProviderLabel = if (isCurrentAnthem) previewState.providerLabel else null,
                                    preferredPlatform = privacy.preferredPlatform,
                                    onTogglePreview = {
                                        previewPlayer.toggle(anthemKey, anthem.track.toTrackRef())
                                    },
                                    containerColor = UndertoneSurfaceHigh,
                                )
                            }
                        }
                    }

                    // Favorite Tracks Showcase (up to 4 tracks)
                    if (d.profile.favoriteTracks.isNotEmpty()) {
                        item(key = "favorite_tracks_showcase") {
                            UndertoneSection(
                                title = "Favorites",
                                trailingLabel = "${d.profile.favoriteTracks.size} pinned",
                            ) {
                                d.profile.favoriteTracks.take(4).forEachIndexed { idx, fav ->
                                    val favKey = "profile_fav_${d.profile.id}_${idx}_${fav.title}_${fav.artist}"
                                    val isCurrentFav = previewState.activeTrackKey == favKey
                                    ProfileTrackRow(
                                        track = fav,
                                        metaLine = "FAVORITE %02d".format(idx + 1),
                                        isPlayingPreview = isCurrentFav && previewState.isPlaying,
                                        isLoadingPreview = isCurrentFav && previewState.isLoading,
                                        previewProgress = if (isCurrentFav) previewState.progress else 0f,
                                        previewProviderLabel = if (isCurrentFav) previewState.providerLabel else null,
                                        preferredPlatform = privacy.preferredPlatform,
                                        onTogglePreview = {
                                            previewPlayer.toggle(favKey, fav.toTrackRef())
                                        },
                                        onOpenExternal = {
                                            val url = privacy.preferredPlatform.buildOpenUrl(fav.toTrackRef())
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                            }
                                        },
                                        showDivider = idx < d.profile.favoriteTracks.take(4).lastIndex,
                                    )
                                }
                            }
                        }
                    }

                    previewState.errorMessage?.let { msg ->
                        item {
                            Text(
                                text = msg,
                                style = UndertoneMonoStyle.copy(color = UndertoneWarning),
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    }

                    // Pill Segmented Bar: Overview | Archive <N>
                    item {
                        UndertoneSegmentedBar(
                            options = listOf(
                                "stats" to "Overview",
                                "history" to "Archive",
                            ),
                            selected = section,
                            onSelect = { section = it },
                            counts = mapOf("history" to d.recentListens.size),
                        )
                    }

                    if (section == "stats") {
                        // 3-Column Compact Metrics Grid (onda_profil)
                        item {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                CompactMetricTile(
                                    label = "LISTENS",
                                    value = stats.totalListens.toString(),
                                    subtitle = "${stats.uniqueTracks} unique",
                                    valueColor = UndertonePrimary,
                                    modifier = Modifier.weight(1f),
                                )
                                CompactMetricTile(
                                    label = "TIME",
                                    value = formatListeningTime(stats.totalListenMs),
                                    subtitle = "${d.profile.historyDays} days",
                                    valueColor = UndertoneTextPrimary,
                                    modifier = Modifier.weight(1f),
                                )
                                CompactMetricTile(
                                    label = "STREAK",
                                    value = "${stats.streakDays}d",
                                    subtitle = peakHourLabel,
                                    valueColor = UndertoneWarning,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        if (d.recentListens.isEmpty() && d.topArtistsThisWeek.isEmpty()) {
                            item {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(UndertoneRadius.Card))
                                        .background(UndertoneSurface)
                                        .padding(20.dp),
                                ) {
                                    Text(
                                        text = "No tracks saved yet",
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            color = UndertoneTextPrimary,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                    )
                                    Text(
                                        text = "Play music in any app for at least 30 seconds and it will appear in your archive automatically.",
                                        style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                                    )
                                }
                            }
                        }

                        // Friend Profile: Shared Taste sage-dim card
                        if (!isOwnProfile && (sharedArtists.isNotEmpty() || sharedTracksCount > 0)) {
                            item {
                                val denom = minOf(
                                    viewerDetail?.topArtistsThisWeek?.size ?: 1,
                                    d.topArtistsThisWeek.size,
                                ).coerceAtLeast(1)
                                val score = (
                                    ((sharedArtists.size.toFloat() / denom) * 70f) +
                                        (sharedTracksCount * 10).coerceAtMost(30)
                                    ).toInt().coerceIn(1, 99)

                                Column(
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(UndertoneRadius.Card))
                                        .background(UndertoneAccentMuted)
                                        .padding(14.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(
                                            text = "SHARED TASTE",
                                            style = UndertoneLabelStyle.copy(color = UndertonePrimary),
                                        )
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(UndertonePrimary.copy(alpha = 0.16f))
                                                .padding(horizontal = 8.dp, vertical = 2.dp),
                                        ) {
                                            Text(
                                                text = "$score% MATCH",
                                                style = UndertoneMonoStyle.copy(
                                                    fontSize = 10.sp,
                                                    color = UndertonePrimary,
                                                    fontWeight = FontWeight.Medium,
                                                ),
                                            )
                                        }
                                    }

                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(CircleShape)
                                            .background(UndertoneBg.copy(alpha = 0.55f)),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(score / 100f)
                                                .height(4.dp)
                                                .clip(CircleShape)
                                                .background(UndertonePrimary),
                                        )
                                    }

                                    Text(
                                        text = buildString {
                                            if (sharedArtists.isNotEmpty()) {
                                                append("Shared artists: ${sharedArtists.take(4).joinToString(", ")}")
                                            }
                                            if (sharedTracksCount > 0) {
                                                if (isNotEmpty()) append(" · ")
                                                append("$sharedTracksCount tracks in common")
                                            }
                                        },
                                        style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextPrimary),
                                    )
                                }
                            }
                        }

                        // Top Artists (7 days) — ONE grouped rounded-2xl card
                        if (d.topArtistsThisWeek.isNotEmpty()) {
                            item {
                                UndertoneSection(
                                    title = "Top artists",
                                    trailingLabel = "7 days",
                                ) {
                                    d.topArtistsThisWeek.forEachIndexed { idx, artist ->
                                        val ratio = artist.plays.toFloat() / maxArtistPlays.toFloat()
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    historyFilter = artist.artistName
                                                    section = "history"
                                                },
                                        ) {
                                            Column(
                                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    modifier = Modifier.fillMaxWidth(),
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        modifier = Modifier.weight(1f),
                                                    ) {
                                                        Text(
                                                            text = "%02d".format(idx + 1),
                                                            style = UndertoneMonoStyle.copy(
                                                                color = if (idx == 0) UndertonePrimary else UndertoneTextTertiary,
                                                            ),
                                                            modifier = Modifier.width(26.dp),
                                                        )
                                                        Text(
                                                            text = artist.artistName,
                                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                                color = UndertoneTextPrimary,
                                                                fontWeight = FontWeight.Medium,
                                                            ),
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                    Spacer(Modifier.width(8.dp))
                                                    Text(
                                                        text = "${artist.plays} plays",
                                                        style = UndertoneMonoStyle.copy(
                                                            color = if (idx == 0) UndertonePrimary else UndertoneTextSecondary,
                                                        ),
                                                    )
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(start = 26.dp)
                                                        .height(3.dp)
                                                        .clip(CircleShape)
                                                        .background(UndertoneSurfaceHigh),
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth(ratio.coerceIn(0.06f, 1f))
                                                            .height(3.dp)
                                                            .clip(CircleShape)
                                                            .background(
                                                                if (idx == 0) UndertonePrimary else UndertonePrimary.copy(alpha = 0.45f),
                                                            ),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Top Tracks (<N> TRACKS) — ONE grouped rounded-2xl card
                        if (stats.topTracks.isNotEmpty()) {
                            item {
                                UndertoneSection(
                                    title = "Top tracks",
                                    trailingLabel = "${stats.topTracks.size} tracks",
                                ) {
                                    stats.topTracks.forEachIndexed { idx, topTrack ->
                                        val key = "profile_top_${d.profile.id}_${idx}_${topTrack.track.title}_${topTrack.track.artist}"
                                        val isCurrent = previewState.activeTrackKey == key
                                        ProfileTrackRow(
                                            track = topTrack.track,
                                            metaLine = "%02d · %d plays".format(idx + 1, topTrack.plays),
                                            isPlayingPreview = isCurrent && previewState.isPlaying,
                                            isLoadingPreview = isCurrent && previewState.isLoading,
                                            previewProgress = if (isCurrent) previewState.progress else 0f,
                                            previewProviderLabel = if (isCurrent) previewState.providerLabel else null,
                                            preferredPlatform = privacy.preferredPlatform,
                                            onTogglePreview = {
                                                previewPlayer.toggle(key, topTrack.track.toTrackRef())
                                            },
                                            onOpenExternal = {
                                                val url = privacy.preferredPlatform.buildOpenUrl(topTrack.track.toTrackRef())
                                                runCatching {
                                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                                }
                                            },
                                            showDivider = false,
                                        )
                                    }
                                }
                            }
                        }

                        // Service Breakdown (compact rounded-2xl card below Top Tracks)
                        if (stats.platformBreakdown.isNotEmpty()) {
                            item {
                                UndertoneSection(
                                    title = "Services",
                                    trailingLabel = "$totalPlatformPlays total",
                                    contentPadding = PaddingValues(14.dp),
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        stats.platformBreakdown.forEachIndexed { idx, entry ->
                                            val ratio = entry.plays.toFloat() / totalPlatformPlays.toFloat()
                                            val pct = (ratio * 100).toInt()
                                            val plat = StreamingPlatform.fromId(entry.sourceApp)
                                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Row(
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier.fillMaxWidth(),
                                                ) {
                                                    Text(
                                                        text = plat.displayName,
                                                        style = MaterialTheme.typography.bodySmall.copy(
                                                            color = UndertoneTextPrimary,
                                                            fontWeight = FontWeight.Medium,
                                                        ),
                                                    )
                                                    Text(
                                                        text = "${entry.plays} · $pct%",
                                                        style = UndertoneMonoStyle.copy(
                                                            color = if (idx == 0) UndertonePrimary else UndertoneTextSecondary,
                                                        ),
                                                    )
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(4.dp)
                                                        .clip(CircleShape)
                                                        .background(UndertoneSurfaceHigh),
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth(ratio.coerceIn(0.04f, 1f))
                                                            .height(4.dp)
                                                            .clip(CircleShape)
                                                            .background(
                                                                if (idx == 0) UndertonePrimary else UndertoneTextSecondary.copy(alpha = 0.55f),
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

                    if (section == "history") {
                        item {
                            UndertoneSearchField(
                                value = historyFilter,
                                onValueChange = { historyFilter = it },
                                placeholder = "Filter archive (track, artist, service)...",
                            )
                        }

                        if (filteredHistory.isEmpty()) {
                            item {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(UndertoneRadius.Card))
                                        .background(UndertoneSurface)
                                        .padding(20.dp),
                                ) {
                                    Text(
                                        text = if (historyFilter.isNotBlank()) {
                                            "No listens for \"${historyFilter.trim()}\""
                                        } else {
                                            "No listens saved yet"
                                        },
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            color = UndertoneTextPrimary,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                    )
                                    Text(
                                        text = if (historyFilter.isNotBlank()) {
                                            "Clear the filter to see your full archive."
                                        } else {
                                            "Tracks appear in your archive after reaching the minimum listening threshold."
                                        },
                                        style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                                    )
                                }
                            }
                        } else {
                            item {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp),
                                ) {
                                    Text(
                                        text = "RECENT LISTENS",
                                        style = UndertoneLabelStyle,
                                    )
                                    Text(
                                        text = "${filteredHistory.size} TRACKS",
                                        style = UndertoneMonoStyle.copy(
                                            fontSize = 10.sp,
                                            color = UndertoneTextTertiary,
                                        ),
                                    )
                                }
                            }

                            itemsIndexed(
                                items = filteredHistory,
                                key = { idx, item -> "listen_${idx}_${item.playedAtEpochMs}" },
                            ) { idx, item ->
                                val isFirst = idx == 0
                                val isLast = idx == filteredHistory.lastIndex
                                val shape = RoundedCornerShape(
                                    topStart = if (isFirst) UndertoneRadius.Card else 0.dp,
                                    topEnd = if (isFirst) UndertoneRadius.Card else 0.dp,
                                    bottomStart = if (isLast) UndertoneRadius.Card else 0.dp,
                                    bottomEnd = if (isLast) UndertoneRadius.Card else 0.dp,
                                )
                                val key = "profile_hist_${d.profile.id}_${idx}_${item.playedAtEpochMs}"
                                val isCurrent = previewState.activeTrackKey == key
                                val platLabel = StreamingPlatform.fromId(item.sourceApp).shortLabel.uppercase()
                                val timeLabel = formatRelativeListenTime(item.playedAtEpochMs, nowMs)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(shape)
                                        .background(UndertoneSurface),
                                ) {
                                    ProfileTrackRow(
                                        track = item.track,
                                        metaLine = "$platLabel · $timeLabel",
                                        isPlayingPreview = isCurrent && previewState.isPlaying,
                                        isLoadingPreview = isCurrent && previewState.isLoading,
                                        previewProgress = if (isCurrent) previewState.progress else 0f,
                                        previewProviderLabel = if (isCurrent) previewState.providerLabel else null,
                                        preferredPlatform = privacy.preferredPlatform,
                                        onTogglePreview = {
                                            previewPlayer.toggle(key, item.track.toTrackRef())
                                        },
                                        onOpenExternal = {
                                            val url = privacy.preferredPlatform.buildOpenUrl(item.track.toTrackRef())
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                            }
                                        },
                                        onShareToChat = if (isSignedIn) onShareTrackToChat?.let { cb -> { cb(item.track) } } else null,
                                        onPostToFeed = if (isSignedIn) onPostTrackToFeed?.let { cb -> { cb(item.track) } } else null,
                                        showDivider = false,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (hasMiniBar) {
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
                        .padding(start = 16.dp, end = 16.dp, bottom = 92.dp),
                )
            }
        }
        }
        }
    }

    if (showCustomizeModal && socialRepository != null && detail != null) {
        val currentDetail = detail!!
        CustomizeProfileModal(
            initialDisplayName = currentDetail.profile.displayName.orEmpty(),
            initialBio = currentDetail.profile.bio,
            initialVibeTag = currentDetail.profile.vibeTag,
            initialAnthem = currentDetail.profile.anthem,
            initialFavorites = currentDetail.profile.favoriteTracks,
            archiveTracks = currentDetail.recentListens.map { it.track },
            errorMessage = customizeError,
            onSave = { displayName, bio, vibeTag, anthem, favorites ->
                scope.launch {
                    customizeError = null
                    socialRepository.updateProfileCustomization(
                        displayName = displayName.trim().takeIf { it.isNotEmpty() },
                        bio = bio.trim(),
                        vibeTag = vibeTag.trim(),
                        anthem = anthem,
                        favoriteTracks = favorites.take(4),
                    ).onSuccess {
                        showCustomizeModal = false
                        loadProfile(silent = true)
                    }.onFailure { err ->
                        customizeError = err.message ?: "Could not save profile."
                    }
                }
            },
            onDismiss = { showCustomizeModal = false },
        )
    }

    if (confirmRemove) {
        UndertoneModal(
            onDismissRequest = { confirmRemove = false },
            eyebrow = "CIRCLE",
            title = "Remove friend?",
            confirmLabel = "Remove",
            dismissLabel = "Cancel",
            onConfirm = {
                confirmRemove = false
                scope.launch {
                    onRemoveFriend?.invoke()
                    loadProfile(silent = true)
                    onRelationshipChanged?.invoke()
                }
            },
        ) {
            Text(
                text = "You will no longer see each other's activity in your feed.",
                style = MaterialTheme.typography.bodyMedium.copy(color = UndertoneTextSecondary),
            )
        }
    }

    if (confirmBlock) {
        UndertoneModal(
            onDismissRequest = { confirmBlock = false },
            eyebrow = "SAFETY",
            title = "Block user?",
            confirmLabel = "Block",
            dismissLabel = "Cancel",
            isDestructive = true,
            onConfirm = {
                confirmBlock = false
                scope.launch {
                    onBlockUser?.invoke()
                    onRelationshipChanged?.invoke()
                }
            },
        ) {
            Text(
                text = "Friendship and requests will be deleted, and this user will no longer be able to view your profile.",
                style = MaterialTheme.typography.bodyMedium.copy(color = UndertoneTextSecondary),
            )
        }
    }
}

@Composable
private fun CompactMetricTile(
    label: String,
    value: String,
    subtitle: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .clip(RoundedCornerShape(UndertoneRadius.Control))
            .background(UndertoneSurface)
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Text(
            text = label,
            style = UndertoneLabelStyle.copy(
                color = UndertoneTextTertiary,
                fontSize = 9.sp,
                letterSpacing = 0.8.sp,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = UndertoneMonoStyle.copy(
                fontSize = 18.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Medium,
                color = valueColor,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = subtitle,
            style = UndertoneMonoStyle.copy(
                fontSize = 10.sp,
                lineHeight = 13.sp,
                color = UndertoneTextSecondary,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ProfileTrackRow(
    track: TrackSummary,
    metaLine: String,
    isPlayingPreview: Boolean,
    isLoadingPreview: Boolean,
    previewProgress: Float,
    previewProviderLabel: String?,
    preferredPlatform: StreamingPlatform,
    onTogglePreview: () -> Unit,
    onOpenExternal: () -> Unit,
    onShareToChat: (() -> Unit)? = null,
    onPostToFeed: (() -> Unit)? = null,
    showDivider: Boolean = false,
) {
    val canPreview = track.hasPreviewCandidate || track.title.isNotBlank()
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(UndertoneRadius.Sm))
                    .background(UndertoneSurfaceHigh)
                    .then(
                        if (canPreview) Modifier.clickable(onClick = onTogglePreview) else Modifier,
                    ),
            ) {
                if (!track.coverUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = track.coverUrl,
                        contentDescription = track.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(42.dp),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = UndertoneTextTertiary,
                        modifier = Modifier.size(18.dp),
                    )
                }

                if (isPlayingPreview) {
                    Canvas(modifier = Modifier.matchParentSize()) {
                        val strokePx = 2.dp.toPx()
                        val inset = strokePx / 2f
                        val r = (UndertoneRadius.Sm.toPx() - inset).coerceAtLeast(2f)
                        val rrPath = Path().apply {
                            addRoundRect(
                                RoundRect(
                                    rect = Rect(inset, inset, size.width - inset, size.height - inset),
                                    cornerRadius = CornerRadius(r, r),
                                ),
                            )
                        }
                        val measure = PathMeasure().apply { setPath(rrPath, false) }
                        val progressPath = Path()
                        measure.getSegment(
                            startDistance = 0f,
                            stopDistance = measure.length * previewProgress.coerceIn(0f, 1f),
                            destination = progressPath,
                            startWithMoveTo = true,
                        )
                        drawPath(
                            path = progressPath,
                            color = UndertonePrimary,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round),
                        )
                    }
                }

                if (canPreview) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(3.dp)
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(UndertoneBg.copy(alpha = 0.78f)),
                    ) {
                        if (isLoadingPreview) {
                            CircularProgressIndicator(
                                strokeWidth = 1.5.dp,
                                color = UndertonePrimary,
                                trackColor = Color.Transparent,
                                modifier = Modifier.size(10.dp),
                            )
                        } else {
                            Icon(
                                imageVector = if (isPlayingPreview) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlayingPreview) "Stop preview" else "Play preview",
                                tint = if (isPlayingPreview) UndertonePrimary else UndertoneTextPrimary,
                                modifier = Modifier.size(11.dp),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        color = UndertoneTextPrimary,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    text = if (!previewProviderLabel.isNullOrBlank() && (isPlayingPreview || isLoadingPreview)) {
                        "${track.artist} · ${previewProviderLabel.uppercase()}"
                    } else {
                        "${track.artist} · $metaLine"
                    },
                    style = UndertoneMonoStyle.copy(
                        fontSize = 10.sp,
                        color = if (isPlayingPreview || isLoadingPreview) UndertonePrimary else UndertoneTextSecondary,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.width(6.dp))

            if (onPostToFeed != null) {
                UndertoneCircleIconButton(
                    onClick = onPostToFeed,
                    icon = Icons.Rounded.DynamicFeed,
                    contentDescription = "Post to feed",
                    size = 30.dp,
                    containerColor = Color.Transparent,
                    borderColor = Color.Transparent,
                    tint = UndertoneTextTertiary,
                )
            }

            if (onShareToChat != null) {
                UndertoneCircleIconButton(
                    onClick = onShareToChat,
                    icon = Icons.AutoMirrored.Rounded.Send,
                    contentDescription = "Share to chat",
                    size = 30.dp,
                    containerColor = Color.Transparent,
                    borderColor = Color.Transparent,
                    tint = UndertoneTextTertiary,
                )
            }

            UndertoneCircleIconButton(
                onClick = onOpenExternal,
                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = "Open in ${preferredPlatform.displayName}",
                size = 30.dp,
                containerColor = Color.Transparent,
                borderColor = Color.Transparent,
                tint = UndertoneTextTertiary,
            )
        }
        if (showDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .height(0.5.dp)
                    .background(Color.White.copy(alpha = 0.04f)),
            )
        }
    }
}

private suspend fun fetchItunesCoverUrl(artist: String, title: String): String? =
    withContext(Dispatchers.IO) {
        runCatching {
            val term = URLEncoder.encode("$artist $title".trim(), "UTF-8")
            val url = URL("https://itunes.apple.com/search?entity=song&limit=1&term=$term")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 5_000
                requestMethod = "GET"
            }
            try {
                if (conn.responseCode !in 200..299) return@withContext null
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val results = JSONObject(body).optJSONArray("results") ?: return@withContext null
                if (results.length() == 0) return@withContext null
                val raw = results.getJSONObject(0).optString("artworkUrl100").takeIf { it.isNotBlank() }
                    ?: return@withContext null
                raw.replace(Regex("""\d+x\d+bb"""), "300x300bb")
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

private fun formatListeningTime(ms: Long): String {
    val totalMinutes = (ms / 60_000L).toInt().coerceAtLeast(0)
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        hours > 0 && minutes > 0 -> "${hours}h${minutes}m"
        hours > 0 -> "${hours}h"
        else -> "${minutes}m"
    }
}

private fun formatRelativeListenTime(playedAtMs: Long, nowMs: Long): String {
    if (playedAtMs <= 0L) return "recent"
    val diffMs = (nowMs - playedAtMs).coerceAtLeast(0L)
    val mins = diffMs / 60_000L
    val hours = diffMs / 3_600_000L
    return when {
        mins < 1 -> "just now"
        mins < 60 -> "${mins}m ago"
        hours < 24 -> "${hours}h ago"
        else -> {
            val calThen = Calendar.getInstance().apply { timeInMillis = playedAtMs }
            val calNow = Calendar.getInstance().apply { timeInMillis = nowMs }
            val hhmm = SimpleDateFormat("HH:mm", Locale.US).format(Date(playedAtMs))
            val daysDiff = ((calNow.timeInMillis - calThen.timeInMillis) / 86_400_000L).toInt()
            if (daysDiff <= 1) "yesterday, $hhmm"
            else SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(playedAtMs))
        }
    }
}

@Composable
private fun CustomizeProfileModal(
    initialDisplayName: String,
    initialBio: String,
    initialVibeTag: String,
    initialAnthem: AnthemTrack?,
    initialFavorites: List<TrackSummary>,
    archiveTracks: List<TrackSummary>,
    errorMessage: String?,
    onSave: (String, String, String, AnthemTrack?, List<TrackSummary>) -> Unit,
    onDismiss: () -> Unit,
) {
    var displayName by remember { mutableStateOf(initialDisplayName) }
    var bio by remember { mutableStateOf(initialBio) }
    var vibeTag by remember { mutableStateOf(initialVibeTag) }
    var anthemTrack by remember { mutableStateOf(initialAnthem?.track) }
    var anthemNote by remember { mutableStateOf(initialAnthem?.note.orEmpty()) }
    var favorites by remember { mutableStateOf(initialFavorites.take(4)) }
    var showAnthemPicker by remember { mutableStateOf(false) }
    var showFavoritesPicker by remember { mutableStateOf(false) }

    UndertoneModal(
        onDismissRequest = onDismiss,
        eyebrow = "CUSTOMIZE PROFILE",
        title = "Edit profile",
        confirmLabel = "Save",
        dismissLabel = "Cancel",
        onConfirm = {
            val anthem = anthemTrack?.let { AnthemTrack(track = it, note = anthemNote.trim()) }
            onSave(displayName, bio, vibeTag, anthem, favorites)
        },
    ) {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(390.dp),
        ) {
            item {
                OndaTextInput(
                    label = "Display name",
                    value = displayName,
                    onValueChange = { displayName = it },
                    placeholder = "Your name",
                    maxLength = 40,
                )
            }
            item {
                OndaTextInput(
                    label = "Bio",
                    value = bio,
                    onValueChange = { bio = it },
                    placeholder = "A short note about your taste...",
                    singleLine = false,
                    minHeight = 64.dp,
                    maxLength = 160,
                )
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "PINNED SONG",
                        style = UndertoneLabelStyle.copy(
                            fontSize = 9.sp,
                            color = UndertoneTextTertiary,
                        ),
                    )
                    val curAnthem = anthemTrack
                    if (curAnthem != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(UndertoneRadius.Control))
                                .background(UndertoneAccentMuted)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = UndertonePrimary,
                                modifier = Modifier.size(15.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = curAnthem.title,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = UndertoneTextPrimary,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = curAnthem.artist,
                                    style = UndertoneMonoStyle.copy(
                                        fontSize = 10.sp,
                                        color = UndertonePrimary,
                                    ),
                                    maxLines = 1,
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear pinned song",
                                tint = UndertoneTextSecondary,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable {
                                        anthemTrack = null
                                        anthemNote = ""
                                    },
                            )
                        }
                        OndaTextInput(
                            label = "Song note (optional)",
                            value = anthemNote,
                            onValueChange = { anthemNote = it },
                            placeholder = "Add a short note",
                            maxLength = 80,
                        )
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(UndertoneRadius.Control))
                                .background(UndertoneBg)
                                .clickable { showAnthemPicker = true }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LibraryMusic,
                                contentDescription = null,
                                tint = UndertonePrimary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Pick a song",
                                style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextPrimary),
                            )
                        }
                    }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "FAVORITE TRACKS (${favorites.size}/4)",
                            style = UndertoneLabelStyle.copy(
                                fontSize = 9.sp,
                                color = UndertoneTextTertiary,
                            ),
                        )
                        Text(
                            text = "Pick a track",
                            style = UndertoneMonoStyle.copy(
                                fontSize = 10.sp,
                                color = UndertonePrimary,
                            ),
                            modifier = Modifier.clickable { showFavoritesPicker = true },
                        )
                    }
                    if (favorites.isEmpty()) {
                        Text(
                            text = "Tap \"Pick a track\" to pin up to 4 tracks.",
                            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                        )
                    } else {
                        favorites.forEach { fav ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(UndertoneRadius.Control))
                                    .background(UndertoneBg)
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = fav.title,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            color = UndertoneTextPrimary,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = fav.artist,
                                        style = UndertoneMonoStyle.copy(
                                            fontSize = 10.sp,
                                            color = UndertoneTextSecondary,
                                        ),
                                        maxLines = 1,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Remove favorite",
                                    tint = UndertoneTextSecondary,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable {
                                            favorites = favorites.filterNot {
                                                trackIdentityKey(it) == trackIdentityKey(fav)
                                            }
                                        },
                                )
                            }
                        }
                    }
                }
            }
            if (!errorMessage.isNullOrBlank()) {
                item {
                    Text(
                        text = errorMessage,
                        style = UndertoneMonoStyle.copy(
                            fontSize = 10.sp,
                            color = UndertoneError,
                        ),
                    )
                }
            }
        }
    }

    if (showAnthemPicker) {
        OndaArchiveTrackPickerModal(
            title = "Choose pinned song",
            eyebrow = "PINNED SONG",
            recentTracks = archiveTracks,
            favoriteTracks = favorites,
            allowCustomEntry = true,
            onSelectTrack = { track ->
                anthemTrack = track
                showAnthemPicker = false
            },
            onDismiss = { showAnthemPicker = false },
        )
    }

    if (showFavoritesPicker) {
        val selectedKeys = favorites.map { trackIdentityKey(it) }.toSet()
        OndaArchiveTrackPickerModal(
            title = "Favorites (${favorites.size}/4)",
            eyebrow = "SHOWCASE",
            recentTracks = archiveTracks,
            favoriteTracks = favorites,
            selectedKeys = selectedKeys,
            multiSelect = true,
            allowCustomEntry = true,
            confirmLabel = "Done",
            onSelectTrack = { track ->
                val k = trackIdentityKey(track)
                val exists = favorites.any { trackIdentityKey(it) == k }
                favorites = when {
                    exists -> favorites.filterNot { trackIdentityKey(it) == k }
                    favorites.size < 4 -> favorites + track
                    else -> favorites
                }
            },
            onConfirmMulti = { showFavoritesPicker = false },
            onDismiss = { showFavoritesPicker = false },
        )
    }
}
