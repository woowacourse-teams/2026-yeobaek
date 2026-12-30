package com.yeobaek

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import android.util.Log
import com.google.firebase.messaging.FirebaseMessaging
import com.yeobaek.analytics.AndroidPostHogAnalyticsClient
import com.yeobaek.core.app.AppContainer
import com.yeobaek.core.network.AndroidNetworkMonitor
import com.yeobaek.core.notification.ACTIVITY_NOTIFICATION_CHANNEL_ID
import com.yeobaek.data.local.AndroidInstallationIdStore
import com.yeobaek.data.local.createAiQuestionRetryStoreFactory
import com.yeobaek.data.local.readingprogress.createReadingProgressStore
import com.yeobaek.update.FirebaseUpdatePolicySource
import com.yeobaek.update.RecommendedUpdatePreferences
import com.yeobaek.update.RecommendedUpdateSession

class YeobaekApplication : Application() {
    lateinit var appContainer: AppContainer
        private set
    lateinit var recommendedUpdateSession: RecommendedUpdateSession
        private set

    override fun onCreate() {
        super.onCreate()
        recommendedUpdateSession = RecommendedUpdateSession(
            RecommendedUpdatePreferences(getSharedPreferences("recommendedUpdates", MODE_PRIVATE)),
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(
                    ACTIVITY_NOTIFICATION_CHANNEL_ID,
                    getString(R.string.notification_channel_name),
                    NotificationManager.IMPORTANCE_HIGH,
                ),
            )
        }

        val isDebug = BuildConfig.DEBUG
        appContainer = AppContainer(
            isDebug = isDebug,
            appVersion = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
            installationId = AndroidInstallationIdStore(noBackupFilesDir).getOrCreate(),
            readingProgressStore = createReadingProgressStore(this),
            networkMonitor = AndroidNetworkMonitor(this),
            updatePolicySource = FirebaseUpdatePolicySource(isDebug = isDebug),
            analyticsClient = AndroidPostHogAnalyticsClient(
                application = this,
            ),
            aiQuestionRetryStoreFactory = createAiQuestionRetryStoreFactory(this),
        )
        appContainer.startUpdatePolicyUpdates()

        FirebaseMessaging.getInstance().register()
            .addOnFailureListener { error ->
                Log.e("FCM", "Registration failed", error)
            }
    }
}
