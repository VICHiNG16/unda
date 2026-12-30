package app.undertone.core.domain.repository

import app.undertone.core.model.AdminDashboardData
import app.undertone.core.model.AnthemTrack
import app.undertone.core.model.AppRemoteConfig
import app.undertone.core.model.AppUpdateInfo
import app.undertone.core.model.ChatMessageItem
import app.undertone.core.model.ChatRoomSummary
import app.undertone.core.model.CompletedListen
import app.undertone.core.model.FeedPage
import app.undertone.core.model.FeedPostComment
import app.undertone.core.model.FeedPostItem
import app.undertone.core.model.FriendRequestItem
import app.undertone.core.model.FriendSummary
import app.undertone.core.model.NowPlayingEmission
import app.undertone.core.model.ScrobbleMode
import app.undertone.core.model.SharedProfileCard
import app.undertone.core.model.TrackSummary
import app.undertone.core.model.UserFeedbackItem
import app.undertone.core.model.UserPrivacySettings
import app.undertone.core.model.UserProfile
import app.undertone.core.model.UserProfileDetail
import kotlinx.coroutines.flow.Flow

interface OutboxRepository {
    suspend fun enqueueNowPlaying(emission: NowPlayingEmission)
    suspend fun enqueueListen(listen: CompletedListen, playedAtEpochMs: Long)
    suspend fun flushNow(): Boolean
}

interface AuthRepository {
    val isBackendConfigured: Boolean
    val currentUser: Flow<UserProfile?>
    suspend fun signUpWithEmailPassword(
        email: String,
        password: String,
        username: String? = null,
    ): Result<Boolean>
    suspend fun signInWithEmailPassword(email: String, password: String): Result<Unit>
    suspend fun requestEmailOtp(email: String): Result<Unit>
    suspend fun verifyEmailOtp(email: String, token: String): Result<Unit>
    suspend fun requestPasswordReset(email: String): Result<Unit>
    suspend fun updatePassword(newPassword: String): Result<Unit>
    suspend fun importAuthCallback(rawUri: String): Result<Boolean>
    suspend fun signInWithGoogleOAuth(): Result<Unit>
    suspend fun signInWithGoogleIdToken(idToken: String, rawNonce: String?): Result<Unit>
    suspend fun checkUsernameAvailable(username: String): Result<Boolean>
    suspend fun completeProfile(username: String, displayName: String?): Result<UserProfile>
    suspend fun signOut(): Result<Unit>
    suspend fun deleteAccount(): Result<Unit>
    suspend fun exportMyData(): Result<String>
}

interface FeedRepository {
    suspend fun getCachedFeed(): List<app.undertone.core.model.FeedItem> = emptyList()
    suspend fun getFeed(): Result<FeedPage>
    suspend fun getFeedChanges(sinceEpochMs: Long): Result<FeedPage>
    suspend fun reportWrongMatch(
        rawKeyHex: String,
        rawArtist: String,
        rawTitle: String,
        reportedTrackId: String?,
        note: String,
    ): Result<Unit>
    suspend fun getRemoteConfig(): Result<AppRemoteConfig>
    suspend fun toggleReaction(
        targetUserId: String,
        rawKeyHex: String,
        emoji: String,
    ): Result<String>
}

interface FriendsRepository {
    suspend fun listFriends(): Result<List<FriendSummary>>
    suspend fun listRequests(): Result<List<FriendRequestItem>>
    suspend fun searchUsers(query: String): Result<List<FriendSummary>>
    suspend fun sendFriendRequest(username: String): Result<Unit>
    suspend fun respondFriendRequest(userId: String, accept: Boolean): Result<Unit>
    suspend fun removeFriend(userId: String): Result<Unit>
    suspend fun blockUser(userId: String): Result<Unit>
    suspend fun createInviteLink(): Result<String>
    suspend fun redeemInviteCode(code: String): Result<Unit>
    suspend fun getProfileDetail(userId: String): Result<UserProfileDetail>
}

