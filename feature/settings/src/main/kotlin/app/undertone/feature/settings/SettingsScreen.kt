package app.undertone.feature.settings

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.LockReset
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.undertone.core.detection.PermissionHelper
import app.undertone.core.domain.repository.AuthRepository
import app.undertone.core.domain.repository.SettingsRepository
import app.undertone.core.model.ScrobbleMode
import app.undertone.core.model.StreamingPlatform
import app.undertone.core.model.UserPrivacySettings
import app.undertone.core.ui.UndertoneBg
import app.undertone.core.ui.UndertoneError
import app.undertone.core.ui.UndertoneHeader
import app.undertone.core.ui.UndertoneLabelStyle
import app.undertone.core.ui.UndertoneModal
import app.undertone.core.ui.UndertoneMonoStyle
import app.undertone.core.ui.UndertoneOnPrimary
import app.undertone.core.ui.UndertonePrimary
import app.undertone.core.ui.UndertoneRadius
import app.undertone.core.ui.UndertoneSection
import app.undertone.core.ui.UndertoneSegmentedBar
import app.undertone.core.ui.UndertoneSettingRow
import app.undertone.core.ui.UndertoneSpacing
import app.undertone.core.ui.UndertoneSurfaceHigh
import app.undertone.core.ui.UndertoneTextPrimary
import app.undertone.core.ui.UndertoneTextSecondary
import app.undertone.core.ui.UndertoneTextTertiary
import app.undertone.core.ui.UndertoneWarning
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    settingsRepository: SettingsRepository,
    authRepository: AuthRepository,
    onOpenDetectionLab: () -> Unit,
    onOpenAuth: () -> Unit = {},
) {
    val context = LocalContext.current
    val windowInfo = LocalWindowInfo.current
    val scope = rememberCoroutineScope()
    val privacy by settingsRepository.privacySettings.collectAsState(initial = UserPrivacySettings())
    val packageOverrides by settingsRepository.packageOverrides.collectAsState(initial = emptyMap())
    val currentUser by authRepository.currentUser.collectAsState(initial = null)
    val demoMode by settingsRepository.demoModeEnabled.collectAsState(initial = false)

    var hasNotificationAccess by remember {
        mutableStateOf(PermissionHelper.hasNotificationListenerAccess(context))
    }
    LaunchedEffect(windowInfo.isWindowFocused) {
        if (windowInfo.isWindowFocused) {
            hasNotificationAccess = PermissionHelper.hasNotificationListenerAccess(context)
        }
    }

    var nowEpochMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(privacy.ghostUntilEpochMs) {
        nowEpochMs = System.currentTimeMillis()
        val until = privacy.ghostUntilEpochMs ?: return@LaunchedEffect
        val remain = until - nowEpochMs
        if (remain > 0L) {
            delay(remain.coerceAtMost(30_000L))
            nowEpochMs = System.currentTimeMillis()
        }
    }

    var loadedUserId by remember { mutableStateOf<String?>(null) }
    var newUsername by remember { mutableStateOf("") }
    var newDisplayName by remember { mutableStateOf("") }
    var profileFeedback by remember { mutableStateOf<String?>(null) }
    var profileFeedbackIsError by remember { mutableStateOf(false) }
    var isSavingProfile by remember { mutableStateOf(false) }
    var isCheckingUsername by remember { mutableStateOf(false) }
    var usernameAvailable by remember { mutableStateOf<Boolean?>(null) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var feedbackIsError by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showChangePassword by remember { mutableStateOf(false) }
    var newPassword by remember { mutableStateOf("") }
    var confirmNewPassword by remember { mutableStateOf("") }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var isUpdatingPassword by remember { mutableStateOf(false) }

    LaunchedEffect(currentUser?.id, currentUser?.username, currentUser?.displayName) {
        val u = currentUser
        if (u == null) {
            loadedUserId = null
            newUsername = ""
            newDisplayName = ""
            usernameAvailable = null
        } else if (loadedUserId != u.id) {
            loadedUserId = u.id
            newUsername = u.username
            newDisplayName = u.displayName.orEmpty()
            usernameAvailable = null
        }
    }

    val usernameRegex = remember { Regex("^[a-z0-9_.]{3,24}$") }
    val trimmedUser = newUsername.trim().lowercase()
    val trimmedName = newDisplayName.trim()
    val isUsernameFormatValid = usernameRegex.matches(trimmedUser)
    val isProfileDirty = currentUser != null &&
        (trimmedUser != currentUser!!.username.lowercase() || trimmedName != currentUser!!.displayName.orEmpty())

    LaunchedEffect(trimmedUser, currentUser?.id) {
        val u = currentUser
        if (u == null || trimmedUser == u.username.lowercase() || !isUsernameFormatValid) {
            usernameAvailable = null
            isCheckingUsername = false
            return@LaunchedEffect
        }
        isCheckingUsername = true
        delay(300L)
        authRepository.checkUsernameAvailable(trimmedUser)
            .onSuccess { usernameAvailable = it }
            .onFailure { usernameAvailable = null }
        isCheckingUsername = false
    }

    val ghostUntil = privacy.ghostUntilEpochMs
    val ghostActive = ghostUntil != null && ghostUntil > nowEpochMs
    val selectedGhostKey = when {
        ghostUntil == null || ghostUntil <= nowEpochMs -> "off"
        ghostUntil - nowEpochMs > 2 * 3_600_000L -> "8h"
        else -> "1h"
    }

    val headerSubtitle = when {
        !authRepository.isBackendConfigured -> "Local mode"
        currentUser != null -> "@${currentUser!!.username}"
        else -> "Demo mode active"
    }

    Scaffold(
        containerColor = UndertoneBg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            UndertoneHeader(
                title = "Settings",
                subtitle = headerSubtitle,
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = UndertoneSpacing.ScreenHorizontal,
                end = UndertoneSpacing.ScreenHorizontal,
                top = 8.dp,
                bottom = 104.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(UndertoneSpacing.SectionGap),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            // 1. PROFILE
            item {
                val statusLabel = when {
                    !authRepository.isBackendConfigured -> "LOCAL"
                    currentUser != null -> "SIGNED IN"
                    else -> "DEMO"
                }
                UndertoneSection(
                    title = "Profile",
                    trailingLabel = statusLabel,
                ) {
                    if (!authRepository.isBackendConfigured) {
                        UndertoneSettingRow(
                            title = "Server not configured",
                            subtitle = "Running locally on this device.",
                        )
                    } else if (currentUser == null) {
                        // Show demo toggle ONLY when signed out.
                        UndertoneSettingRow(
                            title = "Demo mode active",
                            subtitle = "Explore the interface with sample data",
                            showDivider = false,
                            trailing = {
                                UndertoneSwitch(
                                    checked = demoMode,
                                    onCheckedChange = { scope.launch { settingsRepository.setDemoModeEnabled(it) } },
                                )
                            },
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = UndertoneSpacing.CardPadding, vertical = 14.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Unda account",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        color = UndertoneTextPrimary,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                )
                                Text(
                                    text = "Sync your circle and listening archive",
                                    style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(UndertonePrimary)
                                    .clickable(onClick = onOpenAuth)
                                    .padding(horizontal = 16.dp, vertical = 9.dp),
                            ) {
                                Text(
                                    text = "Sign in",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFamily = FontFamily.SansSerif,
                                        color = UndertoneOnPrimary,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                )
                            }
                        }
                    } else {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(UndertoneSpacing.CardPadding),
                        ) {
                            SettingsField(
                                label = "Display name",
                                value = newDisplayName,
                                onValueChange = {
                                    newDisplayName = it
                                    profileFeedback = null
                                },
                                placeholder = "How you appear in your circle",
                            )

                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                SettingsField(
                                    label = "Username",
                                    value = newUsername,
                                    onValueChange = {
                                        newUsername = it
                                        profileFeedback = null
                                    },
                                    placeholder = "your.handle",
                                    prefix = "@",
                                    isError = (trimmedUser != currentUser!!.username.lowercase() && !isUsernameFormatValid) ||
                                        usernameAvailable == false,
                                )

                                val usernameStatusText: String? = when {
                                    trimmedUser == currentUser!!.username.lowercase() -> null
                                    !isUsernameFormatValid -> "MIN. 3 CHARS · A-Z, 0-9, . _"
                                    isCheckingUsername -> "CHECKING..."
                                    usernameAvailable == true -> "@$trimmedUser AVAILABLE"
                                    usernameAvailable == false -> "@$trimmedUser UNAVAILABLE"
                                    else -> null
                                }
                                val usernameStatusColor = when {
                                    !isUsernameFormatValid -> UndertoneWarning
                                    isCheckingUsername -> UndertoneTextSecondary
                                    usernameAvailable == true -> UndertonePrimary
                                    usernameAvailable == false -> UndertoneError
                                    else -> UndertoneTextSecondary
                                }
                                if (usernameStatusText != null) {
                                    Text(
                                        text = usernameStatusText,
                                        style = UndertoneMonoStyle.copy(
                                            fontSize = 10.sp,
                                            color = usernameStatusColor,
                                        ),
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    profileFeedback?.let { msg ->
                                        Text(
                                            text = msg,
                                            style = UndertoneMonoStyle.copy(
                                                fontSize = 10.sp,
                                                color = if (profileFeedbackIsError) UndertoneError else UndertonePrimary,
                                            ),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Spacer(Modifier.width(10.dp))
                                val canSave = isProfileDirty &&
                                    isUsernameFormatValid &&
                                    usernameAvailable != false &&
                                    !isCheckingUsername &&
                                    !isSavingProfile
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (canSave) UndertonePrimary else UndertoneSurfaceHigh)
                                        .clickable(enabled = canSave) {
                                            scope.launch {
                                                isSavingProfile = true
                                                authRepository.completeProfile(
                                                    trimmedUser,
                                                    trimmedName.takeIf { it.isNotEmpty() },
                                                )
                                                    .onSuccess { updated ->
                                                        newUsername = updated.username
                                                        newDisplayName = updated.displayName.orEmpty()
                                                        usernameAvailable = null
                                                        profileFeedbackIsError = false
                                                        profileFeedback = "Saved · @${updated.username}"
                                                    }
                                                    .onFailure { err ->
                                                        profileFeedbackIsError = true
                                                        profileFeedback = err.message ?: "Save failed"
                                                    }
                                                isSavingProfile = false
                                            }
                                        }
                                        .padding(horizontal = 18.dp, vertical = 9.dp),
                                ) {
                                    Text(
                                        text = if (isSavingProfile) "Saving..." else "Save",
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontFamily = FontFamily.SansSerif,
                                            color = if (canSave) UndertoneOnPrimary else UndertoneTextTertiary,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. PRESENCE & PRIVACY
            item {
                UndertoneSection(title = "Presence & privacy") {
                    UndertoneSettingRow(
                        title = "Live sharing",
                        subtitle = "Visible only to friends in your circle",
                        showDivider = false,
                        trailing = {
                            UndertoneSwitch(
                                checked = privacy.sharingEnabled,
                                onCheckedChange = { scope.launch { settingsRepository.setSharingEnabled(it) } },
                            )
                        },
                    )
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = UndertoneSpacing.CardPadding, vertical = 14.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "Incognito",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = UndertoneTextPrimary,
                                    fontWeight = FontWeight.Medium,
                                ),
                            )
                            Text(
                                text = if (ghostUntil != null && ghostActive) {
                                    val hhmm = SimpleDateFormat("HH:mm", Locale.US)
                                        .format(Date(ghostUntil))
                                    "UNTIL $hhmm"
                                } else {
                                    "OFF"
                                },
                                style = UndertoneMonoStyle.copy(
                                    fontSize = 10.sp,
                                    color = if (ghostActive) UndertoneWarning else UndertoneTextTertiary,
                                    fontWeight = FontWeight.Medium,
                                ),
                            )
                        }
                        UndertoneSegmentedBar(
                            options = listOf(
                                "off" to "Off",
                                "1h" to "1h",
                                "8h" to "8h",
                            ),
                            selected = selectedGhostKey,
                            onSelect = { choice ->
                                val now = System.currentTimeMillis()
                                val target = when (choice) {
                                    "1h" -> now + 3_600_000L
                                    "8h" -> now + 8 * 3_600_000L
                                    else -> null
                                }
                                scope.launch {
                                    settingsRepository.setGhostUntil(target)
                                    nowEpochMs = System.currentTimeMillis()
                                }
                            },
                        )
                    }
                }
            }

            // 3. AUDIO CAPTURE
            item {
                UndertoneSection(title = "Audio capture") {
                    UndertoneSettingRow(
                        title = "Media session access",
                        subtitle = if (hasNotificationAccess) {
                            "Media sessions are detected automatically"
                        } else {
                            "Required to detect playing music"
                        },
                        icon = if (hasNotificationAccess) {
                            Icons.Rounded.NotificationsActive
                        } else {
                            Icons.Rounded.NotificationsOff
                        },
                        iconTint = if (hasNotificationAccess) UndertonePrimary else UndertoneWarning,
                        valueText = if (hasNotificationAccess) "ACTIVE" else "OFF",
                        showChevron = true,
                        showDivider = false,
                        onClick = { PermissionHelper.openNotificationListenerSettings(context) },
                    )

                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = UndertoneSpacing.CardPadding, vertical = 14.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Save threshold",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = UndertoneTextPrimary,
                                    fontWeight = FontWeight.Medium,
                                ),
                            )
                            Text(
                                text = "Last.fm (50%, min 30s) or fixed 30s",
                                style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                            )
                        }
                        UndertoneSegmentedBar(
                            options = listOf(
                                ScrobbleMode.STANDARD_LASTFM to "Last.fm",
                                ScrobbleMode.RELAXED_30S to "30s",
                            ),
                            selected = privacy.scrobbleMode,
                            onSelect = { mode ->
                                scope.launch { settingsRepository.setScrobbleMode(mode) }
                            },
                        )
                    }

                    UndertoneSettingRow(
                        title = "Include YouTube video",
                        subtitle = "Excluded by default (includes ReVanced video)",
                        showDivider = false,
                        trailing = {
                            UndertoneSwitch(
                                checked = privacy.youtubeOptIn,
                                onCheckedChange = { scope.launch { settingsRepository.setYoutubeOptIn(it) } },
                            )
                        },
                    )

                    if (packageOverrides.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp),
                        ) {
                            Text(
                                text = "MANUAL APP RULES",
                                style = UndertoneLabelStyle.copy(
                                    fontSize = 9.sp,
                                    color = UndertoneTextTertiary,
                                ),
                                modifier = Modifier.padding(horizontal = UndertoneSpacing.CardPadding),
                            )
                            Spacer(Modifier.height(4.dp))
                            packageOverrides.entries.forEach { (pkg, allowed) ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(
                                            start = UndertoneSpacing.CardPadding,
                                            end = 6.dp,
                                            top = 6.dp,
                                            bottom = 6.dp,
                                        ),
                                ) {
                                    Text(
                                        text = pkg,
                                        style = UndertoneMonoStyle.copy(
                                            fontSize = 11.sp,
                                            color = UndertoneTextPrimary,
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    UndertoneSwitch(
                                        checked = allowed,
                                        onCheckedChange = { checked ->
                                            scope.launch { settingsRepository.setPackageOverride(pkg, pkg, checked) }
                                        },
                                    )
                                    IconButton(
                                        onClick = { scope.launch { settingsRepository.removePackageOverride(pkg) } },
                                        modifier = Modifier.size(34.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Remove rule",
                                            tint = UndertoneTextSecondary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    UndertoneSettingRow(
                        title = "Audio diagnostics",
                        subtitle = "Live inspector for detected audio sources",
                        onClick = onOpenDetectionLab,
                        showChevron = true,
                    )
                }
            }

            // 4. PREFERRED SERVICE
            item {
                UndertoneSection(
                    title = "Preferred service",
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 14.dp),
                ) {
                    Text(
                        text = "Used when opening tracks externally",
                        style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    UndertoneSegmentedBar(
                        options = listOf(
                            StreamingPlatform.SPOTIFY to "Spotify",
                            StreamingPlatform.YOUTUBE_MUSIC to "YT Music",
                            StreamingPlatform.APPLE_MUSIC to "Apple",
                            StreamingPlatform.DEEZER to "Deezer",
                        ),
                        selected = privacy.preferredPlatform,
                        onSelect = { platform ->
                            scope.launch { settingsRepository.setPreferredPlatform(platform.id) }
                        },
                    )
                }
            }

            // 5. ACCOUNT & DATA
            item {
                UndertoneSection(title = "Account & data") {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = UndertoneSpacing.CardPadding, vertical = 14.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "Archive retention",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = UndertoneTextPrimary,
                                    fontWeight = FontWeight.Medium,
                                ),
                            )
                            Text(
                                text = "${privacy.historyDays} DAYS",
                                style = UndertoneMonoStyle.copy(
                                    fontSize = 10.sp,
                                    color = UndertoneTextSecondary,
                                ),
                            )
                        }
                        UndertoneSegmentedBar(
                            options = listOf(
                                14 to "14d",
                                30 to "30d",
                                90 to "90d",
                            ),
                            selected = privacy.historyDays,
                            onSelect = { days ->
                                scope.launch { settingsRepository.setHistoryDays(days) }
                            },
                        )
                    }

                    UndertoneSettingRow(
                        title = "Export my data (JSON)",
                        subtitle = "Download a copy of your profile and archive",
                        icon = Icons.Rounded.Download,
                        showChevron = true,
                        showDivider = false,
                        onClick = {
                            scope.launch {
                                authRepository.exportMyData()
                                    .onSuccess { json ->
                                        feedbackIsError = false
                                        feedback = null
                                        val share = Intent(Intent.ACTION_SEND).apply {
                                            type = "application/json"
                                            putExtra(Intent.EXTRA_TEXT, json)
                                        }
                                        context.startActivity(Intent.createChooser(share, "Export your data"))
                                    }
                                    .onFailure { err ->
                                        feedbackIsError = true
                                        feedback = err.message ?: "Export failed."
                                    }
                            }
                        },
                    )

                    if (currentUser != null) {
                        UndertoneSettingRow(
                            title = "Change password",
                            subtitle = "Update your account password",
                            icon = Icons.Rounded.LockReset,
                            showChevron = true,
                            showDivider = false,
                            onClick = {
                                newPassword = ""
                                confirmNewPassword = ""
                                passwordError = null
                                showChangePassword = true
                            },
                        )
                        UndertoneSettingRow(
                            title = "Sign out",
                            icon = Icons.AutoMirrored.Rounded.Logout,
                            showChevron = true,
                            showDivider = false,
                            onClick = { confirmSignOut = true },
                        )
                        UndertoneSettingRow(
                            title = "Delete account",
                            subtitle = "Permanently delete all of your data",
                            icon = Icons.Rounded.DeleteOutline,
                            iconTint = UndertoneError,
                            titleColor = UndertoneError,
                            onClick = { confirmDelete = true },
                        )
                    }
                }
            }

            feedback?.let { msg ->
                item {
                    Text(
                        text = msg,
                        style = UndertoneMonoStyle.copy(
                            color = if (feedbackIsError) UndertoneError else UndertonePrimary,
                        ),
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
        }
    }

    if (showChangePassword) {
        UndertoneModal(
            onDismissRequest = { if (!isUpdatingPassword) showChangePassword = false },
            eyebrow = "SECURITY",
            title = "Change password",
            confirmLabel = if (isUpdatingPassword) "Saving..." else "Save password",
            dismissLabel = "Cancel",
            confirmEnabled = !isUpdatingPassword && newPassword.length >= 6 && newPassword == confirmNewPassword,
            onConfirm = {
                scope.launch {
                    isUpdatingPassword = true
                    passwordError = null
                    authRepository.updatePassword(newPassword)
                        .onSuccess {
                            showChangePassword = false
                            newPassword = ""
                            confirmNewPassword = ""
                            feedbackIsError = false
                            feedback = "Password updated."
                        }
                        .onFailure { err ->
                            passwordError = err.message ?: "Could not update password."
                        }
                    isUpdatingPassword = false
                }
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SettingsField(
                    label = "New password",
                    value = newPassword,
                    onValueChange = { newPassword = it; passwordError = null },
                    placeholder = "Min. 6 characters",
                    isPassword = true,
                )
                SettingsField(
                    label = "Confirm password",
                    value = confirmNewPassword,
                    onValueChange = { confirmNewPassword = it; passwordError = null },
                    placeholder = "Repeat new password",
                    isPassword = true,
                    isError = confirmNewPassword.isNotEmpty() && newPassword != confirmNewPassword,
                )
                if (confirmNewPassword.isNotEmpty() && newPassword != confirmNewPassword) {
                    Text(
                        text = "Passwords do not match.",
                        style = UndertoneMonoStyle.copy(fontSize = 10.sp, color = UndertoneError),
                    )
                }
                passwordError?.let { err ->
                    Text(
                        text = err,
                        style = UndertoneMonoStyle.copy(fontSize = 10.sp, color = UndertoneError),
                    )
                }
            }
        }
    }

    if (confirmSignOut) {
        UndertoneModal(
            onDismissRequest = { confirmSignOut = false },
            eyebrow = "SESSION",
            title = "Sign out?",
            confirmLabel = "Sign out",
            dismissLabel = "Cancel",
            onConfirm = {
                confirmSignOut = false
                scope.launch {
                    authRepository.signOut()
                        .onSuccess {
                            feedbackIsError = false
                            feedback = "Signed out."
                        }
                        .onFailure { err ->
                            feedbackIsError = true
                            feedback = err.message ?: "Sign out failed."
                        }
                }
            },
        ) {
            Text(
                text = "You can sign back in anytime with your account.",
                style = MaterialTheme.typography.bodyMedium.copy(color = UndertoneTextSecondary),
            )
        }
    }

    if (confirmDelete) {
        UndertoneModal(
            onDismissRequest = { confirmDelete = false },
            eyebrow = "DANGER ZONE",
            title = "Delete account permanently?",
            confirmLabel = "Delete account",
            dismissLabel = "Cancel",
            isDestructive = true,
            onConfirm = {
                confirmDelete = false
                scope.launch {
                    authRepository.deleteAccount()
                        .onSuccess {
                            feedbackIsError = false
                            feedback = "Account deleted permanently."
                        }
                        .onFailure { err ->
                            feedbackIsError = true
                            feedback = err.message ?: "Could not delete account."
                        }
                }
            },
        ) {
            Text(
                text = "This action cannot be undone and will delete your profile, circle, and listening archive.",
                style = MaterialTheme.typography.bodyMedium.copy(color = UndertoneTextSecondary),
            )
        }
    }
}

@Composable
private fun SettingsField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    prefix: String? = null,
    isError: Boolean = false,
    isPassword: Boolean = false,
) {
    var isFocused by remember { mutableStateOf(false) }
    val fieldBg by animateColorAsState(
        targetValue = when {
            isError -> UndertoneError.copy(alpha = 0.12f)
            isFocused -> UndertoneSurfaceHigh
            else -> UndertoneBg
        },
        animationSpec = tween(durationMillis = 150),
        label = "settings_field_bg",
    )

    Column(
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text = label.uppercase(),
            style = UndertoneLabelStyle.copy(
                fontSize = 9.sp,
                color = if (isError) UndertoneError else UndertoneTextTertiary,
            ),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(UndertoneRadius.Control))
                .background(fieldBg)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            if (!prefix.isNullOrEmpty()) {
                Text(
                    text = prefix,
                    style = UndertoneMonoStyle.copy(
                        fontSize = 13.sp,
                        color = UndertoneTextTertiary,
                    ),
                )
                Spacer(Modifier.width(2.dp))
            }
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium.copy(color = UndertoneTextTertiary),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = if (!prefix.isNullOrEmpty()) {
                        UndertoneMonoStyle.copy(fontSize = 13.sp, color = UndertoneTextPrimary)
                    } else {
                        MaterialTheme.typography.bodyMedium.copy(color = UndertoneTextPrimary)
                    },
                    cursorBrush = SolidColor(UndertonePrimary),
                    visualTransformation = if (isPassword) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { isFocused = it.isFocused },
                )
            }
        }
    }
}

@Composable
private fun UndertoneSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedThumbColor = UndertoneOnPrimary,
            checkedTrackColor = UndertonePrimary,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = UndertoneTextSecondary,
            uncheckedTrackColor = UndertoneSurfaceHigh,
            uncheckedBorderColor = Color.Transparent,
        ),
    )
}
