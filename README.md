# Undertone

Aplicație Android **open source (GPL-3.0)** care le arată prietenilor ce muzică asculți — **indiferent de platforma de streaming** (Spotify, YouTube Music, Apple Music, Deezer, Tidal, SoundCloud, Amazon Music, Qobuz, playere locale), cu **preview audio de 30s** (Deezer + fallback iTunes/Apple Music) și un **catalog central** cu potrivire pe server.

## Arhitectură

- **Detecție universală (`core:detection`)**: `NotificationListenerService` + `MediaSessionManager`. `onNotificationPosted` este gol intenționat — nu citim mesaje sau alte notificări.
- **State machine pur KMP (`core:domain`)**: regulile R1–R10 (debounce 2s, acumulare `elapsedRealtime`, prag ascultare Last.fm, detectare repeat, arbitrare multi-sesiune, excludere pachet propriu, timeout pauză 10 min, procesare serială).
- **Normalizare & matching pe server (`supabase/functions/resolve-track`)**: singura sursă de adevăr, actualizabilă instant fără update de APK.
- **Catalog canonic (`supabase/migrations`)**: Postgres + RLS + RPC-uri `SECURITY DEFINER`, `raw_key` SHA-256 calculat pe server, `track_aliases`, `resolution_queue` cu claim atomic.
- **Sync offline-first (`core:data`)**: Room outbox (coalescat pentru `now_playing`, batch 50 pentru `listens`) + WorkManager backoff exponențial.
- **Preview audio (`core:player`)**: Media3 ExoPlayer cu audio focus automat, cerere proaspătă a URL-ului la redare (token-urile Deezer `hdnea` expiră) și retry unic la HTTP 403.
- **Distribuție dublă**: flavor `foss` (zero biblioteci proprietare Google) și flavor `play`.

## Pornire rapidă (local)

1. Deschide proiectul în Android Studio (sau folosește Gradle wrapper cu JDK 21).
2. **Mod Demo & Detection Lab (fără backend):** lasă `SUPABASE_URL` gol în `local.properties`. Poți testa imediat:
   - **Detection Lab** pe orice player muzical de pe telefon (inclusiv export fixture JSON).
   - **Feed demo** cu preview-uri audio reale de 30s din API-ul public Deezer.
3. **Conectare Supabase (free tier):**
   - Creează un proiect gratuit pe Supabase și aplică migrațiile din `supabase/migrations/`.
   - Deploy Edge Functions (`resolve-track`, `delete-account`).
   - Adaugă în `local.properties`:
     ```properties
     SUPABASE_URL=https://PROIECT.supabase.co
     SUPABASE_PUBLISHABLE_KEY=CHEIA_TA_PUBLICABILA
     ```

## Comenzi de verificare

```powershell
# Teste matching TypeScript (local cu Node 22)
node --experimental-strip-types supabase/functions/_shared/matching.test.ts

# Teste unitare KMP + Android (ambele flavors)
.\gradlew.bat :core:domain:jvmTest testFossDebugUnitTest testPlayDebugUnitTest

# Lint & build APK-uri
.\gradlew.bat assembleFossDebug assemblePlayDebug lintFossDebug
```

## Licență

GNU General Public License v3.0 — vezi [LICENSE](LICENSE).
