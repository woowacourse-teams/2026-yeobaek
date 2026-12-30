package com.yeobaek.core.app

import com.russhwolf.settings.Settings
import com.yeobaek.BuildKonfig
import com.yeobaek.core.analytics.AnalyticsClient
import com.yeobaek.core.analytics.AnalyticsEvent
import com.yeobaek.core.analytics.AnalyticsTracker
import com.yeobaek.core.analytics.InviteLinkOpened
import com.yeobaek.core.analytics.NoOpAnalyticsClient
import com.yeobaek.core.common.TrackedScreen
import com.yeobaek.core.config.AppConfigStartup
import com.yeobaek.core.config.FirebaseRemoteConfigDataSource
import com.yeobaek.core.crashlytics.CrashContext
import com.yeobaek.core.crashlytics.CrashOperation
import com.yeobaek.core.crashlytics.FirebaseCrashSink
import com.yeobaek.core.invitation.AppInvitations
import com.yeobaek.core.network.ApiProvider
import com.yeobaek.core.network.CrashReporter
import com.yeobaek.core.network.NetworkMonitor
import com.yeobaek.core.network.NetworkProvider
import com.yeobaek.core.network.NoOpNetworkMonitor
import com.yeobaek.core.notification.AppNotifications
import com.yeobaek.core.notification.NotificationPresentation
import com.yeobaek.core.notification.NotificationRegistrationCoordinator
import com.yeobaek.core.readingprogress.ReadingProgressStore
import com.yeobaek.core.readingprogress.ReadingProgressSyncCoordinator
import com.yeobaek.core.readingprogress.ReadingProgressSyncReason
import com.yeobaek.core.readingprogress.ReadingProgressTelemetry
import com.yeobaek.core.survey.SurveyLinkLauncher
import com.yeobaek.core.update.AppStoreUpdateSession
import com.yeobaek.core.update.UpdatePolicyPlatform
import com.yeobaek.core.update.UpdatePolicyRepository
import com.yeobaek.core.update.UpdatePolicySource
import com.yeobaek.data.local.AiQuestionRetryStore
import com.yeobaek.data.local.GuideOnboardingPreferences
import com.yeobaek.data.local.NotificationRegistrationPreferences
import com.yeobaek.data.local.PatchNotePreferences
import com.yeobaek.data.local.ReaderPreferences
import com.yeobaek.data.local.SurveyPreferences
import com.yeobaek.data.local.UpdatePolicyPreferences
import com.yeobaek.data.local.UserPreferences
import com.yeobaek.data.repository.AiParticipantRepository
import com.yeobaek.data.repository.AppConfigRepository
import com.yeobaek.data.repository.BookRepository
import com.yeobaek.data.repository.CommentRepository
import com.yeobaek.data.repository.GroupRepository
import com.yeobaek.data.repository.NotificationRepository
import com.yeobaek.data.repository.PublicRoomRepository
import com.yeobaek.data.repository.ReaderRepository
import com.yeobaek.data.repository.SurveyRepository
import com.yeobaek.data.repository.UserRepository
import com.yeobaek.data.repositoryImpl.remote.AiParticipantRepositoryImpl
import com.yeobaek.data.repositoryImpl.remote.AppConfigRepositoryImpl
import com.yeobaek.data.repositoryImpl.remote.BookRepositoryImpl
import com.yeobaek.data.repositoryImpl.remote.CommentRepositoryImpl
import com.yeobaek.data.repositoryImpl.remote.GroupRepositoryImpl
import com.yeobaek.data.repositoryImpl.remote.NotificationRepositoryImpl
import com.yeobaek.data.repositoryImpl.remote.PublicRoomRepositoryImpl
import com.yeobaek.data.repositoryImpl.remote.ReaderRepositoryImpl
import com.yeobaek.data.repositoryImpl.remote.SurveyRepositoryImpl
import com.yeobaek.data.repositoryImpl.remote.UserRepositoryImpl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class AppContainer(
    private val isDebug: Boolean,
    val appVersion: String,
    val appVersionCode: Int,
    installationId: String,
    val readingProgressStore: ReadingProgressStore,
    private val networkMonitor: NetworkMonitor = NoOpNetworkMonitor,
    analyticsClient: AnalyticsClient = NoOpAnalyticsClient,
    updatePolicySource: UpdatePolicySource? = null,
    updatePolicyPlatform: UpdatePolicyPlatform = UpdatePolicyPlatform.ANDROID,
    private val aiQuestionRetryStoreFactory: ((Int, Long) -> AiQuestionRetryStore)? = null,
) {
    private val settings = Settings()
    internal val patchNotePreferences = PatchNotePreferences(settings)
    val patchNote = patchNotePreferences.observeFor(updatePolicyPlatform, appVersion)

    val userPreferences = UserPreferences(settings)
    val readerPreferences = ReaderPreferences(settings)
    val guideOnboardingPreferences = GuideOnboardingPreferences(settings)
    val surveyPreferences = SurveyPreferences(settings)

    internal fun aiQuestionRetryStore(clubId: Long): AiQuestionRetryStore? =
        userPreferences.getUserId()?.let { memberId ->
            aiQuestionRetryStoreFactory?.invoke(memberId, clubId) ?: AiQuestionRetryStore(settings, memberId, clubId)
        }

    val appStoreUpdateSession = if (updatePolicyPlatform ==
        UpdatePolicyPlatform.IOS
    ) {
        AppStoreUpdateSession(settings)
    } else {
        null
    }

    val analyticsTracker = AnalyticsTracker(
        client = analyticsClient,
        commonProperties = mapOf(
            ENVIRONMENT_PROPERTY to if (isDebug) ENVIRONMENT_DEVELOPMENT else ENVIRONMENT_PRODUCTION,
            "installation_id" to installationId,
            "app_version" to appVersion,
            "app_version_code" to appVersionCode,
        ),
    )

    val crashReporter = CrashReporter(isDebug = isDebug)

    fun trackDebugEvent(event: AnalyticsEvent) {
        if (isDebug) analyticsTracker.track(event)
    }

    val appName = if (isDebug) "조밀" else "여백"

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val surveyLinkLauncher = SurveyLinkLauncher(surveyPreferences, applicationScope)
    private var updatePolicyUpdatesJob: Job? = null
    val updatePolicyRepository = UpdatePolicyRepository(
        preferences = UpdatePolicyPreferences(settings, updatePolicyPlatform),
        source = updatePolicySource,
        onFailure = { exception ->
            FirebaseCrashSink.log("Update policy refresh failed: ${exception::class.simpleName}")
        },
    )
    private val networkProvider = NetworkProvider(
        userPreferences = userPreferences,
        isDebug = isDebug,
        awaitRequestPermission = {
            updatePolicyRepository.awaitSupportedVersion(appVersionCode)
        },
    )

    private val apiProvider = ApiProvider(
        ktorfit = networkProvider.ktorfit,
    )

    private val readingProgressTelemetry = ReadingProgressTelemetry(
        analytics = analyticsTracker,
        crash = crashReporter,
        currentMemberId = userPreferences::getUserId,
    )
    val readingProgressSync = ReadingProgressSyncCoordinator(
        memberId = userPreferences.userId,
        store = readingProgressStore,
        sender = networkProvider.readingProgressSender,
        scope = applicationScope,
        onEvent = readingProgressTelemetry::record,
    )

    val invitations = AppInvitations { request ->
        analyticsTracker.track(InviteLinkOpened(request.id, request.code != null, request.attribution))
    }

    val notifications = AppNotifications { analyticsTracker.track(it) }
    val notificationRepository: NotificationRepository = NotificationRepositoryImpl(apiProvider.notificationApi)
    private val notificationRegistration = NotificationRegistrationCoordinator(
        memberId = userPreferences.userId,
        preferences = NotificationRegistrationPreferences(settings),
        repository = notificationRepository,
        server = networkProvider.baseUrl,
        scope = applicationScope,
        onFailure = { exception ->
            FirebaseCrashSink.log("Notification registration failed: ${exception::class.simpleName}")
        },
    )

    val notificationInstallationId = notificationRegistration.installationId

    val appConfigRepository: AppConfigRepository = AppConfigRepositoryImpl(
        dataSource = FirebaseRemoteConfigDataSource(),
        patchNotePreferences = patchNotePreferences,
    )
    private val appConfigScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val appConfigStartup = AppConfigStartup(
        repository = appConfigRepository,
        scope = appConfigScope,
    )

    private val userRepositoryImpl = UserRepositoryImpl(
        userApi = apiProvider.userApi,
        userPreferences = userPreferences,
        readingProgressSync = readingProgressSync,
        onCleanupFailure = { exception ->
            crashReporter.recordException(
                exception,
                CrashContext(TrackedScreen.MY_PAGE, CrashOperation.ACCOUNT_DELETE_CLEANUP_FAILED),
            )
        },
    )
    val userRepository: UserRepository = userRepositoryImpl
    val bookRepository: BookRepository = BookRepositoryImpl(
        bookApi = apiProvider.bookApi,
    )
    val commentRepository: CommentRepository = CommentRepositoryImpl(
        commentApi = apiProvider.commentApi,
    )
    val groupRepository: GroupRepository = GroupRepositoryImpl(
        clubApi = apiProvider.clubApi,
    )
    val aiParticipantRepository: AiParticipantRepository = AiParticipantRepositoryImpl(
        api = apiProvider.aiParticipantApi,
    )
    val publicRoomRepository: PublicRoomRepository = PublicRoomRepositoryImpl(
        publicRoomApi = apiProvider.publicRoomApi,
    )
    val readerRepository: ReaderRepository = ReaderRepositoryImpl(
        readerApi = apiProvider.readerApi,
    )
    val surveyRepository: SurveyRepository = SurveyRepositoryImpl(
        surveyApi = apiProvider.surveyApi,
    )

    val posthogApiKey = if (isDebug) BuildKonfig.POSTHOG_DEBUG_API_KEY else BuildKonfig.POSTHOG_RELEASE_API_KEY

    val apiBaseUrl = networkProvider.baseUrl

    init {
        applicationScope.launch {
            networkMonitor.isConnected.collect { connected ->
                if (connected) readingProgressSync.requestSync(ReadingProgressSyncReason.NETWORK_RESTORED)
            }
        }
        analyticsClient.setup(
            apiKey = posthogApiKey,
            host = BuildKonfig.POSTHOG_HOST,
            isDebug = isDebug,
        )
        analyticsTracker.registerCommonProperties()
        userPreferences.getUserId()?.let(analyticsTracker::identify)
    }

    fun onForeground() {
        appConfigStartup.onForeground()
        readingProgressSync.requestSync(ReadingProgressSyncReason.FOREGROUND)
        applicationScope.launch { userRepositoryImpl.retryPendingReadingProgressCleanup() }
    }

    fun updateFirebaseInstallationId(installationId: String) {
        notificationRegistration.updateInstallationId(installationId)
    }

    fun refreshUpdatePolicy() {
        applicationScope.launch {
            updatePolicyRepository.refresh()
        }
    }

    fun startUpdatePolicyUpdates() {
        if (updatePolicyUpdatesJob?.isActive == true) return
        updatePolicyUpdatesJob = applicationScope.launch {
            updatePolicyRepository.refresh()
            updatePolicyRepository.awaitFirstRefresh()
            updatePolicyRepository.observeUpdates()
        }
    }

    fun handleReceivedNotification(data: Map<String, String>): NotificationPresentation =
        notifications.handleReceived(data)

    fun onNotificationOpened(data: Map<String, String>) {
        notifications.onOpened(data)
    }

    fun onInvitationOpened(uri: String) {
        invitations.open(uri)
    }

    fun close() {
        networkMonitor.close()
        applicationScope.cancel()
        appConfigScope.cancel()
        networkProvider.close()
        readingProgressStore.close()
    }

    companion object {
        private const val ENVIRONMENT_PROPERTY = "environment"
        private const val ENVIRONMENT_DEVELOPMENT = "development"
        private const val ENVIRONMENT_PRODUCTION = "production"
    }
}
