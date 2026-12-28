package app.undertone.core.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.undertone.core.model.FeedDisplayStatus
import app.undertone.core.model.FeedItem
import app.undertone.core.model.StreamingPlatform
import coil3.compose.AsyncImage
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlin.math.PI
import kotlin.math.sin

// Backend reaction key sent to Supabase `feed_reactions` RPC when Resonated.
// Escaped so the UI source remains strictly emoji-free while preserving zero-backend compatibility.
private const val RESONATE_REACTION_KEY = "\uD83D\uDD25"

@Composable
fun UndertoneCircleIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    containerColor: Color = UndertoneSurface,
    borderColor: Color = UndertoneHairline,
    tint: Color = UndertoneTextSecondary,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier.size(size),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size((size.value * 0.5f).coerceIn(15f, 20f).dp),
            )
        }
    }
}

@Composable
fun UndertoneHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    isLive: Boolean = false,
    statusColor: Color = if (isLive) UndertonePrimary else UndertoneTextSecondary,
    showStatusDot: Boolean = isLive,
    onBack: (() -> Unit)? = null,
    backContentDescription: String = "Back",
    showBottomDivider: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(UndertoneBg),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .padding(
                    horizontal = UndertoneSpacing.ScreenHorizontal,
                    vertical = 10.dp,
                ),
        ) {
            if (onBack != null) {
                UndertoneCircleIconButton(
                    onClick = onBack,
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = backContentDescription,
                    tint = UndertoneTextPrimary,
                )
                Spacer(Modifier.width(12.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = UndertoneDisplayStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank() || showStatusDot) {
                    Spacer(Modifier.height(3.dp))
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
                content = actions,
            )
        }
        if (showBottomDivider) {
            HorizontalDivider(thickness = 1.dp, color = UndertoneHairline)
        }
    }
}

