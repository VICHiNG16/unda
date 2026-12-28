package app.undertone.core.domain

import app.undertone.core.model.RawPlayback

enum class PackageVerdict {
    ALLOWED,
    EXCLUDED,
    UNKNOWN_PROMPT_NEEDED,
}

enum class FilterDecision {
    ACCEPT,
    IGNORE_OWN_PACKAGE,
    IGNORE_EXCLUDED_PACKAGE,
    IGNORE_UNKNOWN_PACKAGE,
    IGNORE_INCOMPLETE_METADATA,
    IGNORE_AD,
    IGNORE_PODCAST,
}

data class ClassifierConfig(
    val ownPackageName: String = "app.unda",
    val youtubeOptIn: Boolean = false,
    val userAllowedPackages: Set<String> = emptySet(),
    val userExcludedPackages: Set<String> = emptySet(),
    val remoteAllowedPackages: Set<String> = emptySet(),
    val remoteExcludedPackages: Set<String> = emptySet(),
    val remoteAdKeywords: Set<String> = emptySet(),
)

class PackageClassifier(
    private var config: ClassifierConfig = ClassifierConfig(),
) {
    fun updateConfig(newConfig: ClassifierConfig) {
        config = newConfig
    }

    fun getConfig(): ClassifierConfig = config

    fun classifyPackage(pkg: String): PackageVerdict {
        if (pkg == config.ownPackageName || pkg == "${config.ownPackageName}.debug") return PackageVerdict.EXCLUDED
        if (pkg in config.userExcludedPackages) return PackageVerdict.EXCLUDED
        if (pkg in config.userAllowedPackages) return PackageVerdict.ALLOWED
        if (pkg in YOUTUBE_VIDEO_PACKAGES) {
            return if (config.youtubeOptIn) PackageVerdict.ALLOWED else PackageVerdict.EXCLUDED
        }
        if (pkg in config.remoteExcludedPackages || pkg in DEFAULT_EXCLUDED_PACKAGES) {
            return PackageVerdict.EXCLUDED
        }
        if (pkg in config.remoteAllowedPackages || pkg in DEFAULT_MUSIC_PACKAGES) {
            return PackageVerdict.ALLOWED
        }
        return PackageVerdict.UNKNOWN_PROMPT_NEEDED
    }

    fun evaluate(playback: RawPlayback): FilterDecision {
        // R6: unconditionally ignore own package (preview playback must never loop back).
        if (playback.pkg == config.ownPackageName || playback.pkg == "${config.ownPackageName}.debug") {
            return FilterDecision.IGNORE_OWN_PACKAGE
        }

        when (classifyPackage(playback.pkg)) {
            PackageVerdict.EXCLUDED -> return FilterDecision.IGNORE_EXCLUDED_PACKAGE
            PackageVerdict.UNKNOWN_PROMPT_NEEDED -> return FilterDecision.IGNORE_UNKNOWN_PACKAGE
            PackageVerdict.ALLOWED -> Unit
        }

        val title = playback.title?.trim().orEmpty()
        val artist = playback.artist?.trim().orEmpty()
        // R8: incomplete metadata ignored (but logged in Detection Lab).
        if (title.isEmpty() || artist.isEmpty()) {
            return FilterDecision.IGNORE_INCOMPLETE_METADATA
        }

        if (isAdvertisement(playback, title, artist)) {
            return FilterDecision.IGNORE_AD
        }

        if (isPodcast(playback)) {
            return FilterDecision.IGNORE_PODCAST
        }

        return FilterDecision.ACCEPT
    }

    private fun isAdvertisement(playback: RawPlayback, title: String, artist: String): Boolean {
        val titleLower = title.lowercase()
        val artistLower = artist.lowercase()
        val keywords = DEFAULT_AD_KEYWORDS + config.remoteAdKeywords.map { it.lowercase() }
        if (titleLower in keywords || artistLower in keywords) {
            return true
        }
        // Spotify Free short ad slot heuristic: < 35s and missing album name
        val dur = playback.durationMs
        if (playback.pkg in SPOTIFY_PACKAGES && dur != null && dur in 1L..34_999L && playback.album.isNullOrBlank()) {
            return true
        }
        return false
    }

    private fun isPodcast(playback: RawPlayback): Boolean {
        val mediaId = playback.mediaId?.lowercase().orEmpty()
        if (mediaId.startsWith("spotify:episode:") || mediaId.startsWith("spotify:show:")) {
            return true
        }
        val dur = playback.durationMs
        if (dur != null && dur > PODCAST_DURATION_MS && playback.pkg in PODCAST_CAPABLE_PACKAGES) {
            return true
        }
        return false
    }

    companion object {
        const val YOUTUBE_MAIN_PACKAGE = "com.google.android.youtube"
        val YOUTUBE_VIDEO_PACKAGES: Set<String> = setOf(
            YOUTUBE_MAIN_PACKAGE,
            "app.revanced.android.youtube",
            "app.rvx.android.youtube",
            "app.revanced.android.apps.youtube",
        )
        const val PODCAST_DURATION_MS = 20 * 60_000L

        private val SPOTIFY_PACKAGES = setOf("com.spotify.music", "com.spotify.lite")

        val DEFAULT_MUSIC_PACKAGES: Set<String> = setOf(
            "com.spotify.music",
            "com.spotify.lite",
            "com.google.android.apps.youtube.music",
            "app.revanced.android.apps.youtube.music",
            "app.rvx.android.apps.youtube.music",
            "com.apple.android.music",
            "deezer.android.app",
            "com.aspiro.tidal",
            "com.soundcloud.android",
            "com.amazon.mp3",
            "com.qobuz.music",
            "com.pandora.android",
            "in.krosbits.musicolet",
            "com.maxmpz.audioplayer",
            "org.schabi.newpipe",
            "org.videolan.vlc",
            "code.name.monkey.retromusic",
            "org.oxycblt.auxio",
            "org.akanework.gramophone",
            "app.symfonik.music.player",
            "tv.plex.labs.plexamp",
            "com.unicornsonlsd.finamp",
        )

        val DEFAULT_EXCLUDED_PACKAGES: Set<String> = setOf(
            "au.com.shiftyjelly.pocketcasts",
            "de.danoeh.antennapod",
            "com.google.android.apps.podcasts",
            "com.audible.application",
            "com.google.android.apps.maps",
            "com.waze",
            "com.whatsapp",
            "org.telegram.messenger",
        )

        val PODCAST_CAPABLE_PACKAGES: Set<String> = setOf(
            "com.spotify.music",
            "com.spotify.lite",
            "com.google.android.apps.youtube.music",
            "deezer.android.app",
            "com.amazon.mp3",
            "com.apple.android.music",
        ) + YOUTUBE_VIDEO_PACKAGES

        val DEFAULT_AD_KEYWORDS: Set<String> = setOf(
            "advertisement",
            "spotify",
            "publicitate",
            "audio ad",
            "sponsored",
            "reclamă",
            "reclama",
        )
    }
}
