# Contributing

Fork the repo and branch from `main`.

If a music player behaves oddly with track detection:

1. Open Audio diagnostics in Unda (`app.unda`).
2. Play, skip, and pause a track in that player.
3. Tap Share to export the JSON fixture and attach it to a wrong detection issue or place it in `fixtures/metadata-corpus/`.

Before opening a pull request, run:

```
deno test --allow-read supabase/functions/_shared/matching.test.ts
./gradlew :core:domain:jvmTest testFossDebugUnitTest testPlayDebugUnitTest lintFossDebug
cd web && npm ci && npm run build
```

Keep the `foss` flavor free of proprietary Google or Firebase libraries.
