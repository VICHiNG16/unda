package app.undertone

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.undertone.core.data.local.UserPreferencesDataSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = UserPreferencesDataSource(context.applicationContext)
                if (action == Intent.ACTION_MY_PACKAGE_REPLACED) {
                    AppUpdateInstaller.cleanupUpdateCache(
                        context.applicationContext,
                        abandonStaleSessions = true,
                    )
                    prefs.clearCachedUpdateState()
                }
                val privacy = prefs.privacySettings.first()
                if (privacy.backgroundSyncEnabled) {
                    UndaBackgroundService.syncServiceState(context.applicationContext, true)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
