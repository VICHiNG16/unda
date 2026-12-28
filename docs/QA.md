# Checklist QA Manual

Verifică înainte de fiecare release:

## Aplicații de test
- [ ] Spotify Free (inclusiv reclame — trebuie ignorate)
- [ ] Spotify Premium
- [ ] YouTube Music
- [ ] Apple Music
- [ ] Deezer
- [ ] Tidal
- [ ] SoundCloud
- [ ] Player local (Musicolet / Poweramp / Auxio)
- [ ] Podcast (trebuie ignorat)
- [ ] YouTube video (exclus implicit; merge doar cu opt-in din Setări)

## Scenarii critice
- [ ] Start piesă → apare după debounce 2s
- [ ] 5 skip-uri rapide sub 2s → emite doar ultima piesă
- [ ] Pauză > 10 minute → trece în „Recent”
- [ ] Repeat după ce piesa a depășit pragul → înregistrează a 2-a ascultare
- [ ] Seek la început înainte de prag → nu dublează
- [ ] Mod avion → revenire online → outbox trimite fără duplicate
- [ ] Preview audio de 30s → pune pe pauză muzica proprie și NU apare ca ascultarea ta
- [ ] Mod fantomă → prietenul nu mai vede nimic la următorul refresh
