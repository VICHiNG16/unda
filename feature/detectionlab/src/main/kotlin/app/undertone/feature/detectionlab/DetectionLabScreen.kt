package app.undertone.feature.detectionlab

import android.content.Intent
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.undertone.core.detection.DetectionCoordinator
import app.undertone.core.detection.PermissionHelper
import app.undertone.core.model.SessionLabState
import app.undertone.core.model.SessionPhase
import app.undertone.core.ui.LiveSignalBars
import app.undertone.core.ui.UndertoneAccentMuted
import app.undertone.core.ui.UndertoneBg
import app.undertone.core.ui.UndertoneCircleIconButton
import app.undertone.core.ui.UndertoneError
import app.undertone.core.ui.UndertoneHairline
import app.undertone.core.ui.UndertoneHairlineStrong
import app.undertone.core.ui.UndertoneHeader
import app.undertone.core.ui.UndertoneLabelStyle
import app.undertone.core.ui.UndertoneMonoStyle
import app.undertone.core.ui.UndertoneOnPrimary
import app.undertone.core.ui.UndertonePrimary
import app.undertone.core.ui.UndertoneRadius
import app.undertone.core.ui.UndertoneSection
import app.undertone.core.ui.UndertoneSpacing
import app.undertone.core.ui.UndertoneTextPrimary
import app.undertone.core.ui.UndertoneTextSecondary
import app.undertone.core.ui.UndertoneTextTertiary
import app.undertone.core.ui.UndertoneWarning
import app.undertone.core.ui.UndertoneWarningMuted

/**
 * In-app Audio Diagnostics inspector for validating real-world MediaSession behavior across music apps.
 * Exports anonymized JSON fixtures compatible with fixtures/metadata-corpus/.
 */
