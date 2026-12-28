package app.undertone.feature.onboarding

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.undertone.core.detection.InstallOrigin
import app.undertone.core.detection.PermissionHelper
import app.undertone.core.domain.repository.AuthRepository
import app.undertone.core.domain.repository.SettingsRepository
import app.undertone.core.ui.RestrictedSettingsHelpCard
import app.undertone.core.ui.UndertoneAccentMuted
import app.undertone.core.ui.UndertoneBg
import app.undertone.core.ui.UndertoneDisplayStyle
import app.undertone.core.ui.UndertoneError
import app.undertone.core.ui.UndertoneErrorMuted
import app.undertone.core.ui.UndertoneHairline
import app.undertone.core.ui.UndertoneHairlineStrong
import app.undertone.core.ui.UndertoneHeader
import app.undertone.core.ui.UndertoneLabelStyle
import app.undertone.core.ui.UndertoneMonoStyle
import app.undertone.core.ui.UndertoneOnPrimary
import app.undertone.core.ui.UndertonePrimary
import app.undertone.core.ui.UndertoneRadius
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class AuthTab { SIGN_UP, SIGN_IN }

private val USERNAME_REGEX = Regex("^[a-z0-9_.]{3,24}$")

@Composable
fun OnboardingScreen(
    authRepository: AuthRepository,
    settingsRepository: SettingsRepository,
    onComplete: () -> Unit,
    onOpenDetectionLab: () -> Unit,
    startAtAuth: Boolean = false,
    onBack: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()

    var step by remember { mutableIntStateOf(if (startAtAuth) 1 else 0) }
    var authTab by remember { mutableStateOf(AuthTab.SIGN_UP) }
    var emailLinkExpanded by remember { mutableStateOf(false) }
    var showPassword by remember { mutableStateOf(false) }
    var showPasteInput by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var otpCode by remember { mutableStateOf("") }
    var otpSent by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var validatedUsername by remember { mutableStateOf("") }
    var usernameFormatValid by remember { mutableStateOf(true) }
    var isBusy by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var hasAccess by remember { mutableStateOf(PermissionHelper.hasNotificationListenerAccess(context)) }
    val installOrigin = remember { PermissionHelper.detectInstallOrigin(context) }

    // Debounced local format validation only (no unauthenticated RPC call)
    LaunchedEffect(username) {
        val trimmed = username.trim().lowercase()
        if (trimmed.isEmpty()) {
            validatedUsername = ""
            usernameFormatValid = true
            return@LaunchedEffect
        }
        delay(220L)
        validatedUsername = trimmed
        usernameFormatValid = USERNAME_REGEX.matches(trimmed)
    }

    val immediateUsernameTrimmed = username.trim().lowercase()
    val canSubmitUsername = immediateUsernameTrimmed.isEmpty() || USERNAME_REGEX.matches(immediateUsernameTrimmed)

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasAccess = PermissionHelper.hasNotificationListenerAccess(context)
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    suspend fun afterAuthenticated(applyUsername: Boolean = true) {
        if (applyUsername) {
            val trimmedUser = username.trim().lowercase()
            if (USERNAME_REGEX.matches(trimmedUser)) {
                authRepository.completeProfile(trimmedUser, null)
            }
        }
        settingsRepository.setDemoModeEnabled(false)
        if (hasAccess || startAtAuth) {
            settingsRepository.setOnboardingCompleted(true)
            onComplete()
        } else {
            step = 2
        }
    }

    Scaffold(
        containerColor = UndertoneBg,
        contentColor = UndertoneTextPrimary,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            when (step) {
                1 -> UndertoneHeader(
                    title = "Sign in",
                    subtitle = "undertone account",
                    onBack = if (startAtAuth) onBack else {
                        {
                            statusMessage = null
                            step = 0
                        }
                    },
                )
                2 -> UndertoneHeader(
                    title = "Audio access",
                    subtitle = "step 2 of 3",
                    onBack = { step = 1 },
                )
                3 -> UndertoneHeader(
                    title = if (hasAccess) "Access enabled" else "Finish setup",
                    subtitle = if (hasAccess) "ready to listen" else "step 3 of 3",
                    isLive = hasAccess,
                    showStatusDot = true,
                    statusColor = if (hasAccess) UndertonePrimary else UndertoneWarning,
                    onBack = { step = 2 },
                )
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(
                    horizontal = if (step == 0) 24.dp else UndertoneSpacing.ScreenHorizontal,
                    vertical = if (step == 0) 24.dp else UndertoneSpacing.Md,
                ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (step) {
                0 -> {
                    Spacer(Modifier.height(24.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        UndertoneMark(size = 54.dp)
                        Column {
                            Text(
                                text = "undertone",
                                style = UndertoneDisplayStyle.copy(
                                    color = UndertoneTextPrimary,
                                    fontSize = 18.sp,
                                    lineHeight = 22.sp,
                                    fontWeight = FontWeight.Medium,
                                    letterSpacing = (-0.2).sp,
                                ),
                            )
                            Text(
                                text = "live music with friends",
                                style = UndertoneMonoStyle.copy(
                                    color = UndertoneTextSecondary,
                                    fontSize = 11.sp,
                                ),
                            )
                        }
                    }

                    Spacer(Modifier.height(20.dp))

                    Text(
                        text = "What your friends are playing, right now.",
                        style = UndertoneDisplayStyle.copy(
                            fontSize = 30.sp,
                            lineHeight = 36.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = (-0.6).sp,
                        ),
                    )

                    Text(
                        text = "A calm listening room for your circle. Works across Spotify, YouTube Music, Apple Music, Deezer, Tidal, and local players.",
                        style = MaterialTheme.typography.bodyLarge.copy(
                            color = UndertoneTextSecondary,
                        ),
                    )

                    Spacer(Modifier.height(4.dp))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(UndertoneRadius.Card))
                            .background(UndertoneSurface)
                            .border(1.dp, UndertoneHairline, RoundedCornerShape(UndertoneRadius.Card)),
                    ) {
                        WelcomeSpecRow("01", "Cross-platform", "No matter which player everyone uses.")
                        HorizontalDivider(thickness = 1.dp, color = UndertoneHairline, modifier = Modifier.padding(horizontal = 16.dp))
                        WelcomeSpecRow("02", "Zero noise", "No algorithmic feed, no ads.")
                        HorizontalDivider(thickness = 1.dp, color = UndertoneHairline, modifier = Modifier.padding(horizontal = 16.dp))
                        WelcomeSpecRow("03", "Private control", "Incognito mode and media-metadata-only access.")
                    }

                    Spacer(Modifier.height(10.dp))

                    PrimaryActionButton(
                        label = if (authRepository.isBackendConfigured) "Sign in / Create account" else "Continue",
                        onClick = { step = 1 },
                    )

                    SecondaryActionButton(
                        label = "Explore Demo Mode",
                        onClick = {
                            scope.launch {
                                settingsRepository.setDemoModeEnabled(true)
                                if (hasAccess) {
                                    settingsRepository.setOnboardingCompleted(true)
                                    onComplete()
                                } else {
                                    step = 2
                                }
                            }
                        },
                    )
                }

                1 -> {
                    if (!authRepository.isBackendConfigured) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(UndertoneRadius.Card))
                                .background(UndertoneSurface)
                                .border(1.dp, UndertoneHairline, RoundedCornerShape(UndertoneRadius.Card))
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Local mode",
                                style = UndertoneLabelStyle.copy(color = UndertoneWarning),
                            )
                            Text(
                                text = "Sync configuration is not present in this build. You can continue locally in Demo Mode.",
                                style = MaterialTheme.typography.bodyMedium.copy(color = UndertoneTextSecondary),
                            )
                        }
                        PrimaryActionButton(
                            label = "Continue locally",
                            onClick = { step = 2 },
                        )
                    } else {
                        UndertoneSegmentedBar(
                            options = listOf(
                                AuthTab.SIGN_UP to "Create account",
                                AuthTab.SIGN_IN to "Sign in",
                            ),
                            selected = authTab,
                            onSelect = {
                                authTab = it
                                statusMessage = null
                                isError = false
                            },
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(UndertoneRadius.Card))
                                .background(UndertoneSurface)
                                .border(1.dp, UndertoneHairline, RoundedCornerShape(UndertoneRadius.Card))
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            AuthInputField(
                                label = "Email",
                                value = email,
                                onValueChange = { email = it },
                                placeholder = "you@example.com",
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Email,
                                    imeAction = ImeAction.Next,
                                ),
                            )

                            AuthInputField(
                                label = "Password (min. 6 characters)",
                                value = password,
                                onValueChange = { password = it },
                                placeholder = "Min. 6 characters",
                                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Password,
                                    imeAction = if (authTab == AuthTab.SIGN_UP) ImeAction.Next else ImeAction.Done,
                                ),
                                trailing = {
                                    Text(
                                        text = if (showPassword) "Hide" else "Show",
                                        style = UndertoneMonoStyle.copy(
                                            color = UndertoneTextSecondary,
                                            fontSize = 11.sp,
                                        ),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(UndertoneRadius.Pill))
                                            .clickable { showPassword = !showPassword }
                                            .padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                },
                            )

                            if (authTab == AuthTab.SIGN_UP) {
                                val showValidation = validatedUsername.isNotEmpty()
                                AuthInputField(
                                    label = "Username (optional)",
                                    value = username,
                                    onValueChange = { username = it },
                                    placeholder = "alex_music",
                                    isError = showValidation && !usernameFormatValid,
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Ascii,
                                        imeAction = ImeAction.Done,
                                    ),
                                    supportingText = if (showValidation) {
                                        if (usernameFormatValid) "@$validatedUsername · valid format"
                                        else "3-24 characters (lowercase letters, digits, _ or .)"
                                    } else null,
                                    supportingColor = if (usernameFormatValid) UndertonePrimary else UndertoneError,
                                )
                            }
                        }

                        statusMessage?.let { msg ->
                            StatusBanner(message = msg, isError = isError)
                        }

                        if (authTab == AuthTab.SIGN_UP) {
                            PrimaryActionButton(
                                label = if (isBusy) "Creating account..." else "Create account",
                                enabled = !isBusy && email.isNotBlank() && password.length >= 6 && canSubmitUsername,
                                isLoading = isBusy,
                                onClick = {
                                    isBusy = true
                                    statusMessage = null
                                    scope.launch {
                                        authRepository.signUpWithEmailPassword(
                                            email = email,
                                            password = password,
                                            username = username.trim().lowercase().takeIf { it.isNotEmpty() },
                                        )
                                            .onSuccess {
                                                isError = false
                                                afterAuthenticated(applyUsername = false)
                                            }
                                            .onFailure {
                                                isError = true
                                                statusMessage = it.message ?: "Could not create account."
                                            }
                                        isBusy = false
                                    }
                                },
                            )
                        } else {
                            PrimaryActionButton(
                                label = if (isBusy) "Signing in..." else "Sign in",
                                enabled = !isBusy && email.isNotBlank() && password.length >= 6,
                                isLoading = isBusy,
                                onClick = {
                                    isBusy = true
                                    statusMessage = null
                                    scope.launch {
                                        authRepository.signInWithEmailPassword(email, password)
                                            .onSuccess {
                                                isError = false
                                                afterAuthenticated(applyUsername = false)
                                            }
                                            .onFailure {
                                                isError = true
                                                statusMessage = it.message ?: "Sign-in failed."
                                            }
                                        isBusy = false
                                    }
                                },
                            )
                        }

                        // Subtle divider + Google Sign-In
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                        ) {
                            HorizontalDivider(modifier = Modifier.weight(1f), thickness = 1.dp, color = UndertoneHairline)
                            Text("or", style = UndertoneMonoStyle.copy(color = UndertoneTextTertiary, fontSize = 10.sp))
                            HorizontalDivider(modifier = Modifier.weight(1f), thickness = 1.dp, color = UndertoneHairline)
                        }

                        SecondaryActionButton(
                            label = "Continue with Google",
                            enabled = !isBusy,
                            leading = {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(UndertoneTextPrimary),
                                ) {
                                    Text(
                                        text = "G",
                                        color = UndertoneBg,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                    )
                                }
                            },
                            onClick = {
                                isBusy = true
                                statusMessage = null
                                scope.launch {
                                    authRepository.signInWithGoogleOAuth()
                                        .onSuccess {
                                            isError = false
                                            statusMessage = "Opening browser for Google sign-in."
                                        }
                                        .onFailure {
                                            isError = true
                                            statusMessage = it.message ?: "Google Sign-In is not enabled on the server."
                                        }
                                    isBusy = false
                                }
                            },
                        )

                        // Subtle expandable email-link option
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(UndertoneRadius.Card))
                                .background(UndertoneSurface)
                                .border(1.dp, UndertoneHairline, RoundedCornerShape(UndertoneRadius.Card)),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { emailLinkExpanded = !emailLinkExpanded }
                                    .padding(horizontal = 16.dp, vertical = 13.dp),
                            ) {
                                Text(
                                    text = "Have an email link or code?",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        color = UndertoneTextSecondary,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                )
                                Icon(
                                    imageVector = if (emailLinkExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                    tint = UndertoneTextTertiary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }

                            AnimatedVisibility(visible = emailLinkExpanded) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    HorizontalDivider(thickness = 1.dp, color = UndertoneHairline)
                                    Text(
                                        text = "Get a direct sign-in link or paste an existing OTP code.",
                                        style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextTertiary),
                                    )
                                    SecondaryActionButton(
                                        label = when {
                                            isBusy -> "Sending..."
                                            otpSent -> "Resend email link"
                                            else -> "Send sign-in link"
                                        },
                                        enabled = !isBusy && email.isNotBlank(),
                                        onClick = {
                                            isBusy = true
                                            statusMessage = null
                                            scope.launch {
                                                authRepository.requestEmailOtp(email)
                                                    .onSuccess {
                                                        otpSent = true
                                                        showPasteInput = true
                                                        isError = false
                                                        statusMessage = "Email sent. Open the link from your inbox or paste it below."
                                                    }
                                                    .onFailure {
                                                        isError = true
                                                        statusMessage = it.message ?: "Could not send email."
                                                    }
                                                isBusy = false
                                            }
                                        },
                                    )

                                    if (!otpSent && !showPasteInput) {
                                        Text(
                                            text = "I already have a link or code",
                                            style = UndertoneMonoStyle.copy(
                                                color = UndertoneTextSecondary,
                                                fontSize = 11.sp,
                                            ),
                                            modifier = Modifier
                                                .align(Alignment.CenterHorizontally)
                                                .clickable { showPasteInput = true }
                                                .padding(vertical = 4.dp),
                                        )
                                    }

                                    if (otpSent || showPasteInput) {
                                        AuthInputField(
                                            label = "Link or OTP code",
                                            value = otpCode,
                                            onValueChange = { otpCode = it },
                                            placeholder = "Paste link or code",
                                        )
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            SecondaryActionButton(
                                                label = "Paste",
                                                enabled = !isBusy,
                                                modifier = Modifier.weight(1f),
                                                leading = {
                                                    Icon(
                                                        imageVector = Icons.Rounded.ContentPaste,
                                                        contentDescription = null,
                                                        tint = UndertoneTextSecondary,
                                                        modifier = Modifier.size(15.dp),
                                                    )
                                                },
                                                onClick = {
                                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                    val pasted = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty().trim()
                                                    if (pasted.isBlank()) {
                                                        isError = true
                                                        statusMessage = "Clipboard is empty."
                                                    } else {
                                                        otpCode = pasted
                                                        statusMessage = null
                                                    }
                                                },
                                            )
                                            PrimaryActionButton(
                                                label = "Verify",
                                                enabled = !isBusy && otpCode.isNotBlank(),
                                                modifier = Modifier.weight(1f),
                                                onClick = {
                                                    isBusy = true
                                                    statusMessage = null
                                                    scope.launch {
                                                        authRepository.verifyEmailOtp(email, otpCode)
                                                            .onSuccess {
                                                                isError = false
                                                                afterAuthenticated(applyUsername = true)
                                                            }
                                                            .onFailure {
                                                                isError = true
                                                                statusMessage = it.message ?: "Invalid link or code."
                                                            }
                                                        isBusy = false
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (!startAtAuth) {
                            Text(
                                text = "Explore Demo Mode",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = UndertoneTextSecondary,
                                    fontWeight = FontWeight.Medium,
                                ),
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .clickable {
                                        scope.launch {
                                            settingsRepository.setDemoModeEnabled(true)
                                            settingsRepository.setOnboardingCompleted(true)
                                            onComplete()
                                        }
                                    }
                                    .padding(vertical = 8.dp),
                            )
                        }
                    }
                }

                2 -> {
                    Text(
                        text = "Media session access disclosure",
                        style = UndertoneDisplayStyle.copy(
                            fontSize = 22.sp,
                            lineHeight = 28.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                    )
                    Text(
                        text = "Undertone uses Notification Access exclusively to detect the active track inside music players.",
                        style = MaterialTheme.typography.bodyMedium.copy(color = UndertoneTextSecondary),
                    )

                    UndertoneSection(title = "What we read and ignore") {
                        DisclosureRow(
                            index = "01",
                            title = "Music metadata only",
                            detail = "Track title, artist, album, duration, and play/pause state.",
                            showDivider = true,
                        )
                        DisclosureRow(
                            index = "02",
                            title = "No messages or personal notifications",
                            detail = "Emails, texts, and all other notifications are ignored.",
                            showDivider = true,
                        )
                        DisclosureRow(
                            index = "03",
                            title = "Full control",
                            detail = "Incognito mode immediately stops all sharing.",
                            showDivider = false,
                        )
                    }

                    Spacer(Modifier.height(4.dp))

                    PrimaryActionButton(
                        label = "Agree and open settings",
                        onClick = {
                            PermissionHelper.openNotificationListenerSettings(context)
                            step = 3
                        },
                    )

                    Text(
                        text = "Continue without detection",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = UndertoneTextSecondary,
                            fontWeight = FontWeight.Medium,
                        ),
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .clickable {
                                scope.launch {
                                    settingsRepository.setOnboardingCompleted(true)
                                    onComplete()
                                }
                            }
                            .padding(vertical = 8.dp),
                    )
                }

                3 -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(UndertoneRadius.Card))
                            .background(if (hasAccess) UndertoneAccentMuted else UndertoneWarningMuted)
                            .border(
                                1.dp,
                                if (hasAccess) UndertonePrimary.copy(alpha = 0.35f) else UndertoneWarning.copy(alpha = 0.35f),
                                RoundedCornerShape(UndertoneRadius.Card),
                            )
                            .padding(16.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(UndertoneSurface)
                                .border(
                                    1.dp,
                                    if (hasAccess) UndertonePrimary else UndertoneWarning,
                                    CircleShape,
                                ),
                        ) {
                            if (hasAccess) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = UndertonePrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                            } else {
                                Text(
                                    text = "!",
                                    style = UndertoneMonoStyle.copy(
                                        color = UndertoneWarning,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                    ),
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (hasAccess) "Detection is ready" else "Enable Undertone in settings",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    color = UndertoneTextPrimary,
                                    fontWeight = FontWeight.Medium,
                                ),
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = if (hasAccess) {
                                    "Your live tracks will appear quietly for your circle."
                                } else {
                                    "Allow access in the Notification Access list and return here."
                                },
                                style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                            )
                        }
                    }

                    if (!hasAccess && installOrigin == InstallOrigin.SIDELOADED_FILE) {
                        RestrictedSettingsHelpCard()
                        SecondaryActionButton(
                            label = "Open App info",
                            onClick = { PermissionHelper.openAppDetailsSettings(context) },
                        )
                    }

                    if (!hasAccess) {
                        SecondaryActionButton(
                            label = "Reopen access settings",
                            onClick = { PermissionHelper.openNotificationListenerSettings(context) },
                        )
                    }

                    PrimaryActionButton(
                        label = "Enter Undertone",
                        onClick = {
                            scope.launch {
                                settingsRepository.setOnboardingCompleted(true)
                                onComplete()
                            }
                        },
                    )

                    Text(
                        text = "Open audio diagnostics",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = UndertoneTextSecondary,
                            fontWeight = FontWeight.Medium,
                        ),
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .clickable(onClick = onOpenDetectionLab)
                            .padding(vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun UndertoneMark(
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(UndertoneRadius.Card))
            .background(UndertoneSurface)
            .border(1.dp, UndertoneHairlineStrong, RoundedCornerShape(UndertoneRadius.Card)),
    ) {
        Canvas(modifier = Modifier.size(size * 0.72f)) {
            val w = this.size.width
            val h = this.size.height
            val cx = w / 2f
            val cy = h / 2f
            val r = w * 0.42f

            // Open hairline cue ring (matches Onda adaptive launcher icon)
            drawArc(
                color = UndertoneTextPrimary,
                startAngle = -30f,
                sweepAngle = 310f,
                useCenter = false,
                topLeft = Offset(cx - r, cy - r),
                size = Size(r * 2f, r * 2f),
                style = Stroke(width = w * 0.065f, cap = StrokeCap.Round),
            )

            // Sage cue dot nestled in the top-right break
            drawCircle(
                color = UndertonePrimary,
                radius = w * 0.072f,
                center = Offset(cx + r * 0.71f, cy - r * 0.71f),
            )

            // Three asymmetric waveform bars (alabaster outer, sage center peak)
            val barW = w * 0.105f
            val gap = w * 0.085f
            val barHeights = floatArrayOf(0.28f, 0.48f, 0.36f)
            val barColors = arrayOf(UndertoneTextPrimary, UndertonePrimary, UndertoneTextPrimary)
            val totalBarsW = barW * 3 + gap * 2
            val startX = cx - totalBarsW / 2f

            for (i in 0..2) {
                val bh = h * barHeights[i]
                drawRoundRect(
                    color = barColors[i],
                    topLeft = Offset(startX + i * (barW + gap), cy - bh / 2f),
                    size = Size(barW, bh),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                )
            }
        }
    }
}