interface SettingsRepository {
    val privacySettings: Flow<UserPrivacySettings>
    val onboardingCompleted: Flow<Boolean>
    val demoModeEnabled: Flow<Boolean>
    val packageOverrides: Flow<Map<String, Boolean>>
    suspend fun setSharingEnabled(enabled: Boolean)
    suspend fun setGhostUntil(epochMs: Long?)
    suspend fun setYoutubeOptIn(optIn: Boolean)
    suspend fun setPreferredPlatform(platformId: String)
    suspend fun setHistoryDays(days: Int)
    suspend fun setScrobbleMode(mode: ScrobbleMode)
    suspend fun setBackgroundSyncEnabled(enabled: Boolean)
    suspend fun setPushNotificationsEnabled(enabled: Boolean)
    suspend fun setOnboardingCompleted(completed: Boolean)
    suspend fun setDemoModeEnabled(enabled: Boolean)
    suspend fun setPackageOverride(packageName: String, label: String, allowed: Boolean)
    suspend fun removePackageOverride(packageName: String)
}

interface SocialRepository {
    suspend fun listChatRooms(): Result<List<ChatRoomSummary>>
    suspend fun openOrCreateDm(friendId: String): Result<String>
    suspend fun createChatGroup(name: String, subtitle: String = "", memberIds: List<String> = emptyList()): Result<String>
    suspend fun addChatGroupMembers(roomId: String, memberIds: List<String>): Result<Int>
    suspend fun updateChatGroup(roomId: String, name: String, subtitle: String = ""): Result<Unit>
    suspend fun leaveChatGroup(roomId: String): Result<Unit>
    suspend fun getChatMessages(roomId: String, beforeId: Long? = null, afterId: Long? = null, limit: Int = 40): Result<List<ChatMessageItem>>
    suspend fun sendChatMessage(roomId: String, body: String = "", track: TrackSummary? = null): Result<ChatMessageItem>
    suspend fun listFeedPosts(groupId: String? = null, limit: Int = 30): Result<List<FeedPostItem>>
    suspend fun createFeedPost(caption: String, track: TrackSummary?, groupId: String? = null): Result<FeedPostItem>
    suspend fun toggleFeedPostReaction(postId: String, emoji: String): Result<String>
    suspend fun addFeedPostComment(postId: String, body: String): Result<FeedPostComment>
    suspend fun getFeedPostComments(postId: String): Result<List<FeedPostComment>>
    suspend fun deleteFeedPost(postId: String): Result<Unit>
    suspend fun updateProfileCustomization(displayName: String?, bio: String, vibeTag: String, anthem: AnthemTrack?, favoriteTracks: List<TrackSummary>): Result<Unit>
    suspend fun submitFeedback(category: String, message: String, rating: Int? = null, appVersion: String = ""): Result<UserFeedbackItem>
    suspend fun listMyFeedback(): Result<List<UserFeedbackItem>>
    suspend fun checkForAppUpdates(currentVersionName: String): Result<AppUpdateInfo>
    suspend fun getProfileByUsername(username: String): Result<SharedProfileCard>
    suspend fun checkIsAdmin(): Result<Boolean>
    suspend fun getAdminDashboard(): Result<AdminDashboardData>
    suspend fun adminUpdateFeedbackStatus(feedbackId: Long, status: String): Result<Unit>
    suspend fun adminResolveOpsAlert(alertId: Long): Result<Unit>
    suspend fun adminResolveAllOpsAlerts(): Result<Int>
    suspend fun adminUpdateAppConfig(minSupportedVersion: Int, killSwitch: Boolean, killSwitchMessage: String? = null): Result<Unit>
    suspend fun adminSimulateNowPlaying(title: String, artist: String, sourceApp: String = "spotify", stateCode: Int = 1): Result<Unit>
}
