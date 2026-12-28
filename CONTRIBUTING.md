# Cum contribui la Undertone

1. Fork & branch nou de pe `main`.
2. Dacă ai descoperit o aplicație de muzică cu detecție ciudată:
   - Deschide **Detection Lab** în aplicație.
   - Redă piesa / fă skip / pune pauză.
   - Apasă butonul **Share** (export fixture JSON) și adaugă fișierul în `fixtures/metadata-corpus/` sau atașează-l într-un issue **Detecție greșită**.
3. Rulează testele înainte de PR:
   - `node --experimental-strip-types supabase/functions/_shared/matching.test.ts`
   - `./gradlew :core:domain:jvmTest testFossDebugUnitTest testPlayDebugUnitTest lintFossDebug`
4. Respectă regula `foss`: nicio dependență proprietară Google/Firebase în modulele comune sau în flavor-ul `foss`.