@Composable
private fun WelcomeSpecRow(
    index: String,
    label: String,
    description: String,
) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 13.dp),
    ) {
        Text(
            text = index,
            style = UndertoneMonoStyle.copy(
                color = UndertonePrimary,
                fontWeight = FontWeight.Medium,
            ),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall.copy(
                    color = UndertoneTextPrimary,
                    fontWeight = FontWeight.Medium,
                ),
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
            )
        }
    }
}

@Composable
private fun DisclosureRow(
    index: String,
    title: String,
    detail: String,
    showDivider: Boolean,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
        ) {
            Text(
                text = index,
                style = UndertoneMonoStyle.copy(
                    color = UndertonePrimary,
                    fontWeight = FontWeight.Medium,
                ),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = UndertoneTextPrimary,
                        fontWeight = FontWeight.Medium,
                    ),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                )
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

@Composable
private fun AuthInputField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    supportingText: String? = null,
    supportingColor: Color = UndertoneTextSecondary,
    trailing: (@Composable () -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val borderColor by animateColorAsState(
        targetValue = when {
            isError -> UndertoneError
            focused -> UndertoneHairlineStrong
            else -> UndertoneHairline
        },
        animationSpec = tween(durationMillis = 140),
        label = "auth_field_border",
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = UndertoneMonoStyle.copy(
                color = when {
                    isError -> UndertoneError
                    focused -> UndertonePrimary
                    else -> UndertoneTextSecondary
                },
                fontSize = 11.sp,
            ),
        )
        Spacer(Modifier.height(6.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 46.dp)
                .clip(RoundedCornerShape(UndertoneRadius.Control))
                .background(UndertoneBg)
                .border(1.dp, borderColor, RoundedCornerShape(UndertoneRadius.Control))
                .padding(horizontal = 14.dp, vertical = 11.dp),
        ) {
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
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = UndertoneTextPrimary),
                    cursorBrush = SolidColor(UndertonePrimary),
                    visualTransformation = visualTransformation,
                    keyboardOptions = keyboardOptions,
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focused = it.isFocused },
                )
            }
            if (trailing != null) {
                Spacer(Modifier.width(8.dp))
                trailing()
            }
        }
        if (!supportingText.isNullOrBlank()) {
            Spacer(Modifier.height(5.dp))
            Text(
                text = supportingText,
                style = UndertoneMonoStyle.copy(
                    color = supportingColor,
                    fontSize = 11.sp,
                ),
            )
        }
    }
}

