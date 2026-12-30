package app.undertone

import android.Manifest
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.undertone.core.data.local.UserPreferencesDataSource
import app.undertone.core.data.supabase.SupabaseClientHolder
import app.undertone.core.detection.DetectionCoordinator
import app.undertone.core.detection.PermissionHelper
import app.undertone.core.domain.repository.AuthRepository
import app.undertone.core.domain.repository.FeedRepository
import app.undertone.core.domain.repository.FriendsRepository
import app.undertone.core.domain.repository.OutboxRepository
import app.undertone.core.domain.repository.SettingsRepository
import app.undertone.core.domain.repository.SocialRepository
import app.undertone.core.model.AppUpdateInfo
import app.undertone.core.model.DetectionLabSnapshot
import app.undertone.core.model.InAppUpdateState
import app.undertone.core.model.SharedProfileCard
import app.undertone.core.model.TrackSummary
import app.undertone.core.model.UpdateImportance
import app.undertone.core.model.classifyUpdateImportance
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Locale
import app.undertone.core.player.PreviewPlayer
import app.undertone.core.ui.UndertoneAccentMuted
import app.undertone.core.ui.UndertoneBg
import app.undertone.core.ui.UndertoneError
import app.undertone.core.ui.UndertoneLabelStyle
import app.undertone.core.ui.UndertoneModal
import app.undertone.core.ui.UndertoneMonoStyle
import app.undertone.core.ui.UndertoneOnPrimary
import app.undertone.core.ui.UndertonePrimary
import app.undertone.core.ui.UndertoneRadius
import app.undertone.core.ui.UndertoneSurface
import app.undertone.core.ui.UndertoneSurfaceHigh
import app.undertone.core.ui.UndertoneTextPrimary
import app.undertone.core.ui.UndertoneTextSecondary
import app.undertone.core.ui.UndertoneTextTertiary
import app.undertone.core.ui.UndertoneTheme
import app.undertone.feature.chat.ChatScreen
import app.undertone.feature.detectionlab.DetectionLabScreen
import app.undertone.feature.feed.FeedScreen
import app.undertone.feature.friends.FriendsScreen
import app.undertone.feature.onboarding.OnboardingScreen
import app.undertone.feature.profile.ProfileScreen
import app.undertone.feature.settings.SettingsScreen
import io.github.jan.supabase.auth.handleDeeplinks
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import kotlin.math.roundToInt

private data class BottomTab(val route: String, val label: String, val icon: ImageVector)