@Composable
fun <T> UndertoneSegmentedBar(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    counts: Map<T, Int> = emptyMap(),
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(UndertoneRadius.Pill))
            .background(UndertoneSurface)
            .border(1.dp, UndertoneHairline, RoundedCornerShape(UndertoneRadius.Pill))
            .padding(4.dp),
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            val containerColor by animateColorAsState(
                targetValue = if (isSelected) UndertoneSurfaceHigh else Color.Transparent,
                animationSpec = tween(durationMillis = 160),
                label = "segment_bg",
            )
            val borderColor by animateColorAsState(
                targetValue = if (isSelected) UndertoneHairlineStrong else Color.Transparent,
                animationSpec = tween(durationMillis = 160),
                label = "segment_border",
            )
            val contentColor by animateColorAsState(
                targetValue = if (isSelected) UndertoneTextPrimary else UndertoneTextSecondary,
                animationSpec = tween(durationMillis = 160),
                label = "segment_fg",
            )
            val count = counts[value]

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 34.dp)
                    .clip(RoundedCornerShape(UndertoneRadius.Pill))
                    .background(containerColor)
                    .border(1.dp, borderColor, RoundedCornerShape(UndertoneRadius.Pill))
                    .clickable { onSelect(value) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(UndertonePrimary),
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall.copy(
                        color = contentColor,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (count != null) {
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = count.toString(),
                        style = UndertoneMonoStyle.copy(
                            color = if (isSelected) UndertonePrimary else UndertoneTextTertiary,
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.sp,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
fun UndertoneSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String = "Search...",
    modifier: Modifier = Modifier,
    onClear: (() -> Unit)? = null,
    leadingIcon: ImageVector = Icons.Rounded.Search,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    var isFocused by remember { mutableStateOf(false) }
    val borderColor by animateColorAsState(
        targetValue = if (isFocused) UndertoneHairlineStrong else UndertoneHairline,
        animationSpec = tween(durationMillis = 150),
        label = "search_border",
    )
    val iconTint by animateColorAsState(
        targetValue = if (isFocused) UndertonePrimary else UndertoneTextSecondary,
        animationSpec = tween(durationMillis = 150),
        label = "search_icon",
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(UndertoneRadius.Pill))
            .background(UndertoneSurface)
            .border(1.dp, borderColor, RoundedCornerShape(UndertoneRadius.Pill))
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Icon(
            imageVector = leadingIcon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium.copy(color = UndertoneTextSecondary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = UndertoneTextPrimary),
                cursorBrush = SolidColor(UndertonePrimary),
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { isFocused = it.isFocused },
            )
        }
        if (value.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(UndertoneSurfaceHigh)
                    .clickable {
                        if (onClear != null) onClear() else onValueChange("")
                    },
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Clear search",
                    tint = UndertoneTextSecondary,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}

@Composable
fun UndertoneSection(
    title: String,
    modifier: Modifier = Modifier,
    trailingLabel: String? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
        ) {
            Text(
                text = title.uppercase(),
                style = UndertoneLabelStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!trailingLabel.isNullOrBlank()) {
                Text(
                    text = trailingLabel,
                    style = UndertoneMonoStyle.copy(
                        color = UndertoneTextTertiary,
                        fontSize = 10.sp,
                    ),
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(UndertoneSpacing.Xs))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(UndertoneRadius.Card))
                .background(UndertoneSurface)
                .border(1.dp, UndertoneHairline, RoundedCornerShape(UndertoneRadius.Card))
                .padding(contentPadding),
            content = content,
        )
    }
}

@Composable
fun UndertoneSettingRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = UndertoneTextSecondary,
    titleColor: Color = UndertoneTextPrimary,
    valueText: String? = null,
    onClick: (() -> Unit)? = null,
    showDivider: Boolean = false,
    showChevron: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(horizontal = UndertoneSpacing.Md, vertical = 14.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(12.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = titleColor,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                    )
                }
            }

            if (!valueText.isNullOrBlank()) {
                Spacer(Modifier.width(10.dp))
                Text(
                    text = valueText,
                    style = UndertoneMonoStyle.copy(color = UndertoneTextSecondary),
                    maxLines = 1,
                )
            }

            if (trailing != null) {
                Spacer(Modifier.width(10.dp))
                trailing()
            } else if (showChevron) {
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = UndertoneTextTertiary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(
                thickness = 1.dp,
                color = UndertoneHairline,
                modifier = Modifier.padding(horizontal = UndertoneSpacing.Md),
            )
        }
    }
}

