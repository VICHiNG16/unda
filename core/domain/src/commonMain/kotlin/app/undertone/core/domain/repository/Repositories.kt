package app.undertone.core.domain.repository

import app.undertone.core.model.AppRemoteConfig
import app.undertone.core.model.CompletedListen
import app.undertone.core.model.FeedPage
import app.undertone.core.model.FriendRequestItem
import app.undertone.core.model.FriendSummary
import app.undertone.core.model.NowPlayingEmission
import app.undertone.core.model.ScrobbleMode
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
    suspend fun setOnboardingCompleted(completed: Boolean)
    suspend fun setDemoModeEnabled(enabled: Boolean)
    suspend fun setPackageOverride(packageName: String, label: String, allowed: Boolean)
    suspend fun removePackageOverride(packageName: String)
}
