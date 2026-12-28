import type { MatchCandidate } from "./score.ts";

export interface ItunesTrackRecord extends MatchCandidate {
  itunesId: number;
  artistItunesId: number | null;
  albumItunesId: number | null;
  albumTitle: string | null;
  albumCoverUrl: string | null;
  itunesTrackUrl: string | null;
  explicit: boolean;
}

interface ItunesRawPayload {
  results?: Array<{
    wrapperType?: string;
    trackId?: number;
    artistId?: number;
    collectionId?: number;
    artistName?: string;
    trackName?: string;
    collectionName?: string;
    artworkUrl100?: string;
    trackTimeMillis?: number;
    trackViewUrl?: string;
    trackExplicitness?: string;
  }>;
}

export async function searchItunesTracks(
  artistQuery: string,
  titleBase: string,
  fetchFn: typeof fetch = fetch,
  country?: string,
): Promise<ItunesTrackRecord[]> {
  const term = `${artistQuery} ${titleBase}`.trim();
  if (!term) return [];
  const countryParam = country ? `&country=${encodeURIComponent(country)}` : "";
  const url = `https://itunes.apple.com/search?entity=song&limit=10${countryParam}&term=${encodeURIComponent(term)}`;
  const res = await fetchFn(url);
  if (res.status === 429 || res.status === 403) {
    throw new Error(`iTunes rate limited (${res.status})`);
  }
  if (!res.ok) {
    throw new Error(`iTunes HTTP ${res.status}`);
  }
  const json = (await res.json()) as ItunesRawPayload;
  return (json.results ?? [])
    .filter((r) => r.trackId && r.trackName && r.artistName)
    .map((r) => ({
      id: String(r.trackId),
      itunesId: r.trackId!,
      artist: r.artistName!,
      contributors: [r.artistName!],
      title: r.trackName!,
      durationMs: r.trackTimeMillis ?? null,
      artistItunesId: r.artistId ?? null,
      albumItunesId: r.collectionId ?? null,
      albumTitle: r.collectionName ?? null,
      albumCoverUrl: r.artworkUrl100?.replace("100x100bb", "500x500bb") ?? null,
      itunesTrackUrl: r.trackViewUrl ?? null,
      explicit: r.trackExplicitness === "explicit",
      raw: `${r.artistName!} ${r.trackName!}`,
    }));
}
