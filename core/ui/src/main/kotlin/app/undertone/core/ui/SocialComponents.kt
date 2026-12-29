package app.undertone.core.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.undertone.core.model.FeedReactionSummary
import app.undertone.core.model.StreamingPlatform
import app.undertone.core.model.TrackSummary
import coil3.compose.AsyncImage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val SOCIAL_POST_EMOJIS: List<String> = listOf(
    "\uD83D\uDD25", // 🔥
    "\u2764\uFE0F", // ❤️
    "\uD83C\uDFA7", // 🎧
    "\u2728",       // ✨
)

/**
 * Rich playable track card used across Chat messages, Feed posts,
 * Profile Anthem showcase, and composer previews.
 */
@Composable
fun OndaTrackCard(
    track: TrackSummary,
    isPlayingPreview: Boolean,
    isLoadingPreview: Boolean,
    previewProgress: Float,
    previewProviderLabel: String?,
    preferredPlatform: StreamingPlatform,
    onTogglePreview: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = UndertoneSurfaceHigh,
    coverSize: Dp = 50.dp,
    note: String? = null,
    showOpenButton: Boolean = true,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    val hasPreview = track.hasPreviewCandidate || track.title.isNotBlank()

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(UndertoneRadius.Control))
            .background(containerColor)
            .padding(10.dp),
    ) {
        if (!note.isNullOrBlank()) {
            Text(
                text = "\u201C${note.trim()}\u201D",
                style = MaterialTheme.typography.bodySmall.copy(
                    color = UndertoneTextPrimary.copy(alpha = 0.88f),
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(coverSize)
                    .clip(RoundedCornerShape(10.dp))
                    .background(UndertoneBg)
                    .then(if (hasPreview) Modifier.clickable(onClick = onTogglePreview) else Modifier),
            ) {
                if (!track.coverUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = track.coverUrl,
                        contentDescription = track.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Album,
                        contentDescription = null,
                        tint = if (isPlayingPreview) UndertonePrimary else UndertoneTextTertiary,
                        modifier = Modifier.size(22.dp),
                    )
                }

                if (isPlayingPreview && previewProgress > 0f) {
                    Canvas(modifier = Modifier.matchParentSize()) {
                        val strokePx = 2.dp.toPx()
                        val inset = strokePx / 2f
                        val r = (10.dp.toPx() - inset).coerceAtLeast(2f)
                        val rrPath = Path().apply {
                            addRoundRect(
                                RoundRect(
                                    rect = Rect(inset, inset, size.width - inset, size.height - inset),
                                    cornerRadius = CornerRadius(r, r),
                                ),
                            )
                        }
                        val measure = PathMeasure().apply { setPath(rrPath, false) }
                        val seg = Path()
                        measure.getSegment(0f, measure.length * previewProgress.coerceIn(0f, 1f), seg, true)
                        drawPath(
                            path = seg,
                            color = UndertonePrimary,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round),
                        )
                    }
                }

                if (hasPreview) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(3.dp)
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(UndertoneBg.copy(alpha = 0.80f)),
                    ) {
                        if (isLoadingPreview) {
                            CircularProgressIndicator(
                                strokeWidth = 1.5.dp,
                                color = UndertonePrimary,
                                trackColor = Color.Transparent,
                                modifier = Modifier.size(11.dp),
                            )
                        } else {
                            Icon(
                                imageVector = if (isPlayingPreview) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlayingPreview) "Pause preview" else "Play preview",
                                tint = if (isPlayingPreview) UndertonePrimary else UndertoneTextPrimary,
                                modifier = Modifier.size(12.dp),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.width(10.dp))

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
                    text = track.artist,
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = UndertoneTextSecondary,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val statusLabel = when {
                    isLoadingPreview -> "LOADING PREVIEW..."
                    isPlayingPreview && !previewProviderLabel.isNullOrBlank() -> "PREVIEW \u00B7 ${previewProviderLabel.uppercase()}"
                    isPlayingPreview -> "PLAYING 30S PREVIEW"
                    !track.album.isNullOrBlank() -> track.album!!
                    else -> null
                }
                if (!statusLabel.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = statusLabel,
                        style = UndertoneMonoStyle.copy(
                            fontSize = 9.sp,
                            lineHeight = 12.sp,
                            color = if (isPlayingPreview || isLoadingPreview) UndertonePrimary else UndertoneTextTertiary,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (trailingContent != null) {
                Spacer(Modifier.width(6.dp))
                trailingContent()
            } else if (showOpenButton) {
                Spacer(Modifier.width(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(UndertoneRadius.Pill))
                        .background(UndertoneSurface)
                        .clickable {
                            val url = preferredPlatform.buildOpenUrl(track.toTrackRef())
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            }
                        }
                        .padding(horizontal = 9.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = preferredPlatform.shortLabel,
                        style = UndertoneLabelStyle.copy(
                            fontSize = 9.sp,
                            color = UndertoneTextSecondary,
                            letterSpacing = 0.3.sp,
                        ),
                        maxLines = 1,
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = "Open in ${preferredPlatform.displayName}",
                        tint = UndertoneTextSecondary,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun OndaEmojiReactionBar(
    reactions: List<FeedReactionSummary>,
    onToggleEmoji: (String) -> Unit,
    modifier: Modifier = Modifier,
    emojis: List<String> = SOCIAL_POST_EMOJIS,
) {
    val byEmoji = remember(reactions) {
        reactions.associateBy { it.emoji }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier.horizontalScroll(rememberScrollState()),
    ) {
        emojis.forEach { emoji ->
            val summary = byEmoji[emoji]
            val active = summary?.reactedByMe == true
            val count = summary?.count ?: 0
            val bg by animateColorAsState(
                targetValue = if (active) UndertoneAccentMuted else UndertoneSurfaceHigh.copy(alpha = 0.72f),
                animationSpec = tween(140),
                label = "emoji_bg",
            )
            val fg by animateColorAsState(
                targetValue = if (active) UndertonePrimary else UndertoneTextSecondary,
                animationSpec = tween(140),
                label = "emoji_fg",
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(UndertoneRadius.Pill))
                    .background(bg)
                    .border(
                        width = if (active) 0.5.dp else 0.dp,
                        color = if (active) UndertonePrimary.copy(alpha = 0.45f) else Color.Transparent,
                        shape = RoundedCornerShape(UndertoneRadius.Pill),
                    )
                    .clickable { onToggleEmoji(emoji) }
                    .padding(horizontal = 9.dp, vertical = 5.dp),
            ) {
                Text(text = emoji, fontSize = 12.sp)
                if (count > 0) {
                    Text(
                        text = count.toString(),
                        style = UndertoneMonoStyle.copy(
                            fontSize = 10.sp,
                            color = fg,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
fun OndaPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    activeContainerColor: Color = UndertoneAccentMuted,
    activeContentColor: Color = UndertonePrimary,
    inactiveContainerColor: Color = UndertoneSurfaceHigh,
    inactiveContentColor: Color = UndertoneTextSecondary,
) {
    val bg by animateColorAsState(
        targetValue = if (selected) activeContainerColor else inactiveContainerColor,
        animationSpec = tween(140),
        label = "chip_bg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) activeContentColor else inactiveContentColor,
        animationSpec = tween(140),
        label = "chip_fg",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(UndertoneRadius.Pill))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(
                color = fg,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun OndaTextInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    label: String? = null,
    singleLine: Boolean = true,
    minHeight: Dp = 44.dp,
    maxLength: Int? = null,
    containerColor: Color = UndertoneBg,
) {
    var isFocused by remember { mutableStateOf(false) }
    val bg by animateColorAsState(
        targetValue = if (isFocused) UndertoneSurfaceHigh else containerColor,
        animationSpec = tween(140),
        label = "onda_input_bg",
    )
    Column(
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        if (!label.isNullOrBlank() || maxLength != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (!label.isNullOrBlank()) {
                    Text(
                        text = label.uppercase(),
                        style = UndertoneLabelStyle.copy(
                            fontSize = 9.sp,
                            color = UndertoneTextTertiary,
                        ),
                    )
                }
                if (maxLength != null) {
                    Text(
                        text = "${value.length}/$maxLength",
                        style = UndertoneMonoStyle.copy(
                            fontSize = 9.sp,
                            color = if (value.length >= maxLength) UndertoneWarning else UndertoneTextTertiary,
                        ),
                    )
                }
            }
        }
        Box(
            contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = minHeight)
                .clip(RoundedCornerShape(UndertoneRadius.Control))
                .background(bg)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextTertiary),
                    maxLines = if (singleLine) 1 else 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = { next ->
                    onValueChange(if (maxLength != null) next.take(maxLength) else next)
                },
                singleLine = singleLine,
                textStyle = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextPrimary),
                cursorBrush = SolidColor(UndertonePrimary),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { isFocused = it.isFocused },
            )
        }
    }
}

/**
 * Shared modal to pick a track from Recent Archive, Favorites, or optionally custom entry.
 */
@Composable
fun OndaArchiveTrackPickerModal(
    title: String,
    eyebrow: String = "TRACK PICKER",
    recentTracks: List<TrackSummary>,
    favoriteTracks: List<TrackSummary> = emptyList(),
    selectedKeys: Set<String> = emptySet(),
    multiSelect: Boolean = false,
    allowCustomEntry: Boolean = false,
    isLoading: Boolean = false,
    confirmLabel: String? = null,
    onSelectTrack: (TrackSummary) -> Unit,
    onConfirmMulti: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf(if (recentTracks.isNotEmpty() || favoriteTracks.isEmpty()) "recent" else "favorites") }
    var customTitle by remember { mutableStateOf("") }
    var customArtist by remember { mutableStateOf("") }

    val sourceList = remember(tab, recentTracks, favoriteTracks) {
        when (tab) {
            "favorites" -> favoriteTracks
            else -> dedupeTracks(recentTracks)
        }
    }
    val filtered = remember(sourceList, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) sourceList
        else sourceList.filter {
            it.title.lowercase().contains(q) || it.artist.lowercase().contains(q)
        }
    }

    val tabOptions = remember(favoriteTracks.size, allowCustomEntry) {
        buildList {
            add("recent" to "Archive")
            if (favoriteTracks.isNotEmpty()) add("favorites" to "Favorites")
            if (allowCustomEntry) add("custom" to "Custom")
        }
    }

    UndertoneModal(
        onDismissRequest = onDismiss,
        eyebrow = eyebrow,
        title = title,
        dismissLabel = if (multiSelect) "Cancel" else "Close",
        confirmLabel = when {
            tab == "custom" -> "Use track"
            multiSelect -> confirmLabel ?: "Done"
            else -> null
        },
        confirmEnabled = when {
            tab == "custom" -> customTitle.trim().isNotEmpty() && customArtist.trim().isNotEmpty()
            else -> true
        },
        onConfirm = when {
            tab == "custom" -> {
                {
                    onSelectTrack(
                        TrackSummary(
                            title = customTitle.trim(),
                            artist = customArtist.trim(),
                        ),
                    )
                }
            }
            multiSelect -> onConfirmMulti ?: onDismiss
            else -> null
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (tabOptions.size > 1) {
                UndertoneSegmentedBar(
                    options = tabOptions,
                    selected = tab,
                    onSelect = { tab = it },
                )
            }

            if (tab == "custom") {
                OndaTextInput(
                    label = "Title",
                    value = customTitle,
                    onValueChange = { customTitle = it },
                    placeholder = "Track title",
                )
                OndaTextInput(
                    label = "Artist",
                    value = customArtist,
                    onValueChange = { customArtist = it },
                    placeholder = "Artist name",
                )
            } else {
                UndertoneSearchField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "Search title or artist...",
                )

                when {
                    isLoading -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp),
                        ) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = UndertonePrimary,
                                trackColor = UndertoneHairline,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Loading archive...",
                                style = UndertoneMonoStyle.copy(color = UndertoneTextSecondary),
                            )
                        }
                    }
                    filtered.isEmpty() -> {
                        Text(
                            text = if (query.isBlank()) {
                                "No tracks yet. Play music in any app to build your Archive."
                            } else {
                                "No matches for \"${query.trim()}\"."
                            },
                            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                            modifier = Modifier.padding(vertical = 18.dp),
                        )
                    }
                    else -> {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 280.dp),
                        ) {
                            itemsIndexed(
                                items = filtered,
                                key = { idx, t -> "${trackIdentityKey(t)}_$idx" },
                            ) { _, track ->
                                val key = trackIdentityKey(track)
                                val isSelected = key in selectedKeys
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(UndertoneRadius.Control))
                                        .background(if (isSelected) UndertoneAccentMuted else UndertoneBg)
                                        .clickable { onSelectTrack(track) }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(UndertoneSurfaceHigh),
                                    ) {
                                        if (!track.coverUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = track.coverUrl,
                                                contentDescription = track.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.MusicNote,
                                                contentDescription = null,
                                                tint = UndertoneTextTertiary,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(10.dp))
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
                                                color = UndertoneTextSecondary,
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (isSelected) {
                                        Spacer(Modifier.width(6.dp))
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
    }
}

fun trackIdentityKey(track: TrackSummary): String =
    "${track.artist.trim().lowercase()}::${track.title.trim().lowercase()}"

private fun dedupeTracks(tracks: List<TrackSummary>): List<TrackSummary> {
    val seen = mutableSetOf<String>()
    val out = mutableListOf<TrackSummary>()
    for (t in tracks) {
        val k = trackIdentityKey(t)
        if (seen.add(k)) out.add(t)
    }
    return out
}

fun formatRelativeTimeCompact(epochMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    if (epochMs <= 0L) return ""
    val diffMs = (nowMs - epochMs).coerceAtLeast(0L)
    val mins = diffMs / 60_000L
    val hours = diffMs / 3_600_000L
    val days = diffMs / 86_400_000L
    return when {
        mins < 1 -> "now"
        mins < 60 -> "${mins}m"
        hours < 24 -> "${hours}h"
        days < 7 -> "${days}d"
        else -> SimpleDateFormat("MMM d", Locale.US).format(Date(epochMs))
    }
}
