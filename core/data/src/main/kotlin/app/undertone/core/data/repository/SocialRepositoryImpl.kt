package app.undertone.core.data.repository

import app.undertone.core.data.local.LocalListenDao
import app.undertone.core.data.local.UserPreferencesDataSource
import app.undertone.core.domain.repository.SocialRepository
import app.undertone.core.model.AdminAppConfigState
import app.undertone.core.model.AdminCatalogHealth
import app.undertone.core.model.AdminDailyActivityPoint
import app.undertone.core.model.AdminDashboardData
import app.undertone.core.model.AdminDashboardMetrics
import app.undertone.core.model.AdminFeedbackEntry
import app.undertone.core.model.AdminLiveSessionEntry
import app.undertone.core.model.AdminMatchReportEntry
import app.undertone.core.model.AdminOpsAlertEntry
import app.undertone.core.model.AdminRecentUserEntry
import app.undertone.core.model.AdminStorageTelemetry
import app.undertone.core.model.AdminTableStorageEntry
import app.undertone.core.model.AnthemTrack
import app.undertone.core.model.AppUpdateInfo
import app.undertone.core.model.ChatMemberSummary
import app.undertone.core.model.ChatMessageItem
import app.undertone.core.model.ChatRoomSummary
import app.undertone.core.model.FeedPostComment
import app.undertone.core.model.FeedPostItem
import app.undertone.core.model.FeedReactionSummary
import app.undertone.core.model.PlatformStat
import app.undertone.core.model.SharedProfileCard
import app.undertone.core.model.TrackSummary
import app.undertone.core.model.UserFeedbackItem
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.net.HttpURLConnection
import java.net.URL

internal val socialJson = Json { ignoreUnknownKeys = true }

internal fun TrackSummary.toTrackJsonObject(): JsonObject = buildJsonObject {
    if (id != null) put("track_id", id) else put("track_id", JsonNull)
    put("title", title)
    put("artist", artist)
    if (album != null) put("album", album) else put("album", JsonNull)
    if (coverUrl != null) put("cover_url", coverUrl) else put("cover_url", JsonNull)
    if (durationMs != null) put("duration_ms", durationMs) else put("duration_ms", JsonNull)
    if (deezerId != null) put("deezer_id", deezerId) else put("deezer_id", JsonNull)
    if (itunesId != null) put("itunes_id", itunesId) else put("itunes_id", JsonNull)
    if (itunesTrackUrl != null) put("itunes_track_url", itunesTrackUrl) else put("itunes_track_url", JsonNull)
    if (isrc != null) put("isrc", isrc) else put("isrc", JsonNull)
}

internal fun JsonObject.toTrackSummaryOrNull(): TrackSummary? {
    val title = this["title"]?.primitiveStringOrNull()?.trim().orEmpty()
    val artist = this["artist"]?.primitiveStringOrNull()?.trim().orEmpty()
    if (title.isEmpty() && artist.isEmpty()) return null
    return TrackSummary(
        id = this["track_id"]?.primitiveStringOrNull() ?: this["id"]?.primitiveStringOrNull(),
        title = title,
        artist = artist,
        album = this["album"]?.primitiveStringOrNull(),
        coverUrl = this["cover_url"]?.primitiveStringOrNull(),
        durationMs = this["duration_ms"]?.primitiveLongOrNull(),
        deezerId = this["deezer_id"]?.primitiveLongOrNull(),
        itunesId = this["itunes_id"]?.primitiveLongOrNull(),
        isrc = this["isrc"]?.primitiveStringOrNull(),
        itunesTrackUrl = this["itunes_track_url"]?.primitiveStringOrNull(),
    )
}

internal fun AnthemTrack.toAnthemJsonObject(): JsonObject = buildJsonObject {
    track.toTrackJsonObject().forEach { (k, v) -> put(k, v) }
    val trimmedNote = note.trim().take(80)
    if (trimmedNote.isNotEmpty()) put("note", trimmedNote)
}

internal fun JsonObject.toAnthemTrackOrNull(): AnthemTrack? {
    val track = toTrackSummaryOrNull() ?: return null
    val note = this["note"]?.primitiveStringOrNull().orEmpty()
    return AnthemTrack(track = track, note = note)
}

private fun JsonElement.primitiveStringOrNull(): String? =
    (this as? JsonPrimitive)?.takeUnless { it is JsonNull }?.contentOrNull

private fun JsonElement.primitiveLongOrNull(): Long? =
    (this as? JsonPrimitive)?.takeUnless { it is JsonNull }?.longOrNull

private fun JsonElement.primitiveIntOrNull(): Int? =
    (this as? JsonPrimitive)?.takeUnless { it is JsonNull }?.intOrNull

private fun JsonElement.primitiveBooleanOrNull(): Boolean? =
    (this as? JsonPrimitive)?.takeUnless { it is JsonNull }?.booleanOrNull

private fun JsonElement.asObjectOrNull(): JsonObject? = this as? JsonObject

private fun JsonElement.asArrayOrNull(): JsonArray? = this as? JsonArray

private fun parseIsoEpochMs(raw: String?): Long {
    if (raw.isNullOrBlank()) return 0L
    return runCatching { Instant.parse(raw).toEpochMilliseconds() }.getOrDefault(0L)
}