@Composable
fun DetectionLabScreen(
    coordinator: DetectionCoordinator,
    onBack: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val snapshot by coordinator.labSnapshot.collectAsState()
    val hasAccess = PermissionHelper.hasNotificationListenerAccess(context)
    val isConnected = hasAccess && snapshot.listenerConnected

    Scaffold(
        containerColor = UndertoneBg,
        contentColor = UndertoneTextPrimary,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            UndertoneHeader(
                title = "Audio diagnostics",
                subtitle = if (isConnected) "listener active" else "listener inactive",
                isLive = isConnected,
                showStatusDot = true,
                statusColor = if (isConnected) UndertonePrimary else UndertoneWarning,
                onBack = onBack,
                actions = {
                    UndertoneCircleIconButton(
                        onClick = {
                            val json = coordinator.exportAnonymizedFixtureJson()
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "application/json"
                                putExtra(Intent.EXTRA_SUBJECT, "Undertone Detection Fixture")
                                putExtra(Intent.EXTRA_TEXT, json)
                            }
                            context.startActivity(Intent.createChooser(share, "Export JSON fixture"))
                        },
                        icon = Icons.Rounded.Share,
                        contentDescription = "Export JSON fixture",
                        tint = UndertoneTextPrimary,
                    )
                },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = UndertoneSpacing.ScreenHorizontal,
                end = UndertoneSpacing.ScreenHorizontal,
                top = UndertoneSpacing.Md,
                bottom = 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(UndertoneSpacing.SectionGap),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            item(key = "status") {
                UndertoneSection(
                    title = "Listener status",
                    trailingLabel = if (isConnected) "online" else "offline",
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (isConnected) UndertonePrimary else UndertoneWarning),
                            )
                            Text(
                                text = if (isConnected) "Service connected" else "Service disconnected",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = UndertoneTextPrimary,
                                    fontWeight = FontWeight.Medium,
                                ),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(UndertoneRadius.Pill))
                                .background(if (hasAccess) UndertoneAccentMuted else UndertoneWarningMuted)
                                .border(
                                    1.dp,
                                    if (hasAccess) UndertonePrimary.copy(alpha = 0.25f) else UndertoneWarning.copy(alpha = 0.28f),
                                    RoundedCornerShape(UndertoneRadius.Pill),
                                )
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = if (hasAccess) "ACCESS OK" else "NO ACCESS",
                                style = UndertoneLabelStyle.copy(
                                    color = if (hasAccess) UndertonePrimary else UndertoneWarning,
                                    fontSize = 10.sp,
                                ),
                            )
                        }
                    }

                    HorizontalDivider(
                        thickness = 1.dp,
                        color = UndertoneHairline,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        DiagnosticMetricCell(
                            label = "LISTENS",
                            value = snapshot.recordedListensCount.toString(),
                            valueColor = UndertonePrimary,
                            modifier = Modifier.weight(1f),
                        )
                        DiagnosticMetricCell(
                            label = "SESSIONS",
                            value = snapshot.activeSessions.size.toString(),
                            valueColor = UndertoneTextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        DiagnosticMetricCell(
                            label = "UNKNOWN",
                            value = snapshot.unknownPackagesSeen.size.toString(),
                            valueColor = if (snapshot.unknownPackagesSeen.isNotEmpty()) UndertoneWarning else UndertoneTextSecondary,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    if (!hasAccess) {
                        HorizontalDivider(
                            thickness = 1.dp,
                            color = UndertoneHairline,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                                .clip(RoundedCornerShape(UndertoneRadius.Pill))
                                .background(UndertonePrimary)
                                .clickable {
                                    PermissionHelper.openNotificationListenerSettings(context)
                                }
                                .padding(vertical = 12.dp),
                        ) {
                            Text(
                                text = "Grant notification access",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = UndertoneOnPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                            )
                        }
                    }
                }
            }

            item(key = "sessions") {
                UndertoneSection(
                    title = "Active sessions",
                    trailingLabel = snapshot.activeSessions.size.toString(),
                ) {
                    if (snapshot.activeSessions.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 18.dp),
                        ) {
                            Text(
                                text = "No sessions detected",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = UndertoneTextPrimary,
                                    fontWeight = FontWeight.Medium,
                                ),
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Start a track in Spotify, YouTube Music, Apple Music, Deezer, or a local player.",
                                style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                            )
                        }
                    } else {
                        snapshot.activeSessions.forEachIndexed { index, session ->
                            SessionDiagnosticRow(
                                session = session,
                                showDivider = index < snapshot.activeSessions.lastIndex,
                            )
                        }
                    }
                }
            }

            item(key = "logs") {
                UndertoneSection(
                    title = "Event log",
                    trailingLabel = snapshot.recentLogs.size.toString(),
                ) {
                    if (snapshot.recentLogs.isEmpty()) {
                        Text(
                            text = "Events will appear here as media sessions change.",
                            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        )
                    } else {
                        val reversed = snapshot.recentLogs.asReversed()
                        reversed.forEachIndexed { index, entry ->
                            val levelColor = when (entry.level.uppercase()) {
                                "ERROR", "ERR" -> UndertoneError
                                "WARN", "WARNING" -> UndertoneWarning
                                else -> UndertoneTextTertiary
                            }
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                ) {
                                    Text(
                                        text = "${entry.atElapsedMs / 1000}s",
                                        style = UndertoneMonoStyle.copy(
                                            color = levelColor,
                                            fontSize = 11.sp,
                                        ),
                                        modifier = Modifier.width(44.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                text = entry.reason,
                                                style = UndertoneMonoStyle.copy(
                                                    color = UndertoneTextPrimary,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Medium,
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = entry.pkg,
                                                style = UndertoneMonoStyle.copy(
                                                    color = UndertoneTextTertiary,
                                                    fontSize = 10.sp,
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        if (entry.detail.isNotBlank()) {
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = entry.detail,
                                                style = UndertoneMonoStyle.copy(
                                                    color = UndertoneTextSecondary,
                                                    fontSize = 10.sp,
                                                ),
                                            )
                                        }
                                    }
                                }
                                if (index < reversed.lastIndex) {
                                    HorizontalDivider(
                                        thickness = 1.dp,
                                        color = UndertoneHairline,
                                        modifier = Modifier.padding(horizontal = 16.dp),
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
private fun DiagnosticMetricCell(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = value,
            style = UndertoneMonoStyle.copy(
                color = valueColor,
                fontSize = 20.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Medium,
            ),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = UndertoneLabelStyle.copy(
                color = UndertoneTextTertiary,
                fontSize = 10.sp,
            ),
        )
    }
}

@Composable
private fun SessionDiagnosticRow(
    session: SessionLabState,
    showDivider: Boolean,
) {
    val isPlaying = session.phase == SessionPhase.PLAYING
    val isPaused = session.phase == SessionPhase.PAUSED
    val accentColor = when {
        isPlaying -> UndertonePrimary
        isPaused -> UndertoneWarning
        else -> UndertoneTextSecondary
    }
    val progress = (session.accumulatedPlayMs.toFloat() / session.listenThresholdMs.coerceAtLeast(1L).toFloat())
        .coerceIn(0f, 1f)

    Column(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    if (isPlaying || isPaused) {
                        LiveSignalBars(
                            color = accentColor,
                            isAnimating = isPlaying,
                            barCount = 3,
                            height = 11.dp,
                        )
                    }
                    Text(
                        text = session.pkg,
                        style = UndertoneMonoStyle.copy(
                            color = UndertoneTextSecondary,
                            fontSize = 11.sp,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.width(8.dp))

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(UndertoneRadius.Pill))
                        .background(
                            when {
                                session.isPrimary && isPlaying -> UndertoneAccentMuted
                                isPaused -> UndertoneWarningMuted
                                else -> UndertoneBg
                            },
                        )
                        .border(
                            1.dp,
                            when {
                                session.isPrimary && isPlaying -> UndertonePrimary.copy(alpha = 0.3f)
                                isPaused -> UndertoneWarning.copy(alpha = 0.3f)
                                else -> UndertoneHairlineStrong
                            },
                            RoundedCornerShape(UndertoneRadius.Pill),
                        )
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = if (session.isPrimary) "PRIMARY · ${session.phase.name}" else session.phase.name,
                        style = UndertoneLabelStyle.copy(
                            color = if (session.isPrimary) accentColor else UndertoneTextSecondary,
                            fontSize = 10.sp,
                        ),
                    )
                }
            }

            Column {
                Text(
                    text = session.title?.takeIf { it.isNotBlank() } ?: "Unknown title",
                    style = MaterialTheme.typography.titleMedium.copy(
                        color = UndertoneTextPrimary,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = session.artist?.takeIf { it.isNotBlank() } ?: "Unknown artist",
                    style = MaterialTheme.typography.bodyMedium.copy(color = UndertoneTextSecondary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // 4dp rounded-full threshold progress meter
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp),
            ) {
                val radius = CornerRadius(size.height / 2f, size.height / 2f)
                drawRoundRect(color = UndertoneHairline, size = size, cornerRadius = radius)
                if (progress > 0f) {
                    drawRoundRect(
                        color = accentColor,
                        size = Size(size.width * progress, size.height),
                        cornerRadius = radius,
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "${session.accumulatedPlayMs / 1000}s / ${session.listenThresholdMs / 1000}s",
                    style = UndertoneMonoStyle.copy(
                        color = if (session.listenRecordedForCycle) UndertonePrimary else UndertoneTextSecondary,
                        fontSize = 11.sp,
                    ),
                )
                Text(
                    text = "pos ${formatDiagnosticMmSs(session.positionMs)}",
                    style = UndertoneMonoStyle.copy(
                        color = UndertoneTextTertiary,
                        fontSize = 11.sp,
                    ),
                )
                Text(
                    text = if (session.listenRecordedForCycle) "SAVED" else "TRACKING",
                    style = UndertoneLabelStyle.copy(
                        color = if (session.listenRecordedForCycle) UndertonePrimary else UndertoneTextTertiary,
                        fontSize = 10.sp,
                    ),
                )
            }

            if (session.rawMetadataDump.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(UndertoneRadius.Control))
                        .background(UndertoneBg)
                        .border(1.dp, UndertoneHairline, RoundedCornerShape(UndertoneRadius.Control))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    session.rawMetadataDump.entries.forEach { (key, value) ->
                        Text(
                            text = "$key = $value",
                            style = UndertoneMonoStyle.copy(
                                color = UndertoneTextTertiary,
                                fontSize = 10.sp,
                                lineHeight = 14.sp,
                            ),
                        )
                    }
                }
            }
        }

        if (showDivider) {
            HorizontalDivider(
                thickness = 1.dp,
                color = UndertoneHairline,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
}

private fun formatDiagnosticMmSs(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%02d:%02d".format(minutes, seconds)
}
