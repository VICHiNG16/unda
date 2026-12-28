// Edge Function: resolve-track
// Supports:
//   - { dry_run: true, artist, title, duration_ms?, source_pkg? } (Detection Lab debugger)
//   - { raw_key_hex: "..." } (low-latency poke + background drain of up to 10 queued rows)
//   - { batch: 20 } (pg_cron / client batch drainer)

import { createClient } from "npm:@supabase/supabase-js@2.49.4";
import { expandSearchQueries } from "../_shared/normalize.ts";
import { pickBestCandidate } from "../_shared/score.ts";
import type { RankedMatch } from "../_shared/score.ts";
import { DeezerApiError, searchDeezerTracks } from "../_shared/deezer.ts";
import type { DeezerTrackRecord } from "../_shared/deezer.ts";
import { searchItunesTracks } from "../_shared/itunes.ts";
import type { ItunesTrackRecord } from "../_shared/itunes.ts";

interface QueueRow {
  raw_key: string; // Postgres bytea serialized as "\\x..."
  raw_artist: string;
  raw_title: string;
  duration_ms: number | null;
  source_pkg: string | null;
  attempts: number;
}

const CORS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
};

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...CORS, "Content-Type": "application/json" },
  });
}

function getSecretKey(): string {
  const secretKeysRaw = Deno.env.get("SUPABASE_SECRET_KEYS");
  if (secretKeysRaw) {
    try {
      const parsed = JSON.parse(secretKeysRaw) as Record<string, string>;
      if (parsed["default"]) return parsed["default"];
    } catch {
      // Fallback below
    }
  }
  const legacy = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (legacy) return legacy;
  throw new Error("Missing SUPABASE_SECRET_KEYS or SUPABASE_SERVICE_ROLE_KEY");
}

function buildQueryPairs(artistVariants: string[], titleVariants: string[]): Array<[string, string]> {
  const titles = titleVariants.length > 1 ? titleVariants.slice(1) : titleVariants;
  const artists = artistVariants.length > 0 ? artistVariants : [""];
  const pairs: Array<[string, string]> = [];
  const seen = new Set<string>();
  for (const t of titles) {
    for (const a of artists) {
      const key = `${a.toLowerCase()}\u001f${t.toLowerCase()}`;
      if (seen.has(key)) continue;
      seen.add(key);
      pairs.push([a, t]);
      if (pairs.length >= 3) return pairs;
    }
  }
  return pairs;
}

function dedupById<T extends { id: string }>(items: T[]): T[] {
  const map = new Map<string, T>();
  for (const item of items) {
    if (!map.has(item.id)) map.set(item.id, item);
  }
  return Array.from(map.values());
}

interface ResolveOutcome {
  provider: "deezer" | "itunes" | null;
  normalized: ReturnType<typeof expandSearchQueries>["norm"];
  dzRanked: RankedMatch<DeezerTrackRecord>;
  itRanked: RankedMatch<ItunesTrackRecord>;
}