internal fun isNewerSemver(latest: String, current: String): Boolean {
    data class ParsedSemver(val core: List<Int>, val preRelease: List<String>)

    fun parseVersion(version: String): ParsedSemver? {
        val withoutMeta = version.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('+')
        if (withoutMeta.isBlank()) return null
        val coreRaw = withoutMeta.substringBefore('-')
        val preRaw = withoutMeta.substringAfter('-', missingDelimiterValue = "")
        val core = coreRaw.split('.').map { part -> part.filter(Char::isDigit).toIntOrNull() ?: 0 }
        if (core.isEmpty()) return null
        val pre = preRaw.takeIf { it.isNotBlank() }
            ?.lowercase()
            ?.split('.')
            ?.filter { it.isNotBlank() }
            .orEmpty()
        return ParsedSemver(core = core, preRelease = pre)
    }

    val tokenRegex = Regex("\\d+|\\D+")

    fun comparePreIdentifier(a: String, b: String): Int {
        val aNum = a.toLongOrNull()
        val bNum = b.toLongOrNull()
        if (aNum != null && bNum != null) return aNum.compareTo(bNum)
        if (aNum != null) return -1
        if (bNum != null) return 1

        val aTokens = tokenRegex.findAll(a).map { it.value }.toList()
        val bTokens = tokenRegex.findAll(b).map { it.value }.toList()
        val len = minOf(aTokens.size, bTokens.size)
        for (i in 0 until len) {
            val ta = aTokens[i]
            val tb = bTokens[i]
            val tna = ta.toLongOrNull()
            val tnb = tb.toLongOrNull()
            val cmp = if (tna != null && tnb != null) {
                tna.compareTo(tnb)
            } else {
                ta.compareTo(tb)
            }
            if (cmp != 0) return cmp
        }
        return aTokens.size.compareTo(bTokens.size)
    }

    val latestParsed = parseVersion(latest) ?: return false
    val currentParsed = parseVersion(current) ?: return false

    val maxCore = maxOf(latestParsed.core.size, currentParsed.core.size)
    for (i in 0 until maxCore) {
        val l = latestParsed.core.getOrElse(i) { 0 }
        val c = currentParsed.core.getOrElse(i) { 0 }
        if (l != c) return l > c
    }

    val lp = latestParsed.preRelease
    val cp = currentParsed.preRelease
    if (lp.isEmpty() && cp.isEmpty()) return false
    if (lp.isEmpty()) return true
    if (cp.isEmpty()) return false

    val minPre = minOf(lp.size, cp.size)
    for (i in 0 until minPre) {
        val cmp = comparePreIdentifier(lp[i], cp[i])
        if (cmp != 0) return cmp > 0
    }
    return lp.size > cp.size
}

private val sha256Regex = Regex("\\b[a-fA-F0-9]{64}\\b")
private val exactSha256Regex = Regex("^[a-fA-F0-9]{64}$")

internal fun extractTagFromGithubRedirect(locationOrUrl: String?): String? {
    val raw = locationOrUrl?.trim().orEmpty()
    if (raw.isEmpty()) return null
    val marker = "/releases/tag/"
    val idx = raw.indexOf(marker)
    if (idx < 0) return null
    val tagSegment = raw.substring(idx + marker.length)
        .substringBefore('?')
        .substringBefore('#')
        .substringBefore('/')
        .trim()
    if (tagSegment.isEmpty()) return null
    return runCatching { java.net.URLDecoder.decode(tagSegment, Charsets.UTF_8.name()) }
        .getOrDefault(tagSegment)
        .takeIf { it.isNotBlank() }
}

internal fun extractGithubAssetSha256(digestField: String?): String? {
    val raw = digestField?.trim().orEmpty()
    if (!raw.startsWith("sha256:", ignoreCase = true)) return null
    val hex = raw.substringAfter(':').trim()
    return hex.takeIf { exactSha256Regex.matches(it) }?.lowercase()
}

internal fun extractSha256FromText(text: String, preferredFileName: String? = null): String? {
    if (text.isBlank()) return null
    val lines = text.lineSequence().toList()
    if (!preferredFileName.isNullOrBlank()) {
        val matchLine = lines.firstOrNull { line ->
            line.contains(preferredFileName, ignoreCase = true) && sha256Regex.containsMatchIn(line)
        }
        if (matchLine != null) {
            return sha256Regex.find(matchLine)?.value?.lowercase()
        }
    }
    val labeledLine = lines.firstOrNull { line ->
        line.contains("sha-256", ignoreCase = true) || line.contains("sha256", ignoreCase = true)
    }
    if (labeledLine != null) {
        sha256Regex.find(labeledLine)?.value?.let { return it.lowercase() }
    }
    return sha256Regex.find(text)?.value?.lowercase()
}

