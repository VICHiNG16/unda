// Universal test suite for normalization, scoring, raw_key parity, and Deezer HTTP-200 error handling.
// Runs locally with: node --experimental-strip-types supabase/functions/_shared/matching.test.ts
// Runs in CI with:    deno test --allow-read supabase/functions

import { computeRawKeyHex } from "./raw_key.ts";
import { normalizeTrack } from "./normalize.ts";
import { pickBestCandidate } from "./score.ts";
import { DeezerApiError, parseDeezerSearchPayload } from "./deezer.ts";

function assertEq<T>(actual: T, expected: T, message: string): void {
  const a = JSON.stringify(actual);
  const e = JSON.stringify(expected);
  if (a !== e) {
    throw new Error(`ASSERT FAIL: ${message}\n  expected: ${e}\n  actual:   ${a}`);
  }
}

function assertTrue(condition: boolean, message: string): void {
  if (!condition) {
    throw new Error(`ASSERT FAIL: ${message}`);
  }
}

async function loadVectors(): Promise<string> {
  const path = new URL("../../../fixtures/matching-vectors.json", import.meta.url);
  // Compatible with both Deno and Node 22 without importing node-only types at top-level.
  if (typeof (globalThis as { Deno?: { readTextFile: (u: URL) => Promise<string> } }).Deno !== "undefined") {
    return await (globalThis as { Deno: { readTextFile: (u: URL) => Promise<string> } }).Deno.readTextFile(path);
  }
  const fs = await import("node:fs/promises");
  return await fs.readFile(path, "utf8");
}

async function runAll(): Promise<void> {
  const rawJson = await loadVectors();
  const vectors = JSON.parse(rawJson);

  // 1. raw_key parity
  for (const v of vectors.rawKeyVectors) {
    const actual = await computeRawKeyHex(v.artist, v.title);
    assertEq(actual, v.expectedHex, `rawKey(${v.artist}, ${v.title})`);
  }
  console.log(`PASS rawKeyVectors (${vectors.rawKeyVectors.length})`);

  // 2. normalization vectors
  for (const v of vectors.normalizationVectors) {
    const actual = normalizeTrack(v.artist, v.title, v.sourcePkg);
    assertEq(actual, v.expected, `normalize:${v.name}`);
  }
  console.log(`PASS normalizationVectors (${vectors.normalizationVectors.length})`);

  // 3. scoring vectors
  for (const v of vectors.scoringVectors) {
    const src = normalizeTrack(v.source.artist, v.source.title, v.source.sourcePkg);
    const result = pickBestCandidate(src, v.source.durationMs, v.candidates);
    assertEq(result.winner?.id ?? null, v.expectedWinnerId, `score:${v.name} winner`);
    if (typeof v.minScore === "number") {
      assertTrue(result.bestScore >= v.minScore, `score:${v.name} expected >= ${v.minScore}, got ${result.bestScore}`);
    }
    if (typeof v.maxScore === "number") {
      assertTrue(result.bestScore <= v.maxScore, `score:${v.name} expected <= ${v.maxScore}, got ${result.bestScore}`);
    }
  }
  console.log(`PASS scoringVectors (${vectors.scoringVectors.length})`);

  // 4. Deezer HTTP-200 error payload must throw retryable DeezerApiError instead of returning []
  let caught: unknown = null;
  try {
    parseDeezerSearchPayload({ error: { type: "Exception", message: "Quota limit exceeded", code: 4 } });
  } catch (err) {
    caught = err;
  }
  assertTrue(caught instanceof DeezerApiError, "Deezer HTTP-200 code 4 must throw DeezerApiError");
  assertTrue((caught as DeezerApiError).retryable === true, "Deezer quota error must be marked retryable");
  console.log("PASS deezerHttp200ErrorHandling (1)");

  // 5. CJK / bilingual / anime normalization and cross-script scoring
  const cvNorm = normalizeTrack("渡辺早季(CV:種田梨沙)", "割れたリンゴ", "app.revanced.android.apps.youtube.music");
  assertEq(cvNorm.artistQuery, "渡辺早季", "CV tag stripped from artist");
  assertEq(cvNorm.titleBase, "割れたリンゴ", "CV track title preserved");

  const tieInNorm = normalizeTrack(
    "大原ゆい子",
    "旅人の唄（『無職転生 ～異世界行ったら本気だす～』より）",
    "app.revanced.android.apps.youtube.music",
  );
  assertEq(tieInNorm.titleBase, "旅人の唄", "anime tie-in bracket stripped");
  const crossMatch = pickBestCandidate(tieInNorm, 264_000, [
    { id: "jp1", artist: "Yuiko Ohara", contributors: ["Yuiko Ohara"], title: "旅人の唄", durationMs: 264_000 },
  ]);
  assertEq(crossMatch.winner?.id ?? null, "jp1", "cross-script artist + exact title + matching duration wins");

  const bilingualSrc = normalizeTrack(
    "Natsumi Kiyoura",
    "旅の途中 - Tabi no Tochuu",
    "app.revanced.android.apps.youtube.music",
  );
  const bilingualMatch = pickBestCandidate(bilingualSrc, 294_000, [
    { id: "bi1", artist: "Natsumi Kiyoura", contributors: ["Natsumi Kiyoura"], title: "Tabi no Tochuu", durationMs: 294_000 },
  ]);
  assertEq(bilingualMatch.winner?.id ?? null, "bi1", "bilingual CJK - Romaji title matches Romaji catalog entry");
  console.log("PASS cjkBilingualMatching (3)");

  console.log("ALL MATCHING TESTS PASSED.");
}

await runAll();
