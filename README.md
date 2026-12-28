# unda

Unda lets friends see what each other is listening to across Spotify, YouTube Music, Apple Music, Deezer, Tidal, and local players. It runs on Android (`app.unda`) and in the browser.

Web app: https://viching16.github.io/unda/
Source and releases: https://github.com/VICHiNG16/unda

## Install

Grab the latest FOSS APK from [Releases](https://github.com/VICHiNG16/unda/releases/latest) or track it in Obtainium so Android skips the restricted settings prompt. See [docs/INSTALL.md](docs/INSTALL.md) for manual APK steps.

## Build

Android (JDK 21):

```
./gradlew :core:domain:jvmTest testFossDebugUnitTest testPlayDebugUnitTest
./gradlew assembleFossDebug assemblePlayDebug lintFossDebug
```

Web (Node 22):

```
cd web
npm ci
npm run build
```

Set `SUPABASE_URL` and `SUPABASE_PUBLISHABLE_KEY` in `local.properties` or the environment to connect to a Supabase project. Leave them empty to run in demo mode.

## Privacy

Android reads only active media session metadata from allowed music apps. It does not read notifications, messages, or emails. See [docs/PRIVACY.md](docs/PRIVACY.md) for retention and export details.

## License

GPL-3.0. See [LICENSE](LICENSE).