class SocialRepositoryImpl(
    private val client: SupabaseClient?,
    private val prefs: UserPreferencesDataSource? = null,
    @Suppress("UNUSED_PARAMETER") private val localListenDao: LocalListenDao? = null,
) : SocialRepository {

    private data class CachedReleaseSnapshot(
        val etag: String?,
        val tagName: String,
        val releaseNotes: String,
        val releaseUrl: String?,
        val apkDownloadUrl: String?,
        val sha256Checksum: String?,
    )

    @Volatile
    private var cachedGithubRelease: CachedReleaseSnapshot? = null

    private fun requireClient(): SupabaseClient {
        val sb = client ?: error("Supabase backend is not configured.")
        if (sb.auth.currentUserOrNull() == null) {
            error("Please sign in to use social features.")
        }
        return sb
    }

    private fun <T> Result<T>.mapSocialError(): Result<T> = fold(
        onSuccess = { Result.success(it) },
        onFailure = { err ->
            val m = err.message.orEmpty().lowercase()
            val friendly = when {
                "rate_limit" in m -> "You're sending too fast. Please wait a moment."
                "not_a_member" in m || "forbidden" in m -> "You don't have access to this conversation."
                "not_friends" in m -> "You can only message friends."
                "blocked" in m -> "Action unavailable."
                "empty_message" in m -> "Message cannot be empty."
                "invalid_emoji" in m -> "Unsupported reaction."
                "post_not_found" in m -> "This post is no longer available."
                "room_not_found" in m -> "This conversation is no longer available."
                "unauthenticated" in m || "jwt" in m -> "Please sign in again to continue."
                else -> err.message?.lineSequence()?.firstOrNull()?.take(160) ?: "Something went wrong."
            }
            Result.failure(IllegalStateException(friendly, err))
        },
    )

    override suspend fun listChatRooms(): Result<List<ChatRoomSummary>> = runCatching {
        val sb = requireClient()
        val raw = sb.postgrest.rpc("list_chat_rooms").data
        val arr = parseJsonArray(raw)
        arr.mapNotNull { it.asObjectOrNull()?.toChatRoomSummary() }
    }.mapSocialError()

    override suspend fun openOrCreateDm(friendId: String): Result<String> = runCatching {
        val sb = requireClient()
        val raw = sb.postgrest.rpc(
            "open_or_create_dm",
            buildJsonObject { put("p_friend_id", friendId) },
        ).data
        parseRoomId(raw)
    }.mapSocialError()

    override suspend fun createChatGroup(
        name: String,
        subtitle: String,
        memberIds: List<String>,
    ): Result<String> = runCatching {
        val sb = requireClient()
        val raw = sb.postgrest.rpc(
            "create_chat_group",
            buildJsonObject {
                put("p_name", name.trim())
                put("p_subtitle", subtitle.trim())
                put("p_member_ids", JsonArray(memberIds.distinct().map(::JsonPrimitive)))
            },
        ).data
        parseRoomId(raw)
    }.mapSocialError()

    override suspend fun addChatGroupMembers(roomId: String, memberIds: List<String>): Result<Int> = runCatching {
        val sb = requireClient()
        val raw = sb.postgrest.rpc(
            "add_chat_group_members",
            buildJsonObject {
                put("p_room_id", roomId)
                put("p_member_ids", JsonArray(memberIds.distinct().map(::JsonPrimitive)))
            },
        ).data
        parseScalarInt(raw)
    }.mapSocialError()

    override suspend fun updateChatGroup(roomId: String, name: String, subtitle: String): Result<Unit> = runCatching {
        val sb = requireClient()
        sb.postgrest.rpc(
            "update_chat_group",
            buildJsonObject {
                put("p_room_id", roomId)
                put("p_name", name.trim())
                put("p_subtitle", subtitle.trim())
            },
        )
        Unit
    }.mapSocialError()

    override suspend fun leaveChatGroup(roomId: String): Result<Unit> = runCatching {
        val sb = requireClient()
        sb.postgrest.rpc(
            "leave_chat_group",
            buildJsonObject { put("p_room_id", roomId) },
        )
        Unit
    }.mapSocialError()

    override suspend fun getChatMessages(
        roomId: String,
        beforeId: Long?,
        afterId: Long?,
        limit: Int,
    ): Result<List<ChatMessageItem>> = runCatching {
        val sb = requireClient()
        val raw = sb.postgrest.rpc(
            "get_chat_messages",
            buildJsonObject {
                put("p_room_id", roomId)
                if (beforeId != null) put("p_before_id", beforeId)
                if (afterId != null) put("p_after_id", afterId)
                put("p_limit", limit.coerceIn(1, 100))
            },
        ).data
        parseJsonArray(raw).mapNotNull { it.asObjectOrNull()?.toChatMessageItem() }
    }.mapSocialError()

    override suspend fun sendChatMessage(
        roomId: String,
        body: String,
        track: TrackSummary?,
    ): Result<ChatMessageItem> = runCatching {
        val sb = requireClient()
        val raw = sb.postgrest.rpc(
            "send_chat_message",
            buildJsonObject {
                put("p_room_id", roomId)
                put("p_body", body.trim())
                if (track != null) put("p_track", track.toTrackJsonObject()) else put("p_track", JsonNull)
            },
        ).data
        parseJsonObject(raw)?.toChatMessageItem()
            ?: error("Invalid chat message response.")
    }.mapSocialError()

    override suspend fun listFeedPosts(groupId: String?, limit: Int): Result<List<FeedPostItem>> = runCatching {
        val sb = requireClient()
        val raw = sb.postgrest.rpc(
            "list_feed_posts",
            buildJsonObject {
                if (!groupId.isNullOrBlank()) put("p_group_id", groupId)
                put("p_limit", limit.coerceIn(1, 100))
            },
        ).data
        parseJsonArray(raw).mapNotNull { it.asObjectOrNull()?.toFeedPostItem() }
    }.mapSocialError()

    override suspend fun createFeedPost(
        caption: String,
        track: TrackSummary?,
        groupId: String?,
    ): Result<FeedPostItem> = runCatching {
        val sb = requireClient()
        val raw = sb.postgrest.rpc(
            "create_feed_post",
            buildJsonObject {
                put("p_caption", caption.trim())
                if (track != null) put("p_track", track.toTrackJsonObject()) else put("p_track", JsonNull)
                if (!groupId.isNullOrBlank()) put("p_group_id", groupId) else put("p_group_id", JsonNull)
            },
        ).data
        parseJsonObject(raw)?.toFeedPostItem()
            ?: error("Invalid feed post response.")
    }.mapSocialError()

    override suspend fun toggleFeedPostReaction(postId: String, emoji: String): Result<String> = runCatching {
        val sb = requireClient()
        val raw = sb.postgrest.rpc(
            "toggle_feed_post_reaction",
            buildJsonObject {
                put("p_post_id", postId)
                put("p_emoji", emoji)
            },
        ).data
        parseScalarString(raw)
    }.mapSocialError()

    override suspend fun addFeedPostComment(postId: String, body: String): Result<FeedPostComment> = runCatching {
        val sb = requireClient()
        val raw = sb.postgrest.rpc(
            "add_feed_post_comment",
            buildJsonObject {
                put("p_post_id", postId)
                put("p_body", body.trim())
            },
        ).data
        parseJsonObject(raw)?.toFeedPostComment()
            ?: error("Invalid comment response.")
    }.mapSocialError()

    override suspend fun getFeedPostComments(postId: String): Result<List<FeedPostComment>> = runCatching {
        val sb = requireClient()
        val raw = sb.postgrest.rpc(
            "get_feed_post_comments",
            buildJsonObject { put("p_post_id", postId) },
        ).data
        parseJsonArray(raw).mapNotNull { it.asObjectOrNull()?.toFeedPostComment() }
    }.mapSocialError()

    override suspend fun deleteFeedPost(postId: String): Result<Unit> = runCatching {
        val sb = requireClient()
        sb.postgrest.rpc(
            "delete_feed_post",
            buildJsonObject { put("p_post_id", postId) },
        )
        Unit
    }.mapSocialError()

    override suspend fun updateProfileCustomization(
        displayName: String?,
        bio: String,
        vibeTag: String,
        anthem: AnthemTrack?,
        favoriteTracks: List<TrackSummary>,
    ): Result<Unit> = runCatching {
        val sb = requireClient()
        sb.postgrest.rpc(
            "update_profile_customization",
            buildJsonObject {
                val trimmedName = displayName?.trim()
                if (!trimmedName.isNullOrEmpty()) put("p_display_name", trimmedName) else put("p_display_name", JsonNull)
                put("p_bio", bio.trim().take(160))
                put("p_vibe_tag", vibeTag.trim().take(32))
                if (anthem != null) put("p_anthem_track", anthem.toAnthemJsonObject()) else put("p_anthem_track", JsonNull)
                put(
                    "p_favorite_tracks",
                    JsonArray(favoriteTracks.take(4).map { it.toTrackJsonObject() }),
                )
            },
        )
        Unit
    }.mapSocialError()

    override suspend fun submitFeedback(
        category: String,
        message: String,
        rating: Int?,
        appVersion: String,
    ): Result<UserFeedbackItem> = runCatching {
        val sb = client ?: error("Supabase backend is not configured.")
        val normalizedCategory = category.trim().lowercase().ifBlank { "idea" }
        val normalizedMessage = message.trim()
        val normalizedRating = rating?.coerceIn(1, 5)
        val normalizedVersion = appVersion.trim()

        val edgeResult = runCatching {
            val response = sb.functions.invoke(
                "submit-feedback",
                buildJsonObject {
                    put("category", normalizedCategory)
                    put("message", normalizedMessage)
                    if (normalizedRating != null) put("rating", normalizedRating)
                    put("platform", "android")
                    put("app_version", normalizedVersion)
                    put("metadata", JsonObject(emptyMap()))
                },
            )
            if (!response.status.isSuccess()) {
                error("submit-feedback HTTP ${response.status.value}: ${response.bodyAsText()}")
            }
            val body = response.bodyAsText()
            val obj = parseJsonObject(body)
                ?: error("Empty submit-feedback response")
            val payload = obj["feedback"]?.asObjectOrNull() ?: obj
            payload.toUserFeedbackItem()
                ?: error("Malformed submit-feedback response")
        }
        if (edgeResult.isSuccess) {
            return@runCatching edgeResult.getOrThrow()
        }

        val raw = sb.postgrest.rpc(
            "submit_user_feedback",
            buildJsonObject {
                put("p_category", normalizedCategory)
                put("p_message", normalizedMessage)
                if (normalizedRating != null) put("p_rating", normalizedRating) else put("p_rating", JsonNull)
                put("p_platform", "android")
                put("p_app_version", normalizedVersion)
                put("p_metadata", JsonObject(emptyMap()))
            },
        ).data
        parseJsonObject(raw)?.toUserFeedbackItem()
            ?: error("Invalid feedback response.")
    }.mapSocialError()

    override suspend fun listMyFeedback(): Result<List<UserFeedbackItem>> = runCatching {
        val sb = requireClient()
        val raw = sb.postgrest.rpc("list_my_feedback").data
        parseJsonArray(raw).mapNotNull { it.asObjectOrNull()?.toUserFeedbackItem() }
    }.mapSocialError()

    override suspend fun checkForAppUpdates(currentVersionName: String): Result<AppUpdateInfo> {
        val now = System.currentTimeMillis()
        var noReleasesYet = false

        val githubInfo = withContext(Dispatchers.IO) {
            // 1. Primary: GitHub REST API with ETag / If-None-Match (304 costs 0 rate limit)
            val apiResult = runCatching {
                val conn = (URL("https://api.github.com/repos/VICHiNG16/unda/releases/latest").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 6000
                    readTimeout = 6000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "Unda-Android")
                    cachedGithubRelease?.etag?.takeIf { it.isNotBlank() }?.let { etag ->
                        setRequestProperty("If-None-Match", etag)
                    }
                }
                try {
                    when (conn.responseCode) {
                        HttpURLConnection.HTTP_NOT_MODIFIED -> {
                            val cached = cachedGithubRelease ?: return@runCatching null
                            AppUpdateInfo(
                                currentVersion = currentVersionName,
                                latestVersion = cached.tagName,
                                hasUpdate = isNewerSemver(cached.tagName, currentVersionName),
                                releaseNotes = cached.releaseNotes,
                                releaseUrl = cached.releaseUrl,
                                apkDownloadUrl = cached.apkDownloadUrl,
                                sha256Checksum = cached.sha256Checksum,
                                checkedAtEpochMs = now,
                            )
                        }
                        HttpURLConnection.HTTP_NOT_FOUND -> {
                            noReleasesYet = true
                            null
                        }
                        in 200..299 -> {
                            val body = conn.inputStream.bufferedReader().use { it.readText() }
                            val obj = socialJson.parseToJsonElement(body).asObjectOrNull() ?: return@runCatching null
                            val tagName = obj["tag_name"]?.primitiveStringOrNull()?.takeIf { it.isNotBlank() }
                                ?: return@runCatching null
                            val releaseUrl = obj["html_url"]?.primitiveStringOrNull()
                            val notes = obj["body"]?.primitiveStringOrNull().orEmpty()
                            val assets = obj["assets"]?.asArrayOrNull().orEmpty().mapNotNull { it.asObjectOrNull() }
                            val apkAsset = assets.firstOrNull { asset ->
                                val name = asset["name"]?.primitiveStringOrNull().orEmpty()
                                name.contains("foss", ignoreCase = true) && name.endsWith(".apk", ignoreCase = true)
                            } ?: assets.firstOrNull { asset ->
                                asset["name"]?.primitiveStringOrNull()?.endsWith(".apk", ignoreCase = true) == true
                            }
                            val apkName = apkAsset?.get("name")?.primitiveStringOrNull()
                            val apkDownloadUrl = apkAsset?.get("browser_download_url")?.primitiveStringOrNull()
                            var sha256 = extractGithubAssetSha256(apkAsset?.get("digest")?.primitiveStringOrNull())
                                ?: extractSha256FromText(notes, apkName)
                            if (sha256 == null) {
                                val sumsAssetUrl = assets.firstOrNull { asset ->
                                    val name = asset["name"]?.primitiveStringOrNull().orEmpty()
                                    name.equals("SHA256SUMS.txt", ignoreCase = true) ||
                                        (name.contains("sha256", ignoreCase = true) && name.endsWith(".txt", ignoreCase = true))
                                }?.get("browser_download_url")?.primitiveStringOrNull()
                                if (!sumsAssetUrl.isNullOrBlank()) {
                                    val sumsBody = runCatching { httpGet(sumsAssetUrl, "text/plain") }.getOrNull()
                                    if (!sumsBody.isNullOrBlank()) {
                                        sha256 = extractSha256FromText(sumsBody, apkName)
                                    }
                                }
                            }
                            val etag = conn.getHeaderField("ETag")?.takeIf { it.isNotBlank() }
                            cachedGithubRelease = CachedReleaseSnapshot(
                                etag = etag,
                                tagName = tagName,
                                releaseNotes = notes,
                                releaseUrl = releaseUrl,
                                apkDownloadUrl = apkDownloadUrl,
                                sha256Checksum = sha256,
                            )
                            AppUpdateInfo(
                                currentVersion = currentVersionName,
                                latestVersion = tagName,
                                hasUpdate = isNewerSemver(tagName, currentVersionName),
                                releaseNotes = notes,
                                releaseUrl = releaseUrl,
                                apkDownloadUrl = apkDownloadUrl,
                                sha256Checksum = sha256,
                                checkedAtEpochMs = now,
                            )
                        }
                        else -> null
                    }
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()

            if (apiResult != null || noReleasesYet) return@withContext apiResult

            // 2. Secondary: Zero-rate-limit GitHub Web Redirect fallback
            runCatching {
                val conn = (URL("https://github.com/VICHiNG16/unda/releases/latest").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = false
                    connectTimeout = 6000
                    readTimeout = 6000
                    setRequestProperty("User-Agent", "Unda-Android")
                }
                val tag = try {
                    val code = conn.responseCode
                    if (code in setOf(301, 302, 303, 307, 308)) {
                        extractTagFromGithubRedirect(conn.getHeaderField("Location"))
                    } else {
                        null
                    }
                } finally {
                    conn.disconnect()
                } ?: return@runCatching null

                val apkName = "unda-$tag-foss.apk"
                val apkUrl = "https://github.com/VICHiNG16/unda/releases/download/$tag/$apkName"
                val releaseUrl = "https://github.com/VICHiNG16/unda/releases/tag/$tag"
                val sumsBody = runCatching {
                    httpGet("https://github.com/VICHiNG16/unda/releases/download/$tag/SHA256SUMS.txt", "text/plain")
                }.getOrNull()
                val sha256 = sumsBody?.let { extractSha256FromText(it, apkName) }

                AppUpdateInfo(
                    currentVersion = currentVersionName,
                    latestVersion = tag,
                    hasUpdate = isNewerSemver(tag, currentVersionName),
                    releaseNotes = "",
                    releaseUrl = releaseUrl,
                    apkDownloadUrl = apkUrl,
                    sha256Checksum = sha256,
                    checkedAtEpochMs = now,
                )
            }.getOrNull()
        }

        if (githubInfo != null) {
            return Result.success(githubInfo)
        }
        if (noReleasesYet) {
            return Result.success(
                AppUpdateInfo(
                    currentVersion = currentVersionName,
                    hasUpdate = false,
                    checkedAtEpochMs = now,
                ),
            )
        }

        // 3. Tertiary: Supabase app_config.feature_flags fallback
        val fallback = runCatching {
            val sb = client ?: return@runCatching null
            val row = sb.from("app_config").select().decodeSingleOrNull<JsonObject>() ?: return@runCatching null
            val flags = row["feature_flags"]?.asObjectOrNull() ?: return@runCatching null
            val latestTag = flags["latest_release_tag"]?.primitiveStringOrNull()
                ?.takeIf { it.isNotBlank() } ?: return@runCatching null
            AppUpdateInfo(
                currentVersion = currentVersionName,
                latestVersion = latestTag,
                hasUpdate = isNewerSemver(latestTag, currentVersionName),
                releaseNotes = flags["latest_release_notes"]?.primitiveStringOrNull().orEmpty(),
                releaseUrl = flags["latest_release_url"]?.primitiveStringOrNull(),
                apkDownloadUrl = flags["latest_apk_url"]?.primitiveStringOrNull(),
                sha256Checksum = flags["latest_apk_sha256"]?.primitiveStringOrNull(),
                checkedAtEpochMs = now,
            )
        }.getOrNull()

        return if (fallback != null) {
            Result.success(fallback)
        } else {
            Result.failure(IllegalStateException("Could not check for updates. Check your internet connection."))
        }
    }

    private fun httpGet(url: String, accept: String): String? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 6000
            readTimeout = 6000
            setRequestProperty("Accept", accept)
            setRequestProperty("User-Agent", "Unda-Android")
        }
        return try {
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                null
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun parseJsonArray(raw: String): JsonArray {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "null") return JsonArray(emptyList())
        return runCatching { socialJson.parseToJsonElement(trimmed).asArrayOrNull() }.getOrNull()
            ?: JsonArray(emptyList())
    }

    private fun parseJsonObject(raw: String): JsonObject? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "null") return null
        return runCatching { socialJson.parseToJsonElement(trimmed).asObjectOrNull() }.getOrNull()
    }

    private fun parseScalarString(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "null") return ""
        return runCatching {
            val el = socialJson.parseToJsonElement(trimmed)
            el.primitiveStringOrNull() ?: trimmed.trim('"')
        }.getOrDefault(trimmed.trim('"'))
    }

    private fun parseRoomId(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "null") error("Missing room ID in response.")
        val parsed = runCatching { socialJson.parseToJsonElement(trimmed) }.getOrNull()
        val roomId = when (parsed) {
            is JsonPrimitive -> parsed.contentOrNull
            is JsonObject -> parsed["room_id"]?.primitiveStringOrNull() ?: parsed["id"]?.primitiveStringOrNull()
            else -> trimmed.trim('"')
        }
        return roomId?.takeIf { it.isNotBlank() } ?: error("Missing room ID in response.")
    }

    private fun parseScalarInt(raw: String): Int {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "null") return 0
        return runCatching {
            socialJson.parseToJsonElement(trimmed).primitiveIntOrNull()
        }.getOrNull() ?: trimmed.trim('"').toIntOrNull() ?: 0
    }

    private fun JsonObject.toChatRoomSummary(): ChatRoomSummary? {
        val roomId = this["room_id"]?.primitiveStringOrNull()
            ?: this["id"]?.primitiveStringOrNull()
            ?: return null
        val members = this["members"]?.asArrayOrNull().orEmpty().mapNotNull { el ->
            val m = el.asObjectOrNull() ?: return@mapNotNull null
            val userId = m["user_id"]?.primitiveStringOrNull() ?: return@mapNotNull null
            ChatMemberSummary(
                userId = userId,
                username = m["username"]?.primitiveStringOrNull().orEmpty(),
                displayName = m["display_name"]?.primitiveStringOrNull(),
                role = m["role"]?.primitiveStringOrNull() ?: "member",
                isLive = m["is_live"]?.primitiveBooleanOrNull() ?: false,
                liveTrackTitle = m["live_track_title"]?.primitiveStringOrNull(),
                liveTrackArtist = m["live_track_artist"]?.primitiveStringOrNull(),
            )
        }
        return ChatRoomSummary(
            roomId = roomId,
            kind = this["kind"]?.primitiveStringOrNull() ?: "dm",
            title = this["title"]?.primitiveStringOrNull().orEmpty(),
            subtitle = this["subtitle"]?.primitiveStringOrNull().orEmpty(),
            peerUserId = this["peer_user_id"]?.primitiveStringOrNull(),
            peerUsername = this["peer_username"]?.primitiveStringOrNull(),
            memberCount = this["member_count"]?.primitiveIntOrNull() ?: members.size,
            liveCount = this["live_count"]?.primitiveIntOrNull() ?: members.count { it.isLive },
            members = members,
            unreadCount = this["unread_count"]?.primitiveIntOrNull() ?: 0,
            lastMessageAtEpochMs = parseIsoEpochMs(this["last_message_at"]?.primitiveStringOrNull()),
            lastMessagePreview = this["last_message_preview"]?.primitiveStringOrNull().orEmpty(),
        )
    }

    private fun JsonObject.toChatMessageItem(): ChatMessageItem? {
        val id = this["id"]?.primitiveLongOrNull() ?: return null
        val roomId = this["room_id"]?.primitiveStringOrNull().orEmpty()
        return ChatMessageItem(
            id = id,
            roomId = roomId,
            seq = this["seq"]?.primitiveLongOrNull() ?: 0L,
            senderId = this["sender_id"]?.primitiveStringOrNull().orEmpty(),
            senderUsername = this["sender_username"]?.primitiveStringOrNull().orEmpty(),
            senderDisplayName = this["sender_display_name"]?.primitiveStringOrNull(),
            body = this["body"]?.primitiveStringOrNull().orEmpty(),
            track = this["track"]?.asObjectOrNull()?.toTrackSummaryOrNull(),
            createdAtEpochMs = parseIsoEpochMs(this["created_at"]?.primitiveStringOrNull()),
        )
    }

    private fun JsonObject.toFeedPostComment(): FeedPostComment? {
        val id = this["id"]?.primitiveLongOrNull() ?: return null
        return FeedPostComment(
            id = id,
            authorId = this["author_id"]?.primitiveStringOrNull().orEmpty(),
            authorUsername = this["author_username"]?.primitiveStringOrNull().orEmpty(),
            authorDisplayName = this["author_display_name"]?.primitiveStringOrNull(),
            body = this["body"]?.primitiveStringOrNull().orEmpty(),
            createdAtEpochMs = parseIsoEpochMs(this["created_at"]?.primitiveStringOrNull()),
        )
    }

    private fun JsonObject.toFeedPostItem(): FeedPostItem? {
        val id = this["id"]?.primitiveStringOrNull() ?: return null
        val reactions = this["reactions"]?.asArrayOrNull().orEmpty().mapNotNull { el ->
            val r = el.asObjectOrNull() ?: return@mapNotNull null
            val emoji = r["emoji"]?.primitiveStringOrNull()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val senders = r["senders"]?.asArrayOrNull().orEmpty().mapNotNull { it.primitiveStringOrNull() }
            FeedReactionSummary(
                emoji = emoji,
                count = r["count"]?.primitiveIntOrNull() ?: 0,
                reactedByMe = r["reacted_by_me"]?.primitiveBooleanOrNull() ?: false,
                senderUsernames = senders,
            )
        }
        val recentComments = this["recent_comments"]?.asArrayOrNull().orEmpty()
            .mapNotNull { it.asObjectOrNull()?.toFeedPostComment() }
        return FeedPostItem(
            id = id,
            authorId = this["author_id"]?.primitiveStringOrNull().orEmpty(),
            authorUsername = this["author_username"]?.primitiveStringOrNull().orEmpty(),
            authorDisplayName = this["author_display_name"]?.primitiveStringOrNull(),
            groupId = this["group_id"]?.primitiveStringOrNull(),
            groupName = this["group_name"]?.primitiveStringOrNull(),
            caption = this["caption"]?.primitiveStringOrNull().orEmpty(),
            track = this["track"]?.asObjectOrNull()?.toTrackSummaryOrNull(),
            createdAtEpochMs = parseIsoEpochMs(this["created_at"]?.primitiveStringOrNull()),
            reactions = reactions,
            commentCount = this["comment_count"]?.primitiveIntOrNull() ?: recentComments.size,
            recentComments = recentComments,
        )
    }

    private fun JsonObject.toUserFeedbackItem(): UserFeedbackItem? {
        val id = this["id"]?.primitiveLongOrNull() ?: return null
        return UserFeedbackItem(
            id = id,
            category = this["category"]?.primitiveStringOrNull().orEmpty(),
            rating = this["rating"]?.primitiveIntOrNull(),
            message = this["message"]?.primitiveStringOrNull().orEmpty(),
            status = this["status"]?.primitiveStringOrNull() ?: "new",
            githubIssueUrl = this["github_issue_url"]?.primitiveStringOrNull(),
            createdAtEpochMs = parseIsoEpochMs(this["created_at"]?.primitiveStringOrNull()),
        )
    }

    override suspend fun getProfileByUsername(username: String): Result<SharedProfileCard> = runCatching {
        val sb = client ?: error("Supabase backend is not configured.")
        val cleaned = username.trim().removePrefix("@")
        require(cleaned.isNotBlank()) { "Username is required." }
        val raw = sb.postgrest.rpc(
            "get_profile_by_username",
            buildJsonObject { put("p_username", cleaned) },
        ).data
        val obj = socialJson.parseToJsonElement(raw).jsonObject
        SharedProfileCard(
            id = obj["id"]?.primitiveStringOrNull().orEmpty(),
            username = obj["username"]?.primitiveStringOrNull() ?: cleaned,
            displayName = obj["display_name"]?.primitiveStringOrNull(),
            bio = obj["bio"]?.primitiveStringOrNull().orEmpty(),
            anthem = obj["anthem_track"]?.asObjectOrNull()?.toAnthemTrackOrNull(),
            favoriteTracks = obj["favorite_tracks"]?.asArrayOrNull().orEmpty()
                .mapNotNull { it.asObjectOrNull()?.toTrackSummaryOrNull() },
            isSelf = obj["is_self"]?.primitiveBooleanOrNull() ?: false,
            isFriend = obj["is_friend"]?.primitiveBooleanOrNull() ?: false,
            requestStatus = obj["request_status"]?.primitiveStringOrNull() ?: "none",
        )
    }.mapSocialError()

    override suspend fun checkIsAdmin(): Result<Boolean> = runCatching {
        val sb = client ?: return@runCatching false
        if (sb.auth.currentUserOrNull() == null) return@runCatching false
        val raw = sb.postgrest.rpc("is_admin").data.trim()
        raw.equals("true", ignoreCase = true)
    }

    override suspend fun getAdminDashboard(): Result<AdminDashboardData> = runCatching {
        val sb = requireClient()
        val raw = sb.postgrest.rpc("get_admin_dashboard").data
        val root = socialJson.parseToJsonElement(raw).jsonObject
        val mObj = root["metrics"]?.asObjectOrNull()
        val metrics = AdminDashboardMetrics(
            totalUsers = mObj?.get("total_users")?.primitiveIntOrNull() ?: 0,
            newUsers7d = mObj?.get("new_users_7d")?.primitiveIntOrNull() ?: 0,
            active24h = mObj?.get("active_24h")?.primitiveIntOrNull() ?: 0,
            active7d = mObj?.get("active_7d")?.primitiveIntOrNull() ?: 0,
            active30d = mObj?.get("active_30d")?.primitiveIntOrNull() ?: 0,
            liveNow = mObj?.get("live_now")?.primitiveIntOrNull() ?: 0,
            totalListens = mObj?.get("total_listens")?.primitiveIntOrNull() ?: 0,
            listens24h = mObj?.get("listens_24h")?.primitiveIntOrNull() ?: 0,
            listens7d = mObj?.get("listens_7d")?.primitiveIntOrNull() ?: 0,
            totalRooms = mObj?.get("total_rooms")?.primitiveIntOrNull() ?: 0,
            totalGroups = mObj?.get("total_groups")?.primitiveIntOrNull() ?: 0,
            totalMessages = mObj?.get("total_messages")?.primitiveIntOrNull() ?: 0,
            messages24h = mObj?.get("messages_24h")?.primitiveIntOrNull() ?: 0,
            messages7d = mObj?.get("messages_7d")?.primitiveIntOrNull() ?: 0,
            totalPosts = mObj?.get("total_posts")?.primitiveIntOrNull() ?: 0,
            posts7d = mObj?.get("posts_7d")?.primitiveIntOrNull() ?: 0,
            friendshipsCount = mObj?.get("friendships_count")?.primitiveIntOrNull() ?: 0,
            openFeedback = mObj?.get("open_feedback")?.primitiveIntOrNull() ?: 0,
            openAlerts = mObj?.get("open_alerts")?.primitiveIntOrNull() ?: 0,
            matchReportsCount = mObj?.get("match_reports_count")?.primitiveIntOrNull() ?: 0,
        )
        val sObj = root["storage"]?.asObjectOrNull()
        val catObj = sObj?.get("catalog")?.asObjectOrNull()
        val tables = sObj?.get("tables")?.asArrayOrNull().orEmpty().mapNotNull { el ->
            val o = el.asObjectOrNull() ?: return@mapNotNull null
            val name = o["name"]?.primitiveStringOrNull() ?: return@mapNotNull null
            AdminTableStorageEntry(
                name = name,
                bytes = o["bytes"]?.primitiveLongOrNull() ?: 0L,
                rowCount = o["row_count"]?.primitiveIntOrNull() ?: 0,
            )
        }
        val storage = AdminStorageTelemetry(
            dbSizeBytes = sObj?.get("db_size_bytes")?.primitiveLongOrNull() ?: 0L,
            dbLimitBytes = sObj?.get("db_limit_bytes")?.primitiveLongOrNull() ?: 524_288_000L,
            mauLimit = sObj?.get("mau_limit")?.primitiveIntOrNull() ?: 50_000,
            realtimeLimit = sObj?.get("realtime_limit")?.primitiveIntOrNull() ?: 200,
            tables = tables,
            catalog = AdminCatalogHealth(
                tracks = catObj?.get("tracks")?.primitiveIntOrNull() ?: 0,
                artists = catObj?.get("artists")?.primitiveIntOrNull() ?: 0,
                albums = catObj?.get("albums")?.primitiveIntOrNull() ?: 0,
                aliases = catObj?.get("aliases")?.primitiveIntOrNull() ?: 0,
                queuePending = catObj?.get("queue_pending")?.primitiveIntOrNull() ?: 0,
                queueFailed = catObj?.get("queue_failed")?.primitiveIntOrNull() ?: 0,
                lastError = catObj?.get("last_error")?.primitiveStringOrNull(),
            ),
        )
        val dailyActivity = root["daily_activity"]?.asArrayOrNull().orEmpty().mapNotNull { el ->
            val o = el.asObjectOrNull() ?: return@mapNotNull null
            val day = o["day"]?.primitiveStringOrNull() ?: return@mapNotNull null
            AdminDailyActivityPoint(
                day = day,
                listens = o["listens"]?.primitiveIntOrNull() ?: 0,
                activeUsers = o["active_users"]?.primitiveIntOrNull() ?: 0,
                newUsers = o["new_users"]?.primitiveIntOrNull() ?: 0,
            )
        }
        val platformSplit = root["platform_split"]?.asArrayOrNull().orEmpty().mapNotNull { el ->
            val o = el.asObjectOrNull() ?: return@mapNotNull null
            val app = o["source_app"]?.primitiveStringOrNull() ?: return@mapNotNull null
            PlatformStat(
                sourceApp = app,
                plays = o["plays"]?.primitiveIntOrNull() ?: 0,
            )
        }
        val liveSessions = root["live_sessions"]?.asArrayOrNull().orEmpty().mapNotNull { el ->
            val o = el.asObjectOrNull() ?: return@mapNotNull null
            val uid = o["user_id"]?.primitiveStringOrNull() ?: return@mapNotNull null
            AdminLiveSessionEntry(
                userId = uid,
                username = o["username"]?.primitiveStringOrNull().orEmpty(),
                displayName = o["display_name"]?.primitiveStringOrNull(),
                title = o["title"]?.primitiveStringOrNull().orEmpty(),
                artist = o["artist"]?.primitiveStringOrNull().orEmpty(),
                sourceApp = o["source_app"]?.primitiveStringOrNull() ?: "other",
                state = o["state"]?.primitiveIntOrNull() ?: 0,
                updatedAtEpochMs = parseIsoEpochMs(o["updated_at"]?.primitiveStringOrNull()),
            )
        }
        val feedback = root["feedback"]?.asArrayOrNull().orEmpty().mapNotNull { el ->
            val o = el.asObjectOrNull() ?: return@mapNotNull null
            val id = o["id"]?.primitiveLongOrNull() ?: return@mapNotNull null
            AdminFeedbackEntry(
                id = id,
                userId = o["user_id"]?.primitiveStringOrNull(),
                username = o["username"]?.primitiveStringOrNull() ?: "unknown",
                category = o["category"]?.primitiveStringOrNull().orEmpty(),
                rating = o["rating"]?.primitiveIntOrNull(),
                message = o["message"]?.primitiveStringOrNull().orEmpty(),
                platform = o["platform"]?.primitiveStringOrNull().orEmpty(),
                appVersion = o["app_version"]?.primitiveStringOrNull().orEmpty(),
                status = o["status"]?.primitiveStringOrNull() ?: "new",
                githubIssueUrl = o["github_issue_url"]?.primitiveStringOrNull(),
                createdAtEpochMs = parseIsoEpochMs(o["created_at"]?.primitiveStringOrNull()),
            )
        }
        val matchReports = root["match_reports"]?.asArrayOrNull().orEmpty().mapNotNull { el ->
            val o = el.asObjectOrNull() ?: return@mapNotNull null
            val id = o["id"]?.primitiveLongOrNull() ?: return@mapNotNull null
            AdminMatchReportEntry(
                id = id,
                reporterUsername = o["reporter_username"]?.primitiveStringOrNull() ?: "unknown",
                rawArtist = o["raw_artist"]?.primitiveStringOrNull().orEmpty(),
                rawTitle = o["raw_title"]?.primitiveStringOrNull().orEmpty(),
                note = o["note"]?.primitiveStringOrNull().orEmpty(),
                createdAtEpochMs = parseIsoEpochMs(o["created_at"]?.primitiveStringOrNull()),
            )
        }
        val opsAlerts = root["ops_alerts"]?.asArrayOrNull().orEmpty().mapNotNull { el ->
            val o = el.asObjectOrNull() ?: return@mapNotNull null
            val id = o["id"]?.primitiveLongOrNull() ?: return@mapNotNull null
            AdminOpsAlertEntry(
                id = id,
                kind = o["kind"]?.primitiveStringOrNull().orEmpty(),
                message = o["message"]?.primitiveStringOrNull().orEmpty(),
                resolved = o["resolved"]?.primitiveBooleanOrNull() ?: false,
                createdAtEpochMs = parseIsoEpochMs(o["created_at"]?.primitiveStringOrNull()),
            )
        }
        val recentUsers = root["recent_users"]?.asArrayOrNull().orEmpty().mapNotNull { el ->
            val o = el.asObjectOrNull() ?: return@mapNotNull null
            val id = o["id"]?.primitiveStringOrNull() ?: return@mapNotNull null
            AdminRecentUserEntry(
                id = id,
                username = o["username"]?.primitiveStringOrNull().orEmpty(),
                displayName = o["display_name"]?.primitiveStringOrNull(),
                email = o["email"]?.primitiveStringOrNull().orEmpty(),
                sharing = o["sharing"]?.primitiveIntOrNull() ?: 1,
                createdAtEpochMs = parseIsoEpochMs(o["created_at"]?.primitiveStringOrNull()),
                lastActiveEpochMs = parseIsoEpochMs(o["last_active_at"]?.primitiveStringOrNull()),
                listenCount = o["listen_count"]?.primitiveIntOrNull() ?: 0,
            )
        }
        val cfgObj = root["app_config"]?.asObjectOrNull()
        val appConfig = AdminAppConfigState(
            minSupportedVersion = cfgObj?.get("min_supported_version")?.primitiveIntOrNull() ?: 1,
            killSwitch = cfgObj?.get("kill_switch")?.primitiveBooleanOrNull() ?: false,
            killSwitchMessage = cfgObj?.get("kill_switch_message")?.primitiveStringOrNull(),
        )
        AdminDashboardData(
            metrics = metrics,
            storage = storage,
            dailyActivity = dailyActivity,
            platformSplit = platformSplit,
            liveSessions = liveSessions,
            feedback = feedback,
            matchReports = matchReports,
            opsAlerts = opsAlerts,
            recentUsers = recentUsers,
            appConfig = appConfig,
        )
    }.mapSocialError()

    override suspend fun adminUpdateFeedbackStatus(feedbackId: Long, status: String): Result<Unit> = runCatching {
        val sb = requireClient()
        sb.postgrest.rpc(
            "admin_update_feedback_status",
            buildJsonObject {
                put("p_feedback_id", feedbackId)
                put("p_status", status.trim().lowercase())
            },
        )
        Unit
    }.mapSocialError()

    override suspend fun adminResolveOpsAlert(alertId: Long): Result<Unit> = runCatching {
        val sb = requireClient()
        sb.postgrest.rpc(
            "admin_resolve_ops_alert",
            buildJsonObject { put("p_alert_id", alertId) },
        )
        Unit
    }.mapSocialError()

    override suspend fun adminResolveAllOpsAlerts(): Result<Int> = runCatching {
        val sb = requireClient()
        val raw = sb.postgrest.rpc("admin_resolve_all_ops_alerts").data.trim()
        raw.toIntOrNull() ?: 0
    }.mapSocialError()

    override suspend fun adminUpdateAppConfig(
        minSupportedVersion: Int,
        killSwitch: Boolean,
        killSwitchMessage: String?,
    ): Result<Unit> = runCatching {
        val sb = requireClient()
        sb.postgrest.rpc(
            "admin_update_app_config",
            buildJsonObject {
                put("p_min_supported_version", minSupportedVersion.coerceAtLeast(1))
                put("p_kill_switch", killSwitch)
                if (killSwitchMessage.isNullOrBlank()) {
                    put("p_kill_switch_message", JsonNull)
                } else {
                    put("p_kill_switch_message", killSwitchMessage.trim().take(300))
                }
            },
        )
        Unit
    }.mapSocialError()

    override suspend fun adminSimulateNowPlaying(
        title: String,
        artist: String,
        sourceApp: String,
        stateCode: Int,
    ): Result<Unit> = runCatching {
        val sb = requireClient()
        val deviceId = prefs?.getOrCreateDeviceId() ?: java.util.UUID.randomUUID().toString()
        val nextSeq = prefs?.nextDeviceSeq() ?: (System.currentTimeMillis() / 1000L)
        sb.postgrest.rpc(
            "publish_now_playing",
            buildJsonObject {
                put("p_title", title.trim())
                put("p_artist", artist.trim())
                put("p_duration_ms", 210_000)
                put("p_position_ms", 0)
                put("p_speed", 1.0)
                put("p_state", stateCode)
                put("p_source_app", sourceApp)
                put("p_source_pkg", "app.unda.admin_test")
                put("p_device_id", deviceId)
                put("p_device_seq", nextSeq)
            },
        )
        Unit
    }.mapSocialError()
}