class MainActivity : ComponentActivity() {
    private val authRepository: AuthRepository by inject()
    private val feedRepository: FeedRepository by inject()
    private val friendsRepository: FriendsRepository by inject()
    private val outboxRepository: OutboxRepository by inject()
    private val settingsRepository: SettingsRepository by inject()
    private val socialRepository: SocialRepository by inject()
    private val userPrefs: UserPreferencesDataSource by inject()
    private val coordinator: DetectionCoordinator by inject()
    private val previewPlayer: PreviewPlayer by inject()
    private val supabaseHolder: SupabaseClientHolder by inject()
    private val appUpdateInstaller: AppUpdateInstaller by inject()
    private val pendingAuthError = MutableStateFlow<String?>(null)
    private val showPasswordRecoveryModal = MutableStateFlow(false)
    private val pendingNotificationRoomId = MutableStateFlow<String?>(null)
    private val pendingOpenFriendsRequests = MutableStateFlow(false)
    private val pendingStartInAppUpdate = MutableStateFlow(false)
    private val pendingSharedUsernameFlow = MutableStateFlow<String?>(null)
    private val updateJson = Json { ignoreUnknownKeys = true }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )

        UndaBackgroundService.ensureChannels(this)
        handleAuthIntent(intent)
        handleNavigationIntent(intent)
        val inviteCodeFromLink = extractInviteCode(intent)

        setContent {
            UndertoneTheme {
                val onboardingDone by settingsRepository.onboardingCompleted.collectAsState(initial = null)
                if (onboardingDone == null) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = UndertoneBg,
                    ) {}
                    return@UndertoneTheme
                }

                val context = LocalContext.current
                val lifecycleOwner = LocalLifecycleOwner.current
                val startDest = remember { if (onboardingDone == true) "main" else "onboarding" }
                val navController = rememberNavController()
                val scope = rememberCoroutineScope()
                val unknownPackages by coordinator.unknownPackages.collectAsState()
                val labSnapshot by coordinator.labSnapshot.collectAsState()
                val backStack by navController.currentBackStackEntryAsState()
                val currentRoute = backStack?.destination?.route
                val currentUser by authRepository.currentUser.collectAsState(initial = null)
                val externalAuthError by pendingAuthError.collectAsState()
                val recoveryModalVisible by showPasswordRecoveryModal.collectAsState()
                val notifRoomId by pendingNotificationRoomId.collectAsState()
                val openFriendsReqs by pendingOpenFriendsRequests.collectAsState()
                val startInAppUpdateSignal by pendingStartInAppUpdate.collectAsState()
                val incomingSharedUsername by pendingSharedUsernameFlow.collectAsState()
                val installerState by appUpdateInstaller.state.collectAsState()
                val privacy by settingsRepository.privacySettings.collectAsState(
                    initial = app.undertone.core.model.UserPrivacySettings(),
                )

                val notifPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission(),
                ) { _ ->
                    // SettingsScreen refreshes permission status on window focus
                }

                var selectedTabIndex by rememberSaveable { mutableIntStateOf(if (onboardingDone == true && currentUser == null) 2 else 0) }
                val initialMountedTab = remember { selectedTabIndex }
                var visitedTabs by remember { mutableStateOf(setOf(selectedTabIndex)) }
                var userSwitchedTab by rememberSaveable { mutableStateOf(false) }
                var feedExternalRefreshTrigger by remember { mutableIntStateOf(0) }
                var feedExitArmedUntilMs by remember { mutableLongStateOf(0L) }

                var hasNotificationAccess by remember {
                    mutableStateOf(PermissionHelper.hasNotificationListenerAccess(context))
                }
                var incomingRequestCount by remember { mutableIntStateOf(0) }
                var unreadChatCount by remember { mutableIntStateOf(0) }
                var isChatConversationOpen by remember { mutableStateOf(false) }
                var pendingChatRoomId by remember { mutableStateOf<String?>(null) }
                var pendingSocialSegment by remember { mutableStateOf<String?>(null) }
                var pendingSharedTrack by remember { mutableStateOf<TrackSummary?>(null) }
                var pendingPostTrack by remember { mutableStateOf<TrackSummary?>(null) }
                var sharedProfilePreview by remember { mutableStateOf<SharedProfileCard?>(null) }
                var preservedUsernameForAuth by remember { mutableStateOf<String?>(null) }
                var detectedUpdateInfo by remember { mutableStateOf<AppUpdateInfo?>(null) }
                var pendingUpdatePrompt by remember { mutableStateOf<Pair<AppUpdateInfo, Pair<UpdateImportance, Boolean>>?>(null) }

                fun maybePromptUpdate(
                    info: AppUpdateInfo,
                    minVersionRequired: Boolean,
                    snoozedVersion: String,
                    snoozeUntilMs: Long,
                    now: Long,
                ) {
                    val latestVer = info.latestVersion?.trim().orEmpty()
                    if (!info.hasUpdate && !minVersionRequired) return
                    if (latestVer.isBlank() && !minVersionRequired) return
                    val importance = classifyUpdateImportance(
                        currentVersion = BuildConfig.VERSION_NAME,
                        latestVersion = latestVer.ifBlank { BuildConfig.VERSION_NAME },
                        releaseNotes = info.releaseNotes,
                        minVersionRequired = minVersionRequired,
                    )
                    val isSnoozed = !minVersionRequired &&
                        importance != UpdateImportance.CRITICAL &&
                        snoozedVersion == latestVer &&
                        now < snoozeUntilMs
                    if (!isSnoozed) {
                        pendingUpdatePrompt = info to (importance to minVersionRequired)
                    }
                }

                // 1. Hydrate cached update info immediately so prompts never vanish across restarts
                LaunchedEffect(Unit) {
                    val cachedRaw = runCatching { userPrefs.getCachedUpdateJson() }.getOrNull()
                    if (!cachedRaw.isNullOrBlank()) {
                        val cached = runCatching {
                            updateJson.decodeFromString<AppUpdateInfo>(cachedRaw)
                        }.getOrNull()
                        if (cached != null) {
                            if (cached.currentVersion != BuildConfig.VERSION_NAME) {
                                runCatching { userPrefs.clearCachedUpdateState() }
                            } else if (cached.hasUpdate) {
                                detectedUpdateInfo = cached
                                val (_, snoozedVersion, snoozeUntilMs) = runCatching {
                                    userPrefs.getUpdatePromptState()
                                }.getOrDefault(Triple(0L, "", 0L))
                                maybePromptUpdate(
                                    info = cached,
                                    minVersionRequired = false,
                                    snoozedVersion = snoozedVersion,
                                    snoozeUntilMs = snoozeUntilMs,
                                    now = System.currentTimeMillis(),
                                )
                            }
                        }
                    }
                }

                // 2. Check on every foreground entry (3m soft cooldown) & every 20m while open
                LaunchedEffect(lifecycleOwner) {
                    lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                        delay(1_500L)
                        while (true) {
                            val now = System.currentTimeMillis()
                            val (lastCheckMs, snoozedVersion, snoozeUntilMs) = runCatching {
                                userPrefs.getUpdatePromptState()
                            }.getOrDefault(Triple(0L, "", 0L))
                            val remoteCfg = feedRepository.getRemoteConfig().getOrNull()
                            val minVersionRequired = remoteCfg != null && remoteCfg.minSupportedVersion > BuildConfig.VERSION_CODE
                            val shouldFetchNetwork = minVersionRequired || (now - lastCheckMs) >= 3 * 60_000L

                            if (shouldFetchNetwork) {
                                socialRepository.checkForAppUpdates(BuildConfig.VERSION_NAME).onSuccess { info ->
                                    runCatching {
                                        userPrefs.recordUpdateCheck(now)
                                        userPrefs.setCachedUpdateJson(
                                            if (info.hasUpdate) updateJson.encodeToString(info) else null,
                                        )
                                    }
                                    detectedUpdateInfo = info
                                    maybePromptUpdate(
                                        info = info,
                                        minVersionRequired = minVersionRequired,
                                        snoozedVersion = snoozedVersion,
                                        snoozeUntilMs = snoozeUntilMs,
                                        now = now,
                                    )
                                }
                            } else {
                                detectedUpdateInfo?.let { existing ->
                                    maybePromptUpdate(
                                        info = existing,
                                        minVersionRequired = minVersionRequired,
                                        snoozedVersion = snoozedVersion,
                                        snoozeUntilMs = snoozeUntilMs,
                                        now = now,
                                    )
                                }
                            }
                            delay(20 * 60_000L)
                        }
                    }
                }

                LaunchedEffect(startInAppUpdateSignal, detectedUpdateInfo) {
                    if (!startInAppUpdateSignal) return@LaunchedEffect
                    val info = detectedUpdateInfo
                    if (info != null && info.hasUpdate) {
                        pendingStartInAppUpdate.value = false
                        appUpdateInstaller.startUpdate(info)
                    } else {
                        socialRepository.checkForAppUpdates(BuildConfig.VERSION_NAME).onSuccess { fresh ->
                            pendingStartInAppUpdate.value = false
                            detectedUpdateInfo = fresh
                            if (fresh.hasUpdate) {
                                appUpdateInstaller.startUpdate(fresh)
                            }
                        }.onFailure {
                            pendingStartInAppUpdate.value = false
                        }
                    }
                }

                DisposableEffect(lifecycleOwner, context) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_START -> {
                                UndaBackgroundService.isAppInForeground = true
                                UndaBackgroundService.syncServiceState(context, privacy.backgroundSyncEnabled)
                            }
                            Lifecycle.Event.ON_RESUME -> {
                                hasNotificationAccess = PermissionHelper.hasNotificationListenerAccess(context)
                                appUpdateInstaller.onAppResumed()
                            }
                            Lifecycle.Event.ON_STOP -> {
                                UndaBackgroundService.isAppInForeground = false
                                UndaBackgroundService.activeOpenRoomId = null
                            }
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        UndaBackgroundService.isAppInForeground = false
                        UndaBackgroundService.activeOpenRoomId = null
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                LaunchedEffect(lifecycleOwner, currentUser?.id) {
                    if (currentUser != null) {
                        outboxRepository.flushNow()
                        if (!userSwitchedTab && onboardingDone == true && selectedTabIndex == 2 && currentRoute == "main") {
                            selectedTabIndex = 0
                            visitedTabs = visitedTabs + 0
                        }
                        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                            while (true) {
                                socialRepository.listChatRooms().onSuccess { rooms ->
                                    unreadChatCount = rooms.sumOf { it.unreadCount }
                                }
                                friendsRepository.listRequests().onSuccess { list ->
                                    incomingRequestCount = list.count { it.incoming }
                                }
                                delay(20_000L)
                            }
                        }
                    } else {
                        unreadChatCount = 0
                        incomingRequestCount = 0
                    }
                }

                LaunchedEffect(inviteCodeFromLink) {
                    if (!inviteCodeFromLink.isNullOrBlank()) {
                        friendsRepository.redeemInviteCode(inviteCodeFromLink)
                    }
                }

                val navigateToMain: (Int?) -> Unit = { tabIndex ->
                    if (tabIndex != null) {
                        userSwitchedTab = true
                        selectedTabIndex = tabIndex
                        visitedTabs = visitedTabs + tabIndex
                    }
                    val hasMain = runCatching { navController.getBackStackEntry("main") }.isSuccess
                    if (hasMain) {
                        if (currentRoute != "main") {
                            navController.popBackStack("main", inclusive = false)
                        }
                    } else {
                        navController.navigate("main") {
                            popUpTo(navController.graph.id) {
                                inclusive = true
                                saveState = false
                            }
                            launchSingleTop = true
                        }
                    }
                }

                LaunchedEffect(currentRoute, selectedTabIndex) {
                    if (currentRoute != "main" || selectedTabIndex != 0) {
                        feedExitArmedUntilMs = 0L
                    }
                }

                BackHandler(
                    enabled = currentRoute == "main" && !(selectedTabIndex == 1 && isChatConversationOpen),
                ) {
                    if (selectedTabIndex != 0) {
                        navigateToMain(0)
                    } else {
                        val now = System.currentTimeMillis()
                        if (now < feedExitArmedUntilMs) {
                            feedExitArmedUntilMs = 0L
                            if (!moveTaskToBack(true)) {
                                finish()
                            }
                        } else {
                            feedExitArmedUntilMs = now + 8_000L
                            feedExternalRefreshTrigger += 1
                        }
                    }
                }

                val safeBack: () -> Unit = {
                    if (navController.previousBackStackEntry != null) {
                        navController.popBackStack()
                    } else {
                        navigateToMain(0)
                    }
                }

                LaunchedEffect(currentUser, currentRoute, hasNotificationAccess) {
                    if (currentUser != null && (currentRoute == "auth" || (currentRoute == "onboarding" && hasNotificationAccess))) {
                        settingsRepository.setDemoModeEnabled(false)
                        settingsRepository.setOnboardingCompleted(true)
                        navigateToMain(0)
                    }
                }

                LaunchedEffect(notifRoomId) {
                    val roomId = notifRoomId ?: return@LaunchedEffect
                    pendingNotificationRoomId.value = null
                    pendingChatRoomId = roomId
                    pendingSocialSegment = "chats"
                    navigateToMain(1)
                }

                LaunchedEffect(openFriendsReqs) {
                    if (!openFriendsReqs) return@LaunchedEffect
                    pendingOpenFriendsRequests.value = false
                    pendingSocialSegment = "people"
                    navigateToMain(1)
                }

                LaunchedEffect(incomingSharedUsername, currentUser?.id) {
                    val targetUsername = incomingSharedUsername ?: preservedUsernameForAuth.takeIf { currentUser != null } ?: return@LaunchedEffect
                    socialRepository.getProfileByUsername(targetUsername).onSuccess { card ->
                        pendingSharedUsernameFlow.value = null
                        if (currentUser != null) {
                            preservedUsernameForAuth = null
                            sharedProfilePreview = null
                            navController.navigate("profile/${card.id}")
                        } else {
                            sharedProfilePreview = card
                        }
                    }.onFailure {
                        pendingSharedUsernameFlow.value = null
                        preservedUsernameForAuth = null
                    }
                }

                val openDmWith: (String) -> Unit = { friendId ->
                    scope.launch {
                        socialRepository.openOrCreateDm(friendId).onSuccess { roomId ->
                            pendingChatRoomId = roomId
                            navigateToMain(1)
                        }
                    }
                }

                val shareTrackToChat: (TrackSummary) -> Unit = { track ->
                    pendingSharedTrack = track
                    navigateToMain(1)
                }

                val postTrackToFeed: (TrackSummary) -> Unit = { track ->
                    pendingPostTrack = track
                    navigateToMain(0)
                }

                val tabs = remember {
                    listOf(
                        BottomTab("feed", "Feed", Icons.Rounded.Home),
                        BottomTab("friends", "Friends", Icons.Rounded.Group),
                        BottomTab("profile_me", "Profile", Icons.Rounded.Person),
                        BottomTab("settings", "Settings", Icons.Rounded.Settings),
                    )
                }

                val showBottomBar = (currentRoute == "main" && !(selectedTabIndex == 1 && isChatConversationOpen)) ||
                    currentRoute?.startsWith("profile/") == true

                val viewedProfileUserId = if (currentRoute?.startsWith("profile/") == true) {
                    backStack?.arguments?.getString("userId")
                } else {
                    null
                }
                val activeTabIndex = when {
                    currentRoute == "main" -> selectedTabIndex
                    viewedProfileUserId != null && viewedProfileUserId == currentUser?.id -> 2
                    else -> null
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(UndertoneBg),
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = startDest,
                        enterTransition = {
                            slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 6 } +
                                fadeIn(tween(180))
                        },
                        exitTransition = {
                            slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { -it / 10 } +
                                fadeOut(tween(180))
                        },
                        popEnterTransition = {
                            slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { -it / 10 } +
                                fadeIn(tween(180))
                        },
                        popExitTransition = {
                            slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 6 } +
                                fadeOut(tween(180))
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding(),
                    ) {
                        composable("onboarding") {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .navigationBarsPadding(),
                            ) {
                                OnboardingScreen(
                                    authRepository = authRepository,
                                    settingsRepository = settingsRepository,
                                    onComplete = { navigateToMain(0) },
                                    onContinueWithoutAccount = { navigateToMain(2) },
                                    onOpenDetectionLab = { navController.navigate("lab") },
                                    externalAuthError = externalAuthError,
                                    onConsumeExternalAuthError = { pendingAuthError.value = null },
                                )
                            }
                        }
                        composable("auth") {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .navigationBarsPadding(),
                            ) {
                                OnboardingScreen(
                                    authRepository = authRepository,
                                    settingsRepository = settingsRepository,
                                    onComplete = { navigateToMain(0) },
                                    onContinueWithoutAccount = { navigateToMain(2) },
                                    onOpenDetectionLab = { navController.navigate("lab") },
                                    startAtAuth = true,
                                    onBack = safeBack,
                                    externalAuthError = externalAuthError,
                                    onConsumeExternalAuthError = { pendingAuthError.value = null },
                                )
                            }
                        }
                        composable("main") {
                            val density = LocalDensity.current
                            val slidePx = remember(density) { with(density) { 18.dp.toPx() } }
                            val myUserId = currentUser?.id ?: "local-me"

                            Box(modifier = Modifier.fillMaxSize()) {
                                for (index in tabs.indices) {
                                    if (index !in visitedTabs) continue
                                    key(index) {
                                        var hasAppeared by remember { mutableStateOf(index == initialMountedTab) }
                                        LaunchedEffect(Unit) {
                                            hasAppeared = true
                                        }
                                        val isActive = selectedTabIndex == index
                                        val effectiveActive = isActive && hasAppeared
                                        val animAlpha by animateFloatAsState(
                                            targetValue = if (effectiveActive) 1f else 0f,
                                            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                                            label = "tab_alpha_$index",
                                        )
                                        val animOffsetPx by animateFloatAsState(
                                            targetValue = when {
                                                effectiveActive -> 0f
                                                index < selectedTabIndex -> -slidePx
                                                else -> slidePx
                                            },
                                            animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                                            label = "tab_offset_$index",
                                        )

                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .zIndex(if (isActive) 1f else 0f)
                                                .offset {
                                                    IntOffset(
                                                        x = if (!isActive && animAlpha <= 0.001f) 100_000 else animOffsetPx.roundToInt(),
                                                        y = 0,
                                                    )
                                                }
                                                .graphicsLayer { alpha = animAlpha },
                                        ) {
                                            when (index) {
                                                0 -> FeedScreen(
                                                    feedRepository = feedRepository,
                                                    settingsRepository = settingsRepository,
                                                    previewPlayer = previewPlayer,
                                                    unknownPackages = unknownPackages,
                                                    onClassifyUnknownPackage = { pkg, allowed ->
                                                        coordinator.markPackageClassified(pkg, allowed)
                                                        scope.launch { settingsRepository.setPackageOverride(pkg, pkg, allowed) }
                                                    },
                                                    onOpenProfile = { userId -> navController.navigate("profile/$userId") },
                                                    isBackendConfigured = authRepository.isBackendConfigured,
                                                    onConnectAccount = { navController.navigate("auth") },
                                                    hasNotificationAccess = hasNotificationAccess,
                                                    onOpenNotificationSettings = {
                                                        PermissionHelper.openNotificationListenerSettings(context)
                                                    },
                                                    onOpenFriends = { navigateToMain(1) },
                                                    isSignedIn = currentUser != null,
                                                    socialRepository = socialRepository,
                                                    friendsRepository = friendsRepository,
                                                    currentUserId = currentUser?.id,
                                                    onShareTrackToChat = shareTrackToChat,
                                                    pendingPostTrack = pendingPostTrack,
                                                    onConsumePendingPostTrack = { pendingPostTrack = null },
                                                    externalRefreshTrigger = feedExternalRefreshTrigger,
                                                )
                                                1 -> SocialHubScreen(
                                                    socialRepository = socialRepository,
                                                    friendsRepository = friendsRepository,
                                                    feedRepository = feedRepository,
                                                    settingsRepository = settingsRepository,
                                                    previewPlayer = previewPlayer,
                                                    currentUserId = currentUser?.id,
                                                    isSignedIn = currentUser != null,
                                                    initialRoomId = pendingChatRoomId,
                                                    onRoomOpened = {
                                                        UndaBackgroundService.activeOpenRoomId = pendingChatRoomId
                                                        pendingChatRoomId = null
                                                    },
                                                    initialSegment = pendingSocialSegment,
                                                    onSegmentOpened = { pendingSocialSegment = null },
                                                    pendingSharedTrack = pendingSharedTrack,
                                                    onConsumePendingSharedTrack = { pendingSharedTrack = null },
                                                    unreadChatCount = unreadChatCount,
                                                    onUnreadCountChanged = { unreadChatCount = it },
                                                    onRequestsCountChanged = { incomingRequestCount = it },
                                                    onConversationOpenChange = { open ->
                                                        isChatConversationOpen = open
                                                        if (!open) UndaBackgroundService.activeOpenRoomId = null
                                                    },
                                                    onOpenProfile = { userId -> navController.navigate("profile/$userId") },
                                                    onOpenAuth = { navController.navigate("auth") },
                                                )
                                                2 -> ProfileScreen(
                                                    userId = myUserId,
                                                    friendsRepository = friendsRepository,
                                                    previewPlayer = previewPlayer,
                                                    settingsRepository = settingsRepository,
                                                    isOwnProfile = true,
                                                    onBack = null,
                                                    labSnapshot = labSnapshot,
                                                    hasNotificationAccess = hasNotificationAccess,
                                                    onOpenNotificationSettings = {
                                                        PermissionHelper.openNotificationListenerSettings(context)
                                                    },
                                                    onRemoveFriend = null,
                                                    onBlockUser = null,
                                                    onRelationshipChanged = null,
                                                    currentUserId = myUserId,
                                                    isSignedIn = currentUser != null,
                                                    onOpenAuth = { navController.navigate("auth") },
                                                    socialRepository = socialRepository,
                                                    onShareTrackToChat = shareTrackToChat,
                                                    onPostTrackToFeed = postTrackToFeed,
                                                )
                                                3 -> SettingsScreen(
                                                    settingsRepository = settingsRepository,
                                                    authRepository = authRepository,
                                                    onOpenDetectionLab = { navController.navigate("lab") },
                                                    onOpenAuth = { navController.navigate("auth") },
                                                    socialRepository = socialRepository,
                                                    currentVersionName = BuildConfig.VERSION_NAME,
                                                    onRequestNotificationPermission = {
                                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                                        }
                                                    },
                                                    onBackgroundSyncToggled = { enabled ->
                                                        UndaBackgroundService.syncServiceState(context, enabled)
                                                    },
                                                    onOpenAdminConsole = {
                                                        navController.navigate("admin")
                                                    },
                                                    detectedUpdateInfo = detectedUpdateInfo,
                                                    onUpdateDetected = { fresh ->
                                                        detectedUpdateInfo = fresh
                                                        scope.launch {
                                                            userPrefs.recordUpdateCheck(System.currentTimeMillis())
                                                            userPrefs.setCachedUpdateJson(
                                                                if (fresh.hasUpdate) updateJson.encodeToString(fresh) else null,
                                                            )
                                                        }
                                                    },
                                                    updateInstallerState = installerState,
                                                    onInstallUpdate = { info -> appUpdateInstaller.startUpdate(info) },
                                                    onCancelUpdate = { appUpdateInstaller.cancelOrDismiss() },
                                                    onOpenInstallPermissionSettings = { appUpdateInstaller.openInstallPermissionSettings() },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        composable(
                            route = "profile/{userId}",
                            arguments = listOf(navArgument("userId") { type = NavType.StringType }),
                        ) { entry ->
                            val userId = entry.arguments?.getString("userId").orEmpty()
                            val isMe = userId == currentUser?.id
                            ProfileScreen(
                                userId = userId,
                                friendsRepository = friendsRepository,
                                previewPlayer = previewPlayer,
                                settingsRepository = settingsRepository,
                                isOwnProfile = isMe,
                                onBack = safeBack,
                                labSnapshot = if (isMe) labSnapshot else DetectionLabSnapshot(),
                                hasNotificationAccess = hasNotificationAccess,
                                onOpenNotificationSettings = {
                                    PermissionHelper.openNotificationListenerSettings(context)
                                },
                                onRemoveFriend = if (!isMe) {
                                    { friendsRepository.removeFriend(userId) }
                                } else {
                                    null
                                },
                                onBlockUser = if (!isMe) {
                                    { friendsRepository.blockUser(userId) }
                                } else {
                                    null
                                },
                                onRelationshipChanged = safeBack,
                                currentUserId = currentUser?.id ?: "local-me",
                                isSignedIn = currentUser != null,
                                onOpenAuth = { navController.navigate("auth") },
                                socialRepository = socialRepository,
                                onMessageUser = if (!isMe) openDmWith else null,
                                onSendFriendRequest = if (!isMe) {
                                    { username -> friendsRepository.sendFriendRequest(username) }
                                } else {
                                    null
                                },
                                onShareTrackToChat = shareTrackToChat,
                                onPostTrackToFeed = postTrackToFeed,
                            )
                        }
                        composable("lab") {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .navigationBarsPadding(),
                            ) {
                                DetectionLabScreen(
                                    coordinator = coordinator,
                                    onBack = safeBack,
                                )
                            }
                        }
                        composable("admin") {
                            AdminConsoleScreen(
                                socialRepository = socialRepository,
                                outboxRepository = outboxRepository,
                                settingsRepository = settingsRepository,
                                onBack = safeBack,
                                onOpenProfile = { uid -> navController.navigate("profile/$uid") },
                                onPreviewUpdatePrompt = { importance ->
                                    pendingUpdatePrompt = AppUpdateInfo(
                                        currentVersion = BuildConfig.VERSION_NAME,
                                        latestVersion = "0.9.9-preview",
                                        hasUpdate = true,
                                        releaseNotes = "Previewing how the ${importance.name.lowercase()} update prompt looks in Unda.",
                                    ) to (importance to false)
                                },
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = showBottomBar,
                        enter = fadeIn(tween(180)) + slideInVertically(tween(200, easing = FastOutSlowInEasing)) { it / 2 },
                        exit = fadeOut(tween(140)) + slideOutVertically(tween(180, easing = FastOutSlowInEasing)) { it / 2 },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    ) {
                        UndertoneFloatingPillDock(
                            tabs = tabs,
                            activeIndex = activeTabIndex,
                            incomingRequestCount = incomingRequestCount,
                            unreadChatCount = unreadChatCount,
                            onSelectTab = { index -> navigateToMain(index) },
                        )
                    }

                    if (installerState !is InAppUpdateState.Idle) {
                        val state = installerState
                        val dockPadding = if (showBottomBar) 82.dp else 14.dp
                        when (state) {
                            is InAppUpdateState.Downloading -> {
                                Surface(
                                    color = UndertoneSurfaceHigh,
                                    shape = RoundedCornerShape(UndertoneRadius.Card),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                                    shadowElevation = 10.dp,
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .navigationBarsPadding()
                                        .padding(start = 14.dp, end = 14.dp, bottom = dockPadding)
                                        .fillMaxWidth()
                                        .zIndex(22f),
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Text(
                                                text = "Downloading Unda v${state.version}...",
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    color = UndertoneTextPrimary,
                                                    fontWeight = FontWeight.Medium,
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(UndertoneRadius.Pill))
                                                    .clickable { appUpdateInstaller.cancelOrDismiss() }
                                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                            ) {
                                                Text(
                                                    text = "Cancel",
                                                    style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                                                )
                                            }
                                        }
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(4.dp)
                                                .clip(RoundedCornerShape(UndertoneRadius.Pill))
                                                .background(UndertoneBg),
                                        ) {
                                            val frac = (state.progress ?: 0.25f).coerceIn(0f, 1f)
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(frac)
                                                    .fillMaxHeight()
                                                    .clip(RoundedCornerShape(UndertoneRadius.Pill))
                                                    .background(UndertonePrimary),
                                            )
                                        }
                                        val downMb = String.format(Locale.US, "%.1f", state.downloadedBytes / 1_048_576.0)
                                        val metaText = if (state.totalBytes > 0L) {
                                            val totalMb = String.format(Locale.US, "%.1f", state.totalBytes / 1_048_576.0)
                                            val pct = ((state.progress ?: 0f) * 100f).roundToInt()
                                            "$downMb / $totalMb MB · $pct%"
                                        } else {
                                            "$downMb MB downloaded"
                                        }
                                        Text(
                                            text = metaText,
                                            style = UndertoneMonoStyle.copy(fontSize = 10.sp, color = UndertonePrimary),
                                        )
                                    }
                                }
                            }
                            is InAppUpdateState.Verifying -> {
                                Surface(
                                    color = UndertoneSurfaceHigh,
                                    shape = RoundedCornerShape(UndertoneRadius.Card),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                                    shadowElevation = 10.dp,
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .navigationBarsPadding()
                                        .padding(start = 14.dp, end = 14.dp, bottom = dockPadding)
                                        .fillMaxWidth()
                                        .zIndex(22f),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    ) {
                                        androidx.compose.material3.CircularProgressIndicator(
                                            color = UndertonePrimary,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Verifying SHA-256 & package...",
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    color = UndertoneTextPrimary,
                                                    fontWeight = FontWeight.Medium,
                                                ),
                                            )
                                            Text(
                                                text = "v${state.version}",
                                                style = UndertoneMonoStyle.copy(fontSize = 9.sp, color = UndertoneTextTertiary),
                                            )
                                        }
                                    }
                                }
                            }
                            is InAppUpdateState.NeedsInstallPermission -> {
                                UndertoneModal(
                                    onDismissRequest = { appUpdateInstaller.cancelOrDismiss() },
                                    eyebrow = "ONE-TIME PERMISSION",
                                    title = "Allow Unda to install updates",
                                    confirmLabel = "Allow",
                                    dismissLabel = "Cancel",
                                    onConfirm = { appUpdateInstaller.openInstallPermissionSettings() },
                                ) {
                                    Text(
                                        text = "Grant permission once so updates install directly without browser downloads or leftover APK files.",
                                        style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                                    )
                                }
                            }
                            is InAppUpdateState.Installing,
                            is InAppUpdateState.AwaitingUserConfirmation,
                            -> {
                                val ver = if (state is InAppUpdateState.Installing) state.version else (state as InAppUpdateState.AwaitingUserConfirmation).version
                                Surface(
                                    color = UndertoneSurfaceHigh,
                                    shape = RoundedCornerShape(UndertoneRadius.Card),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                                    shadowElevation = 10.dp,
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .navigationBarsPadding()
                                        .padding(start = 14.dp, end = 14.dp, bottom = dockPadding)
                                        .fillMaxWidth()
                                        .zIndex(22f),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    ) {
                                        androidx.compose.material3.CircularProgressIndicator(
                                            color = UndertonePrimary,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Installing Unda v$ver...",
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    color = UndertoneTextPrimary,
                                                    fontWeight = FontWeight.Medium,
                                                ),
                                            )
                                            Text(
                                                text = "Confirm the Android system prompt to finish.",
                                                style = UndertoneMonoStyle.copy(fontSize = 9.sp, color = UndertoneTextSecondary),
                                            )
                                        }
                                    }
                                }
                            }
                            is InAppUpdateState.Failed -> {
                                UndertoneModal(
                                    onDismissRequest = { appUpdateInstaller.cancelOrDismiss() },
                                    eyebrow = "UPDATE ERROR",
                                    title = "Could not install v${state.version}",
                                    confirmLabel = "Retry",
                                    dismissLabel = "Close",
                                    onConfirm = {
                                        val info = detectedUpdateInfo
                                        if (info != null) {
                                            appUpdateInstaller.startUpdate(info)
                                        } else {
                                            appUpdateInstaller.cancelOrDismiss()
                                        }
                                    },
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text(
                                            text = state.message,
                                            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                                        )
                                        state.fallbackUrl?.takeIf { it.isNotBlank() }?.let { url ->
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(UndertoneRadius.Pill))
                                                    .background(UndertoneSurface)
                                                    .clickable {
                                                        runCatching {
                                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                                        }
                                                    }
                                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                            ) {
                                                Text(
                                                    text = "Open on GitHub",
                                                    style = UndertoneMonoStyle.copy(fontSize = 10.sp, color = UndertonePrimary),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            InAppUpdateState.Idle -> Unit
                        }
                    } else pendingUpdatePrompt?.let { (info, meta) ->
                        val (importance, isForced) = meta
                        val latestLabel = info.latestVersion?.removePrefix("v")?.takeIf { it.isNotBlank() } ?: "new"
                        val openUpdate: () -> Unit = {
                            if (!isForced) pendingUpdatePrompt = null
                            appUpdateInstaller.startUpdate(info)
                        }
                        val snoozeLater: () -> Unit = {
                            pendingUpdatePrompt = null
                            val ver = info.latestVersion?.trim().orEmpty()
                            if (ver.isNotBlank() && importance != UpdateImportance.CRITICAL) {
                                val snoozeMs = when (importance) {
                                    UpdateImportance.RECOMMENDED -> 3L * 24 * 3_600_000L
                                    UpdateImportance.MINOR -> 7L * 24 * 3_600_000L
                                    UpdateImportance.CRITICAL -> 0L
                                }
                                scope.launch {
                                    userPrefs.snoozeUpdate(ver, System.currentTimeMillis() + snoozeMs)
                                }
                            }
                        }

                        if (importance == UpdateImportance.CRITICAL) {
                            UndertoneModal(
                                onDismissRequest = { if (!isForced) snoozeLater() },
                                eyebrow = if (isForced) "REQUIRED UPDATE" else "IMPORTANT UPDATE",
                                title = "Unda v$latestLabel",
                                confirmLabel = "Update now",
                                dismissLabel = if (isForced) "" else "Later",
                                onConfirm = openUpdate,
                            ) {
                                Text(
                                    text = info.releaseNotes.trim().take(240).ifBlank {
                                        "An important update is ready for Unda with fixes and improvements."
                                    },
                                    style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                                )
                            }
                        } else {
                            // Subtle non-intrusive floating pill bar right above the dock
                            Surface(
                                color = UndertoneSurfaceHigh,
                                shape = RoundedCornerShape(UndertoneRadius.Card),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                                shadowElevation = 10.dp,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .navigationBarsPadding()
                                    .padding(
                                        start = 14.dp,
                                        end = 14.dp,
                                        bottom = if (showBottomBar) 82.dp else 14.dp,
                                    )
                                    .fillMaxWidth()
                                    .zIndex(20f),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "v$latestLabel available",
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                color = UndertoneTextPrimary,
                                                fontWeight = FontWeight.Medium,
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = if (importance == UpdateImportance.RECOMMENDED) "Recommended update" else "Minor update",
                                            style = UndertoneMonoStyle.copy(
                                                fontSize = 9.sp,
                                                color = if (importance == UpdateImportance.RECOMMENDED) UndertonePrimary else UndertoneTextTertiary,
                                            ),
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(UndertoneRadius.Pill))
                                            .clickable(onClick = snoozeLater)
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                    ) {
                                        Text(
                                            text = "Later",
                                            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(UndertoneRadius.Pill))
                                            .background(UndertonePrimary)
                                            .clickable(onClick = openUpdate)
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                    ) {
                                        Text(
                                            text = "Update",
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                color = UndertoneOnPrimary,
                                                fontWeight = FontWeight.SemiBold,
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    sharedProfilePreview?.let { card ->
                        UndertoneModal(
                            onDismissRequest = { sharedProfilePreview = null },
                            eyebrow = "UNDA PROFILE",
                            title = card.displayName?.takeIf { it.isNotBlank() } ?: "@${card.username}",
                            confirmLabel = "Sign in to add @${card.username}",
                            dismissLabel = "Close",
                            onConfirm = {
                                preservedUsernameForAuth = card.username
                                sharedProfilePreview = null
                                navController.navigate("auth")
                            },
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "@${card.username}",
                                    style = UndertoneMonoStyle.copy(color = UndertonePrimary),
                                )
                                if (card.bio.isNotBlank()) {
                                    Text(
                                        text = card.bio,
                                        style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                                    )
                                }
                                card.anthem?.let { anthem ->
                                    Text(
                                        text = "PINNED SONG: ${anthem.track.title} — ${anthem.track.artist}",
                                        style = UndertoneMonoStyle.copy(fontSize = 11.sp, color = UndertoneTextPrimary),
                                    )
                                }
                                if (card.favoriteTracks.isNotEmpty()) {
                                    Text(
                                        text = "Favorites: ${card.favoriteTracks.joinToString(", ") { it.title }}",
                                        style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextTertiary),
                                    )
                                }
                            }
                        }
                    }

                    if (recoveryModalVisible) {
                        var newPassword by remember { mutableStateOf("") }
                        var confirmPassword by remember { mutableStateOf("") }
                        var recoveryError by remember { mutableStateOf<String?>(null) }
                        var isSavingPassword by remember { mutableStateOf(false) }

                        UndertoneModal(
                            onDismissRequest = { if (!isSavingPassword) showPasswordRecoveryModal.value = false },
                            eyebrow = "ACCOUNT",
                            title = "Set a new password",
                            confirmLabel = if (isSavingPassword) "Saving..." else "Save password",
                            dismissLabel = "Cancel",
                            confirmEnabled = !isSavingPassword && newPassword.length >= 6 && newPassword == confirmPassword,
                            onConfirm = {
                                scope.launch {
                                    isSavingPassword = true
                                    recoveryError = null
                                    authRepository.updatePassword(newPassword)
                                        .onSuccess {
                                            showPasswordRecoveryModal.value = false
                                        }
                                        .onFailure { err ->
                                            recoveryError = err.message ?: "Could not update password."
                                        }
                                    isSavingPassword = false
                                }
                            },
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = "Choose a new password (at least 6 characters) for your Unda account.",
                                    style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                                )
                                RecoveryPasswordField(
                                    placeholder = "New password",
                                    value = newPassword,
                                    onValueChange = { newPassword = it; recoveryError = null },
                                )
                                RecoveryPasswordField(
                                    placeholder = "Confirm new password",
                                    value = confirmPassword,
                                    onValueChange = { confirmPassword = it; recoveryError = null },
                                )
                                if (confirmPassword.isNotEmpty() && newPassword != confirmPassword) {
                                    Text(
                                        text = "Passwords do not match.",
                                        style = UndertoneMonoStyle.copy(color = UndertoneError, fontSize = 11.sp),
                                    )
                                }
                                recoveryError?.let { err ->
                                    Text(
                                        text = err,
                                        style = UndertoneMonoStyle.copy(color = UndertoneError, fontSize = 11.sp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAuthIntent(intent)
        handleNavigationIntent(intent)
    }

    private fun handleNavigationIntent(intent: Intent?) {
        if (intent == null) return
        val roomId = intent.getStringExtra(UndaBackgroundService.EXTRA_OPEN_ROOM_ID)
        if (!roomId.isNullOrBlank()) {
            pendingNotificationRoomId.value = roomId
        }
        if (intent.getBooleanExtra(UndaBackgroundService.EXTRA_OPEN_FRIENDS_REQUESTS, false)) {
            pendingOpenFriendsRequests.value = true
        }
        if (intent.getBooleanExtra(UndaBackgroundService.EXTRA_OPEN_IN_APP_UPDATE, false)) {
            pendingStartInAppUpdate.value = true
        }
        extractSharedUsername(intent)?.let { username ->
            pendingSharedUsernameFlow.value = username
        }
    }

    private fun extractSharedUsername(intent: Intent?): String? {
        val data = intent?.data ?: return null
        val path = data.path.orEmpty()
        if (data.scheme == "unda" && data.host == "u") {
            return path.trim('/').removePrefix("@").takeIf { it.isNotBlank() }
        }
        if (data.host == "viching16.github.io" && path.startsWith("/unda/u/")) {
            return path.removePrefix("/unda/u/").trim('/').removePrefix("@").takeIf { it.isNotBlank() }
        }
        if ((data.host == "unda.github.io" || data.host == "undertone.github.io") && path.startsWith("/u/")) {
            return path.removePrefix("/u/").trim('/').removePrefix("@").takeIf { it.isNotBlank() }
        }
        return null
    }

    private fun handleAuthIntent(intent: Intent?) {
        val uriStr = intent?.dataString ?: return
        if (
            uriStr.startsWith("unda://login-callback", ignoreCase = true) ||
            uriStr.startsWith("undertone://login-callback", ignoreCase = true)
        ) {
            if (
                "access_token=" in uriStr ||
                "token_hash=" in uriStr ||
                "token=" in uriStr ||
                "error=" in uriStr ||
                "error_description=" in uriStr
            ) {
                lifecycleScope.launch {
                    authRepository.importAuthCallback(uriStr)
                        .onSuccess { isRecovery ->
                            pendingAuthError.value = null
                            settingsRepository.setDemoModeEnabled(false)
                            if (PermissionHelper.hasNotificationListenerAccess(this@MainActivity)) {
                                settingsRepository.setOnboardingCompleted(true)
                            }
                            if (isRecovery) {
                                showPasswordRecoveryModal.value = true
                            }
                        }
                        .onFailure { err ->
                            pendingAuthError.value = err.message
                        }
                }
                return
            }
        }
        supabaseHolder.client?.handleDeeplinks(intent) {
            lifecycleScope.launch {
                settingsRepository.setDemoModeEnabled(false)
                settingsRepository.setOnboardingCompleted(true)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        if (!previewPlayer.state.value.isPlaying) {
            previewPlayer.release()
        }
    }

    private fun extractInviteCode(intent: Intent?): String? {
        val data = intent?.data ?: return null
        val path = data.path.orEmpty()
        if (data.scheme == "unda" && data.host == "invite") {
            return path.trim('/').takeIf { it.isNotBlank() }
        }
        if (data.host == "viching16.github.io" && path.startsWith("/unda/i/")) {
            return path.removePrefix("/unda/i/").trim('/').takeIf { it.isNotBlank() }
        }
        if ((data.host == "unda.github.io" || data.host == "undertone.github.io") && path.startsWith("/i/")) {
            return path.removePrefix("/i/").trim('/').takeIf { it.isNotBlank() }
        }
        return null
    }
}

@Composable
private fun UndertoneFloatingPillDock(
    tabs: List<BottomTab>,
    activeIndex: Int?,
    incomingRequestCount: Int,
    unreadChatCount: Int = 0,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var lastActiveIndex by remember { mutableIntStateOf(activeIndex ?: 0) }
    if (activeIndex != null) {
        lastActiveIndex = activeIndex
    }
    val pillAlpha by animateFloatAsState(
        targetValue = if (activeIndex != null) 1f else 0f,
        animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
        label = "dock_pill_alpha",
    )

    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.55f to UndertoneBg.copy(alpha = 0.72f),
                    1f to UndertoneBg.copy(alpha = 0.94f),
                ),
            )
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Surface(
            tonalElevation = 0.dp,
            shadowElevation = 14.dp,
            shape = RoundedCornerShape(UndertoneRadius.Pill),
            color = UndertoneSurface,
            border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.05f)),
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp),
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp),
            ) {
                val tabWidth = maxWidth / tabs.size.coerceAtLeast(1)
                val pillOffset by animateDpAsState(
                    targetValue = tabWidth * lastActiveIndex,
                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                    label = "dock_pill_offset",
                )

                // Sliding sage-dim pill backing behind the active tab
                Box(
                    modifier = Modifier
                        .offset(x = pillOffset)
                        .width(tabWidth)
                        .fillMaxHeight()
                        .graphicsLayer { alpha = pillAlpha }
                        .clip(RoundedCornerShape(UndertoneRadius.Pill))
                        .background(UndertoneAccentMuted),
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    tabs.forEachIndexed { index, tab ->
                        val isSelected = activeIndex == index
                        val iconTint by animateColorAsState(
                            targetValue = if (isSelected) UndertonePrimary else UndertoneTextTertiary,
                            animationSpec = tween(durationMillis = 160),
                            label = "dock_icon_tint",
                        )
                        val labelColor by animateColorAsState(
                            targetValue = if (isSelected) UndertonePrimary else UndertoneTextSecondary,
                            animationSpec = tween(durationMillis = 160),
                            label = "dock_label_color",
                        )
                        val interactionSource = remember { MutableInteractionSource() }

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(UndertoneRadius.Pill))
                                .semantics { selected = isSelected }
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null,
                                    role = Role.Tab,
                                    onClick = { onSelectTab(index) },
                                ),
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = tab.label,
                                        tint = iconTint,
                                        modifier = Modifier.size(19.dp),
                                    )
                                    val badgeCount = when (tab.route) {
                                        "friends" -> incomingRequestCount + unreadChatCount
                                        else -> 0
                                    }
                                    if (badgeCount > 0) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .offset(x = 8.dp, y = (-5).dp)
                                                .clip(RoundedCornerShape(UndertoneRadius.Pill))
                                                .background(UndertonePrimary)
                                                .padding(horizontal = 4.dp, vertical = 1.dp),
                                        ) {
                                            Text(
                                                text = if (badgeCount > 9) "9+" else badgeCount.toString(),
                                                style = UndertoneMonoStyle.copy(
                                                    color = UndertoneOnPrimary,
                                                    fontSize = 8.sp,
                                                    lineHeight = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                ),
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = tab.label,
                                    style = UndertoneLabelStyle.copy(
                                        color = labelColor,
                                        fontSize = 10.sp,
                                        lineHeight = 12.sp,
                                        letterSpacing = 0.2.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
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
}

@Composable
private fun RecoveryPasswordField(
    placeholder: String,
    value: String,
    onValueChange: (String) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(UndertoneRadius.Control))
            .background(UndertoneSurfaceHigh)
            .padding(horizontal = 12.dp, vertical = 12.dp),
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
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = UndertoneTextPrimary),
                cursorBrush = SolidColor(UndertonePrimary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
