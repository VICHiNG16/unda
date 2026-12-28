package app.undertone.core.detection

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

enum class InstallOrigin {
    STORE_OR_SESSION_INSTALLER,
    SIDELOADED_FILE,
    UNKNOWN,
}

object PermissionHelper {
    fun hasNotificationListenerAccess(context: Context): Boolean {
        val enabledPackages = NotificationManagerCompat.getEnabledListenerPackages(context)
        return context.packageName in enabledPackages
    }

    fun detectInstallOrigin(context: Context): InstallOrigin {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return InstallOrigin.UNKNOWN
        }
        return runCatching {
            val info = context.packageManager.getInstallSourceInfo(context.packageName)
            when (info.packageSource) {
                PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE,
                PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE,
                -> InstallOrigin.SIDELOADED_FILE

                PackageInstaller.PACKAGE_SOURCE_STORE,
                PackageInstaller.PACKAGE_SOURCE_OTHER,
                -> InstallOrigin.STORE_OR_SESSION_INSTALLER

                else -> InstallOrigin.UNKNOWN
            }
        }.getOrDefault(InstallOrigin.UNKNOWN)
    }

    fun buildNotificationListenerSettingsIntent(context: Context): Intent {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val component = ComponentName(context, MediaListenerService::class.java)
            val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).apply {
                putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component.flattenToString())
            }
            if (detail.resolveActivity(context.packageManager) != null) {
                return detail
            }
        }
        return Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    }

    fun openNotificationListenerSettings(context: Context) {
        val candidates = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val component = ComponentName(context, MediaListenerService::class.java)
                add(
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).apply {
                        putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component.flattenToString())
                    },
                )
            }
            add(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        for (intent in candidates) {
            if (tryStartActivity(context, intent)) return
        }
        openAppDetailsSettings(context)
    }

    fun openAppDetailsSettings(context: Context) {
        if (tryStartActivity(context, buildAppDetailsSettingsIntent(context))) return
        tryStartActivity(context, Intent(Settings.ACTION_SETTINGS))
    }

    private fun tryStartActivity(context: Context, intent: Intent): Boolean {
        if (context !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
        }.isSuccess
    }

    fun buildAppDetailsSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = android.net.Uri.fromParts("package", context.packageName, null)
        }
}
