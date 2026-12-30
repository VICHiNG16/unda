package app.undertone

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import app.undertone.core.detection.PermissionHelper
import app.undertone.core.model.AppUpdateInfo
import app.undertone.core.model.InAppUpdateState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/**
 * Downloads GitHub Release APKs into private app cache, verifies SHA-256 & package metadata,
 * streams directly into a PackageInstaller.Session, and deletes the temporary APK BEFORE committing
 * so zero leftover files remain on the user's device.
 */
class AppUpdateInstaller(context: Context) {
    private val appContext: Context = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<InAppUpdateState>(InAppUpdateState.Idle)
    val state: StateFlow<InAppUpdateState> = _state.asStateFlow()

    private var activeJob: Job? = null
    private var pendingVerifiedFile: File? = null
    private var pendingArchivePkg: String? = null
    private var pendingVersionLabel: String = "latest"
    private var pendingFallbackUrl: String? = null
    private var pendingConfirmIntent: Intent? = null

    val supportsInAppInstall: Boolean
        get() = BuildConfig.FLAVOR_NAME == "foss"

    fun hasInstallPermission(): Boolean =
        runCatching { appContext.packageManager.canRequestPackageInstalls() }.getOrDefault(false)

    fun openInstallPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${appContext.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { appContext.startActivity(intent) }
            .onFailure { PermissionHelper.openAppDetailsSettings(appContext) }
    }

