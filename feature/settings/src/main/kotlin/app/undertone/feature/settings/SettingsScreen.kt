package app.undertone.feature.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Feedback
import androidx.compose.material.icons.rounded.LockReset
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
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
import app.undertone.core.domain.repository.SocialRepository
import app.undertone.core.model.AdminDashboardData
import app.undertone.core.model.AppUpdateInfo
import app.undertone.core.model.ScrobbleMode
import app.undertone.core.model.StreamingPlatform
import app.undertone.core.model.UserFeedbackItem
import app.undertone.core.model.UserPrivacySettings
import app.undertone.core.ui.OndaPillChip
import app.undertone.core.ui.OndaTextInput
import app.undertone.core.ui.UndertoneAccentMuted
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
import app.undertone.core.ui.formatRelativeTimeCompact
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
    socialRepository: SocialRepository? = null,
    currentVersionName: String = "",
    onRequestNotificationPermission: (() -> Unit)? = null,
    onBackgroundSyncToggled: ((Boolean) -> Unit)? = null,
) {
    val context = LocalContext.current
    val windowInfo = LocalWindowInfo.current
    val scope = rememberCoroutineScope()
    val privacy by settingsRepository.privacySettings.collectAsState(initial = UserPrivacySettings())
    val packageOverrides by settingsRepository.packageOverrides.collectAsState(initial = emptyMap())
    val currentUser by authRepository.currentUser.collectAsState(initial = null)

    var hasNotificationAccess by remember {
        mutableStateOf(PermissionHelper.hasNotificationListenerAccess(context))
    }
    var isIgnoringBattery by remember {
        mutableStateOf(PermissionHelper.isIgnoringBatteryOptimizations(context))
    }
    var hasPostNotifPermission by remember {
        mutableStateOf(PermissionHelper.hasPostNotificationsPermission(context))
    }
    LaunchedEffect(windowInfo.isWindowFocused) {
        if (windowInfo.isWindowFocused) {
            hasNotificationAccess = PermissionHelper.hasNotificationListenerAccess(context)
            isIgnoringBattery = PermissionHelper.isIgnoringBatteryOptimizations(context)
            hasPostNotifPermission = PermissionHelper.hasPostNotificationsPermission(context)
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

    var showFeedbackModal by remember { mutableStateOf(false) }
    var myFeedbackExpanded by remember { mutableStateOf(false) }
    var myFeedbackItems by remember { mutableStateOf<List<UserFeedbackItem>>(emptyList()) }
    var isLoadingMyFeedback by remember { mutableStateOf(false) }
    var updateInfo by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var isCheckingUpdates by remember { mutableStateOf(false) }
    var updateError by remember { mutableStateOf<String?>(null) }
    var releaseNotesExpanded by remember { mutableStateOf(false) }
    var isAdmin by remember { mutableStateOf(false) }
    var showAdminDashboard by remember { mutableStateOf(false) }

    LaunchedEffect(currentUser?.id, socialRepository) {
        isAdmin = if (currentUser != null && socialRepository != null) {
            socialRepository.checkIsAdmin().getOrDefault(false)
        } else {
            false
        }
    }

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
        currentUser != null -> "@${currentUser!!.username}"
        else -> "On this device"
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
                    currentUser != null -> "SIGNED IN"
                    else -> "LOCAL"
                }
                UndertoneSection(
                    title = if (currentUser != null) "Profile" else "Account",
                    trailingLabel = statusLabel,
                ) {
                    if (!authRepository.isBackendConfigured) {
                        UndertoneSettingRow(
                            title = "On this device",
                            subtitle = "Your listening archive is saved privately on this device.",
                        )
                    } else if (currentUser == null) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(UndertoneSpacing.CardPadding),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Sign in to Unda",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        color = UndertoneTextPrimary,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                )
                                Text(
                                    text = "Your listening archive is saved privately on this device. Sign in to add friends, share live tracks, and sync across devices.",
                                    style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                                )
                            }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CircleShape)
                                    .background(UndertonePrimary)
                                    .clickable(onClick = onOpenAuth)
                                    .padding(horizontal = 16.dp, vertical = 11.dp),
                            ) {
                                Text(
                                    text = "Sign in or create account",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFamily = FontFamily.SansSerif,
                                        color = UndertoneOnPrimary,
                                        fontWeight = FontWeight.SemiBold,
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

            // 2. PRESENCE & PRIVACY (signed-in online controls only)
            if (currentUser != null) item {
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

            // 4b. BACKGROUND & NOTIFICATIONS
            item(key = "background_notifications_section") {
                UndertoneSection(
                    title = "Background & notifications",
                    trailingLabel = if (privacy.backgroundSyncEnabled) "ACTIVE" else "PAUSED",
                ) {
                    UndertoneSettingRow(
                        title = "Run in background",
                        subtitle = "Keep tracking song changes when the app is closed",
                        icon = Icons.Rounded.Sync,
                        iconTint = if (privacy.backgroundSyncEnabled) UndertonePrimary else UndertoneTextSecondary,
                        trailing = {
                            UndertoneSwitch(
                                checked = privacy.backgroundSyncEnabled,
                                onCheckedChange = { enabled ->
                                    scope.launch {
                                        settingsRepository.setBackgroundSyncEnabled(enabled)
                                        onBackgroundSyncToggled?.invoke(enabled)
                                    }
                                },
                            )
                        },
                    )
                    UndertoneSettingRow(
                        title = "Battery optimization",
                        subtitle = if (isIgnoringBattery) {
                            "Unrestricted for reliable background updates"
                        } else {
                            "Allow unrestricted battery so updates stay live"
                        },
                        icon = Icons.Rounded.BatteryChargingFull,
                        iconTint = if (isIgnoringBattery) UndertonePrimary else UndertoneWarning,
                        onClick = { PermissionHelper.requestIgnoreBatteryOptimizations(context) },
                        showChevron = true,
                        trailing = {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (isIgnoringBattery) UndertoneAccentMuted else UndertoneSurfaceHigh)
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            ) {
                                Text(
                                    text = if (isIgnoringBattery) "UNRESTRICTED" else "OPTIMIZED",
                                    style = UndertoneLabelStyle.copy(
                                        fontSize = 8.sp,
                                        color = if (isIgnoringBattery) UndertonePrimary else UndertoneWarning,
                                    ),
                                )
                            }
                        },
                    )
                    UndertoneSettingRow(
                        title = "Push notifications",
                        subtitle = if (privacy.pushNotificationsEnabled && hasPostNotifPermission) {
                            "Alerts for friend requests and new messages"
                        } else if (!hasPostNotifPermission) {
                            "Grant notification permission to receive alerts"
                        } else {
                            "Muted for friend requests and messages"
                        },
                        icon = if (privacy.pushNotificationsEnabled && hasPostNotifPermission) {
                            Icons.Rounded.NotificationsActive
                        } else {
                            Icons.Rounded.NotificationsOff
                        },
                        iconTint = if (privacy.pushNotificationsEnabled && hasPostNotifPermission) {
                            UndertonePrimary
                        } else {
                            UndertoneTextSecondary
                        },
                        showDivider = false,
                        trailing = {
                            UndertoneSwitch(
                                checked = privacy.pushNotificationsEnabled && hasPostNotifPermission,
                                onCheckedChange = { enabled ->
                                    if (enabled && !hasPostNotifPermission && onRequestNotificationPermission != null) {
                                        onRequestNotificationPermission()
                                    }
                                    scope.launch {
                                        settingsRepository.setPushNotificationsEnabled(enabled)
                                    }
                                },
                            )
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

            // 6. FEEDBACK & APP UPDATES
            if (socialRepository != null) {
                item(key = "feedback_section") {
                    UndertoneSection(
                        title = "Feedback",
                        trailingLabel = if (myFeedbackItems.isNotEmpty()) "${myFeedbackItems.size} sent" else null,
                    ) {
                        UndertoneSettingRow(
                            title = "Send feedback",
                            subtitle = "Ideas, bugs, design notes, or music match reports",
                            icon = Icons.Rounded.Feedback,
                            iconTint = UndertonePrimary,
                            showChevron = true,
                            onClick = { showFeedbackModal = true },
                        )
                        if (currentUser != null) {
                            UndertoneSettingRow(
                                title = "My sent feedback",
                                subtitle = if (myFeedbackExpanded) "Tap to collapse" else "Track status of your submissions",
                                icon = if (myFeedbackExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                onClick = {
                                    myFeedbackExpanded = !myFeedbackExpanded
                                    if (myFeedbackExpanded) {
                                        scope.launch {
                                            isLoadingMyFeedback = true
                                            socialRepository.listMyFeedback()
                                                .onSuccess { myFeedbackItems = it }
                                            isLoadingMyFeedback = false
                                        }
                                    }
                                },
                            )
                            if (myFeedbackExpanded) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                                ) {
                                    when {
                                        isLoadingMyFeedback -> Text(
                                            text = "Loading...",
                                            style = UndertoneMonoStyle.copy(color = UndertoneTextSecondary),
                                        )
                                        myFeedbackItems.isEmpty() -> Text(
                                            text = "No feedback submitted yet.",
                                            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                                        )
                                        else -> myFeedbackItems.forEach { entry ->
                                            Column(
                                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(UndertoneRadius.Control))
                                                    .background(UndertoneBg)
                                                    .padding(10.dp),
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
                                                        Box(
                                                            modifier = Modifier
                                                                .clip(CircleShape)
                                                                .background(UndertoneAccentMuted)
                                                                .padding(horizontal = 7.dp, vertical = 2.dp),
                                                        ) {
                                                            Text(
                                                                text = entry.status.uppercase(),
                                                                style = UndertoneLabelStyle.copy(
                                                                    fontSize = 8.sp,
                                                                    color = UndertonePrimary,
                                                                ),
                                                            )
                                                        }
                                                        Text(
                                                            text = entry.category.uppercase(),
                                                            style = UndertoneLabelStyle.copy(
                                                                fontSize = 9.sp,
                                                                color = UndertoneTextSecondary,
                                                            ),
                                                        )
                                                        entry.rating?.let { r ->
                                                            Text(
                                                                text = "$r/5",
                                                                style = UndertoneMonoStyle.copy(
                                                                    fontSize = 10.sp,
                                                                    color = UndertoneWarning,
                                                                ),
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        text = formatRelativeTimeCompact(entry.createdAtEpochMs),
                                                        style = UndertoneMonoStyle.copy(
                                                            fontSize = 9.sp,
                                                            color = UndertoneTextTertiary,
                                                        ),
                                                    )
                                                }
                                                Text(
                                                    text = entry.message,
                                                    style = MaterialTheme.typography.bodySmall.copy(
                                                        color = UndertoneTextPrimary,
                                                    ),
                                                    maxLines = 3,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                if (!entry.githubIssueUrl.isNullOrBlank()) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                        modifier = Modifier.clickable {
                                                            runCatching {
                                                                context.startActivity(
                                                                    Intent(Intent.ACTION_VIEW, Uri.parse(entry.githubIssueUrl)),
                                                                )
                                                            }
                                                        },
                                                    ) {
                                                        Text(
                                                            text = "View issue",
                                                            style = UndertoneMonoStyle.copy(
                                                                fontSize = 10.sp,
                                                                color = UndertonePrimary,
                                                            ),
                                                        )
                                                        Icon(
                                                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                                            contentDescription = null,
                                                            tint = UndertonePrimary,
                                                            modifier = Modifier.size(11.dp),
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

                item(key = "app_updates_section") {
                    val info = updateInfo
                    val statusLabel = when {
                        isCheckingUpdates -> "CHECKING"
                        info == null -> if (currentVersionName.isNotBlank()) "v$currentVersionName" else null
                        info.hasUpdate -> "UPDATE AVAILABLE"
                        else -> "UP TO DATE"
                    }
                    UndertoneSection(
                        title = "App updates",
                        trailingLabel = statusLabel,
                        contentPadding = PaddingValues(14.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SystemUpdate,
                                    contentDescription = null,
                                    tint = if (info?.hasUpdate == true) UndertonePrimary else UndertoneTextSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (currentVersionName.isNotBlank()) "Unda v$currentVersionName" else "Unda",
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            color = UndertoneTextPrimary,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                    )
                                    val sub = when {
                                        info == null -> "Check GitHub Releases for newer builds"
                                        info.hasUpdate && !info.latestVersion.isNullOrBlank() -> "Latest: v${info.latestVersion!!.removePrefix("v")}"
                                        else -> "You're running the latest release"
                                    }
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                                    )
                                }
                                if (info != null) {
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (info.hasUpdate) UndertoneAccentMuted else UndertoneSurfaceHigh)
                                            .padding(horizontal = 9.dp, vertical = 4.dp),
                                    ) {
                                        Text(
                                            text = if (info.hasUpdate) "UPDATE" else "CURRENT",
                                            style = UndertoneLabelStyle.copy(
                                                fontSize = 9.sp,
                                                color = if (info.hasUpdate) UndertonePrimary else UndertoneTextSecondary,
                                            ),
                                        )
                                    }
                                }
                            }

                            updateError?.let { err ->
                                Text(
                                    text = err,
                                    style = UndertoneMonoStyle.copy(fontSize = 10.sp, color = UndertoneError),
                                )
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(CircleShape)
                                        .background(UndertoneSurfaceHigh)
                                        .clickable(enabled = !isCheckingUpdates) {
                                            scope.launch {
                                                isCheckingUpdates = true
                                                updateError = null
                                                socialRepository.checkForAppUpdates(currentVersionName)
                                                    .onSuccess {
                                                        updateInfo = it
                                                        if (it.hasUpdate) releaseNotesExpanded = true
                                                    }
                                                    .onFailure {
                                                        updateError = it.message ?: "Could not check for updates."
                                                    }
                                                isCheckingUpdates = false
                                            }
                                        }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                ) {
                                    Text(
                                        text = if (isCheckingUpdates) "Checking..." else "Check for updates",
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            color = UndertoneTextPrimary,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                        maxLines = 1,
                                    )
                                }

                                val downloadUrl = info?.apkDownloadUrl?.takeIf { it.isNotBlank() }
                                    ?: info?.releaseUrl?.takeIf { it.isNotBlank() }
                                if (info?.hasUpdate == true && downloadUrl != null) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(CircleShape)
                                            .background(UndertonePrimary)
                                            .clickable {
                                                runCatching {
                                                    context.startActivity(
                                                        Intent(Intent.ACTION_VIEW, Uri.parse(downloadUrl)),
                                                    )
                                                }
                                            }
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                    ) {
                                        Text(
                                            text = "Download APK",
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                color = UndertoneOnPrimary,
                                                fontWeight = FontWeight.SemiBold,
                                            ),
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }

                            if (info != null && (info.releaseNotes.isNotBlank() || !info.sha256Checksum.isNullOrBlank())) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { releaseNotesExpanded = !releaseNotesExpanded }
                                            .padding(vertical = 2.dp),
                                    ) {
                                        Text(
                                            text = "RELEASE NOTES",
                                            style = UndertoneLabelStyle.copy(
                                                fontSize = 9.sp,
                                                color = UndertoneTextTertiary,
                                            ),
                                        )
                                        Icon(
                                            imageVector = if (releaseNotesExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                            contentDescription = null,
                                            tint = UndertoneTextTertiary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                    if (releaseNotesExpanded) {
                                        if (info.releaseNotes.isNotBlank()) {
                                            Text(
                                                text = info.releaseNotes,
                                                style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                                            )
                                        }
                                        if (!info.sha256Checksum.isNullOrBlank()) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(UndertoneRadius.Sm))
                                                    .background(UndertoneBg)
                                                    .padding(10.dp),
                                            ) {
                                                Text(
                                                    text = "SHA-256: ${info.sha256Checksum}",
                                                    style = UndertoneMonoStyle.copy(
                                                        fontSize = 10.sp,
                                                        color = UndertoneTextSecondary,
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
            }

            // 7. DEVELOPER (admins only)
            if (isAdmin && socialRepository != null) {
                item(key = "developer_admin_section") {
                    UndertoneSection(
                        title = "Developer",
                        trailingLabel = "ADMIN",
                    ) {
                        UndertoneSettingRow(
                            title = "Developer Dashboard",
                            subtitle = "Metrics, feedback inbox, alerts, users & remote config",
                            icon = Icons.Rounded.AdminPanelSettings,
                            iconTint = UndertonePrimary,
                            showChevron = true,
                            showDivider = false,
                            onClick = { showAdminDashboard = true },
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

    if (showFeedbackModal && socialRepository != null) {
        FeedbackModal(
            socialRepository = socialRepository,
            currentVersionName = currentVersionName,
            onSubmitted = { item ->
                myFeedbackItems = listOf(item) + myFeedbackItems
            },
            onDismiss = { showFeedbackModal = false },
        )
    }

    if (showAdminDashboard && socialRepository != null) {
        AdminDashboardModal(
            socialRepository = socialRepository,
            onDismiss = { showAdminDashboard = false },
        )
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

private val FEEDBACK_CATEGORIES = listOf(
    "idea" to "Idea",
    "bug" to "Bug",
    "design" to "Design",
    "match" to "Music Match",
    "other" to "Other",
)

@Composable
private fun FeedbackModal(
    socialRepository: SocialRepository,
    currentVersionName: String,
    onSubmitted: (UserFeedbackItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var category by remember { mutableStateOf("idea") }
    var rating by remember { mutableStateOf<Int?>(null) }
    var message by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var submittedItem by remember { mutableStateOf<UserFeedbackItem?>(null) }

    val confirmed = submittedItem
    if (confirmed != null) {
        UndertoneModal(
            onDismissRequest = onDismiss,
            eyebrow = "RECEIVED",
            title = "Thanks for the feedback",
            dismissLabel = "Done",
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Your ${confirmed.category} note was saved and queued for review.",
                    style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                )
                if (!confirmed.githubIssueUrl.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(UndertoneRadius.Pill))
                            .background(UndertoneAccentMuted)
                            .clickable {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(confirmed.githubIssueUrl)),
                                    )
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = "View GitHub issue",
                            style = UndertoneMonoStyle.copy(
                                fontSize = 11.sp,
                                color = UndertonePrimary,
                            ),
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            tint = UndertonePrimary,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
            }
        }
        return
    }

    UndertoneModal(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        eyebrow = "FEEDBACK",
        title = "Share your thoughts",
        confirmLabel = if (isSubmitting) "Sending..." else "Submit",
        dismissLabel = "Cancel",
        confirmEnabled = !isSubmitting && message.trim().length >= 3,
        onConfirm = {
            scope.launch {
                isSubmitting = true
                errorMsg = null
                socialRepository.submitFeedback(
                    category = category,
                    message = message.trim(),
                    rating = rating,
                    appVersion = currentVersionName,
                ).onSuccess { item ->
                    submittedItem = item
                    onSubmitted(item)
                }.onFailure { err ->
                    errorMsg = err.message ?: "Could not send feedback."
                }
                isSubmitting = false
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "CATEGORY",
                    style = UndertoneLabelStyle.copy(
                        fontSize = 9.sp,
                        color = UndertoneTextTertiary,
                    ),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    FEEDBACK_CATEGORIES.forEach { (key, label) ->
                        OndaPillChip(
                            label = label,
                            selected = category == key,
                            onClick = { category = key },
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "RATING (OPTIONAL)",
                    style = UndertoneLabelStyle.copy(
                        fontSize = 9.sp,
                        color = UndertoneTextTertiary,
                    ),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..5).forEach { score ->
                        OndaPillChip(
                            label = "$score",
                            selected = rating == score,
                            onClick = { rating = if (rating == score) null else score },
                        )
                    }
                }
            }

            OndaTextInput(
                label = "Message",
                value = message,
                onValueChange = {
                    message = it
                    errorMsg = null
                },
                placeholder = "Tell us what worked well or what we should improve...",
                singleLine = false,
                minHeight = 96.dp,
                maxLength = 2000,
            )

            errorMsg?.let { err ->
                Text(
                    text = err,
                    style = UndertoneMonoStyle.copy(fontSize = 10.sp, color = UndertoneError),
                )
            }
        }
    }
}

@Composable
private fun AdminDashboardModal(
    socialRepository: SocialRepository,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf("overview") }
    var data by remember { mutableStateOf<AdminDashboardData?>(null) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var busyKey by remember { mutableStateOf<String?>(null) }

    var minVersionText by remember { mutableStateOf("1") }
    var killSwitch by remember { mutableStateOf(false) }
    var killSwitchMessage by remember { mutableStateOf("") }
    var configNotice by remember { mutableStateOf<String?>(null) }

    suspend fun reload() {
        loading = true
        errorMsg = null
        socialRepository.getAdminDashboard()
            .onSuccess { d ->
                data = d
                minVersionText = d.appConfig.minSupportedVersion.toString()
                killSwitch = d.appConfig.killSwitch
                killSwitchMessage = d.appConfig.killSwitchMessage.orEmpty()
            }
            .onFailure { err ->
                errorMsg = err.message ?: "Failed to load developer dashboard."
            }
        loading = false
    }

    LaunchedEffect(Unit) { reload() }

    UndertoneModal(
        onDismissRequest = onDismiss,
        eyebrow = "DEVELOPER",
        title = "Admin Dashboard",
        confirmLabel = "Refresh",
        dismissLabel = "Close",
        confirmEnabled = !loading,
        onConfirm = { scope.launch { reload() } },
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp),
        ) {
            UndertoneSegmentedBar(
                options = listOf(
                    "overview" to "Stats",
                    "feedback" to "Feedback",
                    "alerts" to "Alerts",
                    "users" to "Config",
                ),
                selected = tab,
                onSelect = { tab = it },
            )

            if (loading && data == null) {
                Text(
                    text = "LOADING METRICS...",
                    style = UndertoneLabelStyle.copy(color = UndertoneTextTertiary),
                )
            } else if (errorMsg != null && data == null) {
                Text(
                    text = errorMsg.orEmpty(),
                    style = UndertoneMonoStyle.copy(fontSize = 11.sp, color = UndertoneError),
                )
            } else {
                val d = data
                if (d != null) {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp),
                    ) {
                        when (tab) {
                            "overview" -> {
                                item {
                                    val rows = listOf(
                                        Triple("Users", d.metrics.totalUsers.toString(), "${d.metrics.active24h} active 24h"),
                                        Triple("Live now", d.metrics.liveNow.toString(), "${d.metrics.active7d} active 7d"),
                                        Triple("Listens", d.metrics.totalListens.toString(), "${d.metrics.totalPosts} posts"),
                                        Triple("Messages", d.metrics.totalMessages.toString(), "${d.metrics.totalRooms} rooms · ${d.metrics.totalGroups} groups"),
                                        Triple("Open feedback", d.metrics.openFeedback.toString(), "${d.feedback.size} recent"),
                                        Triple("Open alerts", d.metrics.openAlerts.toString(), "${d.metrics.matchReportsCount} match reports"),
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        rows.chunked(2).forEach { pair ->
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                pair.forEach { (label, value, sub) ->
                                                    Column(
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .clip(RoundedCornerShape(UndertoneRadius.Sm))
                                                            .background(UndertoneBg)
                                                            .padding(10.dp),
                                                    ) {
                                                        Text(
                                                            text = label.uppercase(),
                                                            style = UndertoneLabelStyle.copy(
                                                                fontSize = 9.sp,
                                                                color = UndertoneTextTertiary,
                                                            ),
                                                        )
                                                        Spacer(Modifier.height(2.dp))
                                                        Text(
                                                            text = value,
                                                            style = MaterialTheme.typography.titleMedium.copy(
                                                                color = UndertonePrimary,
                                                                fontWeight = FontWeight.SemiBold,
                                                            ),
                                                        )
                                                        Text(
                                                            text = sub,
                                                            style = UndertoneMonoStyle.copy(
                                                                fontSize = 9.sp,
                                                                color = UndertoneTextSecondary,
                                                            ),
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            "feedback" -> {
                                if (d.feedback.isEmpty()) {
                                    item {
                                        Text(
                                            text = "No feedback submitted yet.",
                                            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                                        )
                                    }
                                } else {
                                    items(d.feedback.size, key = { "admin_fb_${d.feedback[it].id}" }) { idx ->
                                        val entry = d.feedback[idx]
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(UndertoneRadius.Sm))
                                                .background(UndertoneBg)
                                                .padding(10.dp),
                                        ) {
                                            Row(
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Text(
                                                    text = "@${entry.username} · ${entry.category.uppercase()}${entry.rating?.let { " · $it/5" }.orEmpty()}",
                                                    style = UndertoneMonoStyle.copy(
                                                        fontSize = 10.sp,
                                                        color = UndertonePrimary,
                                                    ),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                Text(
                                                    text = formatRelativeTimeCompact(entry.createdAtEpochMs),
                                                    style = UndertoneMonoStyle.copy(
                                                        fontSize = 9.sp,
                                                        color = UndertoneTextTertiary,
                                                    ),
                                                )
                                            }
                                            Text(
                                                text = entry.message,
                                                style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextPrimary),
                                            )
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                            ) {
                                                listOf("new", "reviewed", "planned", "resolved").forEach { statusOpt ->
                                                    OndaPillChip(
                                                        label = statusOpt.replaceFirstChar { it.uppercase() },
                                                        selected = entry.status == statusOpt,
                                                        onClick = {
                                                            if (busyKey != null || entry.status == statusOpt) return@OndaPillChip
                                                            scope.launch {
                                                                busyKey = "fb_${entry.id}"
                                                                socialRepository.adminUpdateFeedbackStatus(entry.id, statusOpt)
                                                                    .onSuccess { reload() }
                                                                busyKey = null
                                                            }
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            "alerts" -> {
                                item {
                                    Text(
                                        text = "OPS ALERTS (${d.opsAlerts.size})",
                                        style = UndertoneLabelStyle.copy(fontSize = 9.sp, color = UndertoneTextTertiary),
                                    )
                                }
                                if (d.opsAlerts.isEmpty()) {
                                    item {
                                        Text(
                                            text = "No ops alerts.",
                                            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                                        )
                                    }
                                } else {
                                    items(d.opsAlerts.size, key = { "admin_alert_${d.opsAlerts[it].id}" }) { idx ->
                                        val alert = d.opsAlerts[idx]
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(UndertoneRadius.Sm))
                                                .background(UndertoneBg)
                                                .padding(10.dp),
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "${alert.kind.uppercase()} · ${if (alert.resolved) "RESOLVED" else "OPEN"}",
                                                    style = UndertoneMonoStyle.copy(
                                                        fontSize = 9.sp,
                                                        color = if (alert.resolved) UndertoneTextTertiary else UndertoneWarning,
                                                    ),
                                                )
                                                Text(
                                                    text = alert.message,
                                                    style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextPrimary),
                                                )
                                            }
                                            if (!alert.resolved) {
                                                OndaPillChip(
                                                    label = "Resolve",
                                                    selected = true,
                                                    onClick = {
                                                        if (busyKey != null) return@OndaPillChip
                                                        scope.launch {
                                                            busyKey = "alert_${alert.id}"
                                                            socialRepository.adminResolveOpsAlert(alert.id)
                                                                .onSuccess { reload() }
                                                            busyKey = null
                                                        }
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                                item {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "MATCH REPORTS (${d.matchReports.size})",
                                        style = UndertoneLabelStyle.copy(fontSize = 9.sp, color = UndertoneTextTertiary),
                                    )
                                }
                                items(d.matchReports.size, key = { "admin_mr_${d.matchReports[it].id}" }) { idx ->
                                    val mr = d.matchReports[idx]
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(UndertoneRadius.Sm))
                                            .background(UndertoneBg)
                                            .padding(10.dp),
                                    ) {
                                        Text(
                                            text = "${mr.rawTitle} — ${mr.rawArtist}",
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                color = UndertoneTextPrimary,
                                                fontWeight = FontWeight.Medium,
                                            ),
                                        )
                                        Text(
                                            text = "@${mr.reporterUsername}${mr.note.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()}",
                                            style = UndertoneMonoStyle.copy(fontSize = 10.sp, color = UndertoneTextSecondary),
                                        )
                                    }
                                }
                            }
                            "users" -> {
                                item {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(UndertoneRadius.Sm))
                                            .background(UndertoneBg)
                                            .padding(10.dp),
                                    ) {
                                        Text(
                                            text = "REMOTE CONFIG",
                                            style = UndertoneLabelStyle.copy(fontSize = 9.sp, color = UndertonePrimary),
                                        )
                                        OndaTextInput(
                                            label = "Minimum supported version code",
                                            value = minVersionText,
                                            onValueChange = { minVersionText = it.filter(Char::isDigit) },
                                            placeholder = "1",
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Text(
                                                text = "Kill switch",
                                                style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextPrimary),
                                            )
                                            UndertoneSwitch(
                                                checked = killSwitch,
                                                onCheckedChange = { killSwitch = it },
                                            )
                                        }
                                        OndaTextInput(
                                            label = "Kill switch message",
                                            value = killSwitchMessage,
                                            onValueChange = { killSwitchMessage = it },
                                            placeholder = "Maintenance message",
                                            singleLine = false,
                                            minHeight = 56.dp,
                                            maxLength = 300,
                                        )
                                        configNotice?.let {
                                            Text(
                                                text = it,
                                                style = UndertoneMonoStyle.copy(fontSize = 10.sp, color = UndertonePrimary),
                                            )
                                        }
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(CircleShape)
                                                .background(UndertonePrimary)
                                                .clickable(enabled = busyKey == null) {
                                                    scope.launch {
                                                        busyKey = "cfg"
                                                        configNotice = null
                                                        val v = minVersionText.toIntOrNull()?.coerceAtLeast(1) ?: 1
                                                        socialRepository.adminUpdateAppConfig(
                                                            minSupportedVersion = v,
                                                            killSwitch = killSwitch,
                                                            killSwitchMessage = killSwitchMessage.trim().ifBlank { null },
                                                        ).onSuccess {
                                                            configNotice = "Remote config saved."
                                                        }.onFailure { err ->
                                                            configNotice = err.message ?: "Save failed."
                                                        }
                                                        busyKey = null
                                                    }
                                                }
                                                .padding(vertical = 8.dp),
                                        ) {
                                            Text(
                                                text = if (busyKey == "cfg") "Saving..." else "Save config",
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    color = UndertoneOnPrimary,
                                                    fontWeight = FontWeight.SemiBold,
                                                ),
                                            )
                                        }
                                    }
                                }
                                item {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "RECENT USERS (${d.recentUsers.size})",
                                        style = UndertoneLabelStyle.copy(fontSize = 9.sp, color = UndertoneTextTertiary),
                                    )
                                }
                                items(d.recentUsers.size, key = { "admin_user_${d.recentUsers[it].id}" }) { idx ->
                                    val u = d.recentUsers[idx]
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(UndertoneRadius.Sm))
                                            .background(UndertoneBg)
                                            .padding(10.dp),
                                    ) {
                                        Text(
                                            text = "${u.displayName?.takeIf { it.isNotBlank() } ?: u.username} (@${u.username})",
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                color = UndertoneTextPrimary,
                                                fontWeight = FontWeight.Medium,
                                            ),
                                        )
                                        Text(
                                            text = u.email.ifBlank { u.id },
                                            style = UndertoneMonoStyle.copy(fontSize = 10.sp, color = UndertoneTextSecondary),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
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