@Composable
fun UndertoneModal(
    onDismissRequest: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    confirmLabel: String? = null,
    onConfirm: (() -> Unit)? = null,
    confirmEnabled: Boolean = true,
    isDestructive: Boolean = false,
    dismissLabel: String = "Cancel",
    onDismissClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismissRequest) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(UndertoneRadius.Modal))
                .background(UndertoneSurface)
                .border(1.dp, UndertoneHairlineStrong, RoundedCornerShape(UndertoneRadius.Modal))
                .padding(20.dp),
        ) {
            if (!eyebrow.isNullOrBlank()) {
                Text(
                    text = eyebrow.uppercase(),
                    style = UndertoneLabelStyle.copy(
                        color = if (isDestructive) UndertoneError else UndertonePrimary,
                    ),
                )
                Spacer(Modifier.height(6.dp))
            }

            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(color = UndertoneTextPrimary),
            )

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(thickness = 1.dp, color = UndertoneHairline)
            Spacer(Modifier.height(14.dp))

            content()

            if (confirmLabel != null || onDismissClick != null) {
                Spacer(Modifier.height(20.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(RoundedCornerShape(UndertoneRadius.Pill))
                            .border(1.dp, UndertoneHairlineStrong, RoundedCornerShape(UndertoneRadius.Pill))
                            .clickable { (onDismissClick ?: onDismissRequest)() }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = dismissLabel,
                            style = MaterialTheme.typography.titleSmall.copy(
                                color = UndertoneTextSecondary,
                                fontSize = 13.sp,
                            ),
                        )
                    }

                    if (confirmLabel != null && onConfirm != null) {
                        val bg = when {
                            !confirmEnabled -> UndertoneSurfaceHigh
                            isDestructive -> UndertoneError
                            else -> UndertonePrimary
                        }
                        val fg = when {
                            !confirmEnabled -> UndertoneTextTertiary
                            isDestructive -> UndertoneBg
                            else -> UndertoneOnPrimary
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .clip(RoundedCornerShape(UndertoneRadius.Pill))
                                .background(bg)
                                .clickable(enabled = confirmEnabled, onClick = onConfirm)
                                .padding(horizontal = 18.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = confirmLabel,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    color = fg,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LiveSignalBars(
    modifier: Modifier = Modifier,
    color: Color = UndertonePrimary,
    isAnimating: Boolean = true,
    barCount: Int = 3,
    barWidth: Dp = 2.dp,
    barSpacing: Dp = 2.dp,
    height: Dp = 12.dp,
) {
    val count = barCount.coerceIn(2, 6)
    val totalWidth = barWidth * count + barSpacing * (count - 1)

    val phase = if (isAnimating) {
        val transition = rememberInfiniteTransition(label = "live_signal")
        val animated by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "live_signal_phase",
        )
        animated
    } else {
        0f
    }

    Canvas(modifier = modifier.size(width = totalWidth, height = height)) {
        val bw = barWidth.toPx()
        val gap = barSpacing.toPx()
        val radius = bw / 2f
        val restingHeights = floatArrayOf(0.42f, 0.80f, 0.56f, 0.88f, 0.48f, 0.68f)

        for (i in 0 until count) {
            val fraction = if (isAnimating) {
                val wave = sin(phase.toDouble() + i * 1.45)
                val harmonic = sin(phase.toDouble() * 2.0 - i * 0.9) * 0.25
                (((wave + harmonic) * 0.5 + 0.5).toFloat()).coerceIn(0.24f, 1f)
            } else {
                restingHeights[i % restingHeights.size]
            }
            val barH = size.height * fraction
            val left = i * (bw + gap)
            drawRoundRect(
                color = color,
                topLeft = Offset(left, size.height - barH),
                size = Size(bw, barH),
                cornerRadius = CornerRadius(radius, radius),
            )
        }
    }
}

@Composable
private fun ResonateGlyph(
    active: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(13.dp)) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val dotRadius = if (active) size.minDimension * 0.21f else size.minDimension * 0.16f
        drawCircle(color = color, radius = dotRadius, center = center)
        drawCircle(
            color = color.copy(alpha = if (active) 0.95f else 0.7f),
            radius = size.minDimension * 0.41f,
            center = center,
            style = Stroke(width = 1.25.dp.toPx()),
        )
    }
}

@Composable
fun TrackFeedCard(
    item: FeedItem,
    isPlayingPreview: Boolean,
    isLoadingPreview: Boolean,
    previewProgress: Float,
    previewProviderLabel: String?,
    preferredPlatform: StreamingPlatform,
    onTogglePreview: () -> Unit,
    onUserClick: () -> Unit,
    modifier: Modifier = Modifier,
    onReportWrongMatch: (() -> Unit)? = null,
    nowEpochMs: Long = System.currentTimeMillis(),
    isDemo: Boolean = false,
    isOwnCard: Boolean = false,
    onToggleVibe: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val isLive = item.displayStatus == FeedDisplayStatus.LISTENING_NOW
    val isPaused = item.displayStatus == FeedDisplayStatus.PAUSED
    val statusColor = when {
        isLive -> UndertonePrimary
        isPaused -> UndertoneWarning
        else -> UndertoneTextSecondary
    }

    val durationMs = item.track.durationMs
    val expectedEndMs = item.expectedEndAtEpochMs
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

    val totalReactions = item.reactions.sumOf { it.count }
    val resonatedByMe = item.reactions.any { it.emoji == RESONATE_REACTION_KEY && it.reactedByMe }
    val showReport = onReportWrongMatch != null && !isDemo && item.track.isResolved
    val showFooter = onToggleVibe != null || (isOwnCard && totalReactions > 0) || showReport
    val cardBorderColor = if (isLive) UndertonePrimary.copy(alpha = 0.28f) else UndertoneHairline

    val rightMetaText = buildString {
        append(item.platform.shortLabel.uppercase())
        append(" \u00B7 ")
        if (isLive && elapsedMs != null) {
            append(formatDurationMmSs(elapsedMs))
        } else {
            append(item.relativeTimeLabel)
        }
    }

    Surface(
        onClick = onUserClick,
        shape = RoundedCornerShape(UndertoneRadius.Card),
        color = UndertoneSurface,
        border = BorderStroke(1.dp, cardBorderColor),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(UndertoneSpacing.CardPadding)) {
            // Top Onda row: circular avatar, user name, LIVE/PAUSED pill, right mono metadata
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(if (isLive) UndertoneAccentMuted else UndertoneSurfaceHigh)
                            .border(
                                width = 1.dp,
                                color = if (isLive) UndertonePrimary.copy(alpha = 0.45f) else UndertoneHairlineStrong,
                                shape = CircleShape,
                            ),
                    ) {
                        Text(
                            text = (item.displayName ?: item.username).take(1).uppercase(),
                            style = UndertoneLabelStyle.copy(
                                color = if (isLive || isPaused) statusColor else UndertoneTextPrimary,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = 0.sp,
                            ),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = item.displayName ?: item.username,
                        style = MaterialTheme.typography.titleSmall.copy(
                            color = UndertoneTextPrimary,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isLive) {
                        Spacer(Modifier.width(8.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(UndertoneRadius.Pill))
                                .background(UndertoneAccentMuted)
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        ) {
                            LiveSignalBars(
                                color = UndertonePrimary,
                                isAnimating = true,
                                barCount = 3,
                                barWidth = 1.5.dp,
                                barSpacing = 1.5.dp,
                                height = 9.dp,
                            )
                            Text(
                                text = "LIVE",
                                style = UndertoneLabelStyle.copy(
                                    color = UndertonePrimary,
                                    fontSize = 9.sp,
                                    lineHeight = 11.sp,
                                    letterSpacing = 0.9.sp,
                                ),
                            )
                        }
                    } else if (isPaused) {
                        Spacer(Modifier.width(8.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(UndertoneRadius.Pill))
                                .background(UndertoneWarningMuted)
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Pause,
                                contentDescription = null,
                                tint = UndertoneWarning,
                                modifier = Modifier.size(10.dp),
                            )
                            Text(
                                text = "PAUSED",
                                style = UndertoneLabelStyle.copy(
                                    color = UndertoneWarning,
                                    fontSize = 9.sp,
                                    lineHeight = 11.sp,
                                    letterSpacing = 0.8.sp,
                                ),
                            )
                        }
                    }
                }

                Spacer(Modifier.width(8.dp))

                Text(
                    text = rightMetaText,
                    style = UndertoneMonoStyle.copy(
                        color = if (isLive) UndertonePrimary.copy(alpha = 0.88f) else UndertoneTextSecondary,
                    ),
                    maxLines = 1,
                )
            }

            Spacer(Modifier.height(12.dp))

            // Cover art (60dp rounded-xl), track title/artist/meta, circular transport buttons
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(60.dp)
                        .clip(RoundedCornerShape(UndertoneRadius.Control))
                        .background(UndertoneSurfaceHigh)
                        .border(1.dp, UndertoneHairline, RoundedCornerShape(UndertoneRadius.Control)),
                ) {
                    if (!item.track.coverUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = item.track.coverUrl,
                            contentDescription = item.track.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(60.dp),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Album,
                            contentDescription = null,
                            tint = if (isLive) UndertonePrimary else UndertoneTextTertiary,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.track.title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = UndertoneTextPrimary,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = item.track.artist,
                        style = MaterialTheme.typography.bodyMedium.copy(color = UndertoneTextSecondary),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val metaLine = when {
                        (isPlayingPreview || isLoadingPreview) && !previewProviderLabel.isNullOrBlank() ->
                            "PREVIEW \u00B7 ${previewProviderLabel.uppercase()}"
                        !item.track.album.isNullOrBlank() ->
                            item.track.album.orEmpty()
                        else -> null
                    }
                    if (!metaLine.isNullOrBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = metaLine,
                            style = UndertoneMonoStyle.copy(
                                fontSize = 10.sp,
                                color = if (isPlayingPreview || isLoadingPreview) UndertonePrimary else UndertoneTextTertiary,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(Modifier.width(10.dp))

                if (item.track.hasPreviewCandidate || item.track.title.isNotBlank()) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(40.dp)) {
                        if (isLoadingPreview) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = UndertonePrimary,
                                trackColor = UndertoneHairline,
                                modifier = Modifier.size(22.dp),
                            )
                        } else {
                            if (isPlayingPreview) {
                                CircularProgressIndicator(
                                    progress = { previewProgress.coerceIn(0f, 1f) },
                                    strokeWidth = 2.dp,
                                    color = UndertonePrimary,
                                    trackColor = UndertoneHairline,
                                    modifier = Modifier.size(40.dp),
                                )
                            }
                            UndertoneCircleIconButton(
                                onClick = onTogglePreview,
                                icon = if (isPlayingPreview) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlayingPreview) "Pause preview" else "Play preview",
                                size = 36.dp,
                                containerColor = if (isPlayingPreview) UndertoneAccentMuted else UndertoneSurfaceHigh,
                                borderColor = if (isPlayingPreview) UndertonePrimary.copy(alpha = 0.5f) else UndertoneHairlineStrong,
                                tint = if (isPlayingPreview) UndertonePrimary else UndertoneTextPrimary,
                            )
                        }
                    }
                }

                Spacer(Modifier.width(8.dp))

                UndertoneCircleIconButton(
                    onClick = {
                        val url = preferredPlatform.buildOpenUrl(item.track.toTrackRef())
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }
                    },
                    icon = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = "Open in ${preferredPlatform.displayName}",
                    size = 36.dp,
                    containerColor = UndertoneSurfaceHigh,
                    borderColor = UndertoneHairline,
                    tint = UndertoneTextSecondary,
                )
            }

            // Soft 4dp rounded-full sage progress bar on live tracks
            if (songProgress != null) {
                Spacer(Modifier.height(12.dp))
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
                if (elapsedMs != null && durationMs != null) {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = formatDurationMmSs(elapsedMs),
                            style = UndertoneMonoStyle.copy(fontSize = 10.sp, color = UndertoneTextSecondary),
                        )
                        Text(
                            text = formatDurationMmSs(durationMs),
                            style = UndertoneMonoStyle.copy(fontSize = 10.sp, color = UndertoneTextTertiary),
                        )
                    }
                }
            }

            // Footer: compact rounded-full Resonate pill + subtle Report link
            if (showFooter) {
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(thickness = 1.dp, color = UndertoneHairline)
                Spacer(Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (onToggleVibe != null) {
                        val pillBg by animateColorAsState(
                            targetValue = if (resonatedByMe) UndertoneAccentMuted else UndertoneSurfaceHigh,
                            animationSpec = tween(durationMillis = 150),
                            label = "resonate_bg",
                        )
                        val pillBorder by animateColorAsState(
                            targetValue = if (resonatedByMe) UndertonePrimary.copy(alpha = 0.55f) else UndertoneHairline,
                            animationSpec = tween(durationMillis = 150),
                            label = "resonate_border",
                        )
                        val pillFg by animateColorAsState(
                            targetValue = if (resonatedByMe) UndertonePrimary else UndertoneTextSecondary,
                            animationSpec = tween(durationMillis = 150),
                            label = "resonate_fg",
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(UndertoneRadius.Pill))
                                .background(pillBg)
                                .border(1.dp, pillBorder, RoundedCornerShape(UndertoneRadius.Pill))
                                .clickable { onToggleVibe(RESONATE_REACTION_KEY) }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            ResonateGlyph(active = resonatedByMe, color = pillFg)
                            Text(
                                text = if (resonatedByMe) "Resonated" else "Resonate",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = pillFg,
                                    fontWeight = FontWeight.Medium,
                                ),
                            )
                            if (totalReactions > 0) {
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(10.dp)
                                        .background(if (resonatedByMe) UndertonePrimary.copy(alpha = 0.35f) else UndertoneHairlineStrong),
                                )
                                Text(
                                    text = totalReactions.toString(),
                                    style = UndertoneMonoStyle.copy(
                                        fontSize = 11.sp,
                                        color = if (resonatedByMe) UndertonePrimary else UndertoneTextPrimary,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                )
                            }
                        }
                    } else if (isOwnCard && totalReactions > 0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(UndertoneRadius.Pill))
                                .background(UndertoneAccentMuted)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            ResonateGlyph(active = true, color = UndertonePrimary)
                            Text(
                                text = if (totalReactions == 1) "1 resonance" else "$totalReactions resonances",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = UndertonePrimary,
                                    fontWeight = FontWeight.Medium,
                                ),
                            )
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }

                    if (showReport) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(UndertoneRadius.Pill))
                                .clickable { onReportWrongMatch?.invoke() }
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Flag,
                                contentDescription = null,
                                tint = UndertoneTextTertiary,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = "Report",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = UndertoneTextTertiary,
                                    fontSize = 11.sp,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FloatingPreviewMiniBar(
    providerLabel: String?,
    isLoading: Boolean,
    progress: Float,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
    trackTitle: String? = null,
    trackArtist: String? = null,
    coverUrl: String? = null,
    isPaused: Boolean = false,
    onPauseOrResume: (() -> Unit)? = null,
) {
    Surface(
        tonalElevation = 0.dp,
        shadowElevation = 10.dp,
        shape = RoundedCornerShape(UndertoneRadius.Card),
        color = UndertoneSurface,
        border = BorderStroke(1.dp, UndertoneHairlineStrong),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(UndertoneRadius.Sm))
                        .background(UndertoneSurfaceHigh)
                        .border(1.dp, UndertoneHairline, RoundedCornerShape(UndertoneRadius.Sm)),
                ) {
                    if (!coverUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = coverUrl,
                            contentDescription = trackTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(40.dp),
                        )
                    } else if (isLoading) {
                        CircularProgressIndicator(
                            strokeWidth = 1.75.dp,
                            color = UndertonePrimary,
                            trackColor = UndertoneHairline,
                            modifier = Modifier.size(16.dp),
                        )
                    } else {
                        LiveSignalBars(
                            color = if (isPaused) UndertoneWarning else UndertonePrimary,
                            isAnimating = !isPaused,
                            barCount = 3,
                            height = 14.dp,
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (!coverUrl.isNullOrBlank() && !isLoading) {
                            LiveSignalBars(
                                color = if (isPaused) UndertoneWarning else UndertonePrimary,
                                isAnimating = !isPaused,
                                barCount = 3,
                                barWidth = 1.5.dp,
                                barSpacing = 1.5.dp,
                                height = 10.dp,
                            )
                        }
                        Text(
                            text = trackTitle?.takeIf { it.isNotBlank() } ?: "30s Preview",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Medium,
                                color = UndertoneTextPrimary,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(1.dp))
                    val subtitle = buildString {
                        if (!trackArtist.isNullOrBlank()) append(trackArtist)
                        when {
                            isLoading -> if (isNotEmpty()) append(" \u00B7 LOADING") else append("LOADING")
                            !providerLabel.isNullOrBlank() -> {
                                val tag = providerLabel.uppercase()
                                if (isNotEmpty()) append(" \u00B7 $tag") else append(tag)
                            }
                        }
                    }
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = UndertoneMonoStyle.copy(
                                fontSize = 10.sp,
                                color = if (isLoading) UndertonePrimary else UndertoneTextSecondary,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (onPauseOrResume != null && !isLoading) {
                    UndertoneCircleIconButton(
                        onClick = onPauseOrResume,
                        icon = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = if (isPaused) "Resume preview" else "Pause preview",
                        size = 34.dp,
                        containerColor = if (isPaused) UndertoneWarningMuted else UndertoneAccentMuted,
                        borderColor = if (isPaused) UndertoneWarning.copy(alpha = 0.45f) else UndertonePrimary.copy(alpha = 0.45f),
                        tint = if (isPaused) UndertoneWarning else UndertonePrimary,
                    )
                }

                UndertoneCircleIconButton(
                    onClick = onStop,
                    icon = Icons.Rounded.Stop,
                    contentDescription = "Stop preview",
                    size = 34.dp,
                    containerColor = UndertoneSurfaceHigh,
                    borderColor = UndertoneHairline,
                    tint = UndertoneTextPrimary,
                )
            }

            Spacer(Modifier.height(8.dp))

            // 3dp rounded-full sage progress bar
            val clampedProgress = if (isLoading) 0f else progress.coerceIn(0f, 1f)
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp),
            ) {
                val radius = size.height / 2f
                drawRoundRect(
                    color = UndertoneSurfaceHigh,
                    size = size,
                    cornerRadius = CornerRadius(radius, radius),
                )
                if (clampedProgress > 0f) {
                    drawRoundRect(
                        color = if (isPaused) UndertoneWarning else UndertonePrimary,
                        size = Size((size.width * clampedProgress).coerceAtLeast(size.height), size.height),
                        cornerRadius = CornerRadius(radius, radius),
                    )
                }
            }
        }
    }
}

