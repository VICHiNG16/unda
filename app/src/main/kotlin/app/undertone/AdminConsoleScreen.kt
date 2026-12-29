package app.undertone

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.undertone.core.detection.PermissionHelper
import app.undertone.core.domain.repository.OutboxRepository
import app.undertone.core.domain.repository.SettingsRepository
import app.undertone.core.domain.repository.SocialRepository
import app.undertone.core.model.AdminDashboardData
import app.undertone.core.model.StreamingPlatform
import app.undertone.core.model.UpdateImportance
import app.undertone.core.model.UserPrivacySettings
import app.undertone.core.ui.OndaPillChip
import app.undertone.core.ui.OndaTextInput
import app.undertone.core.ui.UndertoneAccentMuted
import app.undertone.core.ui.UndertoneBg
import app.undertone.core.ui.UndertoneCircleIconButton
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
import app.undertone.core.ui.UndertoneSearchField
import app.undertone.core.ui.UndertoneSurface
import app.undertone.core.ui.UndertoneSurfaceHigh
import app.undertone.core.ui.UndertoneTextPrimary
import app.undertone.core.ui.UndertoneTextSecondary
import app.undertone.core.ui.UndertoneTextTertiary
import app.undertone.core.ui.UndertoneWarning
import app.undertone.core.ui.UndertoneWarningMuted
import app.undertone.core.ui.formatRelativeTimeCompact
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

private enum class AdminConsoleTab(val key: String, val label: String) {
    FREE_TIER("free_tier", "Free Tier"),
    PULSE("pulse", "Pulse"),
    TEST_LAB("test_lab", "Test Lab"),
    INBOX("inbox", "Inbox"),
    USERS_CONFIG("users_config", "Users & Config"),
}

