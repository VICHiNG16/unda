import type { MatchCandidate } from "./score.ts";

export class DeezerApiError extends Error {
  code: number;
  retryable: boolean;

  constructor(message: string, code: number, retryable: boolean) {
    super(message);
    this.name = "DeezerApiError";
    this.code = code;
    this.retryable = retryable;
  }
}

export interface DeezerTrackRecord extends MatchCandidate {
  deezerId: number;
  isrc: string | null;
  explicit: boolean;
  artistDeezerId: number;
  artistImageUrl: string | null;
  albumTitle: string | null;
  albumDeezerId: number | null;
  albumCoverUrl: string | null;
}

interface DeezerRawPayload {
  error?: { type?: string; message?: string; code?: number };
  data?: Array<{
    id: number;
    title: string;
    duration?: number;
    isrc?: string;
    explicit_lyrics?: boolean;
    artist?: { id: number; name: string; picture_medium?: string };
    album?: { id: number; title: string; cover_medium?: string; cover_big?: string };
  }>;
}

/**
 * Parses Deezer JSON while catching HTTP-200 quota/rate-limit errors:
 * {"error": {"type": "Exception", "message": "Quota limit exceeded", "code": 4}}
 */
export function parseDeezerSearchPayload(payload: DeezerRawPayload): DeezerTrackRecord[] {
  if (payload.error) {
    const code = payload.error.code ?? 0;
    const msg = payload.error.message ?? "Deezer API error";
    // Code 4 = Quota limit exceeded, Code 500/700 = transient server/maintenance
    const retryable = code === 4 || code === 500 || code === 700;
    throw new DeezerApiError(msg, code, retryable);
  }

  return (payload.data ?? []).map((item) => ({
    id: String(item.id),
    deezerId: item.id,
    artist: item.artist?.name ?? "",
    contributors: item.artist?.name ? [item.artist.name] : [],
    title: item.title ?? "",
    durationMs: item.duration && item.duration > 0 ? item.duration * 1000 : null,
    isrc: item.isrc ?? null,
    explicit: Boolean(item.explicit_lyrics),
    artistDeezerId: item.artist?.id ?? 0,
    artistImageUrl: item.artist?.picture_medium ?? null,
    albumTitle: item.album?.title ?? null,
    albumDeezerId: item.album?.id ?? null,
    albumCoverUrl: item.album?.cover_big ?? item.album?.cover_medium ?? null,
    raw: `${item.artist?.name ?? ""} ${item.title ?? ""}`,
  }));
}

export async function searchDeezerTracks(
  artistQuery: string,
  titleBase: string,
  fetchFn: typeof fetch = fetch,
): Promise<DeezerTrackRecord[]> {
  const safeArtist = artistQuery.replace(/"/g, " ").trim();
  const safeTitle = titleBase.replace(/"/g, " ").trim();

  // Pass 1: strict field query
  const strictQ = `artist:"${safeArtist}" track:"${safeTitle}"`;
  const strictUrl = `https://api.deezer.com/search?limit=10&q=${encodeURIComponent(strictQ)}`;
  const strictRes = await fetchFn(strictUrl);
  if (strictRes.status === 429) {
    throw new DeezerApiError("HTTP 429 from Deezer", 4, true);
  }
  if (!strictRes.ok) {
    throw new DeezerApiError(`HTTP ${strictRes.status} from Deezer`, strictRes.status, strictRes.status >= 500);
  }
  const strictJson = (await strictRes.json()) as DeezerRawPayload;
  const strictTracks = parseDeezerSearchPayload(strictJson);
  if (strictTracks.length > 0) return strictTracks;

  // Pass 2: free query fallback
  const freeQ = `${safeArtist} ${safeTitle}`.trim();
  const freeUrl = `https://api.deezer.com/search?limit=10&q=${encodeURIComponent(freeQ)}`;
  const freeRes = await fetchFn(freeUrl);
  if (freeRes.status === 429) {
    throw new DeezerApiError("HTTP 429 from Deezer", 4, true);
  }
  if (!freeRes.ok) {
    throw new DeezerApiError(`HTTP ${freeRes.status} from Deezer`, freeRes.status, freeRes.status >= 500);
  }
  const freeJson = (await freeRes.json()) as DeezerRawPayload;
  return parseDeezerSearchPayload(freeJson);
}
