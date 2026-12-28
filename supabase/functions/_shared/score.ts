import { CJK_RE, normalizeTrack, splitBilingualTitle, stripAccents } from "./normalize.ts";
import type { NormalizedTrack } from "./normalize.ts";

export const MATCH_ACCEPT_THRESHOLD = 0.82;

export interface MatchCandidate {
  id: string;
  artist: string;
  contributors: string[];
  title: string;
  durationMs: number | null;
  raw?: string;
}

function tokenize(input: string): Set<string> {
  const cleaned = stripAccents(input)
    .toLowerCase()
    .replace(/['"`]/g, "")
    .replace(/[^\p{L}\p{N}\s]+/gu, " ")
    .replace(/\s+/g, " ")
    .trim();
  if (!cleaned) return new Set();
  const tokens = new Set<string>();
  for (const part of cleaned.split(" ")) {
    if (!part) continue;
    tokens.add(part);
    // Add character bigrams for spaceless CJK scripts so partial CJK titles score cleanly.
    if (CJK_RE.test(part)) {
      if (part.length === 1) {
        tokens.add(part);
      } else {
        for (let i = 0; i < part.length - 1; i++) {
          tokens.add(part.slice(i, i + 2));
        }
      }
    }
  }
  return tokens;
}

export function isCrossScriptPair(a: string, b: string): boolean {
  const aCjk = CJK_RE.test(a);
  const bCjk = CJK_RE.test(b);
  const aLatin = /[A-Za-z]/.test(a);
  const bLatin = /[A-Za-z]/.test(b);
  return (aCjk && !aLatin && bLatin && !bCjk) || (bCjk && !bLatin && aLatin && !aCjk);
}

/**
 * Token-set overlap ratio (0..1) inspired by fuzzy token-set matching.
 * Combines intersection size against max set size with exact-normalized boost.
 */
export function tokenSetRatio(a: string, b: string): number {
  const na = stripAccents(a).toLowerCase().replace(/[^\p{L}\p{N}\s]+/gu, " ").replace(/\s+/g, " ").trim();
  const nb = stripAccents(b).toLowerCase().replace(/[^\p{L}\p{N}\s]+/gu, " ").replace(/\s+/g, " ").trim();
  if (!na || !nb) return 0;
  if (na === nb) return 1.0;

  const setA = tokenize(a);
  const setB = tokenize(b);
  if (setA.size === 0 || setB.size === 0) return 0;

  let intersection = 0;
  for (const tok of setA) {
    if (setB.has(tok)) intersection += 1;
  }
  const union = setA.size + setB.size - intersection;
  const jaccard = union > 0 ? intersection / union : 0;
  const recallMin = intersection / Math.min(setA.size, setB.size);
  // Weighted blend: penalize extra unrelated words while remaining forgiving on small suffixes.
  return 0.65 * jaccard + 0.35 * recallMin;
}

export function scoreCandidate(
  src: NormalizedTrack,
  srcDurationMs: number | null,
  candidate: MatchCandidate,
): number {
  const candNorm = normalizeTrack(candidate.artist, candidate.title, null);
  const srcTitles = splitBilingualTitle(src.titleBase);
  const candTitles = splitBilingualTitle(candNorm.titleBase);
  let titleScore = 0;
  for (const st of srcTitles) {
    for (const ct of candTitles) {
      const s = tokenSetRatio(st, ct);
      if (s > titleScore) titleScore = s;
    }
  }

  const artistPool = [candidate.artist, ...candidate.contributors].filter((x) => x.trim().length > 0);
  let artistScore = 0;
  for (const artistName of artistPool) {
    const s = tokenSetRatio(src.artistQuery, artistName);
    if (s > artistScore) artistScore = s;
  }

  const durationKnown =
    srcDurationMs != null && srcDurationMs > 0 && candidate.durationMs != null && candidate.durationMs > 0;
  const durationDelta = durationKnown ? Math.abs(srcDurationMs! - candidate.durationMs!) : null;

  // Cross-script artist match (e.g., "大原ゆい子" vs "Yuiko Ohara") when title & duration match cleanly.
  if (
    artistScore < 0.72 &&
    titleScore >= 0.95 &&
    durationDelta != null &&
    durationDelta <= 4_000 &&
    artistPool.some((ca) => isCrossScriptPair(src.artistQuery, ca))
  ) {
    artistScore = 0.72;
  }

  let total = 0.55 * titleScore + 0.35 * artistScore;

  if (durationDelta != null) {
    if (durationDelta <= 3_000) {
      total += 0.10;
    } else if (durationDelta <= 10_000) {
      total += 0.04;
    } else if (durationDelta > 30_000) {
      total -= 0.15;
    }
  } else {
    // Neutral when source duration is unknown.
    total += 0.05;
  }

  // Version tag parity (remix/live/acoustic/sped up mismatch gets heavy penalty).
  if (Boolean(src.versionTag) !== Boolean(candNorm.versionTag)) {
    total -= 0.20;
  }

  const rawText = candidate.raw ?? `${candidate.artist} ${candidate.title}`;
  if (/karaoke|tribute|made famous|in the style of|originally performed by/i.test(rawText)) {
    total -= 0.30;
  }

  return Math.max(0, Math.min(1, Number(total.toFixed(4))));
}

export interface RankedMatch<T extends MatchCandidate> {
  winner: T | null;
  bestScore: number;
  ranked: Array<{ candidate: T; score: number }>;
}

export function pickBestCandidate<T extends MatchCandidate>(
  src: NormalizedTrack,
  srcDurationMs: number | null,
  candidates: T[],
  threshold: number = MATCH_ACCEPT_THRESHOLD,
): RankedMatch<T> {
  const ranked = candidates
    .map((candidate) => ({ candidate, score: scoreCandidate(src, srcDurationMs, candidate) }))
    .sort((a, b) => b.score - a.score);

  const best = ranked[0] ?? null;
  if (!best || best.score < threshold) {
    return { winner: null, bestScore: best?.score ?? 0, ranked };
  }
  return { winner: best.candidate, bestScore: best.score, ranked };
}
