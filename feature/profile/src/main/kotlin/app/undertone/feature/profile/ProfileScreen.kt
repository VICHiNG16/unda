package app.undertone.feature.profile

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.undertone.core.domain.repository.FriendsRepository
import app.undertone.core.domain.repository.SettingsRepository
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
import app.undertone.core.ui.TrackFeedCard
import app.undertone.core.ui.UndertoneAccentMuted
import app.undertone.core.ui.UndertoneBg
import app.undertone.core.ui.UndertoneCircleIconButton
import app.undertone.core.ui.UndertoneDisplayStyle
import app.undertone.core.ui.UndertoneError
import app.undertone.core.ui.UndertoneHairline
import app.undertone.core.ui.UndertoneHairlineStrong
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
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
) {
    val context = LocalContext.current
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

    suspend fun loadProfile(silent: Boolean = false) {
        if (!silent) isLoading = true
        friendsRepository.getProfileDetail(userId)
            .onSuccess {
                detail = it
                errorMessage = null
            }
            .onFailure {
                if (!silent) errorMessage = it.message ?: "Could not load profile."
            }
        if (!isOwnProfile && !currentUserId.isNullOrBlank()) {
            friendsRepository.getProfileDetail(currentUserId).onSuccess { viewerDetail = it }
        }
        isLoading = false
        isRefreshing = false
    }

    LaunchedEffect(userId) {
        loadProfile()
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
    val isInvisible = isOwnProfile && (!privacy.sharingEnabled || ghostActive)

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
    val headerTitle = when {
        isOwnProfile -> "Profile"
        d != null -> d.profile.displayName ?: d.profile.username
        else -> "Profile"
    }
    val headerSubtitle = when {
        d == null -> null
        isInvisible -> "Incognito active"
        isCurrentlyLive -> "Live now"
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
                    if (d != null) {
                        UndertoneCircleIconButton(
                            onClick = {
                                val text = d.nowPlaying?.let { np ->
                                    "${d.profile.displayName ?: d.profile.username} (@${d.profile.username}) is listening to \"${np.track.title}\" - ${np.track.artist} on Undertone"
                                } ?: "Check out @${d.profile.username} on Undertone"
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
                                border = BorderStroke(1.dp, UndertoneHairlineStrong),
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
        if (d == null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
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
            return@Scaffold
        }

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
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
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
                    // Identity Card (rounded-2xl, 48dp sage-dim monogram + inline live/incognito status)
                    item {
                        val relationTag = when {
                            isOwnProfile -> "YOU"
                            d.isFriend -> "FRIEND"
                            else -> "PROFILE"
                        }
                        val displayName = d.profile.displayName ?: d.profile.username
                        val showInlineStatus = isOwnProfile
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(UndertoneRadius.Card))
                                .background(UndertoneSurface)
                                .border(
                                    width = 1.dp,
                                    color = UndertoneHairline,
                                    shape = RoundedCornerShape(UndertoneRadius.Card),
                                ),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(UndertoneRadius.Card))
                                        .background(if (isInvisible) UndertoneWarningMuted else UndertoneAccentMuted)
                                        .border(
                                            width = 1.dp,
                                            color = if (isInvisible) {
                                                UndertoneWarning.copy(alpha = 0.35f)
                                            } else {
                                                UndertonePrimary.copy(alpha = 0.30f)
                                            },
                                            shape = RoundedCornerShape(UndertoneRadius.Card),
                                        ),
                                ) {
                                    Text(
                                        text = displayName.take(1).uppercase(),
                                        style = UndertoneDisplayStyle.copy(
                                            fontSize = 20.sp,
                                            lineHeight = 22.sp,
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
                                                fontSize = 18.sp,
                                                lineHeight = 22.sp,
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
                                        text = "@${d.profile.username} · ${d.profile.historyDays}D ARCHIVE",
                                        style = UndertoneMonoStyle.copy(
                                            color = UndertoneTextSecondary,
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            if (showInlineStatus) {
                                HorizontalDivider(thickness = 1.dp, color = UndertoneHairline)
                                when {
                                    isInvisible -> {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(UndertoneWarningMuted.copy(alpha = 0.55f))
                                                .padding(horizontal = 16.dp, vertical = 11.dp),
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
                                                .background(UndertoneWarningMuted.copy(alpha = 0.45f))
                                                .padding(horizontal = 16.dp, vertical = 11.dp),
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
                                                .padding(horizontal = 16.dp, vertical = 11.dp),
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
                                                    .height(4.dp)
                                                    .clip(CircleShape)
                                                    .background(UndertoneSurfaceHigh),
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth(
                                                            if (primarySession.listenRecordedForCycle) 1f else ratio,
                                                        )
                                                        .height(4.dp)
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
                                                .padding(horizontal = 16.dp, vertical = 11.dp),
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
                                                    color = UndertoneTextSecondary,
                                                ),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Live Feed Card preview when visible and actively playing
                    if (!isInvisible && liveCardItem != null && (!isOwnProfile || hasNotificationAccess)) {
                        item {
                            val liveKey = "profile_live_${liveCardItem.userId}_${liveCardItem.track.title}_${liveCardItem.track.artist}"
                            val isCurrentLive = previewState.activeTrackKey == liveKey
                            TrackFeedCard(
                                item = liveCardItem,
                                isPlayingPreview = isCurrentLive && previewState.isPlaying,
                                isLoadingPreview = isCurrentLive && previewState.isLoading,
                                previewProgress = if (isCurrentLive) previewState.progress else 0f,
                                previewProviderLabel = if (isCurrentLive) previewState.providerLabel else null,
                                preferredPlatform = privacy.preferredPlatform,
                                onTogglePreview = {
                                    previewPlayer.toggle(liveKey, liveCardItem.track.toTrackRef())
                                },
                                onUserClick = {},
                                nowEpochMs = nowMs,
                                isOwnCard = isOwnProfile,
                            )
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
                                        .border(
                                            width = 1.dp,
                                            color = UndertonePrimary.copy(alpha = 0.28f),
                                            shape = RoundedCornerShape(UndertoneRadius.Card),
                                        )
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
                                                    .padding(horizontal = 14.dp, vertical = 12.dp),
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
                                                        .height(4.dp)
                                                        .clip(CircleShape)
                                                        .background(UndertoneSurfaceHigh),
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth(ratio.coerceIn(0.06f, 1f))
                                                            .height(4.dp)
                                                            .clip(CircleShape)
                                                            .background(
                                                                if (idx == 0) UndertonePrimary else UndertonePrimary.copy(alpha = 0.45f),
                                                            ),
                                                    )
                                                }
                                            }
                                            if (idx < d.topArtistsThisWeek.lastIndex) {
                                                HorizontalDivider(
                                                    thickness = 1.dp,
                                                    color = UndertoneHairline,
                                                    modifier = Modifier.padding(horizontal = 14.dp),
                                                )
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
                                            showDivider = idx < stats.topTracks.lastIndex,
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
                                        .border(1.dp, UndertoneHairline, RoundedCornerShape(UndertoneRadius.Card))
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
                                        .background(UndertoneSurface)
                                        .drawBehind {
                                            val stroke = 1.dp.toPx()
                                            drawRect(
                                                color = UndertoneHairline,
                                                topLeft = Offset.Zero,
                                                size = Size(stroke, size.height),
                                            )
                                            drawRect(
                                                color = UndertoneHairline,
                                                topLeft = Offset(size.width - stroke, 0f),
                                                size = Size(stroke, size.height),
                                            )
                                            if (isFirst) {
                                                drawRect(
                                                    color = UndertoneHairline,
                                                    topLeft = Offset.Zero,
                                                    size = Size(size.width, stroke),
                                                )
                                            }
                                            if (isLast) {
                                                drawRect(
                                                    color = UndertoneHairline,
                                                    topLeft = Offset(0f, size.height - stroke),
                                                    size = Size(size.width, stroke),
                                                )
                                            }
                                        },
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
                                        showDivider = !isLast,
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
            .border(1.dp, UndertoneHairline, RoundedCornerShape(UndertoneRadius.Control))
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
    showDivider: Boolean = false,
) {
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
                    .size(40.dp)
                    .clip(RoundedCornerShape(UndertoneRadius.Sm))
                    .background(UndertoneSurfaceHigh)
                    .border(1.dp, UndertoneHairline, RoundedCornerShape(UndertoneRadius.Sm)),
            ) {
                if (!track.coverUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = track.coverUrl,
                        contentDescription = track.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(40.dp),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = UndertoneTextTertiary,
                        modifier = Modifier.size(18.dp),
                    )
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

            Spacer(Modifier.width(8.dp))

            if (track.hasPreviewCandidate || track.title.isNotBlank()) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(36.dp)) {
                    if (isLoadingPreview) {
                        CircularProgressIndicator(
                            strokeWidth = 1.75.dp,
                            color = UndertonePrimary,
                            trackColor = UndertoneHairline,
                            modifier = Modifier.size(20.dp),
                        )
                    } else {
                        if (isPlayingPreview) {
                            CircularProgressIndicator(
                                progress = { previewProgress.coerceIn(0f, 1f) },
                                strokeWidth = 2.dp,
                                color = UndertonePrimary,
                                trackColor = UndertoneHairline,
                                modifier = Modifier.size(36.dp),
                            )
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(if (isPlayingPreview) UndertoneAccentMuted else UndertoneSurfaceHigh)
                                .border(
                                    width = 1.dp,
                                    color = if (isPlayingPreview) UndertonePrimary.copy(alpha = 0.5f) else UndertoneHairline,
                                    shape = CircleShape,
                                )
                                .clickable(onClick = onTogglePreview),
                        ) {
                            Icon(
                                imageVector = if (isPlayingPreview) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlayingPreview) "Stop preview" else "Play preview",
                                tint = if (isPlayingPreview) UndertonePrimary else UndertoneTextPrimary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.width(6.dp))

            UndertoneCircleIconButton(
                onClick = onOpenExternal,
                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = "Open in ${preferredPlatform.displayName}",
                size = 32.dp,
                containerColor = UndertoneSurfaceHigh,
                borderColor = UndertoneHairline,
                tint = UndertoneTextSecondary,
            )
        }
        if (showDivider) {
            HorizontalDivider(
                thickness = 1.dp,
                color = UndertoneHairline,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
    }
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