async function resolveOne(
  rawArtist: string,
  rawTitle: string,
  durationMs: number | null,
  sourcePkg: string | null,
): Promise<ResolveOutcome> {
  const expanded = expandSearchQueries(rawArtist, rawTitle, sourcePkg);
  const pairs = buildQueryPairs(expanded.artistVariants, expanded.titleVariants);

  // 1. Deezer pass across prioritized variants
  const dzAll: DeezerTrackRecord[] = [];
  for (const [a, t] of pairs) {
    const found = await searchDeezerTracks(a, t);
    dzAll.push(...found);
    const partial = pickBestCandidate(expanded.norm, durationMs, dedupById(dzAll));
    if (partial.winner) {
      return {
        provider: "deezer",
        normalized: expanded.norm,
        dzRanked: partial,
        itRanked: { winner: null, bestScore: 0, ranked: [] },
      };
    }
  }
  const dzRanked = pickBestCandidate(expanded.norm, durationMs, dedupById(dzAll));
  if (dzRanked.winner) {
    return {
      provider: "deezer",
      normalized: expanded.norm,
      dzRanked,
      itRanked: { winner: null, bestScore: 0, ranked: [] },
    };
  }

  // 2. iTunes Global pass
  const itAll: ItunesTrackRecord[] = [];
  for (const [a, t] of pairs) {
    const found = await searchItunesTracks(a, t);
    itAll.push(...found);
    const partial = pickBestCandidate(expanded.norm, durationMs, dedupById(itAll));
    if (partial.winner) {
      return {
        provider: "itunes",
        normalized: expanded.norm,
        dzRanked,
        itRanked: partial,
      };
    }
  }

  // 3. iTunes JP fallback for Japanese / anime tracks (including title-only for franchise credits)
  if (expanded.hasJapanese) {
    for (const [a, t] of pairs) {
      const foundJp = await searchItunesTracks(a, t, fetch, "JP");
      itAll.push(...foundJp);
      const partialJp = pickBestCandidate(expanded.norm, durationMs, dedupById(itAll));
      if (partialJp.winner) {
        return {
          provider: "itunes",
          normalized: expanded.norm,
          dzRanked,
          itRanked: partialJp,
        };
      }
    }
    const primaryTitles = expanded.titleVariants.length > 1 ? expanded.titleVariants.slice(1) : expanded.titleVariants;
    for (const t of primaryTitles.slice(0, 2)) {
      const foundTitleOnly = await searchItunesTracks("", t, fetch, "JP");
      itAll.push(...foundTitleOnly);
      const partialTitle = pickBestCandidate(expanded.norm, durationMs, dedupById(itAll));
      if (partialTitle.winner) {
        return {
          provider: "itunes",
          normalized: expanded.norm,
          dzRanked,
          itRanked: partialTitle,
        };
      }
    }
  }

  const itRanked = pickBestCandidate(expanded.norm, durationMs, dedupById(itAll));
  return {
    provider: itRanked.winner ? "itunes" : null,
    normalized: expanded.norm,
    dzRanked,
    itRanked,
  };
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: CORS });

  try {
    const body = await req.json().catch(() => ({}));

    // Dry-run mode for Detection Lab (does NOT mutate database).
    if (body.dry_run === true) {
      const artist = String(body.artist ?? "");
      const title = String(body.title ?? "");
      const durationMs = typeof body.duration_ms === "number" ? body.duration_ms : null;
      const sourcePkg = typeof body.source_pkg === "string" ? body.source_pkg : null;

      const out = await resolveOne(artist, title, durationMs, sourcePkg);
      if (out.provider === "deezer" && out.dzRanked.winner) {
        return jsonResponse({
          provider: "deezer",
          normalized: out.normalized,
          winner: out.dzRanked.winner,
          score: out.dzRanked.bestScore,
          topCandidates: out.dzRanked.ranked.slice(0, 5),
        });
      }
      return jsonResponse({
        provider: out.itRanked.winner ? "itunes" : null,
        normalized: out.normalized,
        winner: out.itRanked.winner,
        score: out.itRanked.bestScore,
        topCandidates: out.itRanked.ranked.slice(0, 5),
      });
    }

    const supabaseUrl = Deno.env.get("SUPABASE_URL")!;
    const admin = createClient(supabaseUrl, getSecretKey());

    const limit = Math.max(1, Math.min(Number(body.batch ?? 20), 50));
    const rawKeyParam = typeof body.raw_key_hex === "string" ? `\\x${body.raw_key_hex}` : null;

    const { data: claimed, error: claimErr } = await admin.rpc("service_claim_resolution_batch", {
      p_raw_key: rawKeyParam,
      p_limit: limit,
    });
    if (claimErr) throw claimErr;

    const rows = [...((claimed ?? []) as QueueRow[])];
    // When poked for a single track, also drain up to 10 pending backlog rows automatically.
    if (rawKeyParam !== null) {
      const { data: extra } = await admin.rpc("service_claim_resolution_batch", {
        p_raw_key: null,
        p_limit: 10,
      });
      const existingKeys = new Set(rows.map((r) => r.raw_key));
      for (const r of (extra ?? []) as QueueRow[]) {
        if (!existingKeys.has(r.raw_key)) rows.push(r);
      }
    }

    const stats = { claimed: rows.length, resolved: 0, unresolved: 0, retryable: 0 };

    for (const row of rows) {
      try {
        const out = await resolveOne(row.raw_artist, row.raw_title, row.duration_ms, row.source_pkg);

        if (out.provider === "deezer" && out.dzRanked.winner) {
          const w = out.dzRanked.winner;
          await admin.rpc("service_apply_resolved_track", {
            p_raw_key: row.raw_key,
            p_confidence: out.dzRanked.bestScore,
            p_source: 1,
            p_title: w.title,
            p_title_norm: out.normalized.titleBase.toLowerCase(),
            p_duration_ms: w.durationMs,
            p_isrc: w.isrc,
            p_explicit: w.explicit,
            p_artist_name: w.artist,
            p_artist_norm: w.artist.toLowerCase(),
            p_artist_image_url: w.artistImageUrl,
            p_artist_deezer_id: w.artistDeezerId,
            p_artist_itunes_id: null,
            p_album_title: w.albumTitle,
            p_album_cover_url: w.albumCoverUrl,
            p_album_deezer_id: w.albumDeezerId,
            p_album_itunes_id: null,
            p_track_deezer_id: w.deezerId,
            p_track_itunes_id: null,
            p_itunes_track_url: null,
          });
          stats.resolved += 1;
          continue;
        }

        if (out.provider === "itunes" && out.itRanked.winner) {
          const w = out.itRanked.winner;
          await admin.rpc("service_apply_resolved_track", {
            p_raw_key: row.raw_key,
            p_confidence: out.itRanked.bestScore,
            p_source: 2,
            p_title: w.title,
            p_title_norm: out.normalized.titleBase.toLowerCase(),
            p_duration_ms: w.durationMs,
            p_isrc: null,
            p_explicit: w.explicit,
            p_artist_name: w.artist,
            p_artist_norm: w.artist.toLowerCase(),
            p_artist_image_url: null,
            p_artist_deezer_id: null,
            p_artist_itunes_id: w.artistItunesId,
            p_album_title: w.albumTitle,
            p_album_cover_url: w.albumCoverUrl,
            p_album_deezer_id: null,
            p_album_itunes_id: w.albumItunesId,
            p_track_deezer_id: null,
            p_track_itunes_id: w.itunesId,
            p_itunes_track_url: w.itunesTrackUrl,
          });
          stats.resolved += 1;
          continue;
        }

        await admin.rpc("service_mark_resolution_failed", {
          p_raw_key: row.raw_key,
          p_attempts: row.attempts,
          p_error: `below_threshold (dz=${out.dzRanked.bestScore}, it=${out.itRanked.bestScore})`,
          p_retryable: false,
        });
        stats.unresolved += 1;
      } catch (err) {
        const retryable = err instanceof DeezerApiError ? err.retryable : true;
        await admin.rpc("service_mark_resolution_failed", {
          p_raw_key: row.raw_key,
          p_attempts: row.attempts,
          p_error: err instanceof Error ? err.message : String(err),
          p_retryable: retryable,
        });
        if (retryable) stats.retryable += 1;
        else stats.unresolved += 1;
      }
    }

    return jsonResponse(stats);
  } catch (err) {
    return jsonResponse({ error: err instanceof Error ? err.message : String(err) }, 500);
  }
});
