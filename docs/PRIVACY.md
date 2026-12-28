# Privacy

Unda (`app.unda`) is built for small friend circles with minimal data collection.

- Notification access is used only to inspect active media sessions (`MediaSessionManager`: title, artist, album, duration, play/pause state, position) from allowed music players. `onNotificationPosted` is empty, so messages, emails, and other notifications are never read.
- Listening status is shared only with accepted friends, and only while live sharing is enabled and incognito mode is off.
- Detailed listening history is kept for 30 days by default. You can change retention to 14, 30, or 90 days in Settings.
- You can export your data as JSON or permanently delete your account at any time from Settings.
- 30-second audio previews are fetched directly from public Deezer or Apple/iTunes APIs when you tap play.