@Composable
fun AdminConsoleScreen(
    socialRepository: SocialRepository,
    outboxRepository: OutboxRepository,
    settingsRepository: SettingsRepository,
    onBack: () -> Unit,
    onOpenProfile: (String) -> Unit,
    onPreviewUpdatePrompt: (UpdateImportance) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val privacy by settingsRepository.privacySettings.collectAsState(initial = UserPrivacySettings())

    var activeTab by rememberSaveable { mutableStateOf(AdminConsoleTab.FREE_TIER.key) }
    var data by remember { mutableStateOf<AdminDashboardData?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var toastMsg by remember { mutableStateOf<String?>(null) }
    var toastIsError by remember { mutableStateOf(false) }
    var busyKey by remember { mutableStateOf<String?>(null) }
    var lastPingMs by remember { mutableStateOf<Long?>(null) }

    // Free-Tier Simulator state
    var simUsers by rememberSaveable { mutableIntStateOf(250) }
    var simListensPerDay by rememberSaveable { mutableIntStateOf(40) }
    var simRetentionDays by rememberSaveable { mutableIntStateOf(30) }

    // Test Lab state
    var ghPingMs by remember { mutableStateOf<Long?>(null) }
    var ghLatestVersion by remember { mutableStateOf<String?>(null) }
    var simTrackTitle by remember { mutableStateOf("Midnight City") }
    var simTrackArtist by remember { mutableStateOf("M83") }
    var simPlatform by remember { mutableStateOf("spotify") }
    var isBenchmarking by remember { mutableStateOf(false) }

    // Inbox filter
    var feedbackFilter by rememberSaveable { mutableStateOf("all") }

    // Users & Config state
    var userSearch by remember { mutableStateOf("") }
    var minVersionText by remember { mutableStateOf("1") }
    var killSwitch by remember { mutableStateOf(false) }
    var killSwitchMessage by remember { mutableStateOf("") }

    fun notify(msg: String, isError: Boolean = false) {
        toastMsg = msg
        toastIsError = isError
    }

    suspend fun loadDashboard() {
        isLoading = true
        errorMessage = null
        val start = SystemClock.elapsedRealtime()
        socialRepository.getAdminDashboard()
            .onSuccess { d ->
                lastPingMs = SystemClock.elapsedRealtime() - start
                data = d
                minVersionText = d.appConfig.minSupportedVersion.toString()
                killSwitch = d.appConfig.killSwitch
                killSwitchMessage = d.appConfig.killSwitchMessage.orEmpty()
            }
            .onFailure { err ->
                errorMessage = err.message ?: "Failed to load developer console."
            }
        isLoading = false
    }

    LaunchedEffect(Unit) {
        loadDashboard()
    }

    val subtitleText = buildString {
        append("v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        lastPingMs?.let { append(" · ${it}ms") } ?: append(" · supabase")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(UndertoneBg)
            .navigationBarsPadding(),
    ) {
        UndertoneHeader(
            title = "Developer Console",
            subtitle = subtitleText,
            isLive = (data?.metrics?.liveNow ?: 0) > 0,
            showStatusDot = data != null,
            onBack = onBack,
            actions = {
                UndertoneCircleIconButton(
                    onClick = { scope.launch { loadDashboard() } },
                    icon = Icons.Rounded.Refresh,
                    contentDescription = "Refresh telemetry",
                )
            },
        )

        // Scrollable tab strip
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            val openInbox = (data?.metrics?.openFeedback ?: 0) + (data?.metrics?.openAlerts ?: 0)
            AdminConsoleTab.entries.forEach { tab ->
                val label = if (tab == AdminConsoleTab.INBOX && openInbox > 0) {
                    "${tab.label} ($openInbox)"
                } else {
                    tab.label
                }
                OndaPillChip(
                    label = label,
                    selected = activeTab == tab.key,
                    onClick = { activeTab = tab.key },
                )
            }
        }

        toastMsg?.let { msg ->
            Surface(
                color = if (toastIsError) UndertoneErrorMuted else UndertoneAccentMuted,
                shape = RoundedCornerShape(UndertoneRadius.Control),
                border = BorderStroke(
                    1.dp,
                    if (toastIsError) UndertoneError.copy(alpha = 0.35f) else UndertonePrimary.copy(alpha = 0.3f),
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clickable { toastMsg = null },
            ) {
                Text(
                    text = msg,
                    style = UndertoneMonoStyle.copy(
                        fontSize = 11.sp,
                        color = if (toastIsError) UndertoneError else UndertonePrimary,
                    ),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }

        when {
            isLoading && data == null -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(
                            color = UndertonePrimary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(28.dp),
                        )
                        Text(
                            text = "LOADING TELEMETRY...",
                            style = UndertoneLabelStyle.copy(color = UndertoneTextSecondary),
                        )
                    }
                }
            }

            errorMessage != null && data == null -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                ) {
                    AdminCard {
                        Text(
                            text = "TELEMETRY UNAVAILABLE",
                            style = UndertoneLabelStyle.copy(color = UndertoneError),
                        )
                        Text(
                            text = errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                        )
                        AdminActionButton(
                            label = "Retry",
                            primary = true,
                            onClick = { scope.launch { loadDashboard() } },
                        )
                    }
                }
            }

            else -> {
                val d = data ?: return@Column
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    when (activeTab) {
                        AdminConsoleTab.FREE_TIER.key -> {
                            item {
                                val dbBytes = d.storage.dbSizeBytes.coerceAtLeast(0L)
                                val dbLimit = d.storage.dbLimitBytes.coerceAtLeast(1L)
                                val dbPct = ((dbBytes.toDouble() / dbLimit.toDouble()) * 100.0).coerceIn(0.0, 100.0)
                                val mauPct = ((d.metrics.active30d.toDouble() / d.storage.mauLimit.coerceAtLeast(1)) * 100.0)
                                    .coerceIn(0.0, 100.0)
                                val rtPct = ((d.metrics.liveNow.toDouble() / d.storage.realtimeLimit.coerceAtLeast(1)) * 100.0)
                                    .coerceIn(0.0, 100.0)

                                val dailyListens = d.metrics.listens7d / 7.0
                                val dailyMsgs = d.metrics.messages7d / 7.0
                                val dailyGrowthBytes = (dailyListens * 320.0) + (dailyMsgs * 260.0) + 16_384.0
                                val remainingBytes = (dbLimit - dbBytes).coerceAtLeast(0L)
                                val runwayDays = if (dailyGrowthBytes > 0) remainingBytes / dailyGrowthBytes else 9999.0
                                val runwayLabel = formatRunway(runwayDays)

                                AdminCard {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Storage,
                                                contentDescription = null,
                                                tint = UndertonePrimary,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Text(
                                                text = "SUPABASE FREE TIER QUOTAS",
                                                style = UndertoneLabelStyle.copy(color = UndertonePrimary),
                                            )
                                        }
                                        AdminStatusBadge(
                                            label = if (dbPct < 65) "HEALTHY" else if (dbPct < 85) "WATCH" else "CRITICAL",
                                            tone = if (dbPct < 65) UndertonePrimary else if (dbPct < 85) UndertoneWarning else UndertoneError,
                                        )
                                    }

                                    AdminQuotaGauge(
                                        label = "Postgres Database",
                                        valueLabel = "${formatBytes(dbBytes)} / ${formatBytes(dbLimit)}",
                                        pct = dbPct,
                                    )
                                    AdminQuotaGauge(
                                        label = "Monthly Active Users (30d)",
                                        valueLabel = "${d.metrics.active30d} / ${d.storage.mauLimit}",
                                        pct = mauPct,
                                    )
                                    AdminQuotaGauge(
                                        label = "Live Concurrent Streams",
                                        valueLabel = "${d.metrics.liveNow} / ${d.storage.realtimeLimit}",
                                        pct = rtPct,
                                    )

                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(UndertoneRadius.Control))
                                            .background(UndertoneBg)
                                            .padding(12.dp),
                                    ) {
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(
                                                text = "ESTIMATED RUNWAY AT CURRENT PACE",
                                                style = UndertoneLabelStyle.copy(fontSize = 9.sp, color = UndertoneTextTertiary),
                                            )
                                            Text(
                                                text = runwayLabel,
                                                style = MaterialTheme.typography.titleMedium.copy(
                                                    color = UndertonePrimary,
                                                    fontWeight = FontWeight.SemiBold,
                                                ),
                                            )
                                            Text(
                                                text = "~${formatBytes(dailyGrowthBytes.toLong())}/day · ${d.metrics.listens7d} listens & ${d.metrics.messages7d} msgs last 7d",
                                                style = UndertoneMonoStyle.copy(fontSize = 10.sp, color = UndertoneTextSecondary),
                                            )
                                        }
                                    }
                                }
                            }

                            item {
                                val baseMb = 14.0
                                val listenBytes = simUsers.toDouble() * simRetentionDays * simListensPerDay * 320.0
                                val socialBytes = simUsers.toDouble() * 45_000.0
                                val projectedMb = baseMb + (listenBytes + socialBytes) / (1024.0 * 1024.0)
                                val projectedPct = (projectedMb / 500.0) * 100.0
                                val estPeakConcurrent = max(1, (simUsers * 0.06).roundToInt())
                                val bytesPerUserAtCfg = (simRetentionDays * simListensPerDay * 320.0) + 45_000.0
                                val availBytes = (500.0 - baseMb) * 1024.0 * 1024.0
                                val maxUsersFit = (availBytes / bytesPerUserAtCfg).toInt().coerceAtLeast(1)

                                val verdict = when {
                                    projectedMb <= 350.0 && estPeakConcurrent <= 180 -> "FITS FREE TIER" to UndertonePrimary
                                    projectedMb <= 500.0 -> "NEARING 500MB — USE 14D RETENTION" to UndertoneWarning
                                    else -> "EXCEEDS FREE TIER" to UndertoneError
                                }

                                AdminCard {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(
                                            text = "CAPACITY & RUNWAY SIMULATOR",
                                            style = UndertoneLabelStyle.copy(color = UndertonePrimary),
                                        )
                                        AdminStatusBadge(label = verdict.first, tone = verdict.second)
                                    }

                                    Text(
                                        text = "SIMULATED ACTIVE USERS",
                                        style = UndertoneLabelStyle.copy(fontSize = 9.sp, color = UndertoneTextTertiary),
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    ) {
                                        listOf(50, 250, 1000, 5000, 10000).forEach { count ->
                                            OndaPillChip(
                                                label = if (count >= 1000) "${count / 1000}k" else "$count",
                                                selected = simUsers == count,
                                                onClick = { simUsers = count },
                                            )
                                        }
                                    }

                                    Text(
                                        text = "LISTENS / USER / DAY",
                                        style = UndertoneLabelStyle.copy(fontSize = 9.sp, color = UndertoneTextTertiary),
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        listOf(15, 40, 80).forEach { rate ->
                                            OndaPillChip(
                                                label = "$rate / day",
                                                selected = simListensPerDay == rate,
                                                onClick = { simListensPerDay = rate },
                                            )
                                        }
                                    }

                                    Text(
                                        text = "ARCHIVE RETENTION",
                                        style = UndertoneLabelStyle.copy(fontSize = 9.sp, color = UndertoneTextTertiary),
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        listOf(14, 30, 90).forEach { days ->
                                            OndaPillChip(
                                                label = "${days}d",
                                                selected = simRetentionDays == days,
                                                onClick = { simRetentionDays = days },
                                            )
                                        }
                                    }

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        AdminMiniStat(
                                            label = "Projected DB",
                                            value = String.format(Locale.US, "%.1f MB", projectedMb),
                                            sub = String.format(Locale.US, "%.1f%% of 500 MB", projectedPct),
                                            accentColor = verdict.second,
                                            modifier = Modifier.weight(1f),
                                        )
                                        AdminMiniStat(
                                            label = "Max Users (500MB)",
                                            value = "%,d".format(maxUsersFit),
                                            sub = "Peak ~$estPeakConcurrent / 200 RT",
                                            accentColor = if (estPeakConcurrent <= 180) UndertonePrimary else UndertoneWarning,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    AdminProgressBar(fraction = (projectedMb / 500.0).toFloat(), color = verdict.second)
                                }
                            }

                            item {
                                val maxTableBytes = (d.storage.tables.maxOfOrNull { it.bytes } ?: 1L).coerceAtLeast(1L)
                                AdminCard {
                                    Text(
                                        text = "TABLE STORAGE BREAKDOWN",
                                        style = UndertoneLabelStyle.copy(color = UndertonePrimary),
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        d.storage.tables.forEach { t ->
                                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Row(
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    modifier = Modifier.fillMaxWidth(),
                                                ) {
                                                    Text(
                                                        text = t.name,
                                                        style = UndertoneMonoStyle.copy(fontSize = 11.sp, color = UndertoneTextPrimary),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                    Text(
                                                        text = "${t.rowCount} rows · ${formatBytes(t.bytes)}",
                                                        style = UndertoneMonoStyle.copy(fontSize = 10.sp, color = UndertoneTextSecondary),
                                                    )
                                                }
                                                AdminProgressBar(
                                                    fraction = t.bytes.toFloat() / maxTableBytes.toFloat(),
                                                    color = UndertonePrimary,
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            item {
                                val cat = d.storage.catalog
                                AdminCard {
                                    Text(
                                        text = "CATALOG & MATCHER QUEUE",
                                        style = UndertoneLabelStyle.copy(color = UndertonePrimary),
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        AdminMiniStat("Tracks", "${cat.tracks}", "${cat.aliases} aliases", Modifier.weight(1f))
                                        AdminMiniStat("Artists", "${cat.artists}", "${cat.albums} albums", Modifier.weight(1f))
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        AdminMiniStat(
                                            "Queue Pending",
                                            "${cat.queuePending}",
                                            "awaiting match",
                                            Modifier.weight(1f),
                                            accentColor = if (cat.queuePending > 25) UndertoneWarning else UndertoneTextPrimary,
                                        )
                                        AdminMiniStat(
                                            "Queue Failed",
                                            "${cat.queueFailed}",
                                            "matcher errors",
                                            Modifier.weight(1f),
                                            accentColor = if (cat.queueFailed > 0) UndertoneError else UndertonePrimary,
                                        )
                                    }
                                    cat.lastError?.takeIf { it.isNotBlank() }?.let { err ->
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(UndertoneRadius.Sm))
                                                .background(UndertoneErrorMuted)
                                                .padding(10.dp),
                                        ) {
                                            Text(
                                                text = "Last error: $err",
                                                style = UndertoneMonoStyle.copy(fontSize = 10.sp, color = UndertoneError),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        AdminConsoleTab.PULSE.key -> {
                            item {
                                val m = d.metrics
                                val pairs = listOf(
                                    Triple("Users", "${m.totalUsers}", "+${m.newUsers7d} last 7d") to
                                        Triple("Active (24h / 7d / 30d)", "${m.active24h} / ${m.active7d} / ${m.active30d}", "unique listeners"),
                                    Triple("Live Now", "${m.liveNow}", "playing past 5m") to
                                        Triple("Listens", "${m.totalListens}", "${m.listens24h} today · ${m.listens7d} 7d"),
                                    Triple("Messages", "${m.totalMessages}", "${m.messages24h} 24h · ${m.totalRooms}r / ${m.totalGroups}g") to
                                        Triple("Feed Posts", "${m.totalPosts}", "+${m.posts7d} last 7d"),
                                    Triple("Friendships", "${m.friendshipsCount}", "active pairs") to
                                        Triple("Open Triage", "${m.openFeedback} fb · ${m.openAlerts} al", "${m.matchReportsCount} match reports"),
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    pairs.forEach { (left, right) ->
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            AdminMiniStat(left.first, left.second, left.third, Modifier.weight(1f), UndertonePrimary)
                                            AdminMiniStat(right.first, right.second, right.third, Modifier.weight(1f), UndertoneTextPrimary)
                                        }
                                    }
                                }
                            }

                            item {
                                val series = d.dailyActivity
                                val maxListens = (series.maxOfOrNull { it.listens } ?: 1).coerceAtLeast(1)
                                AdminCard {
                                    Text(
                                        text = "14-DAY LISTENS ACTIVITY",
                                        style = UndertoneLabelStyle.copy(color = UndertonePrimary),
                                    )
                                    if (series.isEmpty()) {
                                        Text(
                                            text = "No activity recorded yet.",
                                            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                                        )
                                    } else {
                                        Row(
                                            verticalAlignment = Alignment.Bottom,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(116.dp),
                                        ) {
                                            series.forEachIndexed { idx, pt ->
                                                val hFrac = (pt.listens.toFloat() / maxListens.toFloat()).coerceIn(0f, 1f)
                                                val isEdge = idx == 0 || idx == series.lastIndex || pt.listens == maxListens
                                                Column(
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.Bottom,
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .fillMaxHeight(),
                                                ) {
                                                    if (isEdge && pt.listens > 0) {
                                                        Text(
                                                            text = "${pt.listens}",
                                                            style = UndertoneMonoStyle.copy(fontSize = 8.sp, color = UndertonePrimary),
                                                            maxLines = 1,
                                                        )
                                                    }
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .height((hFrac * 78f).coerceAtLeast(4f).dp)
                                                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                                            .background(
                                                                if (pt.listens > 0) UndertonePrimary else UndertoneSurfaceHigh,
                                                            ),
                                                    )
                                                    Spacer(Modifier.height(4.dp))
                                                    Text(
                                                        text = if (idx == 0 || idx == 6 || idx == series.lastIndex) pt.day else "",
                                                        style = UndertoneMonoStyle.copy(fontSize = 8.sp, color = UndertoneTextTertiary),
                                                        maxLines = 1,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            item {
                                val totalPlays = d.platformSplit.sumOf { it.plays }.coerceAtLeast(1)
                                AdminCard {
                                    Text(
                                        text = "PLATFORM BREAKDOWN",
                                        style = UndertoneLabelStyle.copy(color = UndertonePrimary),
                                    )
                                    if (d.platformSplit.isEmpty()) {
                                        Text(
                                            text = "No listens recorded yet.",
                                            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                                        )
                                    } else {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            d.platformSplit.forEach { p ->
                                                val frac = p.plays.toFloat() / totalPlays.toFloat()
                                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    Row(
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        modifier = Modifier.fillMaxWidth(),
                                                    ) {
                                                        Text(
                                                            text = StreamingPlatform.fromId(p.sourceApp).displayName,
                                                            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextPrimary),
                                                        )
                                                        Text(
                                                            text = "${p.plays} (${(frac * 100).roundToInt()}%)",
                                                            style = UndertoneMonoStyle.copy(fontSize = 10.sp, color = UndertoneTextSecondary),
                                                        )
                                                    }
                                                    AdminProgressBar(fraction = frac, color = UndertonePrimary)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            item {
                                Text(
                                    text = "LIVE RIGHT NOW (${d.liveSessions.size})",
                                    style = UndertoneLabelStyle.copy(color = UndertoneTextTertiary),
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                            if (d.liveSessions.isEmpty()) {
                                item {
                                    AdminCard {
                                        Text(
                                            text = "No active listening sessions yet.",
                                            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                                        )
                                    }
                                }
                            } else {
                                items(d.liveSessions, key = { "live_${it.userId}" }) { s ->
                                    AdminCard(onClick = { onOpenProfile(s.userId) }) {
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
                                                Icon(
                                                    imageVector = Icons.Rounded.GraphicEq,
                                                    contentDescription = null,
                                                    tint = if (s.state == 1) UndertonePrimary else UndertoneTextTertiary,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                                Text(
                                                    text = "@${s.username}",
                                                    style = UndertoneMonoStyle.copy(
                                                        fontSize = 11.sp,
                                                        color = UndertoneTextPrimary,
                                                    ),
                                                )
                                            }
                                            AdminStatusBadge(
                                                label = if (s.state == 1) "PLAYING" else "PAUSED",
                                                tone = if (s.state == 1) UndertonePrimary else UndertoneWarning,
                                            )
                                        }
                                        Text(
                                            text = "${s.title} — ${s.artist}",
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                color = UndertoneTextPrimary,
                                                fontWeight = FontWeight.Medium,
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${StreamingPlatform.fromId(s.sourceApp).shortLabel} · ${formatRelativeTimeCompact(s.updatedAtEpochMs)}",
                                            style = UndertoneMonoStyle.copy(fontSize = 10.sp, color = UndertoneTextSecondary),
                                        )
                                    }
                                }
                            }
                        }

                        AdminConsoleTab.TEST_LAB.key -> {
                            item {
                                AdminCard {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Speed,
                                            contentDescription = null,
                                            tint = UndertonePrimary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = "LATENCY & HEALTH CHECK",
                                            style = UndertoneLabelStyle.copy(color = UndertonePrimary),
                                        )
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        AdminMiniStat(
                                            label = "Supabase RPC",
                                            value = lastPingMs?.let { "${it} ms" } ?: "—",
                                            sub = "get_admin_dashboard",
                                            modifier = Modifier.weight(1f),
                                            accentColor = if ((lastPingMs ?: 0L) < 800L) UndertonePrimary else UndertoneWarning,
                                        )
                                        AdminMiniStat(
                                            label = "GitHub Releases",
                                            value = ghPingMs?.let { "${it} ms" } ?: "—",
                                            sub = ghLatestVersion?.let { "latest v$it" } ?: "not measured",
                                            modifier = Modifier.weight(1f),
                                            accentColor = UndertoneTextPrimary,
                                        )
                                    }
                                    AdminActionButton(
                                        label = if (isBenchmarking) "Running benchmark..." else "Run latency benchmark",
                                        primary = true,
                                        enabled = !isBenchmarking,
                                        onClick = {
                                            scope.launch {
                                                isBenchmarking = true
                                                loadDashboard()
                                                val ghStart = SystemClock.elapsedRealtime()
                                                socialRepository.checkForAppUpdates(BuildConfig.VERSION_NAME)
                                                    .onSuccess { info ->
                                                        ghPingMs = SystemClock.elapsedRealtime() - ghStart
                                                        ghLatestVersion = info.latestVersion?.removePrefix("v")
                                                        notify("Benchmark complete.")
                                                    }
                                                    .onFailure {
                                                        ghPingMs = null
                                                        notify("GitHub benchmark failed.", isError = true)
                                                    }
                                                isBenchmarking = false
                                            }
                                        },
                                    )
                                }
                            }

                            item {
                                val hasListener = PermissionHelper.hasNotificationListenerAccess(context)
                                val hasBattery = PermissionHelper.isIgnoringBatteryOptimizations(context)
                                val hasPush = PermissionHelper.hasPostNotificationsPermission(context)

                                AdminCard {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.BatteryChargingFull,
                                            contentDescription = null,
                                            tint = UndertonePrimary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = "DEVICE & BACKGROUND HEALTH",
                                            style = UndertoneLabelStyle.copy(color = UndertonePrimary),
                                        )
                                    }
                                    AdminHealthRow(
                                        label = "Media Listener",
                                        ok = hasListener,
                                        onFix = if (!hasListener) ({ PermissionHelper.openNotificationListenerSettings(context) }) else null,
                                    )
                                    AdminHealthRow(
                                        label = "Background Service",
                                        ok = privacy.backgroundSyncEnabled,
                                        onFix = null,
                                    )
                                    AdminHealthRow(
                                        label = "Battery Unrestricted",
                                        ok = hasBattery,
                                        onFix = if (!hasBattery) ({ PermissionHelper.requestIgnoreBatteryOptimizations(context) }) else null,
                                    )
                                    AdminHealthRow(
                                        label = "Push Permission",
                                        ok = hasPush,
                                        onFix = if (!hasPush) ({ PermissionHelper.openAppDetailsSettings(context) }) else null,
                                    )
                                    AdminActionButton(
                                        label = if (busyKey == "flush") "Flushing..." else "Flush Outbox Now",
                                        enabled = busyKey == null,
                                        onClick = {
                                            scope.launch {
                                                busyKey = "flush"
                                                val ok = outboxRepository.flushNow()
                                                notify(if (ok) "Outbox flushed successfully." else "Outbox flush failed.", !ok)
                                                busyKey = null
                                            }
                                        },
                                    )
                                }
                            }

                            item {
                                AdminCard {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.NotificationsActive,
                                            contentDescription = null,
                                            tint = UndertonePrimary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = "NOTIFICATION SELF-TEST",
                                            style = UndertoneLabelStyle.copy(color = UndertonePrimary),
                                        )
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        AdminActionButton(
                                            label = "Test Message",
                                            modifier = Modifier.weight(1f),
                                            onClick = {
                                                UndaBackgroundService.postTestMessageNotification(context)
                                                notify("Sent test message notification.")
                                            },
                                        )
                                        AdminActionButton(
                                            label = "Test Friend Req",
                                            modifier = Modifier.weight(1f),
                                            onClick = {
                                                UndaBackgroundService.postTestFriendRequestNotification(context)
                                                notify("Sent test friend request notification.")
                                            },
                                        )
                                    }
                                }
                            }

                            item {
                                AdminCard {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.GraphicEq,
                                            contentDescription = null,
                                            tint = UndertonePrimary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = "LIVE PRESENCE SIMULATOR",
                                            style = UndertoneLabelStyle.copy(color = UndertonePrimary),
                                        )
                                    }
                                    OndaTextInput(
                                        label = "Track title",
                                        value = simTrackTitle,
                                        onValueChange = { simTrackTitle = it },
                                        placeholder = "Track title",
                                    )
                                    OndaTextInput(
                                        label = "Artist",
                                        value = simTrackArtist,
                                        onValueChange = { simTrackArtist = it },
                                        placeholder = "Artist",
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    ) {
                                        listOf("spotify" to "Spotify", "ytmusic" to "YT Music", "apple_music" to "Apple", "deezer" to "Deezer").forEach { (id, lbl) ->
                                            OndaPillChip(
                                                label = lbl,
                                                selected = simPlatform == id,
                                                onClick = { simPlatform = id },
                                            )
                                        }
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        AdminActionButton(
                                            label = "Broadcast Live",
                                            primary = true,
                                            enabled = busyKey == null && simTrackTitle.isNotBlank() && simTrackArtist.isNotBlank(),
                                            modifier = Modifier.weight(1f),
                                            onClick = {
                                                scope.launch {
                                                    busyKey = "sim_live"
                                                    socialRepository.adminSimulateNowPlaying(
                                                        title = simTrackTitle,
                                                        artist = simTrackArtist,
                                                        sourceApp = simPlatform,
                                                        stateCode = 1,
                                                    ).onSuccess {
                                                        notify("Broadcasting simulated track live.")
                                                        loadDashboard()
                                                    }.onFailure { err ->
                                                        notify(err.message ?: "Broadcast failed.", true)
                                                    }
                                                    busyKey = null
                                                }
                                            },
                                        )
                                        AdminActionButton(
                                            label = "Stop Live",
                                            enabled = busyKey == null,
                                            modifier = Modifier.weight(1f),
                                            onClick = {
                                                scope.launch {
                                                    busyKey = "sim_stop"
                                                    socialRepository.adminSimulateNowPlaying(
                                                        title = simTrackTitle.ifBlank { "Stopped" },
                                                        artist = simTrackArtist.ifBlank { "Unda" },
                                                        sourceApp = simPlatform,
                                                        stateCode = 0,
                                                    ).onSuccess {
                                                        notify("Stopped simulated presence.")
                                                        loadDashboard()
                                                    }.onFailure { err ->
                                                        notify(err.message ?: "Stop failed.", true)
                                                    }
                                                    busyKey = null
                                                }
                                            },
                                        )
                                    }
                                }
                            }

                            item {
                                AdminCard {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.SystemUpdate,
                                            contentDescription = null,
                                            tint = UndertonePrimary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = "UPDATE POPUP PREVIEWER",
                                            style = UndertoneLabelStyle.copy(color = UndertonePrimary),
                                        )
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        listOf(
                                            UpdateImportance.MINOR to "Minor",
                                            UpdateImportance.RECOMMENDED to "Recommended",
                                            UpdateImportance.CRITICAL to "Critical",
                                        ).forEach { (imp, lbl) ->
                                            OndaPillChip(
                                                label = lbl,
                                                selected = false,
                                                onClick = { onPreviewUpdatePrompt(imp) },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        AdminConsoleTab.INBOX.key -> {
                            item {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                ) {
                                    listOf(
                                        "all" to "All (${d.feedback.size})",
                                        "open" to "Open (${d.feedback.count { it.status != "resolved" }})",
                                        "new" to "New",
                                        "planned" to "Planned",
                                        "resolved" to "Resolved",
                                    ).forEach { (k, lbl) ->
                                        OndaPillChip(
                                            label = lbl,
                                            selected = feedbackFilter == k,
                                            onClick = { feedbackFilter = k },
                                        )
                                    }
                                }
                            }

                            val filteredFb = d.feedback.filter { entry ->
                                when (feedbackFilter) {
                                    "open" -> entry.status != "resolved"
                                    "new", "planned", "resolved" -> entry.status == feedbackFilter
                                    else -> true
                                }
                            }
                            if (filteredFb.isEmpty()) {
                                item {
                                    AdminCard {
                                        Text(
                                            text = "No feedback matches this filter.",
                                            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                                        )
                                    }
                                }
                            } else {
                                items(filteredFb, key = { "fb_${it.id}" }) { entry ->
                                    AdminCard {
                                        Row(
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Text(
                                                text = "@${entry.username} · ${entry.category.uppercase()}${entry.rating?.let { " · $it/5" }.orEmpty()}",
                                                style = UndertoneMonoStyle.copy(fontSize = 10.sp, color = UndertonePrimary),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Text(
                                                text = formatRelativeTimeCompact(entry.createdAtEpochMs),
                                                style = UndertoneMonoStyle.copy(fontSize = 9.sp, color = UndertoneTextTertiary),
                                            )
                                        }
                                        Text(
                                            text = entry.message,
                                            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextPrimary),
                                        )
                                        Text(
                                            text = "${entry.platform.ifBlank { "unknown" }} · v${entry.appVersion.ifBlank { "?" }}",
                                            style = UndertoneMonoStyle.copy(fontSize = 9.sp, color = UndertoneTextTertiary),
                                        )
                                        entry.githubIssueUrl?.takeIf { it.isNotBlank() }?.let { url ->
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier.clickable {
                                                    runCatching {
                                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                                    }
                                                },
                                            ) {
                                                Text(
                                                    text = "Open GitHub Issue",
                                                    style = UndertoneMonoStyle.copy(fontSize = 10.sp, color = UndertonePrimary),
                                                )
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                                    contentDescription = null,
                                                    tint = UndertonePrimary,
                                                    modifier = Modifier.size(12.dp),
                                                )
                                            }
                                        }
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        ) {
                                            listOf("new", "reviewed", "planned", "resolved").forEach { st ->
                                                OndaPillChip(
                                                    label = st.replaceFirstChar { it.uppercase() },
                                                    selected = entry.status == st,
                                                    onClick = {
                                                        if (busyKey != null || entry.status == st) return@OndaPillChip
                                                        scope.launch {
                                                            busyKey = "fb_${entry.id}"
                                                            socialRepository.adminUpdateFeedbackStatus(entry.id, st)
                                                                .onSuccess {
                                                                    notify("Feedback #${entry.id} -> $st")
                                                                    loadDashboard()
                                                                }
                                                                .onFailure { err ->
                                                                    notify(err.message ?: "Update failed.", true)
                                                                }
                                                            busyKey = null
                                                        }
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            item {
                                val openAlertsCount = d.opsAlerts.count { !it.resolved }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp),
                                ) {
                                    Text(
                                        text = "OPS ALERTS (${d.opsAlerts.size})",
                                        style = UndertoneLabelStyle.copy(color = UndertoneTextTertiary),
                                    )
                                    if (openAlertsCount > 0) {
                                        OndaPillChip(
                                            label = "Resolve all ($openAlertsCount)",
                                            selected = true,
                                            onClick = {
                                                if (busyKey != null) return@OndaPillChip
                                                scope.launch {
                                                    busyKey = "resolve_all"
                                                    socialRepository.adminResolveAllOpsAlerts()
                                                        .onSuccess { count ->
                                                            notify("Resolved $count alert(s).")
                                                            loadDashboard()
                                                        }
                                                        .onFailure { err ->
                                                            notify(err.message ?: "Failed to resolve alerts.", true)
                                                        }
                                                    busyKey = null
                                                }
                                            },
                                        )
                                    }
                                }
                            }

                            if (d.opsAlerts.isEmpty()) {
                                item {
                                    AdminCard {
                                        Text(
                                            text = "No ops alerts.",
                                            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                                        )
                                    }
                                }
                            } else {
                                items(d.opsAlerts, key = { "alert_${it.id}" }) { alert ->
                                    AdminCard {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.fillMaxWidth(),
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
                                                                .onSuccess { loadDashboard() }
                                                                .onFailure { err -> notify(err.message ?: "Failed.", true) }
                                                            busyKey = null
                                                        }
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            item {
                                Text(
                                    text = "MATCH REPORTS (${d.matchReports.size})",
                                    style = UndertoneLabelStyle.copy(color = UndertoneTextTertiary),
                                    modifier = Modifier.padding(top = 8.dp),
                                )
                            }
                            items(d.matchReports, key = { "mr_${it.id}" }) { mr ->
                                AdminCard {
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

                        AdminConsoleTab.USERS_CONFIG.key -> {
                            item {
                                AdminCard {
                                    Text(
                                        text = "REMOTE CONFIG",
                                        style = UndertoneLabelStyle.copy(color = UndertonePrimary),
                                    )
                                    Text(
                                        text = "This device runs versionCode = ${BuildConfig.VERSION_CODE}. Setting minimum above this forces a critical update modal.",
                                        style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextSecondary),
                                    )
                                    OndaTextInput(
                                        label = "Minimum supported versionCode",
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
                                            style = MaterialTheme.typography.bodyMedium.copy(color = UndertoneTextPrimary),
                                        )
                                        Switch(
                                            checked = killSwitch,
                                            onCheckedChange = { killSwitch = it },
                                            colors = SwitchDefaults.colors(
                                                checkedThumbColor = UndertoneOnPrimary,
                                                checkedTrackColor = UndertonePrimary,
                                            ),
                                        )
                                    }
                                    OndaTextInput(
                                        label = "Kill switch message",
                                        value = killSwitchMessage,
                                        onValueChange = { killSwitchMessage = it },
                                        placeholder = "Maintenance message",
                                        singleLine = false,
                                        minHeight = 64.dp,
                                        maxLength = 300,
                                    )
                                    AdminActionButton(
                                        label = if (busyKey == "cfg") "Saving..." else "Save remote config",
                                        primary = true,
                                        enabled = busyKey == null,
                                        onClick = {
                                            scope.launch {
                                                busyKey = "cfg"
                                                val minV = minVersionText.toIntOrNull()?.coerceAtLeast(1) ?: 1
                                                socialRepository.adminUpdateAppConfig(
                                                    minSupportedVersion = minV,
                                                    killSwitch = killSwitch,
                                                    killSwitchMessage = killSwitchMessage.trim().ifBlank { null },
                                                ).onSuccess {
                                                    notify("Remote config saved.")
                                                    loadDashboard()
                                                }.onFailure { err ->
                                                    notify(err.message ?: "Save failed.", true)
                                                }
                                                busyKey = null
                                            }
                                        },
                                    )
                                }
                            }

                            item {
                                val q = userSearch.trim()
                                Text(
                                    text = "USERS DIRECTORY (${d.recentUsers.size})",
                                    style = UndertoneLabelStyle.copy(color = UndertoneTextTertiary),
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                                Spacer(Modifier.height(6.dp))
                                UndertoneSearchField(
                                    value = q,
                                    onValueChange = { userSearch = it },
                                    placeholder = "Search username or email",
                                )
                            }

                            val filteredUsers = d.recentUsers.filter { u ->
                                val q = userSearch.trim().lowercase()
                                if (q.isEmpty()) true
                                else u.username.lowercase().contains(q) ||
                                    u.displayName.orEmpty().lowercase().contains(q) ||
                                    u.email.lowercase().contains(q)
                            }
                            items(filteredUsers, key = { "u_${it.id}" }) { u ->
                                AdminCard {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(UndertoneAccentMuted),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Person,
                                                contentDescription = null,
                                                tint = UndertonePrimary,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${u.displayName?.takeIf { it.isNotBlank() } ?: u.username} (@${u.username})",
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    color = UndertoneTextPrimary,
                                                    fontWeight = FontWeight.Medium,
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = u.email.ifBlank { u.id },
                                                style = UndertoneMonoStyle.copy(fontSize = 10.sp, color = UndertoneTextSecondary),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = "${u.listenCount} listens · ${if (u.lastActiveEpochMs > 0L) formatRelativeTimeCompact(u.lastActiveEpochMs) else "never active"}",
                                                style = UndertoneMonoStyle.copy(fontSize = 9.sp, color = UndertoneTextTertiary),
                                            )
                                        }
                                        OndaPillChip(
                                            label = "View",
                                            selected = false,
                                            onClick = { onOpenProfile(u.id) },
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

@Composable
private fun AdminCard(
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Surface(
        color = UndertoneSurface,
        shape = RoundedCornerShape(UndertoneRadius.Card),
        border = BorderStroke(1.dp, UndertoneHairline),
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(14.dp),
        ) {
            content()
        }
    }
}

@Composable
private fun AdminQuotaGauge(
    label: String,
    valueLabel: String,
    pct: Double,
) {
    val barColor = when {
        pct < 65.0 -> UndertonePrimary
        pct < 85.0 -> UndertoneWarning
        else -> UndertoneError
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextPrimary),
            )
            Text(
                text = "$valueLabel (${String.format(Locale.US, "%.1f", pct)}%)",
                style = UndertoneMonoStyle.copy(fontSize = 10.sp, color = barColor),
            )
        }
        AdminProgressBar(fraction = (pct / 100.0).toFloat(), color = barColor)
    }
}

@Composable
private fun AdminProgressBar(
    fraction: Float,
    color: Color,
) {
    val clamped = fraction.coerceIn(0f, 1f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(CircleShape)
            .background(UndertoneSurfaceHigh),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(clamped.coerceAtLeast(if (fraction > 0f) 0.02f else 0f))
                .fillMaxHeight()
                .clip(CircleShape)
                .background(color),
        )
    }
}

@Composable
private fun AdminMiniStat(
    label: String,
    value: String,
    sub: String,
    modifier: Modifier = Modifier,
    accentColor: Color = UndertonePrimary,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(UndertoneRadius.Control))
            .background(UndertoneBg)
            .padding(11.dp),
    ) {
        Text(
            text = label.uppercase(),
            style = UndertoneLabelStyle.copy(fontSize = 9.sp, color = UndertoneTextTertiary),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(
                color = accentColor,
                fontWeight = FontWeight.SemiBold,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = sub,
            style = UndertoneMonoStyle.copy(fontSize = 9.sp, color = UndertoneTextSecondary),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AdminStatusBadge(label: String, tone: Color) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(tone.copy(alpha = 0.16f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = label,
            style = UndertoneLabelStyle.copy(fontSize = 8.sp, color = tone),
            maxLines = 1,
        )
    }
}

@Composable
private fun AdminHealthRow(
    label: String,
    ok: Boolean,
    onFix: (() -> Unit)?,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(
            imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
            contentDescription = null,
            tint = if (ok) UndertonePrimary else UndertoneWarning,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(color = UndertoneTextPrimary),
            modifier = Modifier.weight(1f),
        )
        if (onFix != null) {
            OndaPillChip(
                label = "Fix",
                selected = false,
                onClick = onFix,
            )
        } else {
            AdminStatusBadge(
                label = if (ok) "OK" else "OFF",
                tone = if (ok) UndertonePrimary else UndertoneTextTertiary,
            )
        }
    }
}

@Composable
private fun AdminActionButton(
    label: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(
                when {
                    !enabled -> UndertoneSurfaceHigh.copy(alpha = 0.5f)
                    primary -> UndertonePrimary
                    else -> UndertoneSurfaceHigh
                },
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(
                color = if (primary && enabled) UndertoneOnPrimary else UndertoneTextPrimary,
                fontWeight = FontWeight.Medium,
            ),
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun formatBytes(bytes: Long): String {
    val b = bytes.coerceAtLeast(0L).toDouble()
    return when {
        b >= 1024.0 * 1024.0 -> String.format(Locale.US, "%.1f MB", b / (1024.0 * 1024.0))
        b >= 1024.0 -> String.format(Locale.US, "%.0f KB", b / 1024.0)
        else -> "${bytes.coerceAtLeast(0L)} B"
    }
}

private fun formatRunway(days: Double): String {
    return when {
        days >= 1095 -> "> 3 years on Free Tier"
        days >= 365 -> String.format(Locale.US, "~%.1f years remaining", days / 365.0)
        days >= 60 -> String.format(Locale.US, "~%.1f months remaining", days / 30.0)
        days >= 1 -> "${days.roundToInt()} days remaining"
        else -> "< 1 day remaining"
    }
}