@Composable
fun QrCodeCanvas(
    content: String,
    modifier: Modifier = Modifier,
    label: String? = null,
) {
    val matrix = remember(content) {
        QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 33, 33)
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(UndertoneRadius.Card))
            .background(UndertoneSurface)
            .border(1.dp, UndertoneHairlineStrong, RoundedCornerShape(UndertoneRadius.Card))
            .padding(14.dp),
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(UndertoneRadius.Control))
                .background(UndertoneTextPrimary)
                .padding(12.dp),
        ) {
            Canvas(modifier = Modifier.size(176.dp)) {
                val cellW = size.width / matrix.width.toFloat()
                val cellH = size.height / matrix.height.toFloat()
                for (x in 0 until matrix.width) {
                    for (y in 0 until matrix.height) {
                        if (matrix.get(x, y)) {
                            drawRect(
                                color = UndertoneBg,
                                topLeft = Offset(x * cellW, y * cellH),
                                size = Size(cellW + 0.5f, cellH + 0.5f),
                            )
                        }
                    }
                }
            }
        }
        if (!label.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = label.uppercase(),
                style = UndertoneLabelStyle.copy(color = UndertoneTextSecondary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun RestrictedSettingsHelpCard(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(UndertoneRadius.Card))
            .background(UndertoneSurface)
            .border(1.dp, UndertoneWarning.copy(alpha = 0.4f), RoundedCornerShape(UndertoneRadius.Card))
            .padding(16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(UndertoneWarningMuted),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = UndertoneWarning,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = "ANDROID 13+ \u00B7 RESTRICTED SETTINGS",
                style = UndertoneLabelStyle.copy(
                    color = UndertoneWarning,
                    fontWeight = FontWeight.Medium,
                ),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Because this app was installed from an APK file, Android blocks notification access by default.",
            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextPrimary),
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "01",
                style = UndertoneMonoStyle.copy(color = UndertoneWarning, fontWeight = FontWeight.Medium),
            )
            Text(
                text = "Open App info, tap the three-dot menu, and choose \"Allow restricted settings\".",
                style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "02",
                style = UndertoneMonoStyle.copy(color = UndertoneWarning, fontWeight = FontWeight.Medium),
            )
            Text(
                text = "Return here and enable Undertone. Alternatively, install via Obtainium or IzzyOnDroid.",
                style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
            )
        }
    }
}

private fun formatDurationMmSs(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%02d:%02d".format(minutes, seconds)
}