@Composable
private fun StatusBanner(
    message: String,
    isError: Boolean,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(UndertoneRadius.Control))
            .background(if (isError) UndertoneErrorMuted else UndertoneAccentMuted)
            .border(
                1.dp,
                if (isError) UndertoneError.copy(alpha = 0.4f) else UndertonePrimary.copy(alpha = 0.35f),
                RoundedCornerShape(UndertoneRadius.Control),
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall.copy(
                color = if (isError) UndertoneError else UndertoneTextPrimary,
            ),
        )
    }
}

@Composable
private fun PrimaryActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isLoading: Boolean = false,
) {
    val bg = if (enabled) UndertonePrimary else UndertoneSurfaceHigh
    val fg = if (enabled) UndertoneOnPrimary else UndertoneTextTertiary

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(UndertoneRadius.Pill))
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                strokeWidth = 1.75.dp,
                color = fg,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                color = fg,
                fontWeight = FontWeight.SemiBold,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SecondaryActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .clip(RoundedCornerShape(UndertoneRadius.Pill))
            .background(UndertoneSurface)
            .border(
                1.dp,
                if (enabled) UndertoneHairlineStrong else UndertoneHairline,
                RoundedCornerShape(UndertoneRadius.Pill),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                color = if (enabled) UndertoneTextPrimary else UndertoneTextTertiary,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