    fun startUpdate(info: AppUpdateInfo) {
        if (!supportsInAppInstall) {
            val url = info.releaseUrl?.takeIf { it.isNotBlank() }
                ?: info.apkDownloadUrl?.takeIf { it.isNotBlank() }
                ?: RELEASES_LATEST_URL
            runCatching {
                appContext.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            return
        }

        val versionLabel = info.latestVersion
            ?.trim()
            ?.removePrefix("v")
            ?.removePrefix("V")
            ?.ifBlank { "latest" }
            ?: "latest"

        if (versionLabel == "0.9.9-preview") {
            _state.value = InAppUpdateState.Failed(
                version = versionLabel,
                message = "Preview prompt active. Real GitHub releases download & install directly in-app.",
                fallbackUrl = info.releaseUrl,
            )
            return
        }

        val apkUrl = info.apkDownloadUrl?.takeIf { it.isNotBlank() }
            ?: info.latestVersion?.trim()?.takeIf { it.isNotBlank() }?.let { raw ->
                val tag = if (raw.startsWith("v", ignoreCase = true)) raw else "v$raw"
                "https://github.com/VICHiNG16/unda/releases/download/$tag/unda-$tag-foss.apk"
            }

        if (apkUrl.isNullOrBlank()) {
            _state.value = InAppUpdateState.Failed(
                version = versionLabel,
                message = "No APK asset found for this release.",
                fallbackUrl = info.releaseUrl ?: RELEASES_LATEST_URL,
            )
            return
        }

        val fallbackUrl = info.releaseUrl?.takeIf { it.isNotBlank() } ?: apkUrl
        activeJob?.cancel()
        clearPendingRefs()

        activeJob = scope.launch {
            try {
                val updateDir = File(appContext.cacheDir, UPDATE_CACHE_DIR).apply {
                    deleteRecursively()
                    mkdirs()
                }
                val apkFile = File(updateDir, UPDATE_APK_NAME)

                _state.value = InAppUpdateState.Downloading(
                    version = versionLabel,
                    progress = null,
                    downloadedBytes = 0L,
                    totalBytes = -1L,
                )

                val computedSha = downloadWithRedirects(apkUrl, apkFile, versionLabel)

                _state.value = InAppUpdateState.Verifying(versionLabel)

                val expectedSha = info.sha256Checksum?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
                if (expectedSha != null && !computedSha.equals(expectedSha, ignoreCase = true)) {
                    cleanupUpdateCache(appContext)
                    _state.value = InAppUpdateState.Failed(
                        version = versionLabel,
                        message = "SHA-256 verification failed. Update cancelled for safety.",
                        fallbackUrl = fallbackUrl,
                    )
                    return@launch
                }

                val archiveInfo = readArchiveInfo(apkFile.absolutePath)
                if (archiveInfo == null || archiveInfo.packageName.isNullOrBlank()) {
                    cleanupUpdateCache(appContext)
                    _state.value = InAppUpdateState.Failed(
                        version = versionLabel,
                        message = "Downloaded file is corrupted or not a valid APK.",
                        fallbackUrl = fallbackUrl,
                    )
                    return@launch
                }

                if (!hasInstallPermission()) {
                    pendingVerifiedFile = apkFile
                    pendingArchivePkg = archiveInfo.packageName
                    pendingVersionLabel = versionLabel
                    pendingFallbackUrl = fallbackUrl
                    _state.value = InAppUpdateState.NeedsInstallPermission(versionLabel)
                    openInstallPermissionSettings()
                    return@launch
                }

                stageAndCommitSession(
                    apkFile = apkFile,
                    archivePkg = archiveInfo.packageName,
                    versionLabel = versionLabel,
                    fallbackUrl = fallbackUrl,
                )
            } catch (_: CancellationException) {
                cleanupUpdateCache(appContext)
                _state.value = InAppUpdateState.Idle
            } catch (err: Throwable) {
                cleanupUpdateCache(appContext)
                _state.value = InAppUpdateState.Failed(
                    version = versionLabel,
                    message = err.message ?: "Update download failed.",
                    fallbackUrl = fallbackUrl,
                )
            }
        }
    }

    fun onAppResumed() {
        val current = _state.value
        if (current is InAppUpdateState.NeedsInstallPermission && hasInstallPermission()) {
            val file = pendingVerifiedFile
            val pkg = pendingArchivePkg
            val ver = pendingVersionLabel
            val fallback = pendingFallbackUrl
            if (file != null && file.isFile && !pkg.isNullOrBlank()) {
                activeJob?.cancel()
                activeJob = scope.launch {
                    try {
                        stageAndCommitSession(file, pkg, ver, fallback)
                    } catch (_: CancellationException) {
                        cleanupUpdateCache(appContext)
                        _state.value = InAppUpdateState.Idle
                    } catch (err: Throwable) {
                        cleanupUpdateCache(appContext)
                        _state.value = InAppUpdateState.Failed(
                            version = ver,
                            message = err.message ?: "Could not start package installer.",
                            fallbackUrl = fallback,
                        )
                    }
                }
            } else {
                cleanupUpdateCache(appContext)
                clearPendingRefs()
                _state.value = InAppUpdateState.Idle
            }
            return
        }

        if (current is InAppUpdateState.AwaitingUserConfirmation && pendingConfirmIntent != null) {
            val intent = pendingConfirmIntent
            pendingConfirmIntent = null
            if (intent != null) {
                runCatching { appContext.startActivity(intent) }
            }
        }
    }

    fun cancelOrDismiss() {
        activeJob?.cancel()
        activeJob = null
        clearPendingRefs()
        cleanupUpdateCache(appContext)
        _state.value = InAppUpdateState.Idle
    }

    internal fun handleInstallBroadcast(context: Context, intent: Intent) {
        if (intent.action != ACTION_INSTALL_RESULT) return
        val versionLabel = intent.getStringExtra(EXTRA_VERSION).orEmpty().ifBlank { "latest" }
        val fallbackUrl = intent.getStringExtra(EXTRA_FALLBACK_URL)
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)

        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirmIntent != null) {
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    _state.value = InAppUpdateState.AwaitingUserConfirmation(versionLabel)
                    if (UndaBackgroundService.isAppInForeground) {
                        pendingConfirmIntent = null
                        runCatching { context.startActivity(confirmIntent) }
                    } else {
                        pendingConfirmIntent = confirmIntent
                    }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                clearPendingRefs()
                cleanupUpdateCache(context)
                _state.value = InAppUpdateState.Idle
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                clearPendingRefs()
                cleanupUpdateCache(context)
                _state.value = InAppUpdateState.Idle
            }
            PackageInstaller.STATUS_FAILURE_CONFLICT -> {
                clearPendingRefs()
                cleanupUpdateCache(context)
                _state.value = InAppUpdateState.Failed(
                    version = versionLabel,
                    message = "Signature mismatch with installed build (debug vs release). Uninstall the current build once, then install the release.",
                    fallbackUrl = fallbackUrl,
                )
            }
            PackageInstaller.STATUS_FAILURE_STORAGE -> {
                clearPendingRefs()
                cleanupUpdateCache(context)
                _state.value = InAppUpdateState.Failed(
                    version = versionLabel,
                    message = "Not enough storage space to install this update.",
                    fallbackUrl = fallbackUrl,
                )
            }
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> {
                clearPendingRefs()
                cleanupUpdateCache(context)
                _state.value = InAppUpdateState.Failed(
                    version = versionLabel,
                    message = "This update package is incompatible with your device.",
                    fallbackUrl = fallbackUrl,
                )
            }
            PackageInstaller.STATUS_FAILURE_INVALID -> {
                clearPendingRefs()
                cleanupUpdateCache(context)
                _state.value = InAppUpdateState.Failed(
                    version = versionLabel,
                    message = "The update package is invalid or corrupted.",
                    fallbackUrl = fallbackUrl,
                )
            }
            else -> {
                val rawMsg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                    ?.takeIf { it.isNotBlank() }
                clearPendingRefs()
                cleanupUpdateCache(context)
                _state.value = InAppUpdateState.Failed(
                    version = versionLabel,
                    message = rawMsg ?: "Update installation failed.",
                    fallbackUrl = fallbackUrl,
                )
            }
        }
    }

    private suspend fun downloadWithRedirects(
        startUrl: String,
        targetFile: File,
        versionLabel: String,
    ): String {
        var currentUrl = startUrl
        var redirects = 0
        var conn: HttpURLConnection? = null

        try {
            while (true) {
                coroutineContext.ensureActive()
                conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = false
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    setRequestProperty("User-Agent", "Unda-Android")
                }
                val code = conn.responseCode
                if (code in setOf(301, 302, 303, 307, 308)) {
                    val loc = conn.getHeaderField("Location")
                        ?: error("Download redirect missing Location header.")
                    conn.disconnect()
                    conn = null
                    redirects += 1
                    if (redirects > 5) error("Too many download redirects.")
                    currentUrl = URL(URL(currentUrl), loc).toString()
                    continue
                }
                if (code !in 200..299) {
                    error("Download failed (HTTP $code).")
                }

                val totalBytes = conn.contentLengthLong
                val digest = MessageDigest.getInstance("SHA-256")
                val buffer = ByteArray(32 * 1024)
                var downloaded = 0L
                var lastEmitMs = 0L

                conn.inputStream.use { input ->
                    FileOutputStream(targetFile).use { output ->
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloaded += read
                            val now = SystemClock.elapsedRealtime()
                            if (now - lastEmitMs >= 60L) {
                                lastEmitMs = now
                                val progress = if (totalBytes > 0L) {
                                    (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                } else {
                                    null
                                }
                                _state.value = InAppUpdateState.Downloading(
                                    version = versionLabel,
                                    progress = progress,
                                    downloadedBytes = downloaded,
                                    totalBytes = totalBytes,
                                )
                            }
                        }
                        output.flush()
                    }
                }

                _state.value = InAppUpdateState.Downloading(
                    version = versionLabel,
                    progress = 1f,
                    downloadedBytes = downloaded,
                    totalBytes = if (totalBytes > 0L) totalBytes else downloaded,
                )

                return digest.digest().joinToString("") { "%02x".format(it) }
            }
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun readArchiveInfo(path: String) =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.packageManager.getPackageArchiveInfo(
                path,
                PackageManager.PackageInfoFlags.of(0),
            )
        } else {
            @Suppress("DEPRECATION")
            appContext.packageManager.getPackageArchiveInfo(path, 0)
        }

    private fun stageAndCommitSession(
        apkFile: File,
        archivePkg: String,
        versionLabel: String,
        fallbackUrl: String?,
    ) {
        _state.value = InAppUpdateState.Installing(versionLabel)
        val packageInstaller = appContext.packageManager.packageInstaller

        // Abandon stale sessions owned by us before creating a fresh one.
        runCatching {
            packageInstaller.mySessions.forEach { info ->
                runCatching { packageInstaller.abandonSession(info.sessionId) }
            }
        }

        val apkSize = apkFile.length()
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(archivePkg)
            setSize(apkSize)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }

        val sessionId = packageInstaller.createSession(params)
        val session = packageInstaller.openSession(sessionId)
        try {
            session.openWrite("base.apk", 0L, apkSize).use { out ->
                FileInputStream(apkFile).use { input ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        out.write(buf, 0, read)
                    }
                }
                session.fsync(out)
            }

            // Delete our private temporary APK immediately BEFORE commit so zero leftovers remain
            // even when Android terminates this process to apply the self-update.
            clearPendingRefs()
            cleanupUpdateCache(appContext)

            val callbackIntent = Intent(appContext, UpdateInstallReceiver::class.java).apply {
                setPackage(appContext.packageName)
                action = ACTION_INSTALL_RESULT
                putExtra(EXTRA_VERSION, versionLabel)
                putExtra(EXTRA_FALLBACK_URL, fallbackUrl)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val pendingIntent = PendingIntent.getBroadcast(appContext, sessionId, callbackIntent, flags)
            session.commit(pendingIntent.intentSender)
        } catch (err: Throwable) {
            runCatching { session.abandon() }
            clearPendingRefs()
            cleanupUpdateCache(appContext)
            throw err
        } finally {
            runCatching { session.close() }
        }
    }

    private fun clearPendingRefs() {
        pendingVerifiedFile = null
        pendingArchivePkg = null
        pendingFallbackUrl = null
        pendingConfirmIntent = null
    }

    companion object {
        private const val UPDATE_CACHE_DIR = "in_app_updates"
        private const val UPDATE_APK_NAME = "unda-update.apk"
        private const val ACTION_INSTALL_RESULT = "app.undertone.action.UPDATE_INSTALL_RESULT"
        private const val EXTRA_VERSION = "extra_update_version"
        private const val EXTRA_FALLBACK_URL = "extra_update_fallback_url"
        private const val RELEASES_LATEST_URL = "https://github.com/VICHiNG16/unda/releases/latest"

        fun cleanupUpdateCache(context: Context, abandonStaleSessions: Boolean = false) {
            runCatching {
                File(context.cacheDir, UPDATE_CACHE_DIR).deleteRecursively()
            }
            runCatching {
                context.cacheDir.listFiles()
                    ?.filter { it.isFile && it.name.endsWith(".apk", ignoreCase = true) }
                    ?.forEach { it.delete() }
            }
            if (abandonStaleSessions) {
                runCatching {
                    val installer = context.packageManager.packageInstaller
                    installer.mySessions.forEach { info ->
                        runCatching { installer.abandonSession(info.sessionId) }
                    }
                }
            }
        }
    }
}

class UpdateInstallReceiver : BroadcastReceiver(), KoinComponent {
    private val installer: AppUpdateInstaller by inject()

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return
        installer.handleInstallBroadcast(context, intent)
    }
}
