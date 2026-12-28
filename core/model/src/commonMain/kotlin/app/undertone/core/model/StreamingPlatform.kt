package app.undertone.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class StreamingPlatform(
    val id: String,
    val displayName: String,
    val shortLabel: String,
) {
    SPOTIFY("spotify", "Spotify", "Spotify"),
    YOUTUBE_MUSIC("ytmusic", "YouTube Music", "YT Music"),
    APPLE_MUSIC("apple_music", "Apple Music", "Apple Music"),
    DEEZER("deezer", "Deezer", "Deezer"),
    TIDAL("tidal", "Tidal", "Tidal"),
    SOUNDCLOUD("soundcloud", "SoundCloud", "SoundCloud"),
    AMAZON_MUSIC("amazon_music", "Amazon Music", "Amazon Music"),
    QOBUZ("qobuz", "Qobuz", "Qobuz"),
    YOUTUBE("youtube", "YouTube", "YouTube"),
    LOCAL_OR_OTHER("other", "Other player", "Local"),
    ;

    fun buildOpenUrl(track: TrackRef): String {
        val query = encodeQueryComponent("${track.artist} ${track.title}".trim())
        return when (this) {
            DEEZER -> if (track.deezerId != null) {
                "https://www.deezer.com/track/${track.deezerId}"
            } else {
                "https://www.deezer.com/search/$query"
            }

            APPLE_MUSIC -> track.itunesTrackUrl ?: if (track.itunesId != null) {
                "https://music.apple.com/song/${track.itunesId}"
            } else {
                "https://music.apple.com/search?term=$query"
            }

            SPOTIFY -> "https://open.spotify.com/search/$query"
            YOUTUBE_MUSIC -> "https://music.youtube.com/search?q=$query"
            YOUTUBE -> "https://www.youtube.com/results?search_query=$query"
            TIDAL -> "https://listen.tidal.com/search?q=$query"
            SOUNDCLOUD -> "https://soundcloud.com/search?q=$query"
            AMAZON_MUSIC -> "https://music.amazon.com/search/$query"
            QOBUZ -> "https://play.qobuz.com/search?q=$query"
            LOCAL_OR_OTHER -> if (track.deezerId != null) {
                "https://www.deezer.com/track/${track.deezerId}"
            } else {
                "https://music.youtube.com/search?q=$query"
            }
        }
    }

    companion object {
        fun fromId(id: String?): StreamingPlatform =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: LOCAL_OR_OTHER

        fun fromPackageName(pkg: String): StreamingPlatform = when (pkg) {
            "com.spotify.music", "com.spotify.lite" -> SPOTIFY
            "com.google.android.apps.youtube.music",
            "app.revanced.android.apps.youtube.music",
            "app.rvx.android.apps.youtube.music",
            -> YOUTUBE_MUSIC
            "com.apple.android.music" -> APPLE_MUSIC
            "deezer.android.app" -> DEEZER
            "com.aspiro.tidal" -> TIDAL
            "com.soundcloud.android" -> SOUNDCLOUD
            "com.amazon.mp3" -> AMAZON_MUSIC
            "com.qobuz.music" -> QOBUZ
            "com.google.android.youtube",
            "app.revanced.android.youtube",
            "app.rvx.android.youtube",
            "app.revanced.android.apps.youtube",
            "org.schabi.newpipe",
            -> YOUTUBE
            else -> LOCAL_OR_OTHER
        }

        private fun encodeQueryComponent(value: String): String {
            val sb = StringBuilder(value.length)
            for (b in value.encodeToByteArray()) {
                val c = b.toInt() and 0xFF
                when {
                    c in 'a'.code..'z'.code ||
                        c in 'A'.code..'Z'.code ||
                        c in '0'.code..'9'.code ||
                        c == '-'.code || c == '_'.code || c == '.'.code || c == '~'.code -> {
                        sb.append(c.toChar())
                    }
                    c == ' '.code -> sb.append('+')
                    else -> {
                        sb.append('%')
                        val hex = c.toString(16).uppercase().padStart(2, '0')
                        sb.append(hex)
                    }
                }
            }
            return sb.toString()
        }
    }
}

@Serializable
data class TrackRef(
    val title: String,
    val artist: String,
    val deezerId: Long? = null,
    val itunesId: Long? = null,
    val isrc: String? = null,
    val itunesTrackUrl: String? = null,
    val coverUrl: String? = null,
)
